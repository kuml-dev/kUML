package dev.kuml.web.render

import dev.kuml.render.ExtractedDiagramRenderer

/**
 * Idempotent registration of layout engines and themes (delegates to the shared render module).
 *
 * Call [ensure] once at server startup (in [dev.kuml.web.KumlWebServer] module).
 * Safe to call multiple times.
 */
internal object EngineRegistration {
    fun ensure() {
        ExtractedDiagramRenderer.ensureRegistries()
    }
}
