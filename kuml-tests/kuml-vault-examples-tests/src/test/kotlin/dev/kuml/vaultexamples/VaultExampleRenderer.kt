package dev.kuml.vaultexamples

import dev.kuml.blueprint.constraint.BlueprintDuplicateIds
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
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
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.UcDiagram
import dev.kuml.sysml2.constraint.ActSeverity
import dev.kuml.sysml2.constraint.Sysml2ActChecker
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

data class RenderResult(
    val svg: String?,
    val latex: String?,
    val error: String?,
    /**
     * ADR-0019 1d-3a: every image of a UI wireframe model as (file-name suffix, svg), in the naming of `kuml render`
     * (`screen`, `screen+variant`, `screen@dialog`). Empty for every other diagram type; [svg] is then the first image.
     */
    val images: List<Pair<String, String>> = emptyList(),
)

object VaultExampleRenderer {
    /** Test hook (PAL wave T): findings of every `LayoutSpecRunner.layout` run inside [collectingFindings]. */
    private var findingSink: MutableList<dev.kuml.layout.bridge.LayoutSpecFinding>? = null

    internal fun recorded(outcome: dev.kuml.layout.bridge.SpecLayoutOutcome): dev.kuml.layout.LayoutResult {
        findingSink?.addAll(outcome.findings)
        return outcome.result
    }

    /** Runs [block] and returns its value with the layout findings of all renders inside it. */
    fun <T> collectingFindings(block: () -> T): Pair<T, List<dev.kuml.layout.bridge.LayoutSpecFinding>> {
        val previous = findingSink
        val mine = mutableListOf<dev.kuml.layout.bridge.LayoutSpecFinding>()
        findingSink = mine
        try {
            return block() to mine.toList()
        } finally {
            findingSink = previous
        }
    }

    /** Lays a SysML 2 diagram out with its `layout { }` block applied, like the CLI pipeline does. */
    private fun sysml2Layout(
        engine: dev.kuml.layout.KumlLayoutEngine,
        model: dev.kuml.sysml2.Sysml2Model,
        diagram: dev.kuml.sysml2.Sysml2Diagram,
        rooms: Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom> = emptyMap(),
        quiet: Boolean = false,
        edgeCenterLabels: Map<dev.kuml.layout.EdgeId, dev.kuml.layout.Size> = emptyMap(),
        reqGraphTweak: ((dev.kuml.layout.LayoutGraph) -> dev.kuml.layout.LayoutGraph)? = null,
    ): dev.kuml.layout.LayoutResult {
        val graph =
            when (diagram) {
                is BdDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                is IbdDiagram ->
                    Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram).withNoteRooms(rooms).let { g ->
                        if (edgeCenterLabels.isEmpty()) {
                            g
                        } else {
                            g.copy(edges = g.edges.map { e -> edgeCenterLabels[e.id]?.let { e.copy(centerLabel = it) } ?: e })
                        }
                    }
                is UcDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                is ReqDiagram ->
                    Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram).withNoteRooms(rooms).let { g ->
                        reqGraphTweak?.invoke(g) ?: g
                    }
                is StmDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram).withNoteRooms(rooms)
                is ActDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                is SeqDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                is ParDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                is dev.kuml.sysml2.Sysml2PackageDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
            }
        val kind =
            when (diagram) {
                is BdDiagram -> SpecDiagramKind.SYSML2_BDD
                is IbdDiagram -> SpecDiagramKind.SYSML2_IBD
                is UcDiagram -> SpecDiagramKind.SYSML2_UC
                is ReqDiagram -> SpecDiagramKind.SYSML2_REQ
                is StmDiagram -> SpecDiagramKind.SYSML2_STM
                is ActDiagram -> SpecDiagramKind.SYSML2_ACT
                is SeqDiagram -> SpecDiagramKind.SYSML2_SEQ
                is ParDiagram -> SpecDiagramKind.SYSML2_PAR
                is dev.kuml.sysml2.Sysml2PackageDiagram -> SpecDiagramKind.SYSML2_PKG
            }
        val outcome =
            LayoutSpecRunner
                .layout(
                    engine = engine,
                    graph = graph,
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind = kind,
                )
        return if (quiet) outcome.result else recorded(outcome)
    }

    private fun umlKind(type: DiagramType): SpecDiagramKind =
        when (type) {
            DiagramType.SEQUENCE -> SpecDiagramKind.UML_SEQUENCE
            DiagramType.TIMING -> SpecDiagramKind.UML_TIMING
            else -> SpecDiagramKind.UML_CLASS
        }

    /** `KUML-LAYOUT-W005` codes the binding-label plan of a parametric script reports (PAL wave 2C-b3); empty for other diagrams. */
    fun parLabelWarningCodes(script: String): List<String> {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return emptyList()
        val extracted =
            DiagramExtractor.extractAny(
                returnValue = success.value.returnValue,
                input = File("inline.kuml.kts"),
            ) as? ExtractedDiagram.Sysml2
                ?: return emptyList()
        val diagram = extracted.diagram as? ParDiagram ?: return emptyList()
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return emptyList()
        val layout = sysml2Layout(engine = engine, model = extracted.model, diagram = diagram)
        val plan = KumlSvgRenderer.parLabelPlan(model = extracted.model, diagram = diagram, layoutResult = layout)
        return Sysml2LayoutBridge.parLabelWarnings(plan).map { it.code }
    }

    /**
     * PAL Welle Y4: the `ABOVE` / `BELOW` notes of an IBD script and how the note room sees them: `eligible` (one anchor that is
     * a top-level part box), `edge-anchor`, `port-anchor`, `nested-anchor` or `multi-anchor`. Empty for other diagrams.
     */
    fun ibdNoteEligibility(script: String): Map<String, String> {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return emptyMap()
        val extracted =
            DiagramExtractor.extractAny(
                returnValue = success.value.returnValue,
                input = File("inline.kuml.kts"),
            ) as? ExtractedDiagram.Sysml2
                ?: return emptyMap()
        val diagram = extracted.diagram as? IbdDiagram ?: return emptyMap()
        val model = extracted.model
        val projection =
            dev.kuml.sysml2.projection
                .sysml2IbdProjection(model = model, diagram = diagram)
        val eligible = Sysml2LayoutBridge.ibdNoteRoomNoteIds(model = model, diagram = diagram)
        val wires =
            (projection.connections.map { it.usage.id } + projection.flows.map { it.usage.id } + projection.bindings.map { it.usage.id })
                .toSet()
        val out = LinkedHashMap<String, String>()
        for (c in model.comments) {
            val side = c.note.placement
            if (side != dev.kuml.core.model.note.NotePlacement.ABOVE && side != dev.kuml.core.model.note.NotePlacement.BELOW) continue
            val targets =
                model.commentLinks
                    .filter { it.link.noteId == c.id }
                    .map { it.link.targetId }
                    .distinct()
            out[c.id] =
                when {
                    targets.size > 1 -> "multi-anchor"
                    c.id in eligible -> "eligible"
                    targets.singleOrNull() in projection.nestedPartPaths -> "nested-anchor"
                    targets.singleOrNull() in wires -> "edge-anchor"
                    else -> "port-anchor"
                }
        }
        return out
    }

    /**
     * PAL Welle Y10 (diagnosis only): renders an IBD script with the note room gate on and the second layout kept
     * (`forceSecond`), but with the rooms of [roomNoteIds] instead of the rooms the renderer asked for. The same layout
     * options as the production pipeline in [render]; `null` for a script that is not an IBD.
     */
    internal fun renderIbdWithRooms(
        script: String,
        roomNoteIds: Set<String>,
        themeName: String = "elegant",
    ): String? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2 ?: return null
        val diagram = extracted.diagram as? IbdDiagram ?: return null
        val model = extracted.model
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
        val theme = ThemeRegistry.get(themeName) ?: ThemeRegistry.get("plain") ?: return null
        return KumlSvgRenderer.toSvg(
            model = model,
            diagram = diagram,
            layoutResult = sysml2Layout(engine = engine, model = model, diagram = diagram),
            theme = theme,
            relayout = {
                val rooms = Sysml2LayoutBridge.ibdNoteRooms(model = model, diagram = diagram, onlyNoteIds = roomNoteIds)
                sysml2Layout(engine = engine, model = model, diagram = diagram, rooms = rooms)
            },
        )
    }

    /**
     * Wave L1b: model, diagram and the raw ELK layout of a BPMN script, laid out like the CLI does (content-aware
     * [BpmnContentSizeProvider], default hints); `null` when the script is no BPMN process or collaboration.
     */
    internal fun bpmnLayoutOf(script: String): Pair<ExtractedDiagram.Bpmn, dev.kuml.layout.LayoutResult>? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Bpmn ?: return null
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
        val provider = BpmnContentSizeProvider(extracted.model)
        val graph =
            when (val diagram = extracted.diagram) {
                is ProcessDiagram ->
                    BpmnLayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram, sizeProvider = provider)
                is CollaborationDiagram ->
                    BpmnLayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram, sizeProvider = provider)
                else -> return null
            }
        return extracted to engine.layout(graph = graph, hints = LayoutHints.DEFAULT)
    }

    /**
     * PAL Welle Y14 (prototype, test only): renders an IBD script through the layout options of [render] (no second layout), with
     * the note [rooms] on nodes and the centre label sizes [edgeCenterLabels] on edges set in the ELK graph; `null` for a script
     * that is not an IBD. With both maps empty the result is the layout of today.
     */
    internal fun renderIbdPrototype(
        script: String,
        rooms: Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom> = emptyMap(),
        edgeCenterLabels: Map<dev.kuml.layout.EdgeId, dev.kuml.layout.Size> = emptyMap(),
        themeName: String = "elegant",
    ): String? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2 ?: return null
        val diagram = extracted.diagram as? IbdDiagram ?: return null
        val model = extracted.model
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
        val theme = ThemeRegistry.get(themeName) ?: ThemeRegistry.get("plain") ?: return null
        return KumlSvgRenderer.toSvg(
            model = model,
            diagram = diagram,
            layoutResult =
                sysml2Layout(
                    engine = engine,
                    model = model,
                    diagram = diagram,
                    rooms = rooms,
                    edgeCenterLabels = edgeCenterLabels,
                ),
            theme = theme,
        )
    }

    /** PAL Welle Y16 (prototype, test only): model and requirement diagram of a script, `null` when it is no requirement diagram. */
    internal fun reqOf(script: String): Pair<dev.kuml.sysml2.Sysml2Model, ReqDiagram>? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2 ?: return null
        val diagram = extracted.diagram as? ReqDiagram ?: return null
        return extracted.model to diagram
    }

    /**
     * PAL Welle Y16 (prototype, test only): renders a requirement diagram script with note [rooms] set on the nodes and an
     * optional [graphTweak] of the layout graph (group note strips), through the same options as [render]; `null` for a
     * script that is no requirement diagram. With empty rooms and no tweak the result is byte for byte [render].
     */
    internal fun renderReqVariant(
        script: String,
        rooms: Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom> = emptyMap(),
        graphTweak: ((dev.kuml.layout.LayoutGraph) -> dev.kuml.layout.LayoutGraph)? = null,
        themeName: String = "elegant",
    ): String? {
        val (model, diagram) = reqOf(script) ?: return null
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
        val theme = ThemeRegistry.get(themeName) ?: ThemeRegistry.get("plain") ?: return null
        return KumlSvgRenderer.toSvg(
            model = model,
            diagram = diagram,
            layoutResult = sysml2Layout(engine = engine, model = model, diagram = diagram, rooms = rooms, reqGraphTweak = graphTweak),
            theme = theme,
        )
    }

    /** PAL Welle Y14 (prototype, test only): model and internal block diagram of a script, `null` when it is no IBD. */
    internal fun ibdOf(script: String): Pair<dev.kuml.sysml2.Sysml2Model, IbdDiagram>? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2 ?: return null
        val diagram = extracted.diagram as? IbdDiagram ?: return null
        return extracted.model to diagram
    }

    /** PAL Welle Y13 (prototype, test only): the extracted SysML 2 model of a script, `null` when it does not evaluate to one. */
    internal fun sysml2ModelOf(script: String): dev.kuml.sysml2.Sysml2Model? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        return (
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2
        )?.model
    }

    /**
     * PAL Welle Y13 (prototype, test only): renders a state machine script with the note [rooms] reserved in the ELK layout,
     * through the same layout options as [render]; `null` for a script that is not a state machine.
     */
    internal fun renderStmWithRooms(
        script: String,
        rooms: Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>,
        themeName: String = "elegant",
    ): String? {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return null
        val extracted =
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
                as? ExtractedDiagram.Sysml2 ?: return null
        val diagram = extracted.diagram as? StmDiagram ?: return null
        val model = extracted.model
        val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
        val theme = ThemeRegistry.get(themeName) ?: ThemeRegistry.get("plain") ?: return null
        return KumlSvgRenderer.toSvg(
            model = model,
            diagram = diagram,
            layoutResult = sysml2Layout(engine = engine, model = model, diagram = diagram, rooms = rooms),
            theme = theme,
            options = SvgRenderOptions(paddingPx = 64f),
        )
    }

    /**
     * Activity checker findings (code, severity) of an activity script (Nacharbeit 121a): every activity diagram of the
     * extracted SysML 2 model is checked; empty for other diagrams and for scripts that fail to evaluate.
     */
    fun actCheckerFindings(script: String): List<Pair<Int, ActSeverity>> {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return emptyList()
        val extracted =
            DiagramExtractor.extractAny(
                returnValue = success.value.returnValue,
                input = File("inline.kuml.kts"),
            ) as? ExtractedDiagram.Sysml2
                ?: return emptyList()
        val diagram = extracted.diagram as? ActDiagram ?: return emptyList()
        return Sysml2ActChecker.check(model = extracted.model, diagram = diagram).map { it.code to it.severity }
    }

    /**
     * Ids used by several Service Blueprint element kinds (`KUML-BP-W002`, Nacharbeit 121d) in a blueprint script; empty for
     * other diagrams and for scripts that fail to evaluate.
     */
    fun blueprintCrossKindIds(script: String): List<String> {
        ensureInit()
        val success = KumlScriptHost.eval(code = script) as? ResultWithDiagnostics.Success ?: return emptyList()
        val extracted =
            DiagramExtractor.extractAny(
                returnValue = success.value.returnValue,
                input = File("inline.kuml.kts"),
            ) as? ExtractedDiagram.Blueprint
                ?: return emptyList()
        return BlueprintDuplicateIds.crossKindIds(extracted.model).map { it.id }
    }

    fun render(
        script: String,
        themeName: String = "elegant",
    ): RenderResult {
        ensureInit()
        return try {
            val evalResult = KumlScriptHost.eval(code = script)
            val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
            if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
                val msg = errors.joinToString("\n") { it.message }
                return RenderResult(svg = null, latex = null, error = msg.ifBlank { "Script-Auswertung fehlgeschlagen" })
            }
            val success =
                evalResult as? ResultWithDiagnostics.Success
                    ?: return RenderResult(svg = null, latex = null, error = "Kein Ergebnis aus dem Script")

            val extracted =
                DiagramExtractor.extractAny(
                    returnValue = success.value.returnValue,
                    input = File("inline.kuml.kts"),
                )

            val theme =
                ThemeRegistry.get(themeName)
                    ?: ThemeRegistry.get("plain")
                    ?: return RenderResult(svg = null, latex = null, error = "Theme nicht gefunden")

            val elkEngine =
                LayoutEngineRegistry.get("elk.layered")
                    ?: return RenderResult(svg = null, latex = null, error = "ELK-Layout-Engine nicht verfügbar")

            val paddingOpts = SvgRenderOptions(paddingPx = 64f)

            when (extracted) {
                is ExtractedDiagram.Uml -> {
                    // Content-aware sizing — without this, all nodes fall back to the
                    // 160×80 default and enum literals (e.g. OrderStatus.CANCELLED) overflow
                    // the box.
                    val sizeProvider = UmlContentSizeProvider(diagram = extracted.diagram)
                    val graph = UmlLayoutBridge.toLayoutGraph(diagram = extracted.diagram, sizeProvider = sizeProvider)
                    val layout =
                        recorded(
                            LayoutSpecRunner
                                .layout(
                                    engine = elkEngine,
                                    graph = graph,
                                    hints = LayoutHints.DEFAULT,
                                    spec = extracted.diagram.layout,
                                    kind = umlKind(extracted.diagram.type),
                                ),
                        )
                    val svg = KumlSvgRenderer.toSvg(diagram = extracted.diagram, layoutResult = layout, theme = theme)
                    val latex =
                        runCatching {
                            KumlLatexRenderer.toLatex(diagram = extracted.diagram, layoutResult = layout)
                        }.getOrNull()
                    RenderResult(svg = svg, latex = latex, error = null)
                }

                is ExtractedDiagram.C4 -> {
                    val sizeProvider = C4ContentSizeProvider(model = extracted.model)
                    val graph =
                        C4LayoutBridge.toLayoutGraph(
                            diagram = extracted.diagram,
                            model = extracted.model,
                            sizeProvider = sizeProvider,
                        )
                    val layout =
                        recorded(
                            LayoutSpecRunner
                                .layout(
                                    engine = elkEngine,
                                    graph = graph,
                                    hints = LayoutHints.DEFAULT,
                                    spec = extracted.diagram.layout,
                                    kind = SpecDiagramKind.C4,
                                ),
                        )
                    val svg =
                        KumlSvgRenderer.toSvg(
                            diagram = extracted.diagram,
                            model = extracted.model,
                            layoutResult = layout,
                            theme = theme,
                        )
                    // C4 LaTeX support added in feature/c4-latex-renderer (not yet on master)
                    RenderResult(svg = svg, latex = null, error = null)
                }

                is ExtractedDiagram.Sysml2 -> {
                    val model = extracted.model
                    val svg =
                        when (val diagram = extracted.diagram) {
                            is BdDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                            is IbdDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                    // PAL Welle Y4: second layout with note room, only when the renderer asks for it.
                                    relayout = { rooms ->
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram, rooms = rooms, quiet = true)
                                    },
                                )
                            is UcDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                            is ReqDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                            is StmDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                    options = paddingOpts,
                                )
                            is ActDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                    options = paddingOpts,
                                )
                            is SeqDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                            is ParDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                            is dev.kuml.sysml2.Sysml2PackageDiagram ->
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult =
                                        sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    theme = theme,
                                )
                        }
                    // SysML2 LaTeX: attempt each overload via runCatching
                    val latex =
                        when (val diagram = extracted.diagram) {
                            is BdDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is IbdDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is UcDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is ReqDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is StmDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is ActDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is SeqDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            is ParDiagram ->
                                runCatching {
                                    KumlLatexRenderer.toLatex(
                                        model = model,
                                        diagram = diagram,
                                        layoutResult =
                                            sysml2Layout(engine = elkEngine, model = model, diagram = diagram),
                                    )
                                }.getOrNull()
                            // Wave 2I-a: package diagrams have no LaTeX rendering yet.
                            is dev.kuml.sysml2.Sysml2PackageDiagram -> null
                        }
                    RenderResult(svg = svg, latex = latex, error = null)
                }

                is ExtractedDiagram.Bpmn -> {
                    val svg =
                        when (val diagram = extracted.diagram) {
                            is ProcessDiagram -> {
                                val process =
                                    extracted.model.processes.firstOrNull { it.id == diagram.processId }
                                // renderableElements() flattens expanded SubProcess
                                // children into the element list — without it the inner
                                // flow-nodes are laid out but silently dropped at render
                                // time (mirrors the CLI RenderPipeline.renderBpmn path).
                                val elements =
                                    process?.renderableElements() ?: emptyList()
                                val kumlDiagram =
                                    KumlDiagram(
                                        name = diagram.name,
                                        type = DiagramType.BPMN_PROCESS,
                                        elements = elements,
                                    )
                                val layout =
                                    elkEngine.layout(
                                        graph = BpmnLayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                        hints = LayoutHints.DEFAULT,
                                    )
                                KumlSvgRenderer.toSvg(diagram = kumlDiagram, layoutResult = layout, theme = theme)
                            }
                            is CollaborationDiagram -> {
                                val layout =
                                    elkEngine.layout(
                                        graph = BpmnLayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                        hints = LayoutHints.DEFAULT,
                                    )
                                KumlSvgRenderer.toSvg(model = extracted.model, diagram = diagram, layoutResult = layout, theme = theme)
                            }
                            is ChoreographyDiagram -> {
                                // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                                val layout = ChoreographyGridLayout.layout(model = extracted.model, diagram = diagram)
                                KumlSvgRenderer.toSvg(model = extracted.model, diagram = diagram, layoutResult = layout, theme = theme)
                            }
                            is ConversationDiagram -> {
                                val layout =
                                    elkEngine.layout(
                                        graph = BpmnLayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                        hints = LayoutHints.DEFAULT,
                                    )
                                KumlSvgRenderer.toSvg(model = extracted.model, diagram = diagram, layoutResult = layout, theme = theme)
                            }
                        }
                    RenderResult(svg = svg, latex = null, error = null)
                }

                // V3.1.24: Blueprint / Journey-Map — no ELK, deterministic grid.
                is ExtractedDiagram.Blueprint -> {
                    val svg = KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram)
                    RenderResult(svg = svg, latex = null, error = null)
                }

                // V3.4.2 — ERM/Martin: laid out via ELK, same shape as UML class diagrams.
                // V3.4.5 — Chen and IDEF1X notations need their own layout bridges: Chen
                // expands attributes/relationships into their own layout nodes (diamonds
                // + ovals), IDEF1X injects synthetic category-circle nodes. Using the
                // generic ErmLayoutBridge for these produces a layout graph that the
                // Chen/IDEF1X SVG renderer can't match up with, rendering an empty
                // diagram (only the outer frame). Mirrors the dispatch in
                // RenderPipeline.renderErm.
                is ExtractedDiagram.Erm -> {
                    // V3.4.x — widened FK-hub spacing (nodeToNode/edgeToEdge/layerToLayer)
                    // so dense entities (e.g. Order/Review with 3 FKs each) don't crowd.
                    // Parity achieved (fix/erm-martin-spacing, 2026-07-11): kuml-cli's
                    // RenderPipeline.renderErm/DumpJsonCommand.ermLayout, kuml-web's
                    // WebRenderPipeline, and kuml-docs/kuml-asciidoc's
                    // AsciidocRenderPipeline all now reference the same
                    // ErmLayoutBridge.WIDENED_SPACING_HINTS constant this vault renderer
                    // uses below, instead of the previously CLI-only-missing tuning.
                    // Re-verified visually: vault-example PNGs for example 39 (all four
                    // notations) match `kuml render` CLI output 1:1.
                    val ermHints = ErmLayoutBridge.WIDENED_SPACING_HINTS
                    val notation = extracted.diagram.notation
                    val graph =
                        when (notation) {
                            ErmNotation.CHEN ->
                                ErmChenLayoutBridge.toChenLayoutGraph(
                                    model = extracted.model,
                                    diagram = extracted.diagram,
                                    sizeProvider = ErmChenSizeProvider(model = extracted.model, diagram = extracted.diagram),
                                )
                            ErmNotation.IDEF1X ->
                                ErmIdef1xLayoutBridge.toLayoutGraph(
                                    model = extracted.model,
                                    diagram = extracted.diagram,
                                    sizeProvider =
                                        ErmContentSizeProvider(
                                            model = extracted.model,
                                            diagram = extracted.diagram,
                                            layoutDirection = ermHints.direction,
                                        ),
                                )
                            else ->
                                ErmLayoutBridge.toLayoutGraph(
                                    model = extracted.model,
                                    diagram = extracted.diagram,
                                    sizeProvider =
                                        ErmContentSizeProvider(
                                            model = extracted.model,
                                            diagram = extracted.diagram,
                                            layoutDirection = ermHints.direction,
                                        ),
                                )
                        }
                    val layout =
                        recorded(
                            LayoutSpecRunner
                                .layout(
                                    engine = elkEngine,
                                    graph = graph,
                                    hints = ermHints,
                                    spec = extracted.diagram.layout,
                                    kind = SpecDiagramKind.ERM,
                                ),
                        )
                    val svg =
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = extracted.diagram,
                            layoutResult = layout,
                            theme = theme,
                        )
                    // Nacharbeit 123: LaTeX only for Martin; other notations have no LaTeX output (latex stays null, not an error).
                    val latex =
                        if (extracted.diagram.notation == ErmNotation.MARTIN) {
                            KumlLatexRenderer.toLatex(model = extracted.model, diagram = extracted.diagram, layoutResult = layout)
                        } else {
                            null
                        }
                    RenderResult(svg = svg, latex = latex, error = null)
                }
                // ADR-0019 1d-3a: one image per screen, variant and dialog; errors of the validator fail the example.
                is ExtractedDiagram.Ui -> {
                    dev.kuml.io.svg.ui.UiRendering
                        .requireRenderable(model = extracted.model)
                    val out =
                        dev.kuml.io.svg.ui.UiRendering
                            .render(model = extracted.model)
                    val images = out.artefacts.map { (it.suffix ?: it.screenId) to it.svg }
                    RenderResult(
                        svg = out.artefacts.first().svg,
                        latex = null,
                        error = null,
                        images =
                            if (images.size >
                                1
                            ) {
                                images
                            } else {
                                emptyList()
                            },
                    )
                }
            }
        } catch (e: Exception) {
            RenderResult(svg = null, latex = null, error = "Render-Exception: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @Volatile private var initialized = false

    /** Explicit initialisation entry-point — safe to call multiple times. */
    fun init() {
        ensureInit()
    }

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            if (LayoutEngineRegistry.ids().isEmpty()) {
                LayoutEngineRegistry.register(GridLayoutEngineProvider())
                LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            }
            if (ThemeRegistry.names().isEmpty()) {
                ThemeRegistry.loadFromClasspath()
            }
            initialized = true
        }
    }
}

/** UML diagram and its layout, exactly as the vault renderer lays it out (for geometry tests). */
internal fun VaultExampleRenderer.umlLayoutOf(script: String): Pair<KumlDiagram, dev.kuml.layout.LayoutResult>? {
    init()
    val result = KumlScriptHost.eval(code = script)
    val success = result as? ResultWithDiagnostics.Success ?: return null
    val extracted = DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
    val diagram = (extracted as? ExtractedDiagram.Uml)?.diagram ?: return null
    val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
    val graph = UmlLayoutBridge.toLayoutGraph(diagram = diagram, sizeProvider = UmlContentSizeProvider(diagram = diagram))
    val layout =
        VaultExampleRenderer.recorded(
            LayoutSpecRunner
                .layout(
                    engine = engine,
                    graph = graph,
                    hints = LayoutHints.DEFAULT,
                    spec = diagram.layout,
                    kind = SpecDiagramKind.UML_CLASS,
                ),
        )
    return diagram to layout
}

/** ERM (Martin) model and its layout, exactly as the vault renderer lays it out (for geometry tests). */
internal fun VaultExampleRenderer.ermLayoutOf(
    script: String,
    notation: ErmNotation = ErmNotation.MARTIN,
): Pair<dev.kuml.erm.model.ErmModel, dev.kuml.layout.LayoutResult>? {
    init()
    val result = KumlScriptHost.eval(code = script)
    val success = result as? ResultWithDiagnostics.Success ?: return null
    val extracted = DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File("inline.kuml.kts"))
    val erm = extracted as? ExtractedDiagram.Erm ?: return null
    if (erm.diagram.notation != notation) return null
    val engine = LayoutEngineRegistry.get("elk.layered") ?: return null
    val hints = ErmLayoutBridge.WIDENED_SPACING_HINTS
    val graph =
        ErmLayoutBridge.toLayoutGraph(
            model = erm.model,
            diagram = erm.diagram,
            sizeProvider = ErmContentSizeProvider(model = erm.model, diagram = erm.diagram, layoutDirection = hints.direction),
        )
    val layout =
        VaultExampleRenderer.recorded(
            LayoutSpecRunner.layout(engine = engine, graph = graph, hints = hints, spec = erm.diagram.layout, kind = SpecDiagramKind.ERM),
        )
    return erm.model to layout
}
