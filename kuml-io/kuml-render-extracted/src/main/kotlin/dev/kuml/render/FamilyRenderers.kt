package dev.kuml.render

import dev.kuml.bpmn.constraint.displayWarningLines
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexExportSupport
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.erm.ErmChenLayoutBridge
import dev.kuml.layout.bridge.erm.ErmChenSizeProvider
import dev.kuml.layout.bridge.erm.ErmContentSizeProvider
import dev.kuml.layout.bridge.erm.ErmIdef1xLayoutBridge
import dev.kuml.layout.bridge.erm.ErmLayoutBridge
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.UcDiagram
import org.slf4j.LoggerFactory

// Moved from the web pipeline (wave B2). Internal intermediate result; mapped to the public RenderOutput by ExtractedDiagramRenderer.
internal sealed class Res {
    data class Svg(
        val svg: String,
        val layoutResult: LayoutResult? = null,
    ) : Res()

    class Png(
        val pngBytes: ByteArray,
    ) : Res()

    data class Latex(
        val tex: String,
    ) : Res()

    data class Error(
        val message: String,
    ) : Res()
}

internal object FamilyRenderers {
    private val logger = LoggerFactory.getLogger(FamilyRenderers::class.java)

    fun renderUml(
        extracted: ExtractedDiagram.Uml,
        format: String,
        theme: KumlTheme,
        layoutOverride: String?,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res {
        val diagram = extracted.diagram
        // UML-0024: same hints, sizes, engine choice and layout-spec handling as `kuml render`.
        val setup = DiagramLayoutSetup.derive(diagram = diagram, engineOverride = layoutOverride)
        val layoutResult: LayoutResult = setup.layout(diagram = diagram).result
        return when (format) {
            "svg" -> {
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    layoutResult = layoutResult,
                )
            }
            "png" -> {
                val bytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = widthPx),
                    )
                Res.Png(pngBytes = bytes)
            }
            "latex" -> {
                val tex =
                    KumlLatexRenderer.toLatex(
                        diagram = diagram,
                        layoutResult = layoutResult,
                        options = LatexRenderOptions(standalone = standaloneTex),
                    )
                Res.Latex(tex = tex)
            }
            else -> Res.Error("Unsupported format: $format. Use 'svg', 'png', or 'latex'.")
        }
    }

    fun renderC4(
        extracted: ExtractedDiagram.C4,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res {
        val diagram = extracted.diagram
        val model = extracted.model
        val sizeProvider = C4ContentSizeProvider(model = model)
        val layoutGraph = C4LayoutBridge.toLayoutGraph(diagram = diagram, model = model, sizeProvider = sizeProvider)
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return Res.Error("ELK layout engine not available")
        val layoutResult: LayoutResult = engine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
        return when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            diagram = diagram,
                            model = model,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" -> {
                val bytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = widthPx),
                    )
                Res.Png(pngBytes = bytes)
            }
            "latex" -> {
                val tex =
                    KumlLatexRenderer.toLatex(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        options = LatexRenderOptions(standalone = standaloneTex),
                    )
                Res.Latex(tex = tex)
            }
            else -> Res.Error("Unsupported format: $format. Use 'svg', 'png', or 'latex'.")
        }
    }

    fun renderSysml2(
        extracted: ExtractedDiagram.Sysml2,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res {
        val model = extracted.model
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return Res.Error("ELK layout engine not available for SysML 2")
        return when (val diagram = extracted.diagram) {
            is BdDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Bdd(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is IbdDiagram -> {
                val ibdGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val ibdHints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                val layoutResult = engine.layout(graph = ibdGraph, hints = ibdHints)
                renderSysml2Ibd(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    relayout = { rooms -> engine.layout(graph = ibdGraph.withNoteRooms(rooms), hints = ibdHints) },
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is UcDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Uc(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ReqDiagram -> {
                // V2.0.8+: same wider-spacing fix as CLI RenderPipeline — see
                // RenderPipeline.kt ReqDiagram block for the full rationale.
                val reqHints =
                    LayoutHints.DEFAULT.copy(
                        spacing =
                            LayoutHints.DEFAULT.spacing.copy(
                                nodeToNode = 80f,
                                edgeToEdge = 20f,
                                layerToLayer = 100f,
                            ),
                    )
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = reqHints,
                    )
                renderSysml2Req(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is StmDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Stm(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ActDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Act(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is SeqDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Seq(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ParDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Par(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is dev.kuml.sysml2.Sysml2PackageDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                when (format) {
                    "svg" ->
                        Res.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "png" ->
                        Res.Png(
                            pngBytes =
                                KumlPngRenderer.toPng(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = PngRenderOptions(widthPx = widthPx),
                                ),
                        )
                    "latex" -> Res.Error(KumlLatexRenderer.PACKAGE_DIAGRAM_UNSUPPORTED)
                    else -> Res.Error("Unsupported format: $format")
                }
            }
        }
    }

    fun renderSysml2Bdd(
        model: Sysml2Model,
        diagram: BdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Ibd(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        relayout: ((Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult)? = null,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                            relayout = relayout,
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                            ibdRelayout = relayout,
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Uc(
        model: Sysml2Model,
        diagram: UcDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Req(
        model: Sysml2Model,
        diagram: ReqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Stm(
        model: Sysml2Model,
        diagram: StmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Act(
        model: Sysml2Model,
        diagram: ActDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Seq(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    fun renderSysml2Par(
        model: Sysml2Model,
        diagram: ParDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): Res =
        when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                )
            "png" ->
                Res.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                )
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format: $format")
        }

    /**
     * BPMN render branch for the web render pipeline (V3.1.6).
     *
     * Supports SVG, PNG and LaTeX output for [ProcessDiagram] and [CollaborationDiagram]; LaTeX is refused for
     * choreography and conversation diagrams. Returns a generic unsupported-format error for other format values.
     */
    fun renderBpmn(
        extracted: ExtractedDiagram.Bpmn,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        watermark: Boolean = false,
        standaloneTex: Boolean = false,
    ): Res {
        val model = extracted.model
        val bpmnDiagram = extracted.diagram
        // Nacharbeit 128: LaTeX needs no layout (like the CLI); choreography and conversation diagrams have no LaTeX output.
        if (format == "latex") {
            val options = LatexRenderOptions(standalone = standaloneTex)
            val tex =
                when (bpmnDiagram) {
                    is ProcessDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = options)
                    is CollaborationDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = options)
                    else ->
                        return Res.Error(
                            LatexExportSupport.bpmnReason(bpmnDiagram) ?: "BPMN diagram has no LaTeX output",
                        )
                }
            return Res.Latex(tex = tex)
        }
        // The text is an argument, never the format string: it repeats ids from the model.
        model.displayWarningLines(diagram = bpmnDiagram).forEach { logger.warn("{}", it) }
        val bpmnEngine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return Res.Error("ELK layout engine not available for BPMN rendering")
        return when (bpmnDiagram) {
            is ProcessDiagram -> {
                val elements: List<dev.kuml.core.model.KumlElement> =
                    model.renderableElements(bpmnDiagram)
                val kumlDiagram =
                    KumlDiagram(
                        name = bpmnDiagram.name,
                        type = DiagramType.BPMN_PROCESS,
                        elements = elements,
                    )
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        Res.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    diagram = kumlDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "png" -> {
                        val pngBytes =
                            KumlPngRenderer.toPng(
                                diagram = kumlDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = PngRenderOptions(widthPx = widthPx),
                            )
                        Res.Png(pngBytes = pngBytes)
                    }
                    else -> Res.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is CollaborationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        Res.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        Res.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                        )
                    }
                    else -> Res.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is ChoreographyDiagram -> {
                // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                val layoutResult: LayoutResult = ChoreographyGridLayout.layout(model = model, diagram = bpmnDiagram)
                when (format) {
                    "svg" ->
                        Res.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        Res.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                        )
                    }
                    else -> Res.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is ConversationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        Res.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        Res.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                        )
                    }
                    else -> Res.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
        }
    }

    /**
     * Blueprint / Journey-Map render branch (V3.1.24).
     * No ELK — deterministic grid geometry.
     */
    fun renderBlueprint(
        extracted: ExtractedDiagram.Blueprint,
        format: String,
        widthPx: Int,
        standaloneTex: Boolean = false,
    ): Res {
        val model = extracted.model
        val diagram = extracted.diagram
        return when (format) {
            "svg" -> Res.Svg(svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram))
            // Nacharbeit 128: layout-free, no theme and no watermark, exactly like the CLI.
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            "png" -> {
                val svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram)
                Res.Png(
                    pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                )
            }
            else -> Res.Error("Unsupported format for Blueprint: $format (supported: svg, png, latex)")
        }
    }

    /**
     * ERM render branch for the web render pipeline.
     *
     * Mirrors [dev.kuml.cli.RenderPipeline]'s `renderErm` — ELK layout via
     * the notation-specific [ErmLayoutBridge]/[ErmChenLayoutBridge]/
     * [ErmIdef1xLayoutBridge], then [KumlSvgRenderer.toSvg] for SVG/PNG.
     *
     * Unlike the CLI (which prints violations to stderr and always renders),
     * this web branch blocks the render on ERROR-severity constraint
     * violations and returns them as a [Res.Error] — an HTTP API
     * has no stderr to surface warnings to, so a hard error on structural
     * violations is the cleaner contract. WARNING-severity violations are
     * ignored, matching the CLI's non-blocking treatment of them.
     *
     * [notationOverride] is the raw `notation` request field (`martin`,
     * `bachman`, `chen`, or `idef1x`, case-insensitive); `null` means "use
     * the notation declared in the DSL script" (`diagram.notation`).
     */
    fun renderErm(
        extracted: ExtractedDiagram.Erm,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        notationOverride: String? = null,
        watermark: Boolean = false,
        standaloneTex: Boolean = false,
    ): Res {
        val model = extracted.model
        val diagram = extracted.diagram

        val violations = ErmConstraintChecker().check(model)
        val errors = violations.filter { it.severity == ViolationSeverity.ERROR }
        if (errors.isNotEmpty()) {
            val msg = errors.joinToString("\n") { "[ERM ERROR] ${it.elementId ?: "model"}: ${it.message}" }
            return Res.Error(msg)
        }

        val notation =
            try {
                notationOverride?.let { ErmNotation.valueOf(it.uppercase()) } ?: diagram.notation
            } catch (e: IllegalArgumentException) {
                return Res.Error(
                    "Unknown ERM notation: '$notationOverride'. Use martin, bachman, chen, or idef1x.",
                )
            }

        // Nacharbeit 128: refuse unsupported notations (Chen) before any layout work, using the effective notation.
        if (format == "latex") {
            LatexExportSupport.ermReason(notation)?.let { return Res.Error(it) }
        }

        // V3.4.x — shared spacing constant (see ErmLayoutBridge.WIDENED_SPACING_HINTS's
        // KDoc); keeps the kuml.dev playground's rendering in sync with the CLI's.
        val hints = ErmLayoutBridge.WIDENED_SPACING_HINTS
        val graph =
            when (notation) {
                ErmNotation.CHEN ->
                    ErmChenLayoutBridge.toChenLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmChenSizeProvider(model = model, diagram = diagram),
                    )
                ErmNotation.IDEF1X ->
                    ErmIdef1xLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmContentSizeProvider(model = model, diagram = diagram, layoutDirection = hints.direction),
                    )
                else ->
                    ErmLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmContentSizeProvider(model = model, diagram = diagram, layoutDirection = hints.direction),
                    )
            }
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return Res.Error("ELK layout engine not available for ERM diagrams")
        val layout: LayoutResult = engine.layout(graph = graph, hints = hints)

        return when (format) {
            "svg" ->
                Res.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                            notation = notation,
                        ),
                )
            "png" -> {
                val svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layout, theme = theme, notation = notation)
                Res.Png(
                    pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                )
            }
            "latex" ->
                Res.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layout,
                            notation = notation,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                )
            else -> Res.Error("Unsupported format for ERM: $format (supported: svg, png, latex)")
        }
    }
}
