package dev.kuml.render

import dev.kuml.bpmn.constraint.displayWarningLines
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NoteRoom
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.ElementLayoutHintCheck
import dev.kuml.layout.bridge.LayoutSpecFinding
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.SpecLayoutOutcome
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.actAspectFinding
import dev.kuml.layout.bridge.bddAspectFinding
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.erm.ErmRenderPlan
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.normalizeActLayout
import dev.kuml.layout.bridge.stmAspectFinding
import dev.kuml.layout.bridge.ucAspectFinding
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Diagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.Sysml2PackageDiagram
import dev.kuml.sysml2.UcDiagram
import dev.kuml.sysml2.constraint.Sysml2ParChecker
import org.slf4j.LoggerFactory

/** One diagnostic of the preparation, in the order `kuml render` prints them. */
public sealed interface PreparedDiagnostic {
    /** A `layout { }` or element hint finding (`KUML-LAYOUT-*`). */
    public data class Layout(
        val finding: LayoutSpecFinding,
    ) : PreparedDiagnostic

    /** A finished stderr line for diagnostics that are no [LayoutSpecFinding] (`PAR442`). */
    public data class Warning(
        val line: String,
    ) : PreparedDiagnostic
}

/**
 * A diagram that is laid out and ready to be drawn in any format. Produced by [DiagramPreparation.prepare].
 *
 * @property extracted the diagram this was prepared from.
 * @property layoutResult the layout; `null` only for Blueprint/Journey (fixed grid geometry, no layout engine).
 * @property svgOptions padding of the diagram type plus the watermark flag; SVG and PNG use the same ones.
 * @property ibdRelayout SysML 2 IBD only: second layout with room for notes, asked for by the SVG renderer.
 * @property bpmnProcessView BPMN process diagrams only: the flat view the SVG renderer draws.
 * @property ermNotation ERM only: the effective notation (override or the diagram's own).
 * @property diagnostics everything the preparation found, in print order.
 */
public class PreparedDiagram internal constructor(
    public val extracted: ExtractedDiagram,
    public val layoutResult: LayoutResult?,
    public val svgOptions: SvgRenderOptions,
    public val ibdRelayout: ((Map<NodeId, NoteRoom>) -> LayoutResult)?,
    public val bpmnProcessView: KumlDiagram?,
    public val ermNotation: ErmNotation?,
    public val diagnostics: List<PreparedDiagnostic>,
) {
    /** The [PreparedDiagnostic.Layout] entries of [diagnostics]: diagnostics of the `layout { }` block and of element hints. */
    public val layoutFindings: List<LayoutSpecFinding>
        get() = diagnostics.filterIsInstance<PreparedDiagnostic.Layout>().map { it.finding }
}

/**
 * Turns an extracted diagram into a [PreparedDiagram]: layout graph, hints, engine, `layout { }` spec, IBD relayout,
 * padding and diagnostics. `kuml render`, the shared in-memory renderer (web, MCP, Gradle, Markdown, AsciiDoc) and
 * kUML Desktop (preview, image export, simulation) use it, so they draw the same picture and report the same things.
 * It knows nothing about output formats and does not handle UI diagrams.
 */
public object DiagramPreparation {
    private val logger = LoggerFactory.getLogger(DiagramPreparation::class.java)

    private const val ENGINE_ID = "elk.layered"

    private const val PAR_INCLUDE_NO_EFFECT_CODE = 442

    /** Padding of REQ, STM, ACT and Package diagrams (edge labels and frames need more room). */
    private const val WIDE_PADDING_PX = 64f

    /**
     * @param layoutOverride layout engine (`null`/`auto`/`elk`/`grid`); UML only.
     * @param notation ERM notation override (`martin`, `bachman`, `chen`, `idef1x`); `null` keeps the diagram's own.
     * @param blockOnErmErrors `true` refuses ERM diagrams with structural errors; `false` draws them anyway.
     * @param ermLayoutOverride layout engine for ERM diagrams (`null`/`auto` is ELK). Only `kuml render --layout` sets it;
     *   web and MCP ignore their layout override for ERM.
     * @param logDisplayWarnings `true` logs what a BPMN diagram cannot show; `false` for callers that print it themselves
     *   or drop it (`kuml render`, `kuml dump-json`).
     * @throws RenderUnsupportedException for UI diagrams, structural ERM errors (see [blockOnErmErrors]), an unknown ERM
     *   notation or a missing layout engine.
     */
    public fun prepare(
        extracted: ExtractedDiagram,
        layoutOverride: String? = null,
        notation: String? = null,
        watermark: Boolean = false,
        blockOnErmErrors: Boolean = true,
        ermLayoutOverride: String? = null,
        logDisplayWarnings: Boolean = true,
    ): PreparedDiagram {
        ExtractedDiagramRenderer.ensureRegistries()
        return when (extracted) {
            is ExtractedDiagram.Uml -> prepareUml(extracted = extracted, layoutOverride = layoutOverride, watermark = watermark)
            is ExtractedDiagram.C4 -> prepareC4(extracted = extracted, watermark = watermark)
            is ExtractedDiagram.Sysml2 -> prepareSysml2(extracted = extracted, watermark = watermark)
            is ExtractedDiagram.Bpmn ->
                prepareBpmn(extracted = extracted, watermark = watermark, logDisplayWarnings = logDisplayWarnings)
            is ExtractedDiagram.Blueprint ->
                prepared(
                    extracted = extracted,
                    layoutResult = null,
                    watermark = watermark,
                    findings = blueprintFindings(extracted),
                )
            is ExtractedDiagram.Erm ->
                prepareErm(
                    extracted = extracted,
                    notationOverride = notation,
                    watermark = watermark,
                    blockOnErrors = blockOnErmErrors,
                    layoutOverride = ermLayoutOverride,
                )
            is ExtractedDiagram.Ui -> fail(extracted = extracted, message = "UI diagrams are not laid out by this pipeline")
        }
    }

    /** The Blueprint grid is fixed geometry: every option of its `layout { }` block is reported as having no effect. */
    internal fun blueprintFindings(extracted: ExtractedDiagram.Blueprint): List<LayoutSpecFinding> {
        val diagram = extracted.diagram
        return LayoutSpecRunner.noEffectFindings(
            spec = diagram.layout,
            kind = if (diagram is dev.kuml.blueprint.model.JourneyDiagram) SpecDiagramKind.JOURNEY else SpecDiagramKind.BLUEPRINT,
            diagramName = diagram.name,
        )
    }

    private fun prepareUml(
        extracted: ExtractedDiagram.Uml,
        layoutOverride: String?,
        watermark: Boolean,
    ): PreparedDiagram {
        val diagram = extracted.diagram
        // UML-0024: same hints, sizes, engine choice and layout-spec handling as `kuml render`.
        val setup = DiagramLayoutSetup.derive(diagram = diagram, engineOverride = layoutOverride)
        val engine = setup.engine()
        val hintFindings =
            ElementLayoutHintCheck.findings(
                graph = UmlLayoutBridge.toLayoutGraph(diagram = diagram, sizeProvider = setup.sizeProvider),
                engineId = engine.id,
                capabilities = engine.capabilities,
                kind = setup.specKind,
            )
        val outcome = setup.layout(diagram = diagram, engine = engine)
        // STATE: the aspect ratio is measured on the final image; the runner's value would be wrong.
        val specFindings =
            if (diagram.type == DiagramType.STATE) {
                withoutAspectFinding(outcome.findings) +
                    finalImageStmAspect(
                        result = outcome.result,
                        spec = diagram.layout,
                        paddingPx = SvgRenderOptions.DEFAULT.paddingPx,
                    )
            } else {
                outcome.findings
            }
        return prepared(
            extracted = extracted,
            layoutResult = outcome.result,
            watermark = watermark,
            findings = hintFindings + specFindings,
        )
    }

    private fun prepareC4(
        extracted: ExtractedDiagram.C4,
        watermark: Boolean,
    ): PreparedDiagram {
        val diagram = extracted.diagram
        val graph =
            C4LayoutBridge.toLayoutGraph(
                diagram = diagram,
                model = extracted.model,
                sizeProvider = C4ContentSizeProvider(model = extracted.model),
            )
        val engine = engine(extracted = extracted, unavailable = "ELK layout engine not available")
        val hintFindings =
            ElementLayoutHintCheck.findings(
                graph = graph,
                engineId = engine.id,
                capabilities = engine.capabilities,
                kind = SpecDiagramKind.C4,
            )
        val outcome =
            LayoutSpecRunner.layout(
                engine = engine,
                graph = graph,
                hints = C4LayoutBridge.layoutHintsFor(diagram),
                spec = diagram.layout,
                kind = SpecDiagramKind.C4,
                diagramName = diagram.name,
            )
        return prepared(
            extracted = extracted,
            layoutResult = outcome.result,
            watermark = watermark,
            findings = hintFindings + outcome.findings,
        )
    }

    private fun prepareSysml2(
        extracted: ExtractedDiagram.Sysml2,
        watermark: Boolean,
    ): PreparedDiagram {
        val model = extracted.model
        val engine = engine(extracted = extracted, unavailable = "ELK layout engine not available for SysML 2")
        val graph: LayoutGraph
        val hints: LayoutHints
        val spec: LayoutSpec?
        val kind: SpecDiagramKind
        val name: String
        var paddingPx = SvgRenderOptions.DEFAULT.paddingPx
        when (val diagram = extracted.diagram) {
            is BdDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_BDD
                name = diagram.name
            }
            is IbdDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_IBD
                name = diagram.name
            }
            is UcDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_UC
                name = diagram.name
            }
            is ReqDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_REQ
                name = diagram.name
                paddingPx = WIDE_PADDING_PX
            }
            is StmDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_STM
                name = diagram.name
                paddingPx = WIDE_PADDING_PX
            }
            is ActDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_ACT
                name = diagram.name
                paddingPx = WIDE_PADDING_PX
            }
            is SeqDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_SEQ
                name = diagram.name
            }
            is ParDiagram -> {
                graph =
                    Sysml2LayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = Sysml2LayoutBridge.parContentAwareSizeProvider(model),
                    )
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_PAR
                name = diagram.name
            }
            is Sysml2PackageDiagram -> {
                graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                spec = diagram.layout
                kind = SpecDiagramKind.SYSML2_PKG
                name = diagram.name
                paddingPx = WIDE_PADDING_PX
            }
        }
        val outcome =
            LayoutSpecRunner.layout(engine = engine, graph = graph, hints = hints, spec = spec, kind = kind, diagramName = name)
        // PAL wave Y4: second layout with note room, only asked for when a note hint is missed; its findings are dropped
        // (the ones of the first layout stand).
        val relayout: ((Map<NodeId, NoteRoom>) -> LayoutResult)? =
            if (kind == SpecDiagramKind.SYSML2_IBD) {
                { rooms ->
                    LayoutSpecRunner
                        .layout(
                            engine = engine,
                            graph = graph.withNoteRooms(rooms),
                            hints = hints,
                            spec = spec,
                            kind = kind,
                            diagramName = name,
                        ).result
                }
            } else {
                null
            }
        return prepared(
            extracted = extracted,
            layoutResult = outcome.result,
            watermark = watermark,
            paddingPx = paddingPx,
            relayout = relayout,
            diagnostics = sysml2Diagnostics(model = model, diagram = extracted.diagram, outcome = outcome),
        )
    }

    /**
     * The diagnostics of a SysML 2 diagram in print order. BDD, UC, STM and ACT measure `layout.aspectRatio` on the FINAL
     * image instead of the engine canvas the runner sees; ACT adds region overlaps, PAR its include and label warnings.
     */
    private fun sysml2Diagnostics(
        model: Sysml2Model,
        diagram: Sysml2Diagram,
        outcome: SpecLayoutOutcome,
    ): List<PreparedDiagnostic> {
        fun layout(findings: List<LayoutSpecFinding>): List<PreparedDiagnostic> = findings.map { PreparedDiagnostic.Layout(it) }
        val result = outcome.result
        return when (diagram) {
            is BdDiagram -> {
                val target = diagram.layout?.aspectRatio
                if (target == null) {
                    layout(outcome.findings)
                } else {
                    val final =
                        KumlSvgRenderer.bddFinalCanvas(
                            model = model,
                            diagram = diagram,
                            layoutResult = result,
                            paddingPx = SvgRenderOptions.DEFAULT.paddingPx,
                        )
                    layout(
                        withoutAspectFinding(outcome.findings) +
                            listOfNotNull(
                                bddAspectFinding(
                                    canvasWidth = final.width.toDouble(),
                                    canvasHeight = final.height.toDouble(),
                                    target = target,
                                    directionExplicit = diagram.layout?.direction != null,
                                ),
                            ),
                    )
                }
            }
            is UcDiagram -> {
                val target = diagram.layout?.aspectRatio
                if (target == null) {
                    layout(outcome.findings)
                } else {
                    val final =
                        KumlSvgRenderer.ucFinalCanvas(
                            model = model,
                            diagram = diagram,
                            layoutResult = result,
                            paddingPx = SvgRenderOptions.DEFAULT.paddingPx,
                        )
                    layout(
                        withoutAspectFinding(outcome.findings) +
                            listOfNotNull(
                                ucAspectFinding(
                                    canvasWidth = final.width.toDouble(),
                                    canvasHeight = final.height.toDouble(),
                                    target = target,
                                    wrapColumnsExplicit = diagram.layout?.wrapColumns != null,
                                ),
                            ),
                    )
                }
            }
            is StmDiagram ->
                layout(
                    withoutAspectFinding(outcome.findings) +
                        finalImageStmAspect(result = result, spec = diagram.layout, paddingPx = WIDE_PADDING_PX),
                )
            is ActDiagram -> {
                val aspect =
                    diagram.layout?.aspectRatio?.let { target ->
                        val final =
                            KumlSvgRenderer.actFinalCanvas(
                                model = model,
                                diagram = diagram,
                                layoutResult = result,
                                paddingPx = WIDE_PADDING_PX,
                            )
                        actAspectFinding(
                            canvasWidth = final.width.toDouble(),
                            canvasHeight = final.height.toDouble(),
                            target = target,
                            hasNoteColumns = final.hasNotes,
                        )
                    }
                // PAL 2F: a region frame that still overlaps a foreign node after the displacement rounds is reported as
                // KUML-LAYOUT-W006 (the render itself still succeeds). Same normalisation the SVG renderer applies.
                val overlaps =
                    Sysml2LayoutBridge
                        .normalizeActLayout(model = model, diagram = diagram, layoutResult = result)
                        .warnings
                        .filter { it.code == LayoutCodes.REGION_OVERLAP }
                        .map { LayoutSpecFinding(code = it.code, message = it.message) }
                layout(withoutAspectFinding(outcome.findings) + listOfNotNull(aspect) + overlaps)
            }
            is ParDiagram -> {
                // PAR442: include(attributeDef) has no effect in a parametric diagram. `kuml validate` reports it, too.
                val includes =
                    Sysml2ParChecker
                        .check(model = model, diagram = diagram)
                        .filter { it.code == PAR_INCLUDE_NO_EFFECT_CODE }
                        .map { PreparedDiagnostic.Warning("[kuml] WARNING [PAR${it.code}] ${it.message} Hint: ${it.hint}") }
                // PAL 2C-b3: a binding label without a free spot is reported as KUML-LAYOUT-W005.
                val labels =
                    Sysml2LayoutBridge.parLabelWarnings(
                        KumlSvgRenderer.parLabelPlan(model = model, diagram = diagram, layoutResult = result),
                    )
                layout(outcome.findings) + includes + layout(labels)
            }
            is IbdDiagram, is ReqDiagram, is SeqDiagram, is Sysml2PackageDiagram -> layout(outcome.findings)
        }
    }

    /** Nacharbeit 73: state machines measure `layout.aspectRatio` on the final image (engine canvas plus padding). */
    private fun finalImageStmAspect(
        result: LayoutResult,
        spec: LayoutSpec?,
        paddingPx: Float,
    ): List<LayoutSpecFinding> {
        val target = spec?.aspectRatio ?: return emptyList()
        val padding = 2.0 * paddingPx
        return listOfNotNull(
            stmAspectFinding(
                canvasWidth = result.canvas.width + padding,
                canvasHeight = result.canvas.height + padding,
                target = target,
                directionExplicit = spec.direction != null,
            ),
        )
    }

    private fun prepareBpmn(
        extracted: ExtractedDiagram.Bpmn,
        watermark: Boolean,
        logDisplayWarnings: Boolean,
    ): PreparedDiagram {
        val model = extracted.model
        val diagram = extracted.diagram
        // The text is an argument, never the format string: it repeats ids from the model.
        if (logDisplayWarnings) model.displayWarningLines(diagram = diagram).forEach { logger.warn("{}", it) }
        val engine = engine(extracted = extracted, unavailable = "ELK layout engine not available for BPMN rendering")

        fun elkLayout(graph: LayoutGraph): LayoutResult = engine.layout(graph = graph, hints = LayoutHints.DEFAULT)
        var processView: KumlDiagram? = null
        val layoutResult: LayoutResult =
            when (diagram) {
                is ProcessDiagram -> {
                    processView =
                        KumlDiagram(
                            name = diagram.name,
                            type = DiagramType.BPMN_PROCESS,
                            elements = model.renderableElements(diagram),
                        )
                    elkLayout(
                        BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model)),
                    )
                }
                is CollaborationDiagram ->
                    elkLayout(
                        BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model)),
                    )
                // V3.2.2: choreography bypasses ELK with a deterministic grid layout.
                is ChoreographyDiagram -> ChoreographyGridLayout.layout(model = model, diagram = diagram)
                is ConversationDiagram ->
                    elkLayout(
                        BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model)),
                    )
            }
        return prepared(extracted = extracted, layoutResult = layoutResult, watermark = watermark, bpmnProcessView = processView)
    }

    private fun prepareErm(
        extracted: ExtractedDiagram.Erm,
        notationOverride: String?,
        watermark: Boolean,
        blockOnErrors: Boolean,
        layoutOverride: String?,
    ): PreparedDiagram {
        val model = extracted.model
        val diagram = extracted.diagram
        // Callers without a channel for warnings (web, MCP) block on structural errors; the others (like the CLI) report
        // them on stderr themselves and render anyway.
        val errors =
            if (blockOnErrors) {
                ErmConstraintChecker().check(model).filter { it.severity == ViolationSeverity.ERROR }
            } else {
                emptyList()
            }
        if (errors.isNotEmpty()) {
            fail(
                extracted = extracted,
                notation = notationOverride,
                message = errors.joinToString("\n") { "[ERM ERROR] ${it.elementId ?: "model"}: ${it.message}" },
            )
        }
        val override =
            notationOverride?.let {
                try {
                    ErmNotation.valueOf(it.uppercase())
                } catch (e: IllegalArgumentException) {
                    fail(
                        extracted = extracted,
                        notation = notationOverride,
                        message = "Unknown ERM notation: '$notationOverride'. Use martin, bachman, chen, or idef1x.",
                        code = RenderUnsupportedException.CODE_UNKNOWN_NOTATION,
                    )
                }
            }
        val plan = ErmRenderPlan.of(model = model, diagram = diagram, notationOverride = override)
        val engine =
            if (layoutOverride != null && layoutOverride != "auto") {
                LayoutEngineRegistry.get(DiagramLayoutSetup.normaliseEngineId(layoutOverride))
                    ?: error(
                        "Layout engine '$layoutOverride' not found. Available: ${LayoutEngineRegistry.ids().map { it.value }}",
                    )
            } else {
                engine(extracted = extracted, notation = notationOverride, unavailable = "ELK layout engine not available for ERM diagrams")
            }
        val outcome =
            LayoutSpecRunner.layout(
                engine = engine,
                graph = plan.graph,
                hints = plan.hints,
                spec = diagram.layout,
                kind = SpecDiagramKind.ERM,
                diagramName = diagram.name,
            )
        return prepared(
            extracted = extracted,
            layoutResult = outcome.result,
            watermark = watermark,
            ermNotation = plan.notation,
            findings = outcome.findings,
        )
    }

    private fun withoutAspectFinding(findings: List<LayoutSpecFinding>): List<LayoutSpecFinding> =
        findings.filter { it.code != LayoutCodes.ASPECT_UNREACHED }

    private fun prepared(
        extracted: ExtractedDiagram,
        layoutResult: LayoutResult?,
        watermark: Boolean,
        paddingPx: Float = SvgRenderOptions.DEFAULT.paddingPx,
        relayout: ((Map<NodeId, NoteRoom>) -> LayoutResult)? = null,
        bpmnProcessView: KumlDiagram? = null,
        ermNotation: ErmNotation? = null,
        findings: List<LayoutSpecFinding> = emptyList(),
        diagnostics: List<PreparedDiagnostic> = findings.map { PreparedDiagnostic.Layout(it) },
    ): PreparedDiagram =
        PreparedDiagram(
            extracted = extracted,
            layoutResult = layoutResult,
            svgOptions = SvgRenderOptions(paddingPx = paddingPx, watermark = watermark),
            ibdRelayout = relayout,
            bpmnProcessView = bpmnProcessView,
            ermNotation = ermNotation,
            diagnostics = diagnostics,
        )

    private fun engine(
        extracted: ExtractedDiagram,
        unavailable: String,
        notation: String? = null,
    ): KumlLayoutEngine = LayoutEngineRegistry.get(ENGINE_ID) ?: fail(extracted = extracted, notation = notation, message = unavailable)

    private fun fail(
        extracted: ExtractedDiagram,
        message: String,
        notation: String? = null,
        code: String = RenderUnsupportedException.CODE_RENDER_FAILED,
    ): Nothing =
        throw RenderUnsupportedException(
            code = code,
            message = message,
            validFormats = ExtractedDiagramRenderer.supportedFormats(extracted = extracted, notation = notation).map { it.wireName },
        )
}
