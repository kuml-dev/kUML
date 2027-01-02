package dev.kuml.web.api

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluator
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.layout.bridge.LayoutHintWriter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.web.WebServerConfig
import dev.kuml.web.layout.LayoutHintService
import dev.kuml.web.render.WebRenderPipeline
import dev.kuml.web.render.WebRenderResult
import dev.kuml.web.render.WebScriptEvaluation
import dev.kuml.web.render.WebUiView
import dev.kuml.web.render.toBase64
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import java.util.concurrent.Semaphore

/**
 * REST API routes for the kUML Web UI.
 *
 * All routes live under `/api`:
 * - `POST /api/render`          — render a kUML script to SVG or PNG
 * - `POST /api/layout/hint`     — apply a drag-and-drop grid placement, return updated script
 * - `GET  /api/themes`          — list available themes
 * - `GET  /api/examples`        — list bundled example scripts
 * - `GET  /api/examples/{name}` — fetch a specific example script by name
 * - `GET  /api/health`          — server health check
 */
internal fun Application.configureApiRoutes(
    config: WebServerConfig = WebServerConfig(),
    version: String = "0.6.0",
) {
    val evaluator = config.evaluator
    val renderSlots = Semaphore(config.maxConcurrentRenders, true)

    /** Runs [block] under the concurrency cap and the wall-clock budget; `null` means "busy" (503). */
    suspend fun <T> bounded(block: () -> T): T? {
        // Non-blocking: never park a request-handling thread waiting for a slot; answer 503 at once.
        if (!renderSlots.tryAcquire()) return null
        try {
            // ELK layout in this JVM is not cooperatively cancellable: runInterruptible only returns once
            // the block returns, so the timeout fires late (or not at all) while layout runs. The semaphore
            // keeps concurrency bounded at maxConcurrentRenders, but slow renders can occupy all slots.
            return withTimeout(config.renderTimeoutMillis) { runInterruptible(Dispatchers.IO, block) }
        } finally {
            renderSlots.release()
        }
    }

    val layoutHintService =
        LayoutHintService(
            parse = { parseUmlDiagram(script = it, evaluator = evaluator) },
            print = UmlModelDslPrinter::print,
        )
    routing {
        route("/api") {
            // ── POST /api/render ────────────────────────────────────────────
            post("/render") {
                val req = call.receive<RenderRequest>()
                val result =
                    bounded {
                        WebRenderPipeline.render(
                            script = req.script,
                            format = req.format,
                            themeName = req.theme,
                            layoutOverride = req.layout,
                            widthPx = req.widthPx.coerceIn(WebServerConfig.MIN_WIDTH_PX, WebServerConfig.MAX_WIDTH_PX),
                            standaloneTex = req.standaloneTex,
                            notation = req.notation,
                            watermark = req.watermark,
                            uiArtefact = req.artefact?.takeIf { it.length <= MAX_ARTEFACT_KEY_LENGTH },
                            evaluator = evaluator,
                        )
                    } ?: return@post call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        RenderResponse(ok = false, error = "Server busy, try again later"),
                    )
                val response =
                    when (result) {
                        is WebRenderResult.Svg ->
                            RenderResponse(
                                ok = true,
                                format = "svg",
                                svg = result.svg,
                                durationMs = result.durationMs,
                                nodes = result.nodes,
                                grid = result.grid,
                                latexSupported = result.latexSupported,
                                latexUnsupportedReason = result.latexUnsupportedReason,
                                notes = result.notes,
                            ).withUiView(result.ui)
                        is WebRenderResult.Png ->
                            RenderResponse(
                                ok = true,
                                format = "png",
                                pngBase64 = result.pngBytes.toBase64(),
                                durationMs = result.durationMs,
                            ).withUiView(result.ui)
                        is WebRenderResult.Latex ->
                            RenderResponse(
                                ok = true,
                                format = "latex",
                                latex = result.tex,
                                durationMs = result.durationMs,
                            )
                        is WebRenderResult.Error ->
                            RenderResponse(
                                ok = false,
                                error = result.message,
                            )
                    }
                val status = if (response.ok) HttpStatusCode.OK else HttpStatusCode.UnprocessableEntity
                call.respond(status, response)
            }

            // ── POST /api/layout/hint ───────────────────────────────────────
            post("/layout/hint") {
                val req = call.receive<LayoutHintRequest>()
                val result =
                    bounded {
                        layoutHintService.applyDrop(
                            script = req.script,
                            elementId = req.elementId,
                            cell = LayoutHintWriter.GridCell(col = req.col, row = req.row),
                        )
                    } ?: return@post call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        LayoutHintResponse(ok = false, error = "Server busy, try again later"),
                    )
                val response =
                    result.fold(
                        onSuccess = { LayoutHintResponse(ok = true, script = it) },
                        onFailure = { LayoutHintResponse(ok = false, error = it.message ?: "layout hint failed") },
                    )
                val status = if (response.ok) HttpStatusCode.OK else HttpStatusCode.UnprocessableEntity
                call.respond(status, response)
            }

            // ── GET /api/themes ─────────────────────────────────────────────
            get("/themes") {
                val themes =
                    dev.kuml.renderer.theme.core.ThemeRegistry
                        .names()
                        .sorted()
                call.respond(ThemesResponse(themes = themes))
            }

            // ── GET /api/examples ───────────────────────────────────────────
            get("/examples") {
                call.respond(ExamplesResponse(examples = Examples.list()))
            }

            // ── GET /api/examples/{name} ────────────────────────────────────
            get("/examples/{name}") {
                val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing name")
                val source = Examples.source(name)
                if (source == null) {
                    call.respond(HttpStatusCode.NotFound, "Example '$name' not found")
                } else {
                    call.respond(HttpStatusCode.OK, source)
                }
            }

            // ── GET /api/health ─────────────────────────────────────────────
            get("/health") {
                call.respond(HealthResponse(status = "ok", version = version))
            }
        }
    }
}

/** Longer artefact keys are ignored (the catalog never produces keys longer than this). */
private const val MAX_ARTEFACT_KEY_LENGTH = 300

private fun RenderResponse.withUiView(view: WebUiView?): RenderResponse =
    if (view == null) {
        this
    } else {
        copy(
            artefacts =
                view.catalog.entries.map {
                    UiArtefactDto(
                        key = it.key,
                        kind = it.kind.name.lowercase(),
                        screenId = UiRendering.sanitize(text = it.screenId, max = 80),
                        screenTitle = it.screenTitle,
                        title = it.title,
                    )
                },
            artefactTotal = view.catalog.total,
            selectedArtefact = view.shown?.key,
            fileSuffix = view.shown?.let { UiRendering.fileSuffix(it.key) },
            duplicateKey = view.catalog.duplicateKey,
            warnings = view.warnings,
        )
    }

/**
 * Evaluates [script] and extracts a UML class-diagram [KumlDiagram].
 *
 * Mirrors the front half of [WebRenderPipeline.render] (sandboxed eval →
 * extract) but throws [IllegalArgumentException] instead of returning a
 * result type — [dev.kuml.web.layout.LayoutHintService.applyDrop] wraps this
 * call in `runCatching`, so any thrown exception (including
 * [dev.kuml.core.script.ScriptSecurityException] from the guard) becomes a
 * `Result.failure` with a caller-facing message.
 *
 * No [dev.kuml.web.render.EngineRegistration.ensure] call is needed here —
 * this path is a pure model transform (parse → rewrite metadata → print),
 * it never touches a layout engine or renderer.
 */
internal fun parseUmlDiagram(
    script: String,
    evaluator: ScriptEvaluator = WebScriptEvaluation.default,
): KumlDiagram =
    when (val extracted = WebScriptEvaluation.extract(evaluator = evaluator, script = script)) {
        is ExtractedDiagram.Uml -> extracted.diagram
        else -> throw IllegalArgumentException("Only UML class diagrams support grid hints (got ${extracted::class.simpleName})")
    }
