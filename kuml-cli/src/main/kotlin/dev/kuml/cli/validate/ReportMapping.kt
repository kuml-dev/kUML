package dev.kuml.cli.validate

import dev.kuml.cli.Finding
import dev.kuml.core.ocl.KumlViolation
import dev.kuml.sysml2.constraint.Sysml2ConstraintChecker
import dev.kuml.traceability.TraceabilityRule
import java.io.File

/** Maps the finding types of `kuml validate` to [ReportFinding] and assembles the [ValidationReport]. */
internal object ReportMapping {
    private const val CATEGORY_STYLE = "style"

    /** Codes of stereotype applications that could not be checked; the validator puts them in `constraintName`. */
    const val PROFILE_CODE_PREFIX = "KUML-PROFILE-"

    private const val STYLE_UNAVAILABLE = "STYLE_CHECK_UNAVAILABLE"

    /** A structural, ERM, note, state machine, UI, layout or style finding. */
    fun structural(
        violation: StructuralViolation,
        strict: Boolean,
        strictTraceability: Boolean = false,
    ): ReportFinding {
        val rule = TraceabilityRule.entries.firstOrNull { it.id == violation.id }
        val erm = violation.category == "erm"
        val failsWhenStrict =
            violation.category == "stm" || (violation.category == CATEGORY_STYLE && violation.id != STYLE_UNAVAILABLE)
        val level =
            when {
                violation.severity == "error" -> ReportLevel.ERROR
                violation.severity == "hint" -> ReportLevel.NOTE
                strict && failsWhenStrict -> ReportLevel.ERROR
                strictTraceability && rule != null -> ReportLevel.ERROR
                else -> ReportLevel.WARNING
            }
        return ReportFinding(
            // An ERM violation carries the element id as its id, not a rule code.
            ruleId = if (erm) "KUML-ERM" else violation.id,
            level = level,
            severity = violation.severity,
            category = violation.category,
            message = violation.reportMessage ?: violation.message,
            line = violation.line,
            column = violation.column,
            // The style location is the text "line L, column C"; line and column carry it already.
            location = if (violation.category == CATEGORY_STYLE) null else violation.location,
            ruleDescription = rule?.title,
        )
    }

    /** A model OCL violation. The position inside the OCL expression is not a script position and is not used. */
    fun ocl(violation: KumlViolation): ReportFinding {
        // The validator's message usually names constraint and classifier already; do not repeat them then.
        val named = "'${violation.constraintName}'" in violation.message && "'${violation.classifierName}'" in violation.message
        val prefix = if (named) "" else "Constraint '${violation.constraintName}' violated on '${violation.classifierName}': "
        return failing(
            ruleId = "KUML-OCL",
            category = "ocl",
            message = "$prefix${violation.message} (OCL: ${violation.oclExpression})",
            location = violation.classifierName,
        )
    }

    fun stereotype(violation: KumlViolation): ReportFinding =
        failing(
            ruleId = violation.constraintName.takeIf { it.startsWith(PROFILE_CODE_PREFIX) } ?: "KUML-STEREOTYPE",
            category = "stereotype",
            message = violation.message,
            location = violation.classifierName,
        )

    fun expression(
        message: String,
        strict: Boolean,
    ): ReportFinding =
        warningUnlessStrict(ruleId = "KUML-EXPR", category = "expression", message = message, location = null, strict = strict)

    fun constraint(
        error: Sysml2ConstraintChecker.ConstraintTypeError,
        strict: Boolean,
    ): ReportFinding =
        warningUnlessStrict(
            ruleId = "KUML-CONSTRAINT-TYPE",
            category = "constraint",
            message = "Constraint '${error.constraintId}' expression '${error.expression}': ${error.message}",
            location = error.constraintId,
            strict = strict,
        )

    /**
     * The script findings of a failed evaluation; `KUML-SCRIPT-E000` with [fallback] when there are none.
     * [message] cleans a finding's message.
     */
    fun script(
        findings: List<Finding>,
        fallback: String,
        message: (String) -> String,
    ): List<ReportFinding> =
        findings
            .map {
                failing(
                    ruleId = it.code,
                    category = "script",
                    message = message(it.message),
                    location = null,
                ).copy(line = it.line, column = it.column)
            }.ifEmpty {
                listOf(
                    failing(
                        ruleId = "KUML-SCRIPT-E000",
                        category = "script",
                        message = message(fallback.ifBlank { "Script evaluation failed" }),
                        location = null,
                    ),
                )
            }

    fun io(message: String): ReportFinding = failing(ruleId = "KUML-IO-E001", category = "io", message = message, location = null)

    /** Applies the text hygiene to every field and caps the number of findings. */
    fun report(
        input: File,
        workingDir: File,
        findings: List<ReportFinding>,
        exitCode: Int,
        userHome: String? = System.getProperty("user.home"),
    ): ValidationReport {
        val roots = listOfNotNull(input.absoluteFile.parentFile)

        fun clean(text: String): String = ReportText.clean(text = text, workingDir = workingDir, userHome = userHome, extraRoots = roots)

        val displayPath = clean(ReportText.displayPath(file = input, workingDir = workingDir))
        return ValidationReport(
            displayPath = displayPath,
            artifactUri = ReportText.uri(displayPath),
            findings =
                capped(findings).map { f ->
                    val line = f.line?.takeIf { it >= 1 }
                    f.copy(
                        ruleId = clean(f.ruleId),
                        severity = clean(f.severity),
                        category = clean(f.category),
                        message = clean(f.message).ifBlank { clean(f.ruleId) },
                        line = line,
                        column = f.column?.takeIf { line != null && it >= 1 },
                        location = f.location?.let { clean(it) },
                    )
                },
            exitCode = exitCode,
        )
    }

    private fun capped(findings: List<ReportFinding>): List<ReportFinding> {
        if (findings.size <= ReportText.MAX_FINDINGS) return findings
        val kept = ReportText.MAX_FINDINGS - 1
        val dropped = findings.subList(kept, findings.size)
        val failing = dropped.any { it.level == ReportLevel.ERROR }
        return findings.subList(0, kept) +
            ReportFinding(
                ruleId = "KUML-REPORT-TRUNCATED",
                level = if (failing) ReportLevel.ERROR else ReportLevel.WARNING,
                severity = if (failing) "error" else "warning",
                category = "report",
                message = "${dropped.size} further finding(s) are not listed; the report holds at most ${ReportText.MAX_FINDINGS}.",
            )
    }

    private fun failing(
        ruleId: String,
        category: String,
        message: String,
        location: String?,
    ) = ReportFinding(
        ruleId = ruleId,
        level = ReportLevel.ERROR,
        severity = "error",
        category = category,
        message = message,
        location = location,
    )

    private fun warningUnlessStrict(
        ruleId: String,
        category: String,
        message: String,
        location: String?,
        strict: Boolean,
    ) = ReportFinding(
        ruleId = ruleId,
        level = if (strict) ReportLevel.ERROR else ReportLevel.WARNING,
        severity = "warning",
        category = category,
        message = message,
        location = location,
    )
}
