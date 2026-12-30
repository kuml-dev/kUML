package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.clikt.parameters.types.restrictTo
import dev.kuml.cli.plugin.InstalledPlugins
import dev.kuml.cli.reverse.ArxmlModelMerge
import dev.kuml.cli.reverse.ArxmlPackageDslPrinter
import dev.kuml.cli.reverse.ErmModelDslPrinter
import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.codegen.reverse.erm.ErmReverseResult
import dev.kuml.codegen.reverse.erm.registry.ErmReverseEngineRegistry
import dev.kuml.codegen.reverse.registry.ReverseEngineRegistry
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

private const val DEFAULT_PLUGIN_TIMEOUT_SECONDS = 300
private const val MAX_PLUGIN_TIMEOUT_SECONDS = 86_400

/** The diagram types [UmlModelDslPrinter] can write; for any other it would print an incomplete class diagram. */
private val PRINTABLE_TYPES = setOf(DiagramType.CLASS, DiagramType.DEPLOYMENT, DiagramType.STATE)

/**
 * The `reverse` subcommand.
 *
 * Reverse-engineers source code, SQL DDL, or ARXML files into a UML/ERM model and emits it as a
 * `*.kuml.kts` script. V3.1.36 — added `--format arxml` for multi-file ARXML merge. V3.4.9 —
 * added `--format sql` for Postgres SQL DDL → ERM reverse.
 *
 * Usage:
 * ```
 * kuml reverse src/main/java --lang java --output domain.kuml.kts
 * kuml reverse src/main/kotlin --lang kotlin
 * kuml reverse src/main/java --lang auto                     # auto-detect
 * kuml reverse --format arxml models/                        # reads all *.arxml in dir
 * kuml reverse schema.sql --format sql                       # SQL DDL → ERM, single file
 * kuml reverse migrations/ --format sql --dialect postgres   # reads all *.sql in dir
 * kuml reverse src --lang typescript                         # engine of an installed reverse plugin
 * kuml reverse --list-engines
 * ```
 */
internal class ReverseCommand : CliktCommand(name = "reverse") {
    private val sourceDir by argument(
        "source-dir",
        // V3.4.9 — `--format sql` accepts a single file (`kuml reverse schema.sql --format sql`)
        // in addition to a directory. canBeFile is therefore true at the Clikt-argument level for
        // all formats; the "source"/"arxml" branches keep their own explicit Files.isDirectory
        // checks below, so this loosening does not change their behavior.
        "Path to the source root directory (or, for --format sql, a single file) containing .java/.kt/.sql files",
    ).path(mustExist = false, canBeFile = true, canBeDir = true)
        .optional()

    private val lang by option("--lang")
        .help(
            "Source language: java, kotlin, auto (default: auto; built-in engines only), or the engine id of an " +
                "installed reverse plugin",
        )

    private val output by option("--output", "-o")
        .help("Path to write the generated *.kuml.kts; if omitted, prints to stdout")

    private val includeGlobs by option("--include")
        .multiple()
        .help(
            "File include glob (repeatable). Matched against the file name or the path relative to the " +
                "source root ('/' separator; '**/' also matches root files). Excludes win over includes. " +
                "Defaults per --lang. Applied by the Kotlin engine and by installed plugin engines",
        )

    private val excludeGlobs by option("--exclude")
        .multiple()
        .help(
            "File exclude glob (repeatable), e.g. '*Test.kt' or '**/test/**'. Same matching as --include; " +
                "wins over includes. Applied by the Kotlin engine and by installed plugin engines",
        )

    private val modelName by option("--model-name")
        .help("Name for the resulting model (default: ReverseEngineered)")

    private val format by option("--format")
        .help(
            "Reverse format: 'source' for source-language reverse (default), 'arxml' for ARXML " +
                "import+merge, 'sql' for SQL DDL → ERM reverse",
        ).default("source")

    private val dialect by option("--dialect")
        .help("SQL dialect for --format sql (default: postgres)")
        .default("postgres")

    private val listEngines by option("--list-engines")
        .flag()
        .help("List all available reverse engines and exit")

    private val pluginTimeout by option("--plugin-timeout")
        .int()
        .restrictTo(1..MAX_PLUGIN_TIMEOUT_SECONDS)
        .default(DEFAULT_PLUGIN_TIMEOUT_SECONDS)
        .help(
            "Seconds to wait for the analysis of an installed reverse plugin (installed reverse plugins only, " +
                "default: $DEFAULT_PLUGIN_TIMEOUT_SECONDS)",
        )

    private val verboseDiagnostics by option("--verbose-diagnostics")
        .flag()
        .help("Print every WARN/INFO diagnostic on stderr (default: summary only)")

    override fun help(context: Context): String =
        "Reverse-engineer source code (Java/Kotlin, others with installed reverse plugins), SQL DDL, or ARXML " +
            "files into a kUML script."

    override fun run() {
        if (listEngines) {
            val engines = ReverseEngineRegistry.all()
            val ermEngines = ErmReverseEngineRegistry.all()
            if (engines.isEmpty() && ermEngines.isEmpty()) {
                echo("No reverse engines registered on the classpath.")
                return
            }
            echo("Available reverse engines:")
            engines.sortedBy { it.id }.forEach { e ->
                echo("  ${e.id}: ${e.description}")
            }
            ermEngines.sortedBy { it.id }.forEach { e ->
                echo("  ${e.id} (--format sql --dialect ${e.dialect}): ${e.description}")
            }
            // Listing runs no plugin code, so the engine ids of plugins are not known here.
            echo("Installed reverse plugins are used with --lang <engine id>, see 'kuml plugin list'.")
            return
        }

        // ── ARXML reverse path — delegate before source-language engine path ─────
        if (format == "arxml") {
            val srcDir =
                sourceDir ?: run {
                    echo("Missing argument <source-dir>. Provide a directory containing *.arxml files.", err = true)
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
            if (!Files.isDirectory(srcDir)) {
                echo("Source directory does not exist or is not a directory: $srcDir", err = true)
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
            reverseArxml(dir = srcDir, outputPath = output)
            return
        }

        // ── SQL DDL → ERM reverse path — delegate before source-language engine path ────
        if (format == "sql") {
            val src =
                sourceDir ?: run {
                    echo(
                        "Missing argument <source-dir>. Provide a .sql file or a directory containing .sql files.",
                        err = true,
                    )
                    throw ProgramResult(ExitCodes.SCRIPT_ERROR)
                }
            if (!Files.exists(src)) {
                echo("Source path does not exist: $src", err = true)
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
            reverseSql(src = src, outputPath = output, dialectId = dialect)
            return
        }

        val srcDir =
            sourceDir ?: run {
                echo("Missing argument <source-dir>. Use --list-engines to list reverse engines.", err = true)
                throw ProgramResult(ExitCodes.SCRIPT_ERROR)
            }

        if (!Files.isDirectory(srcDir)) {
            echo("Source directory does not exist or is not a directory: $srcDir", err = true)
            throw ProgramResult(ExitCodes.IO_ERROR)
        }

        val resolvedLang =
            when (val explicit = lang) {
                null, "auto" ->
                    ReverseEngineRegistry.detectLanguage(listOf(srcDir)) ?: run {
                        echo(
                            "No source files (.java/.kt) found in $srcDir, or no clear language majority detected. " +
                                "Installed reverse plugins are used only with --lang <engine id>.",
                            err = true,
                        )
                        throw ProgramResult(ExitCodes.REVERSE_NO_SOURCES)
                    }
                else -> explicit
            }

        val builtIn = ReverseEngineRegistry.byId(resolvedLang)
        // `auto` never loads a plugin, so only an explicit, unknown --lang does.
        val isPlugin = builtIn == null && lang != null && lang != "auto"
        val engine =
            when {
                builtIn != null -> builtIn
                isPlugin -> pluginEngine(id = resolvedLang)
                else -> {
                    val knownIds = ReverseEngineRegistry.all().map { it.id }
                    echo(
                        "Unknown reverse engine '$resolvedLang'. Available engines: ${knownIds.joinToString(", ")}",
                        err = true,
                    )
                    throw ProgramResult(ExitCodes.REVERSE_ENGINE_NOT_FOUND)
                }
            }

        val effectiveIncludes =
            when {
                includeGlobs.isNotEmpty() -> includeGlobs
                resolvedLang == "java" -> listOf("**/*.java")
                resolvedLang == "kotlin" -> listOf("**/*.kt")
                else -> emptyList()
            }

        val request =
            ReverseRequest(
                sourceRoots = listOf(srcDir),
                includeGlobs = effectiveIncludes,
                excludeGlobs = excludeGlobs,
                targetModelName = modelName ?: "ReverseEngineered",
            )

        val result = runBlocking { engine.analyze(request) }

        when (result) {
            is ReverseResult.Failure -> {
                echo("Reverse analysis failed with ${result.errors.size} error(s):", err = true)
                result.errors.forEach { d ->
                    echo("  [${d.code}] ${d.message}${formatLocation(d)}", err = true)
                }
                if (isPlugin && result.errors.any { it.code == "REV-PLUG-011" }) {
                    echo("Use --plugin-timeout <seconds> for a longer limit.", err = true)
                }
                throw ProgramResult(ExitCodes.REVERSE_ANALYSIS_FAILED)
            }
            is ReverseResult.Success -> {
                emitDiagnosticsSummary(result.diagnostics)
                val dslText = if (isPlugin) printPluginModel(model = result.model) else UmlModelDslPrinter.print(result.model)
                val outPath = output
                if (outPath == null) {
                    echo(dslText)
                } else {
                    File(outPath).also { it.parentFile?.mkdirs() }.writeText(dslText)
                    echo("Wrote ${dslText.lineSequence().count()} lines to $outPath")
                }
                val engineId = PluginDisplayText.sanitize(raw = engine.id)
                echo("Analysed ${result.filesAnalysed} file(s) in ${result.elapsedMs} ms via '$engineId' engine.")
            }
        }
    }

    private fun pluginEngine(id: String): KumlReverseEngine =
        try {
            InstalledPlugins().reverseEngine(
                id = id,
                builtInIds = ReverseEngineRegistry.all().mapTo(mutableSetOf("auto")) { it.id },
                timeout = Duration.ofSeconds(pluginTimeout.toLong()),
            )
        } catch (e: ScriptEvaluationException) {
            echo(e.message, err = true)
            throw ProgramResult(ExitCodes.REVERSE_ENGINE_NOT_FOUND)
        }

    /** The script for a model that a plugin built. Its lists may be plugin code, so printing may throw anything. */
    private fun printPluginModel(model: KumlModel): String {
        fun fail(reason: String): Nothing {
            echo("Reverse analysis failed: $reason", err = true)
            throw ProgramResult(ExitCodes.REVERSE_ANALYSIS_FAILED)
        }

        fun unprintable(t: Throwable): Nothing =
            fail("the model of the plugin cannot be written (${PluginDisplayText.sanitize(raw = t.javaClass.name)})")

        return try {
            val diagram = model.root as? KumlDiagram ?: fail("the model of the plugin is not a diagram")
            if (diagram.type !in PRINTABLE_TYPES) {
                fail("the plugin returned a ${diagram.type} diagram; only CLASS, DEPLOYMENT and STATE can be written")
            }
            UmlModelDslPrinter.print(diagram)
        } catch (e: ProgramResult) {
            throw e
        } catch (e: Exception) {
            unprintable(e)
        } catch (e: LinkageError) {
            unprintable(e)
        } catch (e: StackOverflowError) {
            unprintable(e)
        }
    }

    /**
     * Reverses all `*.arxml` files found in [dir] into a merged kUML model and emits it as DSL.
     *
     * Uses reflection to load [dev.kuml.io.arxml.ArxmlClassicImporter] (JVM-only, present in all JVM distributions).
     * Multiple files with overlapping AR-PACKAGE trees are merged via [ArxmlModelMerge.merge]
     * which deduplicates packages by name recursively.
     */
    private fun reverseArxml(
        dir: Path,
        outputPath: String?,
    ) {
        val arxmlFiles =
            dir
                .toFile()
                .listFiles { f -> f.extension.equals("arxml", ignoreCase = true) }
                ?.sortedBy { it.name }
                ?: emptyList()

        if (arxmlFiles.isEmpty()) {
            echo("No *.arxml files found in $dir", err = true)
            throw ProgramResult(ExitCodes.REVERSE_NO_SOURCES)
        }

        // Load ArxmlClassicImporter via reflection — JVM-only (JDOM2), must not link into native image.
        val importerClass =
            try {
                Class.forName("dev.kuml.io.arxml.ArxmlClassicImporter")
            } catch (_: ClassNotFoundException) {
                JvmOnlyFormat.unavailable(format = "ARXML reverse", module = "kuml-io-arxml")
            } catch (_: NoClassDefFoundError) {
                JvmOnlyFormat.unavailable(format = "ARXML reverse", module = "kuml-io-arxml")
            }

        // Construct ArxmlClassicImporter with a single nullable ArxmlVersion? arg (null = auto-detect)
        val importer =
            try {
                val versionClass = Class.forName("dev.kuml.io.arxml.ArxmlVersion")
                importerClass
                    .getDeclaredConstructor(versionClass)
                    .newInstance(null)
            } catch (_: NoSuchMethodException) {
                importerClass.getDeclaredConstructor().newInstance()
            }

        val importMethod =
            importer.javaClass.getMethod(
                "import",
                File::class.java,
            )

        val models = mutableListOf<KumlModel>()
        for (file in arxmlFiles) {
            val importResult = importMethod.invoke(importer, file)
            // importResult is ImportResult — access its .model property via reflection
            val modelField = importResult.javaClass.getMethod("getModel")
            val kumlModel = modelField.invoke(importResult) as KumlModel
            models.add(kumlModel)
        }

        val merged = ArxmlModelMerge.merge(models)
        val dslText = ArxmlPackageDslPrinter.print(merged)

        if (outputPath == null) {
            echo(dslText)
        } else {
            File(outputPath).also { it.parentFile?.mkdirs() }.writeText(dslText)
            echo("Wrote ${dslText.lineSequence().count()} lines to $outputPath")
        }
        echo("Merged ${arxmlFiles.size} ARXML file(s) from $dir")
    }

    /**
     * Reverses SQL DDL (`.sql` files under [src], or a single `.sql` file) into an ERM model and
     * emits it as `ermModel(...) { }` DSL (V3.4.9). [src] may be a directory or a single file —
     * [dev.kuml.codegen.reverse.sql.PostgresErmReverseEngine]'s file collector always includes an
     * explicit single-file source root regardless of glob.
     */
    private fun reverseSql(
        src: Path,
        outputPath: String?,
        dialectId: String,
    ) {
        val engine =
            ErmReverseEngineRegistry.byDialect(dialectId) ?: run {
                val known = ErmReverseEngineRegistry.all().map { it.dialect }
                echo(
                    "Unknown SQL dialect '$dialectId'. Available dialects: ${known.joinToString(", ")}",
                    err = true,
                )
                throw ProgramResult(ExitCodes.REVERSE_ENGINE_NOT_FOUND)
            }

        // ReverseRequest.includeGlobs defaults to "**/*.java" — must be set explicitly here,
        // otherwise a directory source root would yield zero matched files (stolperfalle #9).
        val request =
            ReverseRequest(
                sourceRoots = listOf(src),
                includeGlobs = listOf("**/*.sql"),
                targetModelName = modelName ?: "ReverseEngineered",
            )

        val result = runBlocking { engine.analyze(request) }

        when (result) {
            is ErmReverseResult.Failure -> {
                echo("Reverse analysis failed with ${result.errors.size} error(s):", err = true)
                result.errors.forEach { d ->
                    echo("  [${d.code}] ${d.message}${formatLocation(d)}", err = true)
                }
                throw ProgramResult(ExitCodes.REVERSE_SQL_PARSE_FAILED)
            }
            is ErmReverseResult.Success -> {
                emitDiagnosticsSummary(result.diagnostics)
                val dslText = ErmModelDslPrinter.print(result.model)
                if (outputPath == null) {
                    echo(dslText)
                } else {
                    File(outputPath).also { it.parentFile?.mkdirs() }.writeText(dslText)
                    echo("Wrote ${dslText.lineSequence().count()} lines to $outputPath")
                }
                echo("Analysed ${result.filesAnalysed} file(s) in ${result.elapsedMs} ms via '${engine.id}' engine.")
            }
        }
    }

    private fun emitDiagnosticsSummary(diagnostics: List<ReverseDiagnostic>) {
        if (diagnostics.isEmpty()) return
        if (verboseDiagnostics) {
            diagnostics.forEach { d ->
                echo("  [${d.severity}/${d.code}] ${d.message}${formatLocation(d)}", err = true)
            }
        } else {
            val parts =
                diagnostics
                    .groupingBy { it.severity }
                    .eachCount()
                    .entries
                    .sortedBy { it.key.ordinal }
                    .joinToString(", ") { "${it.value} ${it.key}" }
            echo("Reverse diagnostics: $parts (use --verbose-diagnostics to see all)", err = true)
        }
    }

    private fun formatLocation(d: ReverseDiagnostic): String {
        if (d.file == null) return ""
        return if (d.line != null) " (at ${d.file}:${d.line})" else " (at ${d.file})"
    }
}
