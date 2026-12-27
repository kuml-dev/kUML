package dev.kuml.render

import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexExportSupport
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.LayoutResult
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2PackageDiagram
import dev.kuml.sysml2.UcDiagram

/** Draws a [PreparedDiagram] in one output format. */
public object DiagramEmitter {
    /**
     * [themeBlueprint] passes [theme] to Blueprint/Journey diagrams; `false` draws them without theme.
     *
     * [options] defaults to the prepared ones; the desktop simulation adds hidden highlight overlays with a copy.
     * Blueprint/Journey diagrams ignore [options] (fixed grid geometry).
     */
    public fun svg(
        prepared: PreparedDiagram,
        theme: KumlTheme,
        themeBlueprint: Boolean = false,
        options: SvgRenderOptions = prepared.svgOptions,
    ): String =
        when (val extracted = prepared.extracted) {
            is ExtractedDiagram.Uml ->
                KumlSvgRenderer.toSvg(
                    diagram = extracted.diagram,
                    layoutResult = prepared.layout(),
                    theme = theme,
                    options = options,
                )
            is ExtractedDiagram.C4 ->
                KumlSvgRenderer.toSvg(
                    diagram = extracted.diagram,
                    model = extracted.model,
                    layoutResult = prepared.layout(),
                    theme = theme,
                    options = options,
                )
            is ExtractedDiagram.Sysml2 -> sysml2Svg(prepared = prepared, extracted = extracted, theme = theme, options = options)
            is ExtractedDiagram.Bpmn -> bpmnSvg(prepared = prepared, extracted = extracted, theme = theme, options = options)
            // Fixed grid geometry: no options (and so no watermark); the theme only on request, the CLI draws without.
            is ExtractedDiagram.Blueprint ->
                if (themeBlueprint) {
                    KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram, theme = theme)
                } else {
                    KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram)
                }
            is ExtractedDiagram.Erm ->
                KumlSvgRenderer.toSvg(
                    model = extracted.model,
                    diagram = extracted.diagram,
                    layoutResult = prepared.layout(),
                    theme = theme,
                    options = options,
                    notation = requireNotNull(prepared.ermNotation),
                )
            is ExtractedDiagram.Ui -> error("UI diagrams are not prepared")
        }

    /** PNG is always rasterised from [svg], so options, padding and watermark cannot get lost. */
    public fun png(
        prepared: PreparedDiagram,
        theme: KumlTheme,
        widthPx: Int,
        themeBlueprint: Boolean = false,
    ): ByteArray =
        KumlPngRenderer.toPng(
            svg = svg(prepared = prepared, theme = theme, themeBlueprint = themeBlueprint),
            options = PngRenderOptions(widthPx = widthPx),
        )

    /** LaTeX/TikZ of [prepared]; BPMN and Blueprint go through [layoutFreeLatex]. */
    public fun latex(
        prepared: PreparedDiagram,
        options: LatexRenderOptions,
    ): String =
        when (val extracted = prepared.extracted) {
            is ExtractedDiagram.Uml ->
                KumlLatexRenderer.toLatex(diagram = extracted.diagram, layoutResult = prepared.layout(), options = options)
            is ExtractedDiagram.C4 ->
                KumlLatexRenderer.toLatex(
                    diagram = extracted.diagram,
                    model = extracted.model,
                    layoutResult = prepared.layout(),
                    options = options,
                )
            is ExtractedDiagram.Sysml2 -> sysml2Latex(prepared = prepared, extracted = extracted, options = options)
            is ExtractedDiagram.Erm ->
                KumlLatexRenderer.toLatex(
                    model = extracted.model,
                    diagram = extracted.diagram,
                    layoutResult = prepared.layout(),
                    notation = requireNotNull(prepared.ermNotation),
                    options = options,
                )
            is ExtractedDiagram.Bpmn, is ExtractedDiagram.Blueprint -> layoutFreeLatex(extracted = extracted, options = options)
            is ExtractedDiagram.Ui -> error("UI diagrams have no LaTeX output")
        }

    /** BPMN and Blueprint LaTeX has its own placement and needs no layout engine (like the CLI). */
    public fun layoutFreeLatex(
        extracted: ExtractedDiagram,
        options: LatexRenderOptions,
    ): String =
        when (extracted) {
            is ExtractedDiagram.Blueprint ->
                KumlLatexRenderer.toLatex(model = extracted.model, diagram = extracted.diagram, options = options)
            is ExtractedDiagram.Bpmn ->
                when (val diagram = extracted.diagram) {
                    is ProcessDiagram -> KumlLatexRenderer.toLatex(model = extracted.model, diagram = diagram, options = options)
                    is CollaborationDiagram -> KumlLatexRenderer.toLatex(model = extracted.model, diagram = diagram, options = options)
                    is ChoreographyDiagram, is ConversationDiagram ->
                        error(LatexExportSupport.bpmnReason(diagram) ?: "BPMN diagram has no LaTeX output")
                }
            else -> error("Only BPMN and Blueprint have layout-free LaTeX output")
        }

    private fun PreparedDiagram.layout(): LayoutResult = requireNotNull(layoutResult) { "Diagram was prepared without a layout" }

    private fun sysml2Svg(
        prepared: PreparedDiagram,
        extracted: ExtractedDiagram.Sysml2,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val model = extracted.model
        val layout = prepared.layout()
        return when (val d = extracted.diagram) {
            is BdDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is IbdDiagram ->
                KumlSvgRenderer.toSvg(
                    model = model,
                    diagram = d,
                    layoutResult = layout,
                    theme = theme,
                    options = options,
                    relayout = prepared.ibdRelayout,
                )
            is UcDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is ReqDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is StmDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is ActDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is SeqDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is ParDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is Sysml2PackageDiagram ->
                KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
        }
    }

    private fun sysml2Latex(
        prepared: PreparedDiagram,
        extracted: ExtractedDiagram.Sysml2,
        options: LatexRenderOptions,
    ): String {
        val model = extracted.model
        val layout = prepared.layout()
        return when (val d = extracted.diagram) {
            is BdDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is IbdDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is UcDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is ReqDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is StmDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is ActDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is SeqDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            is ParDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = d, layoutResult = layout, options = options)
            // Refused before by the format guard of ExtractedDiagramRenderer.
            is Sysml2PackageDiagram -> error(KumlLatexRenderer.PACKAGE_DIAGRAM_UNSUPPORTED)
        }
    }

    private fun bpmnSvg(
        prepared: PreparedDiagram,
        extracted: ExtractedDiagram.Bpmn,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val model = extracted.model
        val layout = prepared.layout()
        return when (val d = extracted.diagram) {
            is ProcessDiagram ->
                KumlSvgRenderer.toSvg(
                    diagram = requireNotNull(prepared.bpmnProcessView),
                    layoutResult = layout,
                    theme = theme,
                    options = options,
                )
            is CollaborationDiagram ->
                KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is ChoreographyDiagram ->
                KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
            is ConversationDiagram ->
                KumlSvgRenderer.toSvg(model = model, diagram = d, layoutResult = layout, theme = theme, options = options)
        }
    }
}
