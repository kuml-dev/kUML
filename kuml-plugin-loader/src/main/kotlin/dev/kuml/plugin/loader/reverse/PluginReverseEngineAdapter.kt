package dev.kuml.plugin.loader.reverse

import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.codegen.reverse.SourceFileFilter
import dev.kuml.core.model.KumlModel
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.ReverseInput
import dev.kuml.plugin.api.reverse.ReverseOutput
import dev.kuml.plugin.loader.loader.BoundedPluginCall
import dev.kuml.plugin.loader.loader.IncompatibleContributionException
import dev.kuml.plugin.loader.loader.PluginFaults
import dev.kuml.plugin.loader.text.PluginDisplayText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.time.Duration
import java.util.Collections

private const val MAX_GLOBS = 100
private const val MAX_PLUGIN_DIAGNOSTICS = 10_000

/** How long one run of a plugin engine may take, unless the caller asks for another limit. */
internal val DEFAULT_ANALYSIS_TIMEOUT: Duration = Duration.ofMinutes(5)

/**
 * Presents a plugin reverse engine as a host [KumlReverseEngine]. The host collects and reads the files; the
 * plugin never sees a path of the file system.
 *
 * The plugin's `analyze`, and reading its result, run on a thread of their own with a time limit
 * ([BoundedPluginCall]). The limit ends the waiting, not the plugin code. It does not cover loading the plugin,
 * its constructor, `engines()`, the globs, or later reads of the returned model.
 */
internal class PluginReverseEngineAdapter(
    private val delegate: KumlPluginReverseEngine,
    private val collector: SourceFileCollector = SourceFileCollector(),
    private val timeout: Duration = DEFAULT_ANALYSIS_TIMEOUT,
) : KumlReverseEngine {
    override val id: String = delegate.id
    override val description: String = delegate.description

    /** The globs are read once, at construction. */
    private val engineFilter: SourceFileFilter = engineFilter()

    private fun engineFilter(): SourceFileFilter {
        val includes = copyGlobs(delegate.includeGlobs)
        // An empty filter would accept every file.
        if (includes.isEmpty()) throw IncompatibleContributionException("a reverse engine declares no include globs")
        val excludes = copyGlobs(delegate.excludeGlobs)
        return try {
            SourceFileFilter(includeGlobs = includes, excludeGlobs = excludes)
        } catch (e: IllegalArgumentException) {
            throw IncompatibleContributionException("a reverse engine declares an invalid glob")
        }
    }

    private fun copyGlobs(globs: List<*>): List<String> {
        val copy = mutableListOf<String>()
        for (glob in globs) {
            if (copy.size >= MAX_GLOBS) {
                throw IncompatibleContributionException("a reverse engine declares more than $MAX_GLOBS globs")
            }
            copy += glob as? String ?: throw IncompatibleContributionException("a reverse engine declares an invalid glob")
        }
        return copy
    }

    override suspend fun analyze(request: ReverseRequest): ReverseResult = analyzeWithin(request = request, limit = timeout)

    /** This engine with another time limit. Reads nothing from the plugin again. */
    fun limitedTo(limit: Duration): KumlReverseEngine =
        object : KumlReverseEngine by this {
            override suspend fun analyze(request: ReverseRequest): ReverseResult = analyzeWithin(request = request, limit = limit)
        }

    private suspend fun analyzeWithin(
        request: ReverseRequest,
        limit: Duration,
    ): ReverseResult = runInterruptible(Dispatchers.IO) { analyzeFiles(request = request, limit = limit) }

    private fun analyzeFiles(
        request: ReverseRequest,
        limit: Duration,
    ): ReverseResult {
        val start = System.nanoTime()
        // The Java default stands for "no include given" (see ReverseRequest.DEFAULT_INCLUDE_GLOBS).
        val requestIncludes =
            request.includeGlobs.takeUnless { it == ReverseRequest.DEFAULT_INCLUDE_GLOBS } ?: emptyList()
        val requestFilter =
            try {
                SourceFileFilter(includeGlobs = requestIncludes, excludeGlobs = request.excludeGlobs)
            } catch (e: IllegalArgumentException) {
                return ReverseResult.Failure(
                    errors =
                        listOf(
                            error(code = "REV-CORE-003", message = PluginDisplayText.sanitize(raw = e.message ?: "Invalid glob")),
                        ),
                )
            }

        val collected =
            collector.collect(roots = request.sourceRoots) { engineFilter.accepts(it) && requestFilter.accepts(it) }
        val hostDiagnostics = collected.diagnostics.toMutableList()
        if (request.classpathJars.isNotEmpty()) {
            hostDiagnostics +=
                ReverseDiagnostic(
                    severity = ReverseDiagnostic.Severity.WARN,
                    code = "REV-PLUG-010",
                    message = "Reverse plugins do not support classpath JARs; they are ignored.",
                )
        }
        if (collected.files.isEmpty()) {
            val none = error(code = "REV-CORE-001", message = "No source files found in the source roots.")
            return ReverseResult.Failure(errors = listOf(none) + hostDiagnostics)
        }

        val input =
            ReverseInput(
                files = Collections.unmodifiableList(collected.files.toList()),
                modelName = request.targetModelName,
            )
        val loader = delegate.javaClass.classLoader
        // An interruption of the caller is thrown here; everything the plugin throws is in the result.
        val outcome =
            try {
                // Reading the output is plugin code too: the diagnostics list may be any implementation.
                BoundedPluginCall.run(threadName = "kuml-reverse-plugin", loader = loader, timeout = limit) {
                    val output = delegate.analyze(input)
                    output.model to copyDiagnostics(output)
                }
            } catch (e: BoundedPluginCall.TimedOut) {
                return ReverseResult.Failure(errors = listOf(timedOut(limit)) + hostDiagnostics)
            }
        val failure = outcome.exceptionOrNull()
        if (failure != null) {
            val root = PluginFaults.rootOf(failure)
            // A stack overflow is how a parser fails on one odd source file; it must not end the host.
            if (root is VirtualMachineError && root !is StackOverflowError) throw root
            val detail = PluginFaults.describe(t = root, loader = loader)
            return ReverseResult.Failure(errors = listOf(engineFailed(detail)) + hostDiagnostics)
        }
        val (model: KumlModel?, pluginDiagnostics: List<ReverseDiagnostic>) = outcome.getOrThrow()

        val diagnostics = hostDiagnostics + pluginDiagnostics
        if (model == null) {
            val failed =
                if (pluginDiagnostics.any { it.severity == ReverseDiagnostic.Severity.ERROR }) {
                    emptyList()
                } else {
                    listOf(engineFailed("no model returned"))
                }
            return ReverseResult.Failure(errors = diagnostics + failed)
        }
        return ReverseResult.Success(
            model = model,
            diagnostics = diagnostics,
            filesAnalysed = collected.files.size,
            elapsedMs = (System.nanoTime() - start) / 1_000_000,
        )
    }

    /** Bounded copy with sanitised texts. Throws if an element is not a [ReverseDiagnostic]. */
    private fun copyDiagnostics(output: ReverseOutput): List<ReverseDiagnostic> {
        val contributed: List<*> = output.diagnostics
        val copy = mutableListOf<ReverseDiagnostic>()
        for (element in contributed) {
            if (copy.size >= MAX_PLUGIN_DIAGNOSTICS) {
                copy +=
                    ReverseDiagnostic(
                        severity = ReverseDiagnostic.Severity.WARN,
                        code = "REV-PLUG-008",
                        message = "Further messages of the plugin omitted.",
                    )
                break
            }
            val diagnostic = requireNotNull(element as? ReverseDiagnostic) { "not a diagnostic" }
            copy +=
                ReverseDiagnostic(
                    severity = diagnostic.severity,
                    code = PluginDisplayText.sanitize(raw = diagnostic.code, maxLength = 40),
                    message = PluginDisplayText.sanitize(raw = diagnostic.message, maxLength = 1000),
                    file = diagnostic.file?.let { PluginDisplayText.sanitize(raw = it, maxLength = 1024) },
                    line = diagnostic.line,
                )
        }
        return copy
    }

    private fun engineFailed(detail: String): ReverseDiagnostic =
        error(code = "REV-PLUG-007", message = "Reverse engine '${PluginDisplayText.sanitize(raw = id)}' failed ($detail).")

    private fun timedOut(limit: Duration): ReverseDiagnostic =
        error(
            code = "REV-PLUG-011",
            message =
                "Reverse engine '${PluginDisplayText.sanitize(raw = id)}' did not finish within ${limit.seconds} s. " +
                    "kUML stopped waiting; the plugin code cannot be stopped and may run until this process ends.",
        )

    private fun error(
        code: String,
        message: String,
    ) = ReverseDiagnostic(severity = ReverseDiagnostic.Severity.ERROR, code = code, message = message)
}
