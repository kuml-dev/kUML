package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.cli.bpmn.BpmnScriptPrinter
import dev.kuml.cli.structurizr.KumlDslGenerator
import dev.kuml.cli.structurizr.StructurizrDslParser
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.io.bpmn.BpmnXmlImportException
import dev.kuml.io.bpmn.BpmnXmlImporter
import dev.kuml.io.xmi.reader.OmgXmiDialect
import dev.kuml.io.xmi.reader.OmgXmiImportException
import dev.kuml.io.xmi.reader.OmgXmiImporter
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import java.io.File
import java.io.IOException

/**
 * The `import` subcommand.
 *
 * Parses a diagram file in an external format and generates a `.kuml.kts` script.
 * V1 supports Structurizr DSL only.
 * V3.0.17 adds XMI import via reflection (EMF is JVM-only, not in Native Image).
 * V3.1.34 adds ARXML import via reflection (JDOM2 is JVM-only, not in Native Image).
 * UML wave 81 adds `--xmi-dialect omg`: OMG XMI 2.5.1 with the UML 2.5.1 namespaces, read without EMF (see [OmgXmiImporter]).
 * Without the option the dialect is detected from the namespaces of the document.
 * Wave I7 adds BPMN 2.0 XML: the script constructs the model directly (see [BpmnScriptPrinter]); what the model cannot
 * hold is listed as `warning:` lines on stderr.
 *
 * Usage:
 *   kuml import --format structurizr|xmi|arxml|bpmn [--xmi-dialect eclipse|omg] [-o output.kuml.kts] <input>
 *
 * Exit codes:
 * - 0: success
 * - 1: unknown format (via Clikt choice validation)
 * - 2: `--xmi-dialect` with another format than xmi (see [ExitCodes.USAGE])
 * - 4: I/O error reading or writing files, an OMG XMI document that is malformed, hostile or not UML 2.5.1, or a BPMN
 *   document that is malformed, hostile, too large or holds nothing to import
 *   (see [ExitCodes.IO_ERROR])
 * - 24: format is not available (JVM-only module missing, e.g. native image) (see [ExitCodes.FORMAT_NOT_AVAILABLE])
 */
internal class ImportCommand : CliktCommand(name = "import") {
    private val input by argument(help = "Path to the input file (e.g. workspace.dsl, model.xmi, model.arxml, process.bpmn)")
        .file(mustExist = true, canBeDir = false)

    private val format by option("--format", help = "Source format to import from")
        .choice("structurizr", "xmi", "arxml", "bpmn")
        .default("structurizr")

    private val output by option("-o", "--output", help = "Output .kuml.kts file (default: input filename with .kuml.kts extension)")
        .file()

    // Nullable on purpose: only an explicitly given dialect is a usage error with another format.
    private val xmiDialect by option(
        "--xmi-dialect",
        help =
            "xmi only: eclipse (Eclipse UML2 5.0.0) or omg (OMG UML 2.5.1 / XMI 2.5.1: ${OmgXmiImporter.IMPORT_SCOPE}); " +
                "without the option the dialect is detected from the root namespace",
    ).choice("eclipse", "omg")

    override fun help(context: Context): String =
        "Import a diagram from another format (Structurizr DSL, XMI: Eclipse UML2 or OMG UML 2.5.1, ARXML, BPMN 2.0 XML). " +
            "An OMG XMI document with state machines writes one script per state machine: next to the class script " +
            "(or, without classes, the first one in the output file) as <output>.<machine name>.kuml.kts."

    override fun run() {
        val inputFile = input
        if (xmiDialect != null && format != "xmi") {
            System.err.println("--xmi-dialect only applies to --format xmi (got --format $format).")
            throw ProgramResult(ExitCodes.USAGE)
        }
        val outputFile = output ?: deriveOutputFile(inputFile)

        when (format) {
            "structurizr" -> importStructurizr(inputFile = inputFile, outputFile = outputFile)
            "xmi" -> importXmi(inputFile = inputFile, outputFile = outputFile)
            "arxml" -> importArxml(inputFile = inputFile, outputFile = outputFile)
            "bpmn" -> importBpmn(inputFile = inputFile, outputFile = outputFile)
            else -> {
                // Clikt choice() already validates the value, but keep for safety
                System.err.println("Unknown format: $format")
                throw ProgramResult(1)
            }
        }
    }

    private fun importStructurizr(
        inputFile: File,
        outputFile: File,
    ) {
        val source =
            try {
                inputFile.readText()
            } catch (e: IOException) {
                System.err.println("I/O error reading '${inputFile.path}': ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }

        val kumlScript =
            try {
                val workspace = StructurizrDslParser.parse(source)
                KumlDslGenerator.generate(workspace = workspace, sourceFileName = inputFile.name)
            } catch (e: Exception) {
                System.err.println("Structurizr parse error: ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }

        writeOutput(outputFile = outputFile, content = kumlScript)
        echo("Imported: ${inputFile.name} → ${outputFile.path}")
    }

    private fun importBpmn(
        inputFile: File,
        outputFile: File,
    ) {
        val shortName = printable(inputFile.name)
        val result =
            try {
                guardMemory(what = shortName, label = BPMN_LABEL) {
                    inputFile.inputStream().buffered().use { BpmnXmlImporter().importWithWarnings(it) }
                }
            } catch (e: BpmnXmlImportException) {
                System.err.println("$BPMN_LABEL error: ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            } catch (e: IOException) {
                System.err.println("I/O error reading '${inputFile.path}': ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        result.warnings.forEach { System.err.println("warning: $it") }
        val model = result.model
        // A collaboration without pools has no view, so a script of it alone could not be rendered.
        if (model.processes.isEmpty() && model.collaborations.all { it.participants.isEmpty() }) {
            System.err.println("$BPMN_LABEL error: the document holds no process and no collaboration; nothing was written")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
        val script =
            try {
                guardMemory(what = shortName, label = BPMN_LABEL) { BpmnScriptPrinter.print(model) }
            } catch (e: IllegalArgumentException) {
                System.err.println("$BPMN_LABEL error: ${e.message?.take(MAX_MESSAGE)}; nothing was written")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        if (outputFile.exists()) System.err.println("warning: overwriting existing file '${printable(outputFile.name)}'")
        writeOutput(outputFile = outputFile, content = script)
        reportViews(model)
        echo("Imported BPMN: ${inputFile.name} → ${outputFile.path}")
    }

    /** `kuml render` draws one view of the script; name the others, so that nobody takes the first for all. */
    private fun reportViews(model: BpmnModel) {
        val views = BpmnScriptPrinter.withDiagrams(model).diagrams
        if (views.size < 2) return
        val others = views.drop(1).take(MAX_LISTED).joinToString(", ") { "'${printable(it.name)}'" }
        System.err.println(
            "note: the script holds ${views.size} diagrams; `kuml render` draws the first ('${printable(views.first().name)}'). " +
                "Others: $others${if (views.size > MAX_LISTED + 1) ", …" else ""}",
        )
    }

    /** A file or model name for a message: shortened, without control and format characters. */
    private fun printable(text: String): String =
        text
            .take(MAX_NAME)
            .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT || it == '\u2028' || it == '\u2029' }

    private fun importXmi(
        inputFile: File,
        outputFile: File,
    ) {
        val dialect = xmiDialect ?: if (isOmgUml251(inputFile)) "omg" else "eclipse"
        if (dialect == "omg") {
            importOmgXmi(inputFile = inputFile, outputFile = outputFile)
            return
        }
        // Load XmiImporter via reflection — kuml-io-emf is JVM-only: shipped as runtimeOnly in every
        // JVM distribution, absent from the (experimental) native image. See JvmOnlyFormat.
        val kumlModel =
            JvmOnlyFormat.guard(format = "XMI", module = "kuml-io-emf") {
                val importer =
                    Class
                        .forName("dev.kuml.io.emf.XmiImporter")
                        .getDeclaredConstructor()
                        .newInstance()
                val importMethod = importer.javaClass.getMethod("import", File::class.java)
                importMethod.invoke(importer, inputFile) as KumlModel
            }

        val script =
            try {
                UmlModelDslPrinter.print(kumlModel)
            } catch (_: Exception) {
                "// XMI import: model '${kumlModel.name}'\n" +
                    "// Use `kuml export --format xmi` for roundtrip.\n"
            }

        writeOutput(outputFile = outputFile, content = script)
        echo("Imported XMI: ${inputFile.name} → ${outputFile.path}")
    }

    /** A file that cannot be read for the sniff goes the old way (Eclipse), which reports the problem as before. */
    private fun isOmgUml251(inputFile: File): Boolean =
        try {
            inputFile.inputStream().use { OmgXmiDialect.isOmgUml251(input = it) }
        } catch (_: IOException) {
            false
        }

    private fun importOmgXmi(
        inputFile: File,
        outputFile: File,
    ) {
        val shortName = inputFile.name.take(MAX_NAME)
        val result =
            try {
                guardMemory(what = shortName) { inputFile.inputStream().buffered().use { OmgXmiImporter().import(it) } }
            } catch (e: OmgXmiImportException) {
                System.err.println("OMG XMI import error: ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            } catch (e: IOException) {
                System.err.println("I/O error reading '${inputFile.path}': ${e.message}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        result.warnings.forEach { System.err.println("warning: $it") }
        val scripts =
            try {
                guardMemory(what = shortName) { omgScripts(model = result.model, outputFile = outputFile) }
            } catch (e: IllegalArgumentException) {
                System.err.println("OMG XMI import error: the model cannot be printed as kUML DSL: ${e.message?.take(MAX_MESSAGE)}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        scripts.warnings.forEach { System.err.println("warning: $it") }
        // The printer writes a `// TODO` line for what it cannot print yet (for example packages, regions and timers).
        val todo = scripts.files.sumOf { (_, text) -> text.lineSequence().count { it.trimStart().startsWith("// TODO") } }
        if (todo > 0) {
            System.err.println("warning: $todo element(s) could not be printed as kUML DSL; see the // TODO comments in the output")
        }
        val extra = scripts.files.map { it.first }.filter { it != outputFile }
        // The extra files are named after state machines of the (possibly foreign) document: never follow a symlink
        // there, and report every existing file that is replaced.
        for (file in extra) {
            if (java.nio.file.Files
                    .isSymbolicLink(file.toPath())
            ) {
                System.err.println("OMG XMI import error: '${file.name.take(MAX_NAME)}' is a symbolic link; nothing was written")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        }
        extra.filter { it.exists() }.forEach { System.err.println("warning: overwriting existing file '${it.name.take(MAX_NAME)}'") }
        scripts.files.forEach { (file, text) -> writeOutput(outputFile = file, content = text) }
        val suffix =
            if (extra.isEmpty()) {
                ""
            } else {
                val names = extra.take(MAX_LISTED).joinToString(", ") { it.name }
                " and ${extra.size} state machine script(s): $names${if (extra.size > MAX_LISTED) ", …" else ""}"
            }
        echo("Imported OMG XMI: ${inputFile.name} → ${outputFile.path}$suffix")
    }

    private class OmgScripts(
        val files: List<Pair<File, String>>,
        val warnings: List<String>,
    )

    /**
     * The scripts of an OMG import: the class script (everything but the state machines) in [outputFile], one
     * `stateDiagram` script per state machine as `<base>.<slug>.kuml.kts` beside it. A document of state machines only
     * puts the first one into [outputFile]. Nothing is written here; all scripts are printed before the first file is.
     */
    private fun omgScripts(
        model: KumlModel,
        outputFile: File,
    ): OmgScripts {
        val diagram = model.root as? KumlDiagram
        val machines = ArrayList<UmlStateMachine>()
        val rest = diagram?.let { stripMachines(elements = it.elements, into = machines) }.orEmpty()
        if (diagram == null ||
            machines.isEmpty()
        ) {
            return OmgScripts(files = listOf(outputFile to UmlModelDslPrinter.print(model)), warnings = emptyList())
        }
        if (machines.size > MAX_STATE_MACHINE_SCRIPTS) {
            System.err.println(
                "OMG XMI import error: the document holds ${machines.size} state machines; at most $MAX_STATE_MACHINE_SCRIPTS " +
                    "are written, nothing was written",
            )
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
        val warnings = ArrayList<String>()
        val (classElements, droppedNotes) = withoutNotesOnMachines(elements = rest, machines = machines)
        if (droppedNotes > 0) warnings += "$droppedNotes comment(s) on state machine elements are not printed"
        val files = ArrayList<Pair<File, String>>()
        val taken = HashSet<String>()
        taken += outputFile.name.lowercase()
        val remaining = ArrayDeque(machines)
        if (classElements.isNotEmpty()) {
            files += outputFile to UmlModelDslPrinter.print(diagram.copy(type = DiagramType.CLASS, elements = classElements))
        } else {
            val first = remaining.removeFirst()
            files += outputFile to printMachine(first)
        }
        val base = outputFile.name.removeSuffix(".kuml.kts").removeSuffix(".kts")
        for (machine in remaining) {
            val slug = uniqueSlug(name = machine.name.ifEmpty { machine.id }, base = base, taken = taken)
            files += File(outputFile.absoluteFile.parentFile, "$base.$slug.kuml.kts") to printMachine(machine)
        }
        return OmgScripts(files = files, warnings = warnings)
    }

    private fun printMachine(machine: UmlStateMachine): String =
        UmlModelDslPrinter.print(
            KumlDiagram(name = machine.name.ifEmpty { machine.id }, type = DiagramType.STATE, elements = listOf(machine)),
        )

    /** The file name part of a machine: `A-Za-z0-9_-` stay, everything else becomes `_`; unique ignoring case. */
    private fun uniqueSlug(
        name: String,
        base: String,
        taken: MutableSet<String>,
    ): String {
        val clean =
            buildString {
                for (ch in name.take(MAX_SLUG)) {
                    append(
                        if (ch in 'a'..'z' ||
                            ch in 'A'..'Z' ||
                            ch in '0'..'9' ||
                            ch == '_' ||
                            ch == '-'
                        ) {
                            ch
                        } else {
                            '_'
                        },
                    )
                }
            }.ifEmpty { "state-machine" }
        var candidate = clean
        var n = 2
        while (!taken.add("$base.$candidate.kuml.kts".lowercase())) candidate = "$clean-${n++}"
        return candidate
    }

    /** Removes every state machine (also from packages) from [elements] and collects them; a package emptied by this goes too. */
    private fun stripMachines(
        elements: List<KumlElement>,
        into: MutableList<UmlStateMachine>,
    ): List<KumlElement> =
        elements.mapNotNull { element ->
            when (element) {
                is UmlStateMachine -> {
                    into += element
                    null
                }
                is UmlPackage -> {
                    val before = into.size
                    val members = stripMachines(elements = element.members, into = into)
                    if (into.size > before &&
                        members.isEmpty()
                    ) {
                        null
                    } else {
                        element.copy(members = members.filterIsInstance<UmlNamedElement>())
                    }
                }
                else -> element
            }
        }

    /** Comments (and their links) that annotate only elements of state machines would dangle in the class script. */
    private fun withoutNotesOnMachines(
        elements: List<KumlElement>,
        machines: List<UmlStateMachine>,
    ): Pair<List<KumlElement>, Int> {
        val ids = HashSet<String>()
        for (machine in machines) {
            ids += machine.id
            val pending = ArrayDeque<dev.kuml.uml.UmlVertex>(machine.vertices)
            while (pending.isNotEmpty()) {
                val vertex = pending.removeLast()
                ids += vertex.id
                if (vertex is UmlState) {
                    pending.addAll(vertex.substates)
                    vertex.regions.forEach { pending.addAll(it.vertices) }
                }
            }
            machine.transitions.forEach { ids += it.id }
        }
        val links = elements.filterIsInstance<UmlCommentLink>()
        val dropped = links.filter { it.annotatedElementId in ids }
        if (dropped.isEmpty()) return elements to 0
        val droppedSet = dropped.toHashSet()
        val keptByComment = links.filterNot { it in droppedSet }.map { it.commentId }.toSet()
        val droppedComments = dropped.map { it.commentId }.toSet() - keptByComment
        val kept = elements.filterNot { it in droppedSet || (it is UmlComment && it.id in droppedComments) }
        return kept to droppedComments.size
    }

    private fun importArxml(
        inputFile: File,
        outputFile: File,
    ) {
        // Load ArxmlClassicImporter via reflection — kuml-io-arxml is JVM-only (JDOM2): shipped as
        // runtimeOnly in every JVM distribution, absent from the (experimental) native image.
        val importer =
            try {
                // ArxmlClassicImporter has a nullable ArxmlVersion? default parameter.
                // We call the no-arg constructor equivalent by using the companion-generated
                // constructor with a single ArxmlVersion? parameter set to null (auto-detect).
                val clazz = Class.forName("dev.kuml.io.arxml.ArxmlClassicImporter")
                // Try the single-arg constructor (ArxmlVersion?) first, then no-arg fallback.
                try {
                    val arxmlVersionClass = Class.forName("dev.kuml.io.arxml.ArxmlVersion")
                    clazz.getDeclaredConstructor(arxmlVersionClass).newInstance(null as Any?)
                } catch (_: NoSuchMethodException) {
                    clazz.getDeclaredConstructor().newInstance()
                }
            } catch (_: ClassNotFoundException) {
                JvmOnlyFormat.unavailable(format = "ARXML", module = "kuml-io-arxml")
            } catch (_: NoClassDefFoundError) {
                JvmOnlyFormat.unavailable(format = "ARXML", module = "kuml-io-arxml")
            }

        val importMethod = importer.javaClass.getMethod("import", File::class.java)
        val importResult =
            JvmOnlyFormat.guard(format = "ARXML", module = "kuml-io-arxml") { importMethod.invoke(importer, inputFile) }
        val modelField = importResult.javaClass.getMethod("getModel")
        val kumlModel = modelField.invoke(importResult) as KumlModel

        val script =
            try {
                UmlModelDslPrinter.print(kumlModel)
            } catch (_: Exception) {
                "// ARXML import: model '${kumlModel.name}'\n" +
                    "// Use `kuml export --format arxml` for roundtrip.\n"
            }

        writeOutput(outputFile = outputFile, content = script)
        echo("Imported ARXML: ${inputFile.name} → ${outputFile.path}")
    }

    private fun writeOutput(
        outputFile: File,
        content: String,
    ) {
        try {
            outputFile.parentFile?.mkdirs()
            outputFile.writeText(content)
        } catch (e: IOException) {
            System.err.println("I/O error writing '${outputFile.path}': ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
    }

    private fun deriveOutputFile(inputFile: File): File {
        val baseName = inputFile.nameWithoutExtension
        return File(inputFile.parentFile, "$baseName.kuml.kts")
    }

    private companion object {
        const val BPMN_LABEL = "BPMN import"
        const val MAX_MESSAGE = 200
        const val MAX_NAME = 100
        const val MAX_LISTED = 5
        const val MAX_SLUG = 64
        const val MAX_STATE_MACHINE_SCRIPTS = 256
    }
}

/**
 * Runs [block] and turns an [OutOfMemoryError] into one line on stderr and [ExitCodes.IO_ERROR], without a stack trace.
 * Hygiene only: the read limits of the importer are what keeps the memory use bounded. Nothing heavy is allocated after
 * the error; the text is a literal plus the already shortened [what].
 */
internal inline fun <T> guardMemory(
    what: String,
    label: String = "OMG XMI import",
    block: () -> T,
): T =
    try {
        block()
    } catch (_: OutOfMemoryError) {
        System.err.println(
            "$label error: not enough memory to import '$what'; " +
                "the document is too large for the configured limits (raise -Xmx or reduce the input)",
        )
        throw ProgramResult(ExitCodes.IO_ERROR)
    }
