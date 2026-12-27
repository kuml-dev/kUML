package dev.kuml.desktop.render

import dev.kuml.render.ExtractedDiagramRenderer

internal object DesktopEngineInit {
    /**
     * Registers layout engines and themes through the shared renderer. Idempotent, thread-safe and cheap: the
     * registries are checked on every call instead of latching a one-shot flag, so a registry that was emptied
     * afterwards (tests that clear `ThemeRegistry`, a plugin reload) is repopulated by the next render rather than
     * leaving every later render stuck on "Theme not found".
     */
    fun ensure() = ExtractedDiagramRenderer.ensureRegistries()
}
