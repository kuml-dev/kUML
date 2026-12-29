package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.cli.structurizr.StructurizrEmitter
import dev.kuml.core.model.KumlModel
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.io.bpmn.BpmnXmlExporter
import dev.kuml.io.xmi.OmgXmiExporter
import dev.kuml.io.xmi.OmgXmiTarget
import dev.kuml.io.xmi.OmgXmiUnsupportedModelException
import dev.kuml.profile.KumlProfile
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlPackage
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

/**
 * The `export` subcommand — V3.1.41.
 *
 * Writes a kUML script in an external format.
 * - `--format structurizr` (V1.1): exports C4 models to Structurizr DSL.
 * - `--format xmi` (V3.0.17): exports UML models to XMI via EMF (JVM distributions only).
 * - `--xmi-ids` (with `--format xmi`): writes an `xmi:id` on every element (Eclipse UML2 XMI dialect, not the OMG namespace).
 * - `--xmi-dialect eclipse|omg` (with `--format xmi`): `eclipse` (default) is the Eclipse UML2 XMI above; `omg`
 *   writes OMG XMI 2.5.1 with the UML 2.5.1 namespaces (static structure, instances, state machines,
 *   activities, interactions, components, composite structures and deployments, no EMF).
 * - `--format arxml` (V3.1.36): exports UML/AUTOSAR models to ARXML (JVM distributions only).
 * - `--format profile-uml` (V3.1.41): exports a KumlProfile to Eclipse UML2 `.profile.uml`
 *   XMI format (JVM distributions only). The script must return a [KumlProfile] as its last expression.
 * - `--format bpmn` (wave I7): exports the processes and collaborations of a BPMN model to BPMN 2.0 XML, without
 *   diagram interchange. What the XML does not hold is listed as `warning:` lines on stderr.
 *
 * Usage:
 *   kuml export --format structurizr <script> [-o output.dsl]
 *   kuml export --format xmi [--xmi-ids] [--xmi-dialect eclipse|omg] <script> [-o output.xmi]
 *   kuml export --format arxml <script> [-o output.arxml]
 *   kuml export --format profile-uml <script> [-o output.profile.uml]
 *   kuml export --format bpmn <script> [-o output.bpmn]
 *
 * Exit codes:
 *   0  success
 *   3  script error or incompatible model ([ExitCodes.SCRIPT_ERROR])
 *   4  I/O error reading or writing files ([ExitCodes.IO_ERROR])
 *   24 format is not available (JVM-only module missing, e.g. native image) ([ExitCodes.FORMAT_NOT_AVAILABLE])
 */
internal class ExportCommand : CliktCommand(name = "export") {
    private val input by argument(help = "Path to a *.kuml.kts script")
        .file(mustExist = true, canBeDir = false)

    private val format by option(
        "--format",
        help = "Target format (xmi: Eclipse UML2 XMI by default; --xmi-dialect omg for OMG XMI 2.5.1)",
    ).choice("structurizr", "xmi", "arxml", "profile-uml", "bpmn")
        .default("structurizr")

    private val xmiIds by option(
        "--xmi-ids",
        help = "xmi only: write an xmi:id on every element, derived from the element ids",
    ).flag()

    // Nullable on purpose: only an explicitly given dialect is a usage error with another format.
    private val xmiDialect by option(
        "--xmi-dialect",
        help =
            "xmi only: eclipse (default, Eclipse UML2 5.0.0) or omg " +
                "(OMG UML 2.5.1 / XMI 2.5.1, static structure, instances, state machines, activities, interactions, " +
                "components, composite structures and deployments) or papyrus (the omg content for Eclipse Papyrus, *.uml)",
    ).choice("eclipse", "omg", "papyrus")

    private val output by option(
        "-o",
        "--output",
        help = "Output file (default: input filename with format-appropriate extension)",
    ).file()

    override fun help(context: Context): String =
        "Export a kUML model to another format (Structurizr DSL, XMI, ARXML, Eclipse UML2 profile, BPMN 2.0 XML)."

    override fun run() {
        val scriptFile = input
        if (xmiIds && format != "xmi") {
            System.err.println("--xmi-ids only applies to --format xmi (got --format $format).")
            throw ProgramResult(ExitCodes.USAGE)
        }
        if (xmiDialect != null && format != "xmi") {
            System.err.println("--xmi-dialect only applies to --format xmi (got --format $format).")
            throw ProgramResult(ExitCodes.USAGE)
        }
        val outputFile = output ?: deriveOutputFile(inputFile = scriptFile, format = format)

        val evalResult = KumlScriptHost.eval(file = scriptFile)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
            System.err.println("Script error:\n" + errors.joinToString("\n") { it.message })
            throw ProgramResult(ExitCodes.SCRIPT_ERROR)
        }
        val success =
            evalResult as? ResultWithDiagnostics.Success ?: run {
                System.err.println("Script evaluation produced no result")
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }

        // profile-uml format: the script must return a KumlProfile — bypass DiagramExtractor.
        if (format == "profile-uml") {
            val retVal = success.value.returnValue
            val profileValue =
                (retVal as? ResultValue.Value)?.value as? KumlProfile
                    ?: run {
                        System.err.println(
                            "kuml export --format profile-uml requires the script to return a KumlProfile " +
                                "as its last expression.\n" +
                                "The script '${scriptFile.name}' returned: " +
                                "${(retVal as? ResultValue.Value)?.value?.let { it::class.simpleName } ?: "nothing"}.",
                        )
                        throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                    }
            exportProfileUml(profile = profileValue, scriptFile = scriptFile, outputFile = outputFile)
            return
        }

        val extracted = DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = scriptFile)

        when (format) {
            "structurizr" -> exportStructurizr(extracted = extracted, scriptFile = scriptFile, outputFile = outputFile)
            "xmi" ->
                if (xmiDialect == "omg" || xmiDialect == "papyrus") {
                    // --xmi-ids has no effect here: the OMG dialect writes an xmi:id on every element anyway.
                    exportOmgXmi(extracted = extracted, scriptFile = scriptFile, outputFile = outputFile)
                } else {
                    exportXmi(extracted = extracted, scriptFile = scriptFile, outputFile = outputFile, allIds = xmiIds)
                }
            "arxml" -> exportArxml(extracted = extracted, scriptFile = scriptFile, outputFile = outputFile)
            "bpmn" -> exportBpmn(extracted = extracted, scriptFile = scriptFile, outputFile = outputFile)
            else -> {
                System.err.println("Unknown format: $format")
                throw ProgramResult(1)
            }
        }
    }

    private fun exportBpmn(
        extracted: ExtractedDiagram,
        scriptFile: File,
        outputFile: File,
    ) {
        if (extracted !is ExtractedDiagram.Bpmn) {
            System.err.println(
                if (extracted is ExtractedDiagram.Ui) {
                    ExtractedDiagram.Ui.notSupportedMessage("kuml export")
                } else {
                    "kuml export --format bpmn supports BPMN models only — the script '${scriptFile.name}' produces none."
                },
            )
            throw ProgramResult(ExitCodes.SCRIPT_ERROR)
        }
        val model = extracted.model
        if (model.processes.isEmpty() && model.collaborations.isEmpty()) {
            System.err.println(
                "kuml export --format bpmn writes processes and collaborations; the script '${scriptFile.name}' has neither " +
                    "(choreographies and conversations are not supported). Nothing was written.",
            )
            throw ProgramResult(ExitCodes.SCRIPT_ERROR)
        }
        val result =
            try {
                BpmnXmlExporter().exportWithWarnings(model)
            } catch (e: IllegalArgumentException) {
                System.err.println("BPMN export error: ${e.message}. Nothing was written.")
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
        result.warnings.forEach { System.err.println("warning: $it") }
        // Re-exporting an imported file under the default name would replace the original, layout included.
        if (outputFile.exists()) System.err.println("warning: overwriting existing file '${outputFile.name}'")
        writeOutput(outputFile = outputFile, content = result.xml)
        echo("Exported BPMN: ${scriptFile.name} → ${outputFile.path}")
    }

    private fun exportStructurizr(
        extracted: ExtractedDiagram,
        scriptFile: File,
        outputFile: File,
    ) {
        val text =
            when (extracted) {
                is ExtractedDiagram.C4 ->
                    StructurizrEmitter.emit(extracted.model)
                is ExtractedDiagram.Uml -> {
                    System.err.println(
                        "kuml export --format structurizr requires a C4 model — " +
                            "the script '${scriptFile.name}' produces a UML diagram.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Sysml2 -> {
                    System.err.println(
                        "kuml export --format structurizr requires a C4 model — " +
                            "the script '${scriptFile.name}' produces a SysML 2 model. " +
                            "Use `kuml render --format svg|tex` for SysML 2 BDDs.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Bpmn -> {
                    System.err.println(
                        "kuml export --format structurizr requires a C4 model — " +
                            "the script '${scriptFile.name}' produces a BPMN model. " +
                            "Use `kuml export --format bpmn` for BPMN XML or `kuml render --format svg|png` for BPMN diagrams.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Blueprint -> {
                    System.err.println(
                        "kuml export --format structurizr requires a C4 model — " +
                            "the script '${scriptFile.name}' produces a Blueprint/Journey-Map. " +
                            "Use `kuml render --format svg|png` for Blueprint diagrams.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Erm -> {
                    System.err.println(
                        "kuml export --format structurizr requires a C4 model — " +
                            "the script '${scriptFile.name}' produces an ERM model. " +
                            "Use `kuml validate` for ERM scripts (rendering/export land in kUML V3.4.2+).",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Ui -> {
                    System.err.println(ExtractedDiagram.Ui.notSupportedMessage("kuml export"))
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
            }

        writeOutput(outputFile = outputFile, content = text)
        echo("Exported: ${scriptFile.name} → ${outputFile.path}")
    }

    /** The UML model both XMI dialects export; any other language is a script error. */
    private fun umlKumlModelOrFail(
        extracted: ExtractedDiagram,
        scriptFile: File,
    ): KumlModel =
        when (extracted) {
            is ExtractedDiagram.Uml -> {
                KumlModel(
                    root = extracted.diagram,
                    language = dev.kuml.core.model.ModelingLanguage.UML,
                    level = dev.kuml.core.model.ModelLevel.PIM,
                    name = scriptFile.nameWithoutExtension,
                )
            }
            is ExtractedDiagram.C4 -> {
                System.err.println(
                    "kuml export --format xmi supports UML models only — " +
                        "the script '${scriptFile.name}' produces a C4 model. " +
                        "Use `kuml export --format structurizr` for C4 models.",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            is ExtractedDiagram.Sysml2 -> {
                System.err.println(
                    "kuml export --format xmi supports UML models only — " +
                        "the script '${scriptFile.name}' produces a SysML 2 model.",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            is ExtractedDiagram.Bpmn -> {
                System.err.println(
                    "kuml export --format xmi supports UML models only — " +
                        "the script '${scriptFile.name}' produces a BPMN model. " +
                        "Use `kuml export --format bpmn` for BPMN XML or `kuml render --format svg|png` for BPMN diagrams.",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            is ExtractedDiagram.Blueprint -> {
                System.err.println(
                    "kuml export --format xmi supports UML models only — " +
                        "the script '${scriptFile.name}' produces a Blueprint/Journey-Map. " +
                        "Use `kuml render --format svg|png` for Blueprint diagrams.",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            is ExtractedDiagram.Erm -> {
                System.err.println(
                    "kuml export --format xmi supports UML models only — " +
                        "the script '${scriptFile.name}' produces an ERM model. " +
                        "Use `kuml validate` for ERM scripts (rendering/export land in kUML V3.4.2+).",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            is ExtractedDiagram.Ui -> {
                System.err.println(ExtractedDiagram.Ui.notSupportedMessage("kuml export"))
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
        }

    private fun exportOmgXmi(
        extracted: ExtractedDiagram,
        scriptFile: File,
        outputFile: File,
    ) {
        val model = umlKumlModelOrFail(extracted = extracted, scriptFile = scriptFile)
        val target = if (xmiDialect == "papyrus") OmgXmiTarget.PAPYRUS else OmgXmiTarget.OMG
        val result =
            try {
                OmgXmiExporter(target = target).export(model)
            } catch (e: OmgXmiUnsupportedModelException) {
                System.err.println(e.message)
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
        result.warnings.forEach { System.err.println("warning: $it") }
        writeOutput(outputFile = outputFile, content = result.xml)
        val label = if (target == OmgXmiTarget.PAPYRUS) "Eclipse UML2 for Papyrus" else "OMG UML 2.5.1"
        echo("Exported XMI ($label): ${scriptFile.name} → ${outputFile.path}")
    }

    private fun exportXmi(
        extracted: ExtractedDiagram,
        scriptFile: File,
        outputFile: File,
        allIds: Boolean,
    ) {
        val kumlModel = umlKumlModelOrFail(extracted = extracted, scriptFile = scriptFile)

        // Load XmiExporter via reflection — kuml-io-emf is JVM-only: shipped as runtimeOnly in every
        // JVM distribution, absent from the (experimental) native image. See JvmOnlyFormat.
        JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") {
            val exporter =
                Class
                    .forName("dev.kuml.io.emf.XmiExporter")
                    .getDeclaredConstructor()
                    .newInstance()

            outputFile.parentFile?.mkdirs()
            if (allIds) {
                exporter.javaClass
                    .getMethod("export", KumlModel::class.java, File::class.java, Boolean::class.javaPrimitiveType)
                    .invoke(exporter, kumlModel, outputFile, true)
            } else {
                exporter.javaClass
                    .getMethod("export", KumlModel::class.java, File::class.java)
                    .invoke(exporter, kumlModel, outputFile)
            }
            // The exporter reports what XMI cannot hold, so a thin or empty file is never a silent surprise.
            @Suppress("UNCHECKED_CAST")
            val warnings = exporter.javaClass.getMethod("getWarnings").invoke(exporter) as List<String>
            warnings.forEach { System.err.println("warning: $it") }
        }
        echo("Exported XMI: ${scriptFile.name} → ${outputFile.path}")
    }

    private fun writeOutput(
        outputFile: File,
        content: String,
    ) {
        try {
            outputFile.parentFile?.mkdirs()
            outputFile.writeText(content, Charsets.UTF_8)
        } catch (e: IOException) {
            System.err.println("I/O error writing '${outputFile.path}': ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
    }

    private fun deriveOutputFile(
        inputFile: File,
        format: String,
    ): File {
        // Strip a trailing ".kuml.kts" suffix in addition to plain extensions.
        var base = inputFile.name
        if (base.endsWith(".kuml.kts")) {
            base = base.removeSuffix(".kuml.kts")
        } else if (base.contains('.')) {
            base = base.substringBeforeLast('.')
        }
        val ext =
            when (format) {
                "structurizr" -> "dsl"
                "xmi" -> if (xmiDialect == "papyrus") "uml" else "xmi"
                "arxml" -> "arxml"
                "profile-uml" -> "profile.uml"
                "bpmn" -> "bpmn"
                else -> "txt"
            }
        return File(inputFile.parentFile, "$base.$ext")
    }

    private fun exportArxml(
        extracted: ExtractedDiagram,
        scriptFile: File,
        outputFile: File,
    ) {
        val kumlModel =
            when (extracted) {
                is ExtractedDiagram.Uml -> {
                    // KumlDiagram.elements may contain UmlComponent/UmlInterface etc.
                    // ArxmlClassicExporter requires root to be a UmlPackage.
                    // Wrap the diagram elements into a synthetic UmlPackage root so that
                    // AUTOSAR component diagrams (componentDiagram { ... }) are exportable.
                    val diagram = extracted.diagram
                    val members = diagram.elements.filterIsInstance<UmlNamedElement>()
                    // ArxmlClassicExporter expects the root to be a synthetic "AUTOSAR" wrapper
                    // and its children to be AR-PACKAGEs (UmlPackage). Direct UmlComponent/
                    // UmlInterface members at root level are skipped by the exporter.
                    // Wrap the diagram elements in a nested package first, then the AUTOSAR root.
                    val innerPkg =
                        UmlPackage(
                            id = UUID.randomUUID().toString(),
                            name = scriptFile.nameWithoutExtension,
                            members = members,
                        )
                    val root =
                        UmlPackage(
                            id = UUID.randomUUID().toString(),
                            name = "AUTOSAR",
                            members = listOf(innerPkg),
                        )
                    KumlModel(
                        root = root,
                        language = dev.kuml.core.model.ModelingLanguage.UML,
                        level = dev.kuml.core.model.ModelLevel.PIM,
                        name = scriptFile.nameWithoutExtension,
                    )
                }
                is ExtractedDiagram.C4 -> {
                    System.err.println(
                        "kuml export --format arxml supports UML/AUTOSAR models only — " +
                            "the script '${scriptFile.name}' produces a C4 model. " +
                            "Use `kuml export --format structurizr` for C4 models.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Sysml2 -> {
                    System.err.println(
                        "kuml export --format arxml supports UML/AUTOSAR models only — " +
                            "the script '${scriptFile.name}' produces a SysML 2 model.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Bpmn -> {
                    System.err.println(
                        "kuml export --format arxml supports UML/AUTOSAR models only — " +
                            "the script '${scriptFile.name}' produces a BPMN model. " +
                            "Use `kuml export --format bpmn` for BPMN XML or `kuml render --format svg|png` for BPMN diagrams.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Blueprint -> {
                    System.err.println(
                        "kuml export --format arxml supports UML/AUTOSAR models only — " +
                            "the script '${scriptFile.name}' produces a Blueprint/Journey-Map. " +
                            "Use `kuml render --format svg|png` for Blueprint diagrams.",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Erm -> {
                    System.err.println(
                        "kuml export --format arxml supports UML/AUTOSAR models only — " +
                            "the script '${scriptFile.name}' produces an ERM model. " +
                            "Use `kuml validate` for ERM scripts (rendering/export land in kUML V3.4.2+).",
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
                is ExtractedDiagram.Ui -> {
                    System.err.println(ExtractedDiagram.Ui.notSupportedMessage("kuml export"))
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
            }

        // Load ArxmlClassicExporter via reflection — kuml-io-arxml is JVM-only (JDOM2): shipped as
        // runtimeOnly in every JVM distribution, absent from the (experimental) native image.
        val exporter =
            try {
                val cls = Class.forName("dev.kuml.io.arxml.ArxmlClassicExporter")
                // Try two-arg constructor (version, emitAdaptiveManifests) first,
                // then fall back to the no-arg constructor with default values.
                try {
                    val versionClass = Class.forName("dev.kuml.io.arxml.ArxmlVersion")
                    // Obtain the R22_11 enum constant via the enum's own valueOf method
                    val r22 =
                        versionClass
                            .getMethod("valueOf", String::class.java)
                            .invoke(null, "R22_11")
                    cls
                        .getDeclaredConstructor(versionClass, Boolean::class.java)
                        .newInstance(r22, false)
                } catch (_: NoSuchMethodException) {
                    cls.getDeclaredConstructor().newInstance()
                }
            } catch (_: ClassNotFoundException) {
                JvmOnlyFormat.unavailable(format = "ARXML", module = "kuml-io-arxml")
            } catch (_: NoClassDefFoundError) {
                JvmOnlyFormat.unavailable(format = "ARXML", module = "kuml-io-arxml")
            }

        outputFile.parentFile?.mkdirs()
        try {
            val exportMethod =
                exporter.javaClass.getMethod(
                    "export",
                    KumlModel::class.java,
                    File::class.java,
                )
            exportMethod.invoke(exporter, kumlModel, outputFile)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val cause = e.cause
            if (cause is NoClassDefFoundError || cause is ClassNotFoundException) {
                JvmOnlyFormat.unavailable(format = "ARXML", module = "kuml-io-arxml")
            }
            if (cause is IllegalArgumentException) {
                System.err.println(
                    "kuml export --format arxml requires the model root to be a UmlPackage.\n" +
                        "The script '${scriptFile.name}' produced a diagram whose root element " +
                        "is not a package. Wrap your components/interfaces inside a package:\n" +
                        "  umlPackage(name = \"MyPackage\") { ... }",
                )
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }
            throw e
        }
        echo("Exported ARXML: ${scriptFile.name} → ${outputFile.path}")
    }

    private fun exportProfileUml(
        profile: KumlProfile,
        scriptFile: File,
        outputFile: File,
    ) {
        // Load ProfileXmiExporter via reflection — kuml-io-emf is JVM-only: shipped as runtimeOnly in every
        // JVM distribution, absent from the (experimental) native image. See JvmOnlyFormat.
        JvmOnlyFormat.guard(format = "profile-uml", module = "kuml-io-emf") {
            val exporter =
                Class
                    .forName("dev.kuml.io.emf.ProfileXmiExporter")
                    .getDeclaredConstructor()
                    .newInstance()

            outputFile.parentFile?.mkdirs()
            val exportMethod =
                exporter.javaClass.getMethod(
                    "export",
                    KumlProfile::class.java,
                    File::class.java,
                )
            exportMethod.invoke(exporter, profile, outputFile)
        }
        echo("Exported profile UML: ${scriptFile.name} → ${outputFile.path}")
    }
}
