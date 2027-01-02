package dev.kuml.desktop.render

import dev.kuml.desktop.AppState
import dev.kuml.desktop.preview.UiViewState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * All inputs a render actually depends on -- grows HERE when a new input starts affecting the
 * rendered image, rather than as a new [DesktopRenderController.scheduleRender] call site
 * scattered somewhere else in the composable tree (V3.7.4, design review P6: before this, only
 * `state.script` changes triggered a render at all -- a theme or watermark change silently did
 * nothing until the next keystroke, and in [dev.kuml.desktop.AppState.ViewMode.DIAGRAM] mode the
 * editor that owned the only trigger wasn't even composed, so nothing re-rendered ever).
 */
data class RenderInputs(
    val script: String,
    val themeName: String,
    val watermark: Boolean,
    /** Chosen view of a UI wireframe model (catalog key); `null` for the first view. */
    val uiArtefact: String? = null,
    /** Changes when another document is opened, so its view list never shows the old document's entries. */
    val uiDocumentSerial: Int = 0,
)

/** Delay before a newly chosen view of a UI wireframe model is rendered (holding an arrow key skips the rest). */
internal const val UI_VIEW_RENDER_DELAY_MS = 150L

class DesktopRenderController(
    private val state: AppState,
    private val scope: CoroutineScope,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
) {
    private var debounceJob: Deferred<DesktopRenderResult?>? = null

    /**
     * @param delayMs pass `0` for a menu/toggle-driven trigger (theme, watermark, view mode) --
     * the debounce below exists only to avoid re-rendering on every keystroke.
     */
    fun scheduleRender(
        inputs: RenderInputs,
        delayMs: Long = debounceMs,
    ) {
        startRender(inputs = inputs, delayMs = delayMs)
    }

    /**
     * Renders [inputs] immediately (no debounce) and hands back the in-flight job so a caller
     * (the MCP `render` tool) can await the outcome. Same semantics as `scheduleRender(inputs, 0)`:
     * a later [scheduleRender]/[renderNow] cancels this job, which the awaiting caller observes
     * as a cancelled [Deferred]. Yields `null` when the render failed with an unexpected exception
     * (the message is then in [AppState.lastError]).
     */
    fun renderNow(inputs: RenderInputs): Deferred<DesktopRenderResult?> = startRender(inputs = inputs, delayMs = 0)

    private fun startRender(
        inputs: RenderInputs,
        delayMs: Long,
    ): Deferred<DesktopRenderResult?> {
        debounceJob?.cancel()
        val job =
            scope.async {
                if (delayMs > 0) delay(delayMs)
                state.isRendering = true
                try {
                    val result =
                        withContext(Dispatchers.IO) {
                            // Uses the values captured in [inputs], NOT a fresh read of [state] --
                            // state could have changed again between scheduling and this coroutine
                            // actually running, and a render must reflect one consistent snapshot,
                            // never a torn mix of old script + new theme (or vice versa).
                            DesktopRenderPipeline.render(
                                script = inputs.script,
                                themeName = inputs.themeName,
                                watermark = inputs.watermark,
                                uiArtefact = inputs.uiArtefact,
                            )
                        }
                    applyResult(result = result, inputs = inputs)
                    result
                } catch (e: Exception) {
                    // CancellationException NIEMALS verschlucken — bricht Structured Concurrency
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    state.lastError = "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}"
                    null
                } finally {
                    state.isRendering = false
                }
            }
        debounceJob = job
        return job
    }

    private fun applyResult(
        result: DesktopRenderResult,
        inputs: RenderInputs,
    ) {
        when (result) {
            is DesktopRenderResult.Svg -> {
                state.statusNotice = null
                state.lastSvg = result.svg
                // Image and view list always change together; an error keeps both.
                state.uiView =
                    result.ui?.let {
                        UiViewState(info = it, answeredKey = inputs.uiArtefact, documentSerial = inputs.uiDocumentSerial)
                    }
                state.lastError = null
                // V3.x — Live-Simulation: drives Werkzeuge ▸ Simulieren's enabled state
                // and the "not simulatable" status-bar hint (see MainWindow.kt).
                state.lastDiagramSimulatable = result.simulatable
                state.lastDiagramLatexCapable = result.latexCapable
            }
            is DesktopRenderResult.Error -> {
                state.statusNotice = null
                state.lastError = result.message
                state.lastDiagramSimulatable = false
                state.lastDiagramLatexCapable = false
            }
        }
    }

    /** Compatibility overload for existing tests/callers that only vary [state]'s script. */
    fun scheduleRender(
        script: String,
        delayMs: Long = debounceMs,
    ) = scheduleRender(
        inputs =
            RenderInputs(
                script = script,
                themeName = state.theme,
                watermark = state.showWatermark,
                uiArtefact = state.uiWantedKey,
                uiDocumentSerial = state.uiDocumentSerial,
            ),
        delayMs = delayMs,
    )

    fun cancel() {
        debounceJob?.cancel()
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 300L
    }
}
