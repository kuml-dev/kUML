package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.cli.validate.JUnitReportWriter
import dev.kuml.cli.validate.ReportMapping
import dev.kuml.cli.validate.SarifReportWriter
import dev.kuml.cli.validate.StructuralValidator
import dev.kuml.cli.validate.StructuralViolation
import dev.kuml.cli.validate.UiValidation
import dev.kuml.cli.validate.ValidationReport
import dev.kuml.core.ocl.KumlValidationResult
import dev.kuml.core.ocl.KumlViolation
import dev.kuml.core.ocl.OclValidator
import dev.kuml.core.ocl.StereotypeValidator
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.style.NamedArgumentStyleCheck
import dev.kuml.core.script.style.StyleCheckResult
import dev.kuml.core.script.style.StyleFinding
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.expr.ExpressionTypeChecker
import dev.kuml.expr.OclLikeExpressionParser
import dev.kuml.profile.ProfileRegistry
import dev.kuml.sysml2.ConstraintDefinition
import dev.kuml.sysml2.ControlFlowUsage
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.TransitionUsage
import dev.kuml.sysml2.UcDiagram
import dev.kuml.sysml2.constraint.ReqUcSeverity
import dev.kuml.sysml2.constraint.StmSeverity
import dev.kuml.sysml2.constraint.Sysml2ConstraintChecker
import dev.kuml.sysml2.constraint.Sysml2ReqUcChecker
import dev.kuml.sysml2.constraint.Sysml2StmChecker
import dev.kuml.traceability.TraceabilityChecks
import dev.kuml.traceability.TraceabilityFinding
import dev.kuml.ui.validate.DiagnosticLevel
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

// Single shared pretty-printing Json instance — creating a new Json {} per call
// is flagged by the kotlinx.serialization compiler plugin as needlessly slow.
private val kumlPrettyJson = Json { prettyPrint = true }

// Outer join timeout for the background style-check task. Generous headroom
// above NamedArgumentStyleCheck's own internal 10s child-process timeout —
// this only guards against the join() call itself somehow never returning
// (e.g. a JVM-level scheduling pathology), not the normal timeout path,
// which NamedArgumentStyleCheck already handles by returning Unavailable.
private const val STYLE_CHECK_JOIN_TIMEOUT_SECONDS = 20L

// Marks a script error raised by the UI builder (ADR-0019 wave 1d-2); see the script-error path of ValidateCommand.
private const val UI_BUILD_EXCEPTION = "UiBuildException"
private const val UI_SCRIPT_ERROR_MAX = 1000

private const val FORMAT_SARIF = "sarif"
private const val FORMAT_JUNIT = "junit"

/**
 * The `validate` subcommand.
 *
 * Evaluates a `*.kuml.kts` script and checks all OCL constraints.
 * When [checkStereotypes] is `true`, additionally runs [StereotypeValidator].
 *
 * Exit codes:
 * - 0: no violations (source-style findings are warnings and do not fail the run)
 * - 3: script error
 * - 4: input file missing or unreadable
 * - 5: violations found (see [ExitCodes.VALIDATION_VIOLATIONS]); with `--strict` also warnings of the
 *   expression, state-machine and source-style checks; with `--strict-traceability` also traceability findings
 *   (TRACE6xx, REQUC218) of SysML 2 models
 *
 * Besides `text` and `json`, `--output sarif` (SARIF 2.1.0) and `--output junit` (JUnit XML) write one report
 * document to stdout, or with `--report-file` to a file. A missing input file (rejected while parsing), a usage
 * error and an unexpected crash produce no report.
 *
 * @param workingDir base of the relative paths in reports and of `--report-file`.
 */
internal class ValidateCommand(
    private val workingDir: File = File("").absoluteFile,
) : CliktCommand(name = "validate") {
    private val input by argument(help = "Path to *.kuml.kts script")
        .file(mustExist = true, canBeDir = false)

    // "--format" is accepted as an alias for "--output" (V3.2.23) — some wave
    // plans/docs referred to the flag as "--format json" before the CLI's
    // actual flag name ("-o/--output") was cross-checked; keeping both spellings
    // working avoids breaking any script written against the documented name.
    private val outputFormat by option("-o", "--output", "--format", help = "Output format")
        .choice("text", "json", FORMAT_SARIF, FORMAT_JUNIT)
        .default("text")

    private val reportFile by option(
        "--report-file",
        help = "Write the report to this file instead of stdout (only with --output sarif or junit).",
    )

    private val checkStereotypes by option(
        "--check-stereotypes",
        help = "Additionally validate stereotype applications (required properties, OCL constraints). Default: off.",
    ).flag(default = false)

    private val strict by option(
        "--strict",
        help =
            "Fail (exit 5) on expression parse warnings, constraint type errors, state-machine warnings and " +
                "source-style findings (positional arguments) in addition to violations.",
    ).flag(default = false)

    private val strictTraceability by option(
        "--strict-traceability",
        help = "Fail (exit 5) on traceability findings (TRACE6xx, REQUC218). Not implied by --strict.",
    ).flag(default = false)

    private val noCheckStructure by option(
        "--no-check-structure",
        help = "Skip structural checks (duplicate IDs, circular inheritance, dangling references). Default: structural checks are ON.",
    ).flag(default = false)

    private val noCheckStyle by option(
        "--no-check-style",
        help =
            "Skip the named-argument source-style check (dev.kuml.* calls with more than one " +
                "value parameter must use named arguments). Default: style checks are ON.",
    ).flag(default = false)

    private val verbose by option(
        "--verbose",
        help = "Also show hints (UI models). Hints never change the exit code.",
    ).flag(default = false)

    override fun help(context: Context): String =
        "Validate a kUML script: OCL constraints and structure of UML/SysML 2/BPMN/ERM models; " +
            "the UI rules (errors, warnings, and with --verbose hints) of UI wireframe models. " +
            "SARIF and JUnit XML reports for CI with --output sarif|junit. " +
            "SysML 2 requirement traceability findings are warnings unless --strict-traceability is set."

    /** Text mode prints human-readable sections; JSON mode must leave stdout as exactly one JSON document. */
    private val textMode: Boolean get() = outputFormat == "text"

    private val isReportFormat: Boolean get() = outputFormat == FORMAT_SARIF || outputFormat == FORMAT_JUNIT

    override fun run() {
        val target = reportTarget()
        if (!isReportFormat) {
            validate()
            return
        }
        // A println in the script (or a library) would corrupt the report: stdout goes to stderr while validating.
        val stdout = System.out
        System.setOut(System.err)
        val report =
            try {
                validate()
            } finally {
                System.setOut(stdout)
            }
        checkNotNull(report)
        emitReport(report = report, target = target)
        if (report.exitCode != 0) throw ProgramResult(report.exitCode)
    }

    /** The checked `--report-file` target, or `null` when the report (if any) goes to stdout. */
    private fun reportTarget(): InitTarget? {
        val raw = reportFile ?: return null
        if (!isReportFormat) throw UsageError("--report-file needs --output sarif or --output junit.")
        return ReportFile.resolve(raw = raw, input = input, workingDir = workingDir)
    }

    private fun emitReport(
        report: ValidationReport,
        target: InitTarget?,
    ) {
        val document =
            when (outputFormat) {
                FORMAT_SARIF -> SarifReportWriter.write(report = report, toolVersion = KumlVersion.version)
                else -> JUnitReportWriter.write(report).trimEnd('\n')
            }
        if (target == null) {
            echo(document)
            return
        }
        try {
            ReportFile.write(target = target, raw = reportFile.orEmpty(), document = document)
        } catch (e: IOException) {
            echo("Error: ${e.message}", err = true)
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
        echo("Report written to ${target.display}", err = true)
    }

    /** Runs the validation. Returns the report for the report formats; `text` and `json` print and throw themselves. */
    private fun validate(): ValidationReport? {
        // 0. Kick off the source-style check (RequireNamedArguments, ported to run
        //    against real source text — see :kuml-style-worker) on a background
        //    thread, concurrently with step 1's script evaluation below. The two
        //    are fully independent (the style check never evaluates the script,
        //    only statically resolves symbols in it), so running them in parallel
        //    keeps the added wall-clock cost close to zero against the ~1.2s the
        //    style check's own child-process worker takes.
        val inputSource: String =
            try {
                input.readText()
            } catch (e: java.io.IOException) {
                return reportIoError(e)
            }
        val styleCheckTask: FutureTask<StyleCheckResult>? =
            if (noCheckStyle) {
                null
            } else {
                val source = inputSource
                FutureTask { NamedArgumentStyleCheck.check(source = source, fileName = input.name) }.also {
                    Thread(it, "kuml-validate-style-check").apply { isDaemon = true }.start()
                }
            }

        // 1. Evaluate script
        val evalResult = KumlScriptHost.eval(file = input)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }

        // 1b. Collect the style check's outcome now — independent of whether the
        //     script itself evaluated successfully (a script with a syntax error
        //     may still have named-argument violations worth reporting, and the
        //     style check tolerates partially-broken input; see NamedArgumentStyleCheck).
        val styleViolations: List<StructuralViolation> = collectStyleViolations(styleCheckTask)

        // A script that threw while running is a "successful" evaluation with an error return value (UML-0022).
        val threw = (evalResult as? ResultWithDiagnostics.Success)?.value?.returnValue is ResultValue.Error

        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure || threw) {
            if (styleViolations.isNotEmpty() && textMode) printStyleViolations(styleViolations)
            // Same findings (with line and column) the desktop app shows: one service, one wording.
            val scriptFindings =
                ValidationService
                    .validateEvaluated(result = evalResult, source = inputSource, fileName = input.name)
                    .filter { it.severity == Severity.ERROR }
            // A UI builder error (UiBuildException) quotes the user's own text (an explicit id); that text is
            // cleaned like every other UI finding: no line break, no control or bidi character, bounded length.
            val lines =
                scriptFindings
                    .map { it.format() }
                    .ifEmpty { errors.map { it.message } }
                    .map { if (UI_BUILD_EXCEPTION in it) UiValidation.sanitize(text = it, max = UI_SCRIPT_ERROR_MAX) else it }
            val scriptErrorText = lines.joinToString("\n")
            if (isReportFormat) {
                echo("Script error: $scriptErrorText", err = true)
                return scriptReport(findings = scriptFindings, fallback = scriptErrorText, style = styleViolations)
            }
            if (!textMode) {
                echo(
                    kumlPrettyJson.encodeToString(
                        ValidateJsonOutput(
                            valid = false,
                            violations =
                                ValidateViolationSplit(
                                    model = emptyList(),
                                    stereotype = emptyList(),
                                    structural = styleViolations.map { it.toJsonViolation() },
                                ),
                            scriptError =
                                ValidateScriptError(
                                    message = scriptErrorText,
                                    findings =
                                        scriptFindings.map {
                                            ValidateScriptFinding(
                                                code = it.code,
                                                message = it.message,
                                                line = it.line,
                                                column = it.column,
                                            )
                                        },
                                ),
                        ),
                    ),
                )
            }
            echo("Script error: $scriptErrorText", err = true)
            throw ProgramResult(ExitCodes.SCRIPT_ERROR)
        }
        val success =
            evalResult as? ResultWithDiagnostics.Success
                ?: run {
                    if (isReportFormat) {
                        echo("Script evaluation produced no result", err = true)
                        return scriptReport(
                            findings = emptyList(),
                            fallback = "Script evaluation produced no result",
                            style = styleViolations,
                        )
                    }
                    if (!textMode) {
                        echo(
                            kumlPrettyJson.encodeToString(
                                ValidateJsonOutput(
                                    valid = false,
                                    violations = ValidateViolationSplit(model = emptyList(), stereotype = emptyList()),
                                    scriptError = ValidateScriptError(message = "Script evaluation produced no result"),
                                ),
                            ),
                        )
                    }
                    echo("Script evaluation produced no result", err = true)
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }

        // 2. Extract diagram — try the unified extractAny path first (handles UML, C4, SysML2),
        //    then fall back to the legacy UML-only path for backward compatibility.
        val extracted: ExtractedDiagram? =
            try {
                DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = input)
            } catch (_: Throwable) {
                null
            }

        // For OCL validation we need a UML diagram (legacy path).
        // SysML 2 and C4 scripts skip OCL validation gracefully.
        val umlDiagram =
            when (extracted) {
                is ExtractedDiagram.Uml -> extracted.diagram
                else -> null
            } ?: run {
                // Attempt the legacy extract for backward compat — errors are silently swallowed
                // when the script is SysML 2 / C4 (those don't have OCL constraints).
                try {
                    DiagramExtractor.extract(returnValue = success.value.returnValue, input = input)
                } catch (_: Throwable) {
                    null
                }
            }

        // 3. Model OCL validation.
        //    - UML: OclValidator.validate over classifier constraints (unchanged).
        //    - BPMN / SysML 2 (V3.2.23): OclValidator.validateBpmn / validateSysml2
        //      evaluate process-/part-level OCL invariants. Any other extracted
        //      diagram kind (C4, Blueprint) has no OCL constraint concept and
        //      validates trivially (valid = true, no violations).
        val modelResult =
            when {
                umlDiagram != null -> OclValidator.validate(umlDiagram)
                extracted is ExtractedDiagram.Bpmn -> OclValidator.validateBpmn(extracted.model)
                extracted is ExtractedDiagram.Sysml2 -> OclValidator.validateSysml2(extracted.model)
                else -> KumlValidationResult(valid = true, violations = emptyList())
            }

        // 4. Stereotype validation (opt-in, UML only)
        val stereotypeResult =
            if (checkStereotypes && umlDiagram != null) {
                ProfileRegistry.loadFromClasspath()
                StereotypeValidator.validate(umlDiagram)
            } else {
                null
            }

        // 5. Expression validation (V2.0.20b — always runs; strict controls exit code)
        val exprErrors = validateExpressions(extracted)
        if (exprErrors.isNotEmpty() && textMode) {
            echo("\nExpression validation:")
            for (msg in exprErrors) {
                echo("  WARN  $msg")
            }
            if (strict) {
                echo("\n${exprErrors.size} expression issue(s) found (--strict mode).")
            }
        }

        // 6. PAR constraint type-check (V2.0.20b)
        val constraintErrors = validateConstraints(extracted)
        if (constraintErrors.isNotEmpty() && textMode) {
            echo("\nConstraint type-check:")
            for (err in constraintErrors) {
                echo("  FAIL  [${err.constraintId}] '${err.expression}': ${err.message}")
            }
        }

        // 7. Structural validation (V2.0.31) — runs on UML diagrams; skip with --no-check-structure.
        //    Check 4 (missing required stereotype properties) requires profiles to be loaded.
        //    It is gated behind --check-stereotypes to stay backward-compatible with the existing
        //    contract that stereotype-related output is opt-in.
        val structuralViolations: List<StructuralViolation> =
            if (!noCheckStructure && umlDiagram != null) {
                val rawViolations = StructuralValidator.validate(umlDiagram)
                if (!checkStereotypes) {
                    // Without --check-stereotypes, suppress the stereotype-property check
                    // (MISSING_REQUIRED_STEREOTYPE_PROPERTY) to keep backward compatibility.
                    rawViolations.filter { it.id != "MISSING_REQUIRED_STEREOTYPE_PROPERTY" }
                } else {
                    rawViolations
                }
            } else {
                emptyList()
            }
        val structuralErrors = structuralViolations.filter { it.severity == "error" }
        val structuralWarnings = structuralViolations.filter { it.severity == "warning" }

        if (structuralViolations.isNotEmpty() && textMode) {
            echo("\nStructural validation:")
            for (sv in structuralErrors) {
                echo("  ERROR [${sv.id}] ${sv.message}")
            }
            for (sv in structuralWarnings) {
                echo("  WARN  [${sv.id}] ${sv.message}")
            }
        }

        // 7b. ERM validation (V3.4.1) — ErmConstraintChecker's structural rules, not OCL.
        //     ERM has no OCL constraint concept, so this runs independently of step 3's
        //     modelResult (which stays `valid = true, violations = emptyList()` for ERM).
        //     Reuses the StructuralViolation shape (category = "erm") so the JSON output
        //     doesn't need a new top-level field, and folds into the same `structural`
        //     JSON section as UML's structural checks.
        val ermViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Erm)?.let { erm ->
                ErmConstraintChecker().check(erm.model).map { v ->
                    StructuralViolation(
                        id = v.elementId ?: erm.model.name,
                        severity = if (v.severity == ViolationSeverity.ERROR) "error" else "warning",
                        message = v.message,
                        location = v.elementId,
                        category = "erm",
                    )
                }
            } ?: emptyList()
        val ermErrors = ermViolations.filter { it.severity == "error" }
        val ermWarnings = ermViolations.filter { it.severity == "warning" }

        if (ermViolations.isNotEmpty() && textMode) {
            echo("\nERM validation:")
            for (ev in ermErrors) {
                echo("  ERROR [${ev.id}] ${ev.message}")
            }
            for (ev in ermWarnings) {
                echo("  WARN  [${ev.id}] ${ev.message}")
            }
        }

        // 7b-ui. UI wireframe validation (ADR-0019 wave 1d-2) — UiRenderValidator.validateAll: the model rules of
        //     UiValidator plus layout and theme rules. Errors fail the run (exit 5), warnings and hints never do;
        //     hints appear only with --verbose. Same StructuralViolation shape (category "ui"), all text sanitized.
        val uiAllViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Ui)
                ?.let { ui -> UiValidation.check(ui.model) }
                .orEmpty()
                .filter { verbose || it.level != DiagnosticLevel.Hint }
                .map { UiValidation.toViolation(it) }
        val uiErrors = uiAllViolations.filter { it.severity == "error" }
        val uiWarnings = uiAllViolations.filter { it.severity == "warning" }
        val uiHints = uiAllViolations.filter { it.severity == "hint" }
        // Text mode only: in JSON mode the findings are part of the JSON document and stdout must stay parseable.
        if (uiAllViolations.isNotEmpty() && textMode) {
            echo("\nUI validation:")
            for (uv in uiErrors) echo("  ERROR [${uv.id}] ${uv.location}: ${uv.message}")
            for (uv in uiWarnings) echo("  WARN  [${uv.id}] ${uv.location}: ${uv.message}")
            for (uv in uiHints) echo("  HINT  [${uv.id}] ${uv.location}: ${uv.message}")
        }

        // 7b'. Note validation — structural note findings plus NOTE_TRUNCATED display-limit warnings
        //      for SysML 2 / BPMN / ERM / UML notes. Same StructuralViolation shape, category "notes".
        val noteViolations: List<StructuralViolation> =
            extracted?.let { ex ->
                ValidationService
                    .findingsOf(ex)
                    // SysML 2 layout blocks are range/id-checked by Sysml2LayoutHintChecker below; only the matrix finding is new.
                    .filterNot {
                        ex is ExtractedDiagram.Sysml2 &&
                            (
                                it.code == dev.kuml.core.model.layout.LayoutCodes.UNKNOWN_ID ||
                                    it.code == dev.kuml.core.model.layout.LayoutCodes.OUT_OF_RANGE
                            )
                    }
                    // PAR and IBD structure findings are reported once, in the requirement / use case section below.
                    .filterNot { it.code.startsWith("PAR") || it.code.startsWith("IBD") }
                    .map { f ->
                        StructuralViolation(
                            id = f.code,
                            severity = if (f.severity == Severity.ERROR) "error" else "warning",
                            message = f.format().removePrefix("[${f.code}] "),
                            location = f.anchorId ?: f.diagramId,
                            line = f.line,
                            reportMessage = f.text().removePrefix("[${f.code}] "),
                            category =
                                when {
                                    f.code.startsWith("KUML-LAYOUT") -> "layout"
                                    f.code.startsWith("KUML-BP") -> "blueprint"
                                    f.code.startsWith("KUML-C4") -> "c4"
                                    else -> "notes"
                                },
                        )
                    }
            } ?: emptyList()
        val noteErrors = noteViolations.filter { it.severity == "error" }
        val noteWarnings = noteViolations.filter { it.severity == "warning" }
        if (noteViolations.isNotEmpty() && textMode) {
            echo("\nNote validation:")
            for (nv in noteErrors) echo("  ERROR [${nv.id}] ${nv.message}")
            for (nv in noteWarnings) echo("  WARN  [${nv.id}] ${nv.message}")
        }

        // 7b''. STM structure validation (wave A1: composite states, regions, pseudo-states, history).
        val stmViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.takeIf { it.diagram is StmDiagram }
                ?.let { ex ->
                    Sysml2StmChecker.check(model = ex.model, diagram = ex.diagram as StmDiagram).map { i ->
                        StructuralViolation(
                            id = "STM${i.code}",
                            severity = if (i.severity == StmSeverity.Error) "error" else "warning",
                            message = "${i.message} Hint: ${i.hint}",
                            location = i.elementId,
                            category = "stm",
                        )
                    }
                } ?: emptyList()
        val stmErrors = stmViolations.filter { it.severity == "error" }
        val stmWarnings = stmViolations.filter { it.severity == "warning" }
        if (stmViolations.isNotEmpty() && textMode) {
            echo("\nState machine validation:")
            for (sv in stmErrors) echo("  ERROR [${sv.id}] ${sv.location}: ${sv.message}")
            for (sv in stmWarnings) echo("  WARN  [${sv.id}] ${sv.location}: ${sv.message}")
        }

        // 7b''''. Attribute default checks of a BDD (wave 2E-b: unit mismatch, enumeration literals).
        val valueViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.takeIf { it.diagram is dev.kuml.sysml2.BdDiagram }
                ?.let { ex ->
                    dev.kuml.sysml2.constraint.Sysml2ValueChecker.check(model = ex.model).map { i ->
                        StructuralViolation(
                            id = "VALUE${i.code}",
                            severity = "error",
                            message = "${i.message} Hint: ${i.hint}",
                            location = i.elementId,
                            category = "value",
                        )
                    }
                } ?: emptyList()
        // 7b'''. REQ / UC structure validation (wave C1: copy/subject/group/generalisation rules and limits).
        val reqUcViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.takeIf {
                    it.diagram is ReqDiagram ||
                        it.diagram is UcDiagram ||
                        it.diagram is dev.kuml.sysml2.ActDiagram ||
                        it.diagram is dev.kuml.sysml2.SeqDiagram
                }?.let { ex ->
                    // Code 218 is reported model-wide by the traceability checks below.
                    Sysml2ReqUcChecker.check(model = ex.model, diagram = ex.diagram).filterNot { it.code == 218 }.map { i ->
                        StructuralViolation(
                            id = "REQUC${i.code}",
                            severity = if (i.severity == ReqUcSeverity.Error) "error" else "warning",
                            message = "${i.message} Hint: ${i.hint}",
                            location = i.elementId,
                            category = "reqUc",
                        )
                    } +
                        // Wave C2: activity diagram checks (codes 301-317) share this report section.
                        dev.kuml.sysml2.constraint.Sysml2ActChecker.check(model = ex.model, diagram = ex.diagram).map { i ->
                            StructuralViolation(
                                id = "ACT${i.code}",
                                severity = if (i.severity == dev.kuml.sysml2.constraint.ActSeverity.Error) "error" else "warning",
                                message = "${i.message} Hint: ${i.hint}",
                                location = i.elementId,
                                category = "act",
                            )
                        } +
                        // Wave C3: sequence diagram checks (codes 401-412).
                        dev.kuml.sysml2.constraint.Sysml2SeqChecker.check(model = ex.model, diagram = ex.diagram).map { i ->
                            StructuralViolation(
                                id = "SEQ${i.code}",
                                severity = if (i.severity == dev.kuml.sysml2.constraint.SeqSeverity.Error) "error" else "warning",
                                message = "${i.message} Hint: ${i.hint}",
                                location = i.elementId,
                                category = "seq",
                            )
                        }
                } ?: emptyList()
        // Wave C4: parametric structure checks (codes 437-441): nested constraints and pin bindings.
        val parViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.let { ex ->
                    (ex.diagram as? dev.kuml.sysml2.ParDiagram)?.let { pd ->
                        dev.kuml.sysml2.constraint.Sysml2ParChecker.check(model = ex.model, diagram = pd).map { i ->
                            StructuralViolation(
                                id = "PAR${i.code}",
                                severity = if (i.severity == dev.kuml.sysml2.constraint.ParSeverity.Error) "error" else "warning",
                                message = "${i.message} Hint: ${i.hint}",
                                location = i.elementId,
                                category = "par",
                            )
                        }
                    }
                } ?: emptyList()
        // PAL wave 2C-b3: internal block diagram check (IBD501: a connection end that does not resolve).
        val ibdViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.let { ex ->
                    (ex.diagram as? dev.kuml.sysml2.IbdDiagram)?.let { id ->
                        dev.kuml.sysml2.constraint.Sysml2IbdChecker.check(model = ex.model, diagram = id).map { i ->
                            StructuralViolation(
                                id = "IBD${i.code}",
                                severity = if (i.severity == dev.kuml.sysml2.constraint.IbdSeverity.Error) "error" else "warning",
                                message = "${i.message} Hint: ${i.hint}",
                                location = i.elementId,
                                category = "ibd",
                            )
                        }
                    }
                } ?: emptyList()
        // Wave C3: layout hint checks (412, 431-436) for every SysML 2 diagram type.
        val layoutHintViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                ?.let { ex ->
                    dev.kuml.sysml2.constraint.Sysml2LayoutHintChecker.check(model = ex.model, diagram = ex.diagram).map { i ->
                        StructuralViolation(
                            id = "LAYOUT${i.code}",
                            severity = if (i.severity == dev.kuml.sysml2.constraint.LayoutSeverity.Error) "error" else "warning",
                            message = "${i.message} Hint: ${i.hint}",
                            location = i.elementId,
                            category = "layout",
                        )
                    }
                } ?: emptyList()
        val reqUcErrors =
            (reqUcViolations + valueViolations + layoutHintViolations + parViolations + ibdViolations).filter {
                it.severity ==
                    "error"
            }
        val reqUcWarnings =
            (reqUcViolations + valueViolations + layoutHintViolations + parViolations + ibdViolations).filter {
                it.severity ==
                    "warning"
            }
        val reqUcAny =
            reqUcViolations.isNotEmpty() ||
                valueViolations.isNotEmpty() ||
                layoutHintViolations.isNotEmpty() ||
                parViolations.isNotEmpty() ||
                ibdViolations.isNotEmpty()
        if (textMode && reqUcAny) {
            echo("\nRequirement / use case validation:")
            for (rv in reqUcErrors) echo("  ERROR [${rv.id}] ${rv.location}: ${rv.message}")
            for (rv in reqUcWarnings) echo("  WARN  [${rv.id}] ${rv.location}: ${rv.message}")
        }

        // 7b'''''. Traceability findings (wave I5): every SysML 2 model, whatever its first diagram is. Warnings only.
        val traceViolations: List<StructuralViolation> =
            (extracted as? ExtractedDiagram.Sysml2)
                // REQUC202 is reported above for the first diagram only; 218 skips just these copy pairs.
                ?.let { traceabilityViolations(model = it.model, reqUc = reqUcViolations, copyCheckedDiagram = it.diagram as? ReqDiagram) }
                .orEmpty()
        if (textMode && traceViolations.isNotEmpty()) {
            echo("\nTraceability:")
            for (tv in traceViolations) echo("  WARN  [${tv.id}] ${tv.location}: ${tv.message}")
            if (strictTraceability) {
                echo("\n${traceViolations.size} traceability finding(s) found (--strict-traceability mode).")
            }
        }

        // 7c. Style validation output (V0.50.0) — see step 0/1b above for where
        //     styleViolations/styleErrors/styleWarnings were computed. Kept as its
        //     own section (not folded into "Structural validation:") so the
        //     source-style nature of these findings stays visually distinct, even
        //     though it flows into the same allStructuralLikeViolations /
        //     `category: "style"` JSON section as structural/ERM findings below.
        if (styleViolations.isNotEmpty() && textMode) {
            printStyleViolations(styleViolations)
        }

        // 8. Output
        val allViolations =
            modelResult.violations + (stereotypeResult?.violations ?: emptyList())
        val allStructuralLikeViolations =
            structuralViolations +
                ermViolations +
                noteViolations +
                stmViolations +
                reqUcViolations +
                valueViolations +
                layoutHintViolations +
                parViolations +
                ibdViolations +
                traceViolations +
                uiAllViolations +
                styleViolations
        val combined =
            KumlValidationResult(
                valid =
                    allViolations.isEmpty() &&
                        structuralErrors.isEmpty() &&
                        ermErrors.isEmpty() &&
                        noteErrors.isEmpty() &&
                        stmErrors.isEmpty() &&
                        reqUcErrors.isEmpty() &&
                        uiErrors.isEmpty(),
                violations = allViolations,
            )

        // --strict also fails on source-style findings. STYLE_CHECK_UNAVAILABLE never counts: a broken
        // installation is not a defect in the user's script.
        val styleFindingsPresent = styleViolations.any { it.id != "STYLE_CHECK_UNAVAILABLE" }
        val strictFail =
            (strict && (exprErrors.isNotEmpty() || constraintErrors.isNotEmpty() || stmWarnings.isNotEmpty() || styleFindingsPresent)) ||
                (strictTraceability && traceViolations.isNotEmpty())
        val exitCode = if (!combined.valid || strictFail) ExitCodes.VALIDATION_VIOLATIONS else 0

        if (isReportFormat) {
            val findings =
                modelResult.violations.map { ReportMapping.ocl(it) } +
                    stereotypeResult?.violations.orEmpty().map { ReportMapping.stereotype(it) } +
                    exprErrors.map { ReportMapping.expression(message = it, strict = strict) } +
                    constraintErrors.map { ReportMapping.constraint(error = it, strict = strict) } +
                    allStructuralLikeViolations.map {
                        ReportMapping.structural(violation = it, strict = strict, strictTraceability = strictTraceability)
                    }
            return ReportMapping.report(input = input, workingDir = workingDir, findings = findings, exitCode = exitCode)
        }

        when (outputFormat) {
            "json" -> {
                if (checkStereotypes) {
                    // Split violations into model / stereotype / structural sections
                    val splitOutput =
                        ValidateJsonOutput(
                            valid = combined.valid,
                            violations =
                                ValidateViolationSplit(
                                    model = modelResult.violations,
                                    stereotype = stereotypeResult?.violations ?: emptyList(),
                                    structural = allStructuralLikeViolations.map { it.toJsonViolation() },
                                ),
                        )
                    echo(kumlPrettyJson.encodeToString(splitOutput))
                } else if (allStructuralLikeViolations.isNotEmpty()) {
                    // Emit combined JSON with structural section
                    val splitOutput =
                        ValidateJsonOutput(
                            valid = combined.valid,
                            violations =
                                ValidateViolationSplit(
                                    model = modelResult.violations,
                                    stereotype = emptyList(),
                                    structural = allStructuralLikeViolations.map { it.toJsonViolation() },
                                ),
                        )
                    echo(kumlPrettyJson.encodeToString(splitOutput))
                } else {
                    echo(kumlPrettyJson.encodeToString(KumlValidationResult.serializer(), modelResult))
                }
            }
            "text" ->
                printText(
                    combined = combined,
                    modelViolations = modelResult.violations,
                    stereotypeViolations = stereotypeResult?.violations,
                    // Hints are shown above (with --verbose) but are no violations: they must not count in the total.
                    structuralViolations = allStructuralLikeViolations.filter { it.severity != "hint" },
                )
        }

        if (exitCode != 0) throw ProgramResult(exitCode)
        return null
    }

    /**
     * The findings of [TraceabilityChecks] as warnings. A missing relation endpoint that the requirement checks
     * already report as an error (`copy`: REQUC201, `subjectRef`: REQUC203) is not listed a second time.
     */
    private fun traceabilityViolations(
        model: Sysml2Model,
        reqUc: List<StructuralViolation>,
        copyCheckedDiagram: ReqDiagram?,
    ): List<StructuralViolation> {
        val reported = reqUc.filter { it.severity == "error" }.mapTo(HashSet()) { it.id to it.location }

        fun duplicate(finding: TraceabilityFinding): Boolean =
            when (finding.relation) {
                "copy" -> ("REQUC201" to "copy:${finding.endpoints[0]}::${finding.endpoints[1]}") in reported
                "subjectRef" -> ("REQUC203" to finding.endpoints[0]) in reported
                else -> false
            }
        return TraceabilityChecks.check(model = model, copyCheckedDiagram = copyCheckedDiagram).filterNot { duplicate(it) }.map {
            StructuralViolation(
                id = it.rule.id,
                severity = "warning",
                message = "${it.message} Hint: ${it.hint}",
                location = it.elementId,
                category = it.rule.category,
            )
        }
    }

    private fun scriptReport(
        findings: List<Finding>,
        fallback: String,
        style: List<StructuralViolation>,
    ): ValidationReport {
        val script =
            ReportMapping.script(findings = findings, fallback = fallback) {
                if (UI_BUILD_EXCEPTION in it) UiValidation.sanitize(text = it, max = UI_SCRIPT_ERROR_MAX) else it
            }
        // The run fails because of the script; style findings stay warnings here, also with --strict.
        val styleFindings = style.map { ReportMapping.structural(violation = it, strict = false) }
        return ReportMapping.report(
            input = input,
            workingDir = workingDir,
            findings = script + styleFindings,
            exitCode = ExitCodes.SCRIPT_ERROR,
        )
    }

    /**
     * Collects and attempts to parse all guard/effect expression strings in the
     * extracted diagram (STM guards, ACT ControlFlow guards, state entry/exit/do,
     * transition effects).
     *
     * Returns a list of human-readable error messages for expressions that could
     * not be parsed.  In non-strict mode these are warnings only; in strict mode
     * any non-empty result causes a non-zero exit.
     */
    private fun validateExpressions(extracted: ExtractedDiagram?): List<String> {
        if (extracted == null || extracted !is ExtractedDiagram.Sysml2) return emptyList()
        val model = extracted.model
        val messages = mutableListOf<String>()

        // STM transition guards. Prose guards are free text and never parsed; transition effects are
        // action descriptions (the simulator only logs them), so they are not parsed either.
        model.usages.filterIsInstance<TransitionUsage>().forEach { tu ->
            if (tu.guardKind == dev.kuml.sysml2.GuardKind.Prose) return@forEach
            tu.guard?.let { guard ->
                val errs = mutableListOf<dev.kuml.expr.ParseError>()
                val parsed = OclLikeExpressionParser.tryParse(input = guard, errors = errs)
                if (parsed != null) {
                    val type = ExpressionTypeChecker.infer(expr = parsed)
                    if (type is dev.kuml.expr.KumlType.TypeError) {
                        messages +=
                            "transition:${tu.id} guard '$guard': ${type.message}"
                    }
                } else {
                    messages +=
                        "transition:${tu.id} guard '$guard': ${errs.firstOrNull()?.message ?: "parse error"}" +
                        " (free text? use guard = prose(\"...\"))"
                }
            }
        }

        // ACT ControlFlow guards
        model.usages.filterIsInstance<ControlFlowUsage>().forEach { cf ->
            cf.guard?.let { guard ->
                val errs = mutableListOf<dev.kuml.expr.ParseError>()
                val parsed = OclLikeExpressionParser.tryParse(input = guard, errors = errs)
                if (parsed == null && errs.isNotEmpty()) {
                    messages +=
                        "controlFlow:${cf.id} guard '$guard': ${errs.first().message}"
                }
            }
        }

        return messages
    }

    /**
     * Runs [Sysml2ConstraintChecker] over all PAR [ConstraintDefinition]s in the
     * extracted diagram.  Returns constraint type errors for display.
     */
    private fun validateConstraints(extracted: ExtractedDiagram?): List<Sysml2ConstraintChecker.ConstraintTypeError> {
        if (extracted == null || extracted !is ExtractedDiagram.Sysml2) return emptyList()
        val model = extracted.model
        // Find all PAR diagrams and check each
        val parDiagrams = model.diagrams.filterIsInstance<ParDiagram>()
        if (parDiagrams.isEmpty()) {
            // No diagram filter — check all constraint definitions in model
            val allConstraints = model.definitions.filterIsInstance<ConstraintDefinition>()
            if (allConstraints.isEmpty()) return emptyList()
            return Sysml2ConstraintChecker.check(model = model, diagram = null)
        }
        return parDiagrams.flatMap { diagram ->
            Sysml2ConstraintChecker.check(model = model, diagram = diagram)
        }
    }

    /**
     * Waits for the background [styleCheckTask] (started in step 0 of [run])
     * and converts its [StyleCheckResult] into [StructuralViolation]s.
     *
     * [StyleCheckResult.Ok] findings become `severity = "warning"` violations
     * with `id = "POSITIONAL_ARGUMENT"` (they fail the run only with `--strict`). [StyleCheckResult.Unavailable] — the
     * worker library was missing, the child process failed to start, or it
     * timed out — becomes a single `severity = "warning"` violation with
     * `id = "STYLE_CHECK_UNAVAILABLE"`: deliberately a WARNING, never an
     * ERROR, because a broken installation is not a defect in the user's
     * script (see `NamedArgumentStyleCheck`'s KDoc / CLAUDE.md task plan §5).
     * `styleCheckTask == null` (i.e. `--no-check-style`) yields an empty list.
     */
    private fun collectStyleViolations(styleCheckTask: FutureTask<StyleCheckResult>?): List<StructuralViolation> {
        if (styleCheckTask == null) return emptyList()
        val result =
            try {
                styleCheckTask.get(STYLE_CHECK_JOIN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            } catch (e: Exception) {
                StyleCheckResult.Unavailable("Style check did not complete: ${e::class.simpleName}")
            }
        return when (result) {
            is StyleCheckResult.Ok -> result.findings.map { it.toStructuralViolation() }
            is StyleCheckResult.Unavailable ->
                listOf(
                    StructuralViolation(
                        id = "STYLE_CHECK_UNAVAILABLE",
                        severity = "warning",
                        message = result.reason,
                        location = null,
                        category = "style",
                    ),
                )
        }
    }

    // Source-style findings are warnings by design: the script is valid, only its notation is discouraged.
    // `--strict` turns them back into a failing exit code.
    private fun StyleFinding.toStructuralViolation(): StructuralViolation =
        StructuralViolation(
            id = id,
            severity = "warning",
            message = message,
            location = location,
            category = "style",
            line = line,
            column = column,
        )

    private fun printStyleViolations(violations: List<StructuralViolation>) {
        echo("\nStyle validation:")
        for (sv in violations) {
            echo("  WARN  [${sv.id}] ${sv.location?.let { "$it: " } ?: ""}${sv.message}")
        }
    }

    /**
     * Reports an unreadable input file. JSON mode writes one JSON document on stdout; JSON and text mode exit with
     * [ExitCodes.IO_ERROR], the report formats return the report.
     */
    private fun reportIoError(e: java.io.IOException): ValidationReport {
        if (isReportFormat) {
            // The exception message holds the absolute path, so only its type goes into the report.
            val reason = "Cannot read ${input.name}: ${e::class.simpleName}"
            echo("Error: $reason", err = true)
            return ReportMapping.report(
                input = input,
                workingDir = workingDir,
                findings = listOf(ReportMapping.io(reason)),
                exitCode = ExitCodes.IO_ERROR,
            )
        }
        val message = "Cannot read ${input.name}: ${e.message ?: e::class.simpleName}"
        if (!textMode) {
            echo(
                kumlPrettyJson.encodeToString(
                    ValidateJsonOutput(
                        valid = false,
                        violations = ValidateViolationSplit(model = emptyList(), stereotype = emptyList()),
                        ioError = message,
                    ),
                ),
            )
        }
        echo("Error: $message", err = true)
        throw ProgramResult(ExitCodes.IO_ERROR)
    }

    private fun printText(
        combined: KumlValidationResult,
        modelViolations: List<KumlViolation>,
        stereotypeViolations: List<KumlViolation>?,
        structuralViolations: List<StructuralViolation> = emptyList(),
    ) {
        if (combined.valid) {
            // Warnings (style, structural, notes) are listed above and never make a script invalid.
            val warnings = structuralViolations.count { it.severity == "warning" }
            echo("${input.name}: valid — no violations.${warningSuffix(warnings)}")
            return
        }
        echo("Validating ${input.name}...\n")
        if (modelViolations.isNotEmpty()) {
            echo("Model OCL violations:")
            for (v in modelViolations) {
                echo("  Constraint violation on '${v.classifierName}' (constraint: '${v.constraintName}'):")
                echo("    OCL: ${v.oclExpression}")
                echo("    Result: ${v.message}\n")
            }
        }
        if (!stereotypeViolations.isNullOrEmpty()) {
            echo("Stereotype violations:")
            for (v in stereotypeViolations) {
                val code = v.constraintName.takeIf { it.startsWith(ReportMapping.PROFILE_CODE_PREFIX) }
                echo(if (code != null) "  [$code] ${v.message}\n" else "  ${v.message}\n")
            }
        }
        // Warnings do not make the script invalid, so they are not counted as violations.
        val errorCount = combined.violations.size + structuralViolations.count { it.severity == "error" }
        val warningCount = structuralViolations.count { it.severity == "warning" }
        echo("$errorCount violation(s) found.${warningSuffix(warningCount)}")
    }

    private fun warningSuffix(warnings: Int): String = if (warnings > 0) " ($warnings warning(s), see above)" else ""

    // ── Structural violation JSON helper ──────────────────────────────────────

    private fun StructuralViolation.toJsonViolation(): StructuralJsonViolation =
        StructuralJsonViolation(
            id = id,
            severity = severity,
            message = message,
            location = location,
            category = category,
        )
}

// ── JSON output types for --check-stereotypes + --output json ────────────────

@Serializable
internal data class ValidateJsonOutput(
    val valid: Boolean,
    val violations: ValidateViolationSplit,
    /** Set (exit 3) when the script itself failed to compile or run; `null` and therefore omitted otherwise. */
    val scriptError: ValidateScriptError? = null,
    /** Set (exit 4) when the input file could not be read; `null` and therefore omitted otherwise. */
    val ioError: String? = null,
)

/** The script failure of a `validate --output json` run: the message plus one entry per located finding. */
@Serializable
internal data class ValidateScriptError(
    val message: String,
    val findings: List<ValidateScriptFinding> = emptyList(),
)

@Serializable
internal data class ValidateScriptFinding(
    val code: String,
    val message: String,
    val line: Int? = null,
    val column: Int? = null,
)

@Serializable
internal data class ValidateViolationSplit(
    @SerialName("model") val model: List<KumlViolation>,
    @SerialName("stereotype") val stereotype: List<KumlViolation>,
    @SerialName("structural") val structural: List<StructuralJsonViolation> = emptyList(),
)

/**
 * JSON-serializable representation of a [dev.kuml.cli.validate.StructuralViolation].
 *
 * Carries a [category] field (`"structural"`) so JSON consumers can
 * distinguish structural violations from OCL / stereotype violations
 * (`"ocl"` / `"stereotype"`) by field inspection.
 */
@Serializable
internal data class StructuralJsonViolation(
    val id: String,
    val severity: String,
    val message: String,
    val location: String? = null,
    val category: String = "structural",
)
