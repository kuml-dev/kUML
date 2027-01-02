package dev.kuml.desktop.render

import dev.kuml.io.svg.ui.UiCatalog
import dev.kuml.io.svg.ui.UiRendering

/** The views of a rendered UI wireframe model: what can be chosen, what the image shows and its layout hints. */
data class UiViewInfo(
    val catalog: UiCatalog,
    val shownKey: String?,
    val warnings: List<String>,
) {
    /** Part of the export file name for the shown image; `null` for a model with only one view. */
    val fileSuffix: String? get() = shownKey?.takeIf { catalog.total > 1 }?.let { UiRendering.fileSuffix(it) }
}

sealed class DesktopRenderResult {
    data class Svg(
        val svg: String,
        // V3.x — Live-Simulation: whether this diagram type (UML STATE, SysML-2 STM) can be
        // simulated. Defaults to false so every pre-existing caller/`is Svg ->` destructuring
        // in this codebase stays source-compatible.
        val simulatable: Boolean = false,
        // Whether the LaTeX export can handle this diagram (see isLatexCapable). Defaults to false for the
        // same source-compatibility reason as [simulatable]; the UI cannot derive the family from the SVG.
        val latexCapable: Boolean = false,
        /** Non-fatal note diagnostics (`[KUML-NOTE-W001] ...`); the diagram is still drawn. */
        val warnings: List<String> = emptyList(),
        /** Set for a UI wireframe model only. */
        val ui: UiViewInfo? = null,
    ) : DesktopRenderResult()

    data class Error(
        val message: String,
    ) : DesktopRenderResult()
}
