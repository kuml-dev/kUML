package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.cli.structurizr.KumlDslGenerator
import dev.kuml.cli.structurizr.StructurizrDslParser
import dev.kuml.core.model.KumlModel
import dev.kuml.io.xmi.reader.OmgXmiDialect
import dev.kuml.io.xmi.reader.OmgXmiImportException
import dev.kuml.io.xmi.reader.OmgXmiImporter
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
 *
 * Usage:
 *   kuml import --format structurizr|xmi|arxml [--xmi-dialect eclipse|omg] [-o output.kuml.kts] <input>
 *
 * Exit codes:
 * - 0: success
 * - 1: unknown format (via Clikt choice validation)
 * - 2: `--xmi-dialect` with another format than xmi (see [ExitCodes.USAGE])
 * - 4: I/O error reading or writing files, or an OMG XMI document that is malformed, hostile or not UML 2.5.1
 *   (see [ExitCodes.IO_ERROR])
 * - 24: format is not available (JVM-only module missing, e.g. native image) (see [ExitCodes.FORMAT_NOT_AVAILABLE])
 */
internal class ImportCommand : CliktCommand(name = "import") {
    private val input by argument(help = "Path to the input file (e.g. workspace.dsl, model.xmi, model.arxml)")
        .file(mustExist = true, canBeDir = false)

    private val format by option("--format", help = "Source format to import from")
        .choice("structurizr", "xmi", "arxml")
        .default("structurizr")

    private val output by option("-o", "--output", help = "Output .kuml.kts file (default: input filename with .kuml.kts extension)")
        .file()

    // Nullable on purpose: only an explicitly given dialect is a usage error with another format.
    private val xmiDialect by option(
        "--xmi-dialect",
        help =
            "xmi only: eclipse (Eclipse UML2 5.0.0) or omg (OMG UML 2.5.1 / XMI 2.5.1: packages, classifiers, attributes, " +
                "operations, associations, generalizations, realizations, dependencies, comments, constraints, profiles and " +
                "stereotype applications); without the option the dialect is detected from the root namespace",
    ).choice("eclipse", "omg")

    override fun help(context: Context): String =
        "Import a diagram from another format (Structurizr DSL, XMI: Eclipse UML2 or OMG UML 2.5.1, ARXML)."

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
        val script =
            try {
                guardMemory(what = shortName) { UmlModelDslPrinter.print(result.model) }
            } catch (e: IllegalArgumentException) {
                System.err.println("OMG XMI import error: the model cannot be printed as kUML DSL: ${e.message?.take(MAX_MESSAGE)}")
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        // The printer writes a `// TODO` line for what it cannot print yet (for example packages and stereotype definitions).
        val todo = script.lineSequence().count { it.trimStart().startsWith("// TODO") }
        if (todo > 0) {
            System.err.println("warning: $todo element(s) could not be printed as kUML DSL; see the // TODO comments in the output")
        }
        writeOutput(outputFile = outputFile, content = script)
        echo("Imported OMG XMI: ${inputFile.name} → ${outputFile.path}")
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
        const val MAX_MESSAGE = 200
        const val MAX_NAME = 100
    }
}

/**
 * Runs [block] and turns an [OutOfMemoryError] into one line on stderr and [ExitCodes.IO_ERROR], without a stack trace.
 * Hygiene only: the read limits of the importer are what keeps the memory use bounded. Nothing heavy is allocated after
 * the error; the text is a literal plus the already shortened [what].
 */
internal inline fun <T> guardMemory(
    what: String,
    block: () -> T,
): T =
    try {
        block()
    } catch (_: OutOfMemoryError) {
        System.err.println(
            "OMG XMI import error: not enough memory to import '$what'; " +
                "the document is too large for the configured limits (raise -Xmx or reduce the input)",
        )
        throw ProgramResult(ExitCodes.IO_ERROR)
    }
