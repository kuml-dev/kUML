package dev.kuml.mcp.runtime

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.runtime.Event
import dev.kuml.runtime.OclGuardEvaluator
import dev.kuml.runtime.Snapshot
import dev.kuml.runtime.StateMachineInstance
import dev.kuml.runtime.StateMachineRuntime
import dev.kuml.runtime.StepResult
import dev.kuml.runtime.StmLimitExceededException
import dev.kuml.runtime.TimeEvents
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.activity.ActivityGuardEvaluator
import dev.kuml.runtime.activity.ActivityInstance
import dev.kuml.runtime.activity.ActivityRuntime
import dev.kuml.runtime.applyTimeEvent
import dev.kuml.runtime.sandbox.SandboxPolicy
import dev.kuml.runtime.sandbox.TimeLimitedGuardEvaluator
import dev.kuml.runtime.sysml2.Sysml2ActivityAdapter
import dev.kuml.runtime.sysml2.Sysml2StateMachineAdapter
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.uml.UmlState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * In-memory session manager for the `kuml.run.*` MCP tools.
 *
 * A [RuntimeSession] wraps either a [StateMachineRuntime]+[StateMachineInstance]
 * or an [ActivityRuntime]+[ActivityInstance], accumulates trace entries, and
 * expires after [ttlMs] milliseconds of inactivity.  Each successful call to
 * any session tool resets the TTL.
 *
 * Sessions are keyed by a short UUID prefixed `rs-`.  Cleanup runs every
 * minute in a daemon thread so leaked/idle sessions don't accumulate.
 */
internal class RuntimeSessionManager(
    val ttlMs: Long = 30 * 60 * 1000L,
    private val workspaceRoot: java.nio.file.Path = WorkspaceRoot.resolve(),
) {
    // ── session storage ───────────────────────────────────────────────────────

    private val sessions = ConcurrentHashMap<String, RuntimeSession>()

    // Background cleanup: check for expired sessions every 60 s
    private val cleaner =
        Executors
            .newSingleThreadScheduledExecutor { r ->
                Thread(r, "kuml-session-cleaner").also { it.isDaemon = true }
            }.also { executor ->
                executor.scheduleAtFixedRate(::evictExpired, 60L, 60L, TimeUnit.SECONDS)
            }

    // ── public API ────────────────────────────────────────────────────────────

    /**
     * Start a new session from a script source.
     *
     * @param source File path to a `.kuml.kts` script, or an inline script
     *   string (detected by leading `sysml2Model` or `import`).
     * @param kind `"stm"` or `"act"`.  If null, auto-detected from the first
     *   diagram found in the model.
     * @param elementName Optional diagram name to select from a multi-diagram script.
     */
    internal fun start(
        source: String,
        kind: String?,
        elementName: String?,
    ): SessionResult {
        // V0.23.3 — evaluation + extraction go through the shared sandboxed
        // evaluator (guard is enforced inside it as layer 1). This closes the
        // sixth attack vector: the kuml.run.* path was the last one still
        // calling KumlScriptHost.eval directly.
        //
        // `source` may be a file path or inline script text. Read a file path
        // to text so the evaluator (which takes source, not a File) can run it
        // out of process — the sandbox child never touches the caller's path.
        val scriptText =
            when (val resolved = readSourceOrInline(source)) {
                is SourceResolution.Text -> resolved.text
                is SourceResolution.Rejected -> return SessionResult.Error(resolved.message)
            }

        val extracted =
            when (val result = McpScriptEvaluator.evaluate(script = scriptText, fileName = "run.kuml.kts")) {
                is EvaluatedScript.Success -> result.diagram
                is EvaluatedScript.Failure -> return SessionResult.Error(result.message)
            }

        val sessionId = "rs-${UUID.randomUUID().toString().take(8)}"
        val effectiveKind = resolveKind(extracted = extracted, hint = kind, elementName = elementName)

        val session =
            when (effectiveKind) {
                "stm" -> buildStmSession(sessionId = sessionId, extracted = extracted, elementName = elementName)
                "act" -> buildActSession(sessionId = sessionId, extracted = extracted, elementName = elementName)
                else -> return SessionResult.Error("Unknown kind '$effectiveKind'; expected 'stm' or 'act'")
            }

        sessions[sessionId] = session
        return SessionResult.Started(
            sessionId = sessionId,
            kind = effectiveKind,
            activeStates = session.activeStates(),
            trace = emptyList(),
        )
    }

    /** Send an event to an STM session; not supported for ACT sessions. */
    internal fun event(
        sessionId: String,
        eventName: String,
        payload: Map<String, Any>,
    ): SessionResult {
        val session = getSession(sessionId) ?: return SessionResult.Error("Session not found or expired: $sessionId")
        session.lastAccessMs = System.currentTimeMillis()

        return when (session) {
            is RuntimeSession.Stm -> {
                val traceBefore = session.instance.trace.size
                val jsonPayload =
                    JsonObject(
                        payload.entries.associate { (k, v) -> k to v.anyToJsonElement() },
                    )
                val resultLabel: String =
                    if (TimeEvents.isTimeEvent(eventName)) {
                        // Virtual time: "+next" / "+5s" advance the clock and fire expired timers.
                        try {
                            val r = session.runtime.applyTimeEvent(instance = session.instance, name = eventName)
                            "Advanced(now=${r.now}, fired=${r.firedTransitionIds})"
                        } catch (ex: IllegalArgumentException) {
                            return SessionResult.Error("Invalid time event: ${ex.message}")
                        } catch (ex: StmLimitExceededException) {
                            return SessionResult.Error("Simulation limit: ${ex.message}")
                        }
                    } else {
                        val ev = Event(name = eventName, payload = jsonPayload)
                        session.runtime.step(instance = session.instance, event = ev).toLabel()
                    }
                session.stepCount++

                val fullTrace = session.instance.trace
                val newEntries = if (traceBefore < fullTrace.size) fullTrace.drop(traceBefore) else emptyList()
                val fired =
                    newEntries
                        .filterIsInstance<TraceEntry.TransitionFired>()
                        .map { "${it.fromVertexId}→${it.toVertexId}" }

                SessionResult.Stepped(
                    fired = fired,
                    activeStates = session.activeStates(),
                    traceDelta = newEntries,
                    stepResult = resultLabel,
                )
            }

            is RuntimeSession.Act ->
                SessionResult.Error(
                    "Activity sessions (kind=act) run to completion on start. " +
                        "Use kuml.run.snapshot to inspect the final state.",
                )
        }
    }

    /** Return a snapshot of the current session state. */
    internal fun snapshot(sessionId: String): SessionResult {
        val session = getSession(sessionId) ?: return SessionResult.Error("Session not found or expired: $sessionId")
        session.lastAccessMs = System.currentTimeMillis()

        return when (session) {
            is RuntimeSession.Stm -> {
                val fullTrace = session.instance.trace
                val traceTail = fullTrace.takeLast(20)
                val variablesJson =
                    session.instance.variables.entries
                        .associate { (k, v) -> k to v.anyToJsonElement() }
                SessionResult.Snapshot(
                    activeStates = session.activeStates(),
                    variables = variablesJson,
                    traceTail = traceTail,
                    stepCount = session.stepCount,
                )
            }

            is RuntimeSession.Act ->
                SessionResult.Snapshot(
                    activeStates = session.activeStates(),
                    variables = emptyMap(),
                    traceTail = session.trace.takeLast(20),
                    stepCount = session.actInstance.clock.toInt(),
                )
        }
    }

    /** Patch variables and/or force-jump to a named state in an STM session. */
    internal fun patch(
        sessionId: String,
        variables: Map<String, Any>,
        forceState: String?,
    ): SessionResult {
        val session = getSession(sessionId) ?: return SessionResult.Error("Session not found or expired: $sessionId")
        session.lastAccessMs = System.currentTimeMillis()

        return when (session) {
            is RuntimeSession.Stm -> {
                // Update variables (MutableMap is public)
                variables.forEach { (k, v) -> session.instance.variables[k] = v }

                // Force state jump if requested — rebuild instance via restore with patched snapshot
                if (forceState != null) {
                    val model = session.instance.model
                    val targetVertex =
                        model.vertices.firstOrNull { v ->
                            v.id == forceState ||
                                (v is UmlState && v.name == forceState)
                        } ?: return SessionResult.Error(
                            "forceState '$forceState' not found. " +
                                "Known vertices: ${model.vertices.map { it.id }.joinToString()}",
                        )

                    // Build a patched snapshot that places the machine in forceState
                    val patchedVariables =
                        session.instance.variables.entries.associate { (k, v) ->
                            k to v.anyToJsonElement()
                        }
                    val patchedSnapshot =
                        Snapshot(
                            currentVertexIds = listOf(targetVertex.id),
                            variables = patchedVariables,
                            traceSeqNo =
                                session.instance.trace.size
                                    .toLong(),
                        )
                    val newInstance = session.runtime.restore(model = model, snapshot = patchedSnapshot)
                    // Re-apply patched variables (restore uses the snapshot vars)
                    variables.forEach { (k, v) -> newInstance.variables[k] = v }
                    session.replaceInstance(newInstance)
                }

                SessionResult.Patched(
                    ok = true,
                    activeStates = session.activeStates(),
                )
            }

            is RuntimeSession.Act ->
                SessionResult.Error("Patch is not supported for activity sessions (kind=act).")
        }
    }

    /** Stop and remove a session, returning the full trace. */
    internal fun stop(sessionId: String): SessionResult {
        val session = sessions.remove(sessionId) ?: return SessionResult.Error("Session not found: $sessionId")

        return when (session) {
            is RuntimeSession.Stm -> {
                val trace = session.instance.trace
                SessionResult.Stopped(
                    totalSteps = session.stepCount,
                    traceLength = trace.size,
                    trace = trace,
                )
            }

            is RuntimeSession.Act ->
                SessionResult.Stopped(
                    totalSteps = session.actInstance.clock.toInt(),
                    traceLength = session.trace.size,
                    trace = session.trace,
                )
        }
    }

    // ── internal helpers ──────────────────────────────────────────────────────

    // Visibility is `internal`, not `private`, solely so
    // RuntimeSessionManagerSandboxWiringTest can retrieve a just-started
    // session and inspect its runtime's guard-evaluator wiring without
    // reaching into the private `sessions` map via reflection. Not part of
    // the public MCP surface (RuntimeSessionManager itself is `internal`).
    internal fun getSession(sessionId: String): RuntimeSession? {
        val session = sessions[sessionId] ?: return null
        val now = System.currentTimeMillis()
        if (now - session.lastAccessMs > ttlMs) {
            sessions.remove(sessionId)
            return null
        }
        return session
    }

    private fun evictExpired() {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { (_, session) -> now - session.lastAccessMs > ttlMs }
    }

    private sealed interface SourceResolution {
        data class Text(
            val text: String,
        ) : SourceResolution

        data class Rejected(
            val message: String,
        ) : SourceResolution
    }

    /**
     * Resolves [source] to script text.
     *
     * Path-shaped input (single line, up to 4096 chars, ending in `.kts` or starting like a path) is
     * *only* read when it resolves (symlinks followed) to a `.kuml.kts` file inside [workspaceRoot]
     * and is not larger than the guard limit. Everything else about such input is rejected with one
     * uniform message, independent of whether the file exists, so the tool is no existence oracle and
     * cannot be used to exfiltrate files such as `~/.ssh/id_rsa` through compiler diagnostics.
     * All other input is an inline script.
     */
    private fun readSourceOrInline(source: String): SourceResolution {
        if (!looksLikePath(source)) return SourceResolution.Text(source)
        val rejected = SourceResolution.Rejected("source path is outside the workspace root or not a .kuml.kts file")
        return try {
            val candidate =
                java.nio.file.Path
                    .of(source.trim())
            val absolute = if (candidate.isAbsolute) candidate else workspaceRoot.resolve(candidate)
            if (!absolute.fileName.toString().endsWith(".kuml.kts")) return rejected
            val real = absolute.toRealPath()
            if (!real.startsWith(workspaceRoot) ||
                !java.nio.file.Files
                    .isRegularFile(real)
            ) {
                return rejected
            }
            if (java.nio.file.Files
                    .size(real) > dev.kuml.core.script.KumlScriptGuard.MAX_SCRIPT_LENGTH
            ) {
                return rejected
            }
            SourceResolution.Text(
                java.nio.file.Files
                    .readString(real),
            )
        } catch (_: Exception) {
            rejected
        }
    }

    private fun looksLikePath(source: String): Boolean {
        if (source.length > 4096 || source.any { it == '\n' || it == '\r' }) return false
        val t = source.trim()
        return t.endsWith(".kts") ||
            t.startsWith("/") ||
            t.startsWith("~") ||
            t.startsWith("./") ||
            t.startsWith("../") ||
            Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(t)
    }

    private fun resolveKind(
        extracted: ExtractedDiagram,
        hint: String?,
        elementName: String?,
    ): String {
        if (hint != null) return hint.lowercase()
        if (extracted is ExtractedDiagram.Sysml2) {
            val diagrams = extracted.model.diagrams
            val target =
                if (elementName != null) {
                    diagrams.firstOrNull { it.name == elementName }
                } else {
                    diagrams.firstOrNull()
                }
            return when (target) {
                is ActDiagram -> "act"
                else -> "stm"
            }
        }
        return "stm"
    }

    private fun buildStmSession(
        sessionId: String,
        extracted: ExtractedDiagram,
        elementName: String?,
    ): RuntimeSession.Stm {
        val sm =
            when (extracted) {
                is ExtractedDiagram.Uml -> {
                    extracted.diagram.elements.singleOrNull() as? dev.kuml.uml.UmlStateMachine
                        ?: error(
                            "UML script must contain exactly one UmlStateMachine; " +
                                "got: ${extracted.diagram.elements.map { it::class.simpleName }}",
                        )
                }
                is ExtractedDiagram.Sysml2 -> {
                    val diagram =
                        if (elementName != null) {
                            extracted.model.diagrams
                                .filterIsInstance<StmDiagram>()
                                .firstOrNull { it.name == elementName }
                                ?: error("No StmDiagram named '$elementName' found in script")
                        } else {
                            extracted.model.diagrams
                                .filterIsInstance<StmDiagram>()
                                .firstOrNull()
                                ?: error("No StmDiagram found in script")
                        }
                    Sysml2StateMachineAdapter.toUmlStateMachine(model = extracted.model, diagram = diagram)
                }
                is ExtractedDiagram.C4 -> error("C4 diagrams cannot be simulated as STM")
                is ExtractedDiagram.Bpmn -> error("BPMN diagrams cannot be simulated as STM")
                is ExtractedDiagram.Blueprint -> error("Blueprint/Journey-Map diagrams cannot be simulated as STM")
                is ExtractedDiagram.Erm -> error("ERM diagrams cannot be simulated as STM")
                is ExtractedDiagram.Ui -> error("UI models cannot be simulated")
            }

        // ADR-0015 / security fix B2 (STM counterpart): MCP STM sessions are
        // exposed to remote callers via the same startSession entry point as
        // ACT sessions, so guard evaluation must always be sandboxed with a
        // bounded timeout here too. Without this, a crafted script with a
        // long left-nested &&/|| guard chain (parseable under
        // OclLikeExpressionParser.MAX_NESTING_DEPTH, which bounds recursion
        // depth but not chain length) drives OclGuardEvaluator's taint check
        // into quadratic re-evaluation per step() call, burning CPU on the
        // server thread with no timeout to cut it off. Daemon threads (see
        // TimeLimitedGuardEvaluator KDoc) make it safe not to explicitly
        // close this per session.
        val runtime =
            StateMachineRuntime(
                guards = TimeLimitedGuardEvaluator(delegate = OclGuardEvaluator(), policy = SandboxPolicy()),
                virtualStart = Sysml2StateMachineAdapter.virtualStartFor(machine = sm, explicit = null),
            )
        val instance = runtime.start(sm)
        return RuntimeSession.Stm(
            id = sessionId,
            runtime = runtime,
            currentInstance = instance,
            lastAccessMs = System.currentTimeMillis(),
        )
    }

    private fun buildActSession(
        sessionId: String,
        extracted: ExtractedDiagram,
        elementName: String?,
    ): RuntimeSession.Act {
        require(extracted is ExtractedDiagram.Sysml2) {
            "Activity sessions require a SysML 2 script with an actDiagram block"
        }
        val diagram =
            if (elementName != null) {
                extracted.model.diagrams
                    .filterIsInstance<ActDiagram>()
                    .firstOrNull { it.name == elementName }
                    ?: error("No ActDiagram named '$elementName' found in script")
            } else {
                extracted.model.diagrams
                    .filterIsInstance<ActDiagram>()
                    .firstOrNull()
                    ?: error("No ActDiagram found in script")
            }

        // ADR-0015 / security fix B2: MCP ACT sessions are exposed to remote
        // callers, so guard evaluation must always be sandboxed with a bounded
        // timeout. Previously this module had no dependency on
        // kuml-runtime-sandbox at all, so an unsandboxed evaluator was the only
        // option. Daemon threads (see TimeLimitedGuardEvaluator KDoc) make it
        // safe not to explicitly close this per session.
        val actRuntime =
            Sysml2ActivityAdapter.runtimeFor(
                model = extracted.model,
                diagram = diagram,
                guardEvaluator = TimeLimitedGuardEvaluator(delegate = ActivityGuardEvaluator(), policy = SandboxPolicy()),
            )
        val (initialInstance, startTrace) = actRuntime.start()

        val (finalInstance, runTrace) =
            try {
                actRuntime.run(initial = initialInstance, failOnDeadlock = false)
            } catch (_: dev.kuml.runtime.activity.ActivityDeadlockException) {
                initialInstance to startTrace
            }

        val fullTrace = startTrace + runTrace
        return RuntimeSession.Act(
            id = sessionId,
            actRuntime = actRuntime,
            actInstance = finalInstance,
            trace = fullTrace,
            lastAccessMs = System.currentTimeMillis(),
        )
    }

    // ── shutdown ──────────────────────────────────────────────────────────────

    internal fun shutdown() {
        cleaner.shutdown()
    }
}

// ── Session sealed class ──────────────────────────────────────────────────────

internal sealed class RuntimeSession {
    abstract val id: String
    abstract var lastAccessMs: Long
    abstract var stepCount: Int

    abstract fun activeStates(): List<String>

    internal class Stm(
        override val id: String,
        val runtime: StateMachineRuntime,
        currentInstance: StateMachineInstance,
        override var lastAccessMs: Long,
        override var stepCount: Int = 0,
    ) : RuntimeSession() {
        // Var so patch/restore can swap it out
        var instance: StateMachineInstance = currentInstance
            private set

        fun replaceInstance(newInstance: StateMachineInstance) {
            instance = newInstance
        }

        override fun activeStates(): List<String> =
            instance.currentVertices.map { v ->
                if (v is dev.kuml.uml.UmlState) v.name else v.id
            }
    }

    internal class Act(
        override val id: String,
        val actRuntime: ActivityRuntime,
        val actInstance: ActivityInstance,
        val trace: List<TraceEntry>,
        override var lastAccessMs: Long,
        override var stepCount: Int = 0,
    ) : RuntimeSession() {
        override fun activeStates(): List<String> =
            if (actInstance.isTerminated) listOf("(terminated)") else actInstance.tokenCounts.keys.toList()
    }
}

// ── Result sealed class ───────────────────────────────────────────────────────

internal sealed class SessionResult {
    internal data class Started(
        val sessionId: String,
        val kind: String,
        val activeStates: List<String>,
        val trace: List<TraceEntry>,
    ) : SessionResult()

    internal data class Stepped(
        val fired: List<String>,
        val activeStates: List<String>,
        val traceDelta: List<TraceEntry>,
        val stepResult: String,
    ) : SessionResult()

    internal data class Snapshot(
        val activeStates: List<String>,
        val variables: Map<String, JsonElement>,
        val traceTail: List<TraceEntry>,
        val stepCount: Int,
    ) : SessionResult()

    internal data class Patched(
        val ok: Boolean,
        val activeStates: List<String>,
    ) : SessionResult()

    internal data class Stopped(
        val totalSteps: Int,
        val traceLength: Int,
        val trace: List<TraceEntry>,
    ) : SessionResult()

    internal data class Error(
        val message: String,
    ) : SessionResult()
}

// ── Helpers ───────────────────────────────────────────────────────────────────

/** Convert any Kotlin value to a [JsonElement] (shallow). */
internal fun Any?.anyToJsonElement(): JsonElement =
    when (this) {
        null -> JsonNull
        is String -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Map<*, *> -> JsonObject(this.entries.associate { (k, v) -> k.toString() to v.anyToJsonElement() })
        is List<*> -> JsonArray(this.map { it.anyToJsonElement() })
        else -> JsonPrimitive(this.toString())
    }

private fun StepResult.toLabel(): String =
    when (this) {
        is StepResult.Transitioned -> "Transitioned"
        is StepResult.Stayed -> "Stayed(${this.reason})"
        is StepResult.GuardFailed -> "GuardFailed"
        is StepResult.Error -> "Error"
        StepResult.Terminated -> "Terminated"
    }
