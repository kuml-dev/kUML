package dev.kuml.cli

import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.diagnostics.ScriptProblemCode
import dev.kuml.core.script.diagnostics.ScriptProblems
import dev.kuml.erm.model.ErmNotation
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.CompoundLayerScope
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.ElementLayoutHintCheck
import dev.kuml.layout.bridge.LayerPinCheck
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.SpecDiagramKinds
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.erm.ErmChenLayoutBridge
import dev.kuml.layout.bridge.erm.ErmChenSizeProvider
import dev.kuml.layout.bridge.erm.ErmContentSizeProvider
import dev.kuml.layout.bridge.erm.ErmIdef1xLayoutBridge
import dev.kuml.layout.bridge.erm.ErmLayoutBridge
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics

/** One validation finding with the position and the anchor it is about (PAL wave 2B-b). */
public data class Finding(
    val code: String,
    val severity: Severity,
    val line: Int?,
    val column: Int?,
    val diagramId: String?,
    val anchorId: String?,
    val anchorName: String?,
    val message: String,
) {
    /** `Zeile L, Spalte C: [code] message [Anker: Name (id)]`, positions and anchor only when known. */
    public fun format(): String {
        val pos =
            when {
                line != null && column != null -> "Zeile $line, Spalte $column: "
                line != null -> "Zeile $line: "
                else -> ""
            }
        return pos + text()
    }

    /** `[code] message [Anker: Name (id)]` without the position (front ends that show line and column apart from the text). */
    public fun text(): String {
        val anchor =
            when {
                anchorId == null -> ""
                anchorName != null -> " [Anker: $anchorName ($anchorId)]"
                else -> " [Anker: $anchorId]"
            }
        return "[$code] $message$anchor"
    }
}

/** Severity of a [Finding]. */
public enum class Severity { ERROR, WARNING }

/**
 * The one validation entry point shared by `kuml validate` and the desktop app (PAL wave 2B-b): script problems with
 * line and column, note findings, and the static check of the `layout { }` block. Both front ends call it and format
 * the same list, so a script is reported identically everywhere.
 *
 * Model-level checks that need a particular diagram family (OCL, structural, ERM, STM, ...) stay in `ValidateCommand`.
 *
 * Messages name ids, diagram names and limits, never note bodies.
 */
public object ValidationService {
    private val anchorInMessage = Regex("""(?:Anker unbekannt: |note not drawn: \S{1,200}, anchor )(\S{1,200})""")

    /** Validates [script] (the source text); [fileName] only shapes messages. Never throws for script errors. */
    public fun validate(
        script: String,
        fileName: String = "script.kuml.kts",
    ): List<Finding> =
        validateEvaluated(result = KumlScriptHost.eval(code = script, fileName = fileName), source = script, fileName = fileName)

    /** Like [validate], for a script the caller has evaluated already (no second compilation). */
    public fun validateEvaluated(
        result: ResultWithDiagnostics<kotlin.script.experimental.api.EvaluationResult>,
        source: String,
        fileName: String = "script.kuml.kts",
    ): List<Finding> {
        val problems = ScriptProblems.describe(result = result, source = source, scriptFileName = fileName)
        if (problems.isNotEmpty()) {
            return problems.map {
                Finding(
                    code = scriptCode(it.code),
                    severity = Severity.ERROR,
                    line = it.line,
                    column = it.column,
                    diagramId = null,
                    anchorId = null,
                    anchorName = null,
                    message = it.message + (it.hint?.let { h -> " Hint: $h" } ?: ""),
                )
            }
        }
        val success =
            result as? ResultWithDiagnostics.Success
                ?: return listOf(error(code = "KUML-SCRIPT-E000", message = "Script evaluation produced no result"))
        val extracted =
            try {
                DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File(fileName))
            } catch (e: Exception) {
                val detail =
                    e.message
                        ?.lines()
                        ?.firstOrNull()
                        ?.take(300) ?: "No renderable diagram"
                return listOf(error(code = "KUML-SCRIPT-E005", message = detail))
            }
        return findingsOf(extracted)
    }

    /** Findings of an already extracted diagram: notes first, then the layout block. */
    public fun findingsOf(extracted: ExtractedDiagram): List<Finding> {
        // A UI wireframe model has no notes, no LayoutSpec and no layout graph; its checks are the
        // UI rules, reported by `kuml validate` (UiValidation), not by this service (ADR-0019 1d-2).
        if (extracted is ExtractedDiagram.Ui) return emptyList()
        val diagramId = diagramNameOf(extracted)
        val notes =
            NoteChecks.of(extracted = extracted).map { f ->
                val anchor = anchorInMessage.find(f.message)?.groupValues?.get(1)
                Finding(
                    code = f.code,
                    severity = if (f.isError) Severity.ERROR else Severity.WARNING,
                    line = f.sourceLine,
                    column = null,
                    diagramId = diagramId,
                    anchorId = anchor,
                    anchorName = anchor?.let { nameOfAnchor(e = extracted, id = it) },
                    message = f.message,
                )
            }
        val graph = layoutGraphOf(extracted)
        val layout =
            layoutOf(extracted).let { (kind, spec) ->
                LayoutSpecRunner
                    .validate(
                        kind = kind,
                        spec = spec,
                        knownIds = layoutNodeIds(e = extracted, graph = graph),
                        diagramName = diagramId,
                        edgeDegrees = graph?.let { LayerPinCheck.edgeDegrees(it) },
                        compoundMembers = graph?.let { LayoutSpecRunner.hasCompoundMembers(it) } ?: false,
                        scope = graph?.let { CompoundLayerScope.of(it) },
                    ).map {
                        Finding(
                            code = it.code,
                            severity = if (it.isError) Severity.ERROR else Severity.WARNING,
                            line = null,
                            column = null,
                            diagramId = diagramId,
                            anchorId = null,
                            anchorName = null,
                            message = it.message,
                        )
                    }
            }
        val elementHints = elementHintsOf(extracted = extracted, graph = graph, diagramId = diagramId)
        return notes + layout + elementHints + structuralOf(extracted = extracted, diagramId = diagramId)
    }

    /**
     * Element layout hints the diagram's own engine ignores (UML-0021, `KUML-LAYOUT-W015`). `validate` has no
     * `--layout`, so the engine is the one named by the diagram. An unknown engine yields no warning.
     */
    private fun elementHintsOf(
        extracted: ExtractedDiagram,
        graph: LayoutGraph?,
        diagramId: String?,
    ): List<Finding> {
        if (graph == null || graph.nodes.none { ElementLayoutHintCheck.hasElementHints(it.hints) }) return emptyList()
        return runCatching {
            RenderPipeline.ensureEnginesRegistered()
            val (engine, kind) =
                when (extracted) {
                    is ExtractedDiagram.Uml ->
                        DiagramLayoutSetup.derive(diagram = extracted.diagram).let { it.engine() to it.specKind }
                    is ExtractedDiagram.C4 ->
                        checkNotNull(LayoutEngineRegistry.get(LayoutEngineId("elk.layered"))) to SpecDiagramKind.C4
                    else -> return emptyList()
                }
            ElementLayoutHintCheck
                .findings(graph = graph, engineId = engine.id, capabilities = engine.capabilities, kind = kind)
                .map {
                    Finding(
                        code = it.code,
                        severity = Severity.WARNING,
                        line = null,
                        column = null,
                        diagramId = diagramId,
                        anchorId = null,
                        anchorName = null,
                        message = it.message,
                    )
                }
        }.getOrDefault(emptyList())
    }

    /**
     * Parametric (`PAR437`..`PAR443`) and internal-block (`IBD501`) structure findings, so the desktop sees what
     * `kuml validate` reports (PAL wave 2C-b3). Messages carry the checker's hint; ids and limits only, no note text.
     */
    private fun structuralOf(
        extracted: ExtractedDiagram,
        diagramId: String?,
    ): List<Finding> {
        val ex = extracted as? ExtractedDiagram.Sysml2 ?: return emptyList()

        fun finding(
            code: String,
            error: Boolean,
            elementId: String,
            message: String,
            hint: String,
        ) = Finding(
            code = code,
            severity = if (error) Severity.ERROR else Severity.WARNING,
            line = null,
            column = null,
            diagramId = diagramId,
            anchorId = elementId,
            anchorName = nameOfAnchor(e = extracted, id = elementId),
            message = "$message Hint: $hint",
        )
        return when (val d = ex.diagram) {
            is dev.kuml.sysml2.ParDiagram ->
                dev.kuml.sysml2.constraint.Sysml2ParChecker.check(model = ex.model, diagram = d).map {
                    finding(
                        code = "PAR${it.code}",
                        error = it.severity == dev.kuml.sysml2.constraint.ParSeverity.Error,
                        elementId = it.elementId,
                        message = it.message,
                        hint = it.hint,
                    )
                }
            is dev.kuml.sysml2.Sysml2PackageDiagram ->
                dev.kuml.sysml2.constraint.Sysml2PackageChecker.check(model = ex.model, diagram = d).map {
                    finding(
                        code = it.code,
                        error = it.severity == dev.kuml.sysml2.constraint.PackageSeverity.Error,
                        elementId = it.elementId,
                        message = it.message,
                        hint = it.hint,
                    )
                }
            is dev.kuml.sysml2.BdDiagram ->
                dev.kuml.sysml2.constraint.Sysml2AnalysisChecker.check(model = ex.model, diagram = d).map {
                    finding(code = it.code, error = true, elementId = it.elementId, message = it.message, hint = it.hint)
                }
            is dev.kuml.sysml2.IbdDiagram ->
                dev.kuml.sysml2.constraint.Sysml2IbdChecker.check(model = ex.model, diagram = d).map {
                    finding(
                        code = "IBD${it.code}",
                        error = it.severity == dev.kuml.sysml2.constraint.IbdSeverity.Error,
                        elementId = it.elementId,
                        message = it.message,
                        hint = it.hint,
                    )
                }
            else -> emptyList()
        }
    }

    private fun error(
        code: String,
        message: String,
    ) = Finding(
        code = code,
        severity = Severity.ERROR,
        line = null,
        column = null,
        diagramId = null,
        anchorId = null,
        anchorName = null,
        message = message,
    )

    private fun scriptCode(code: ScriptProblemCode): String =
        when (code) {
            ScriptProblemCode.DSL_ERROR -> "KUML-SCRIPT-E001"
            ScriptProblemCode.TYPE_MISMATCH -> "KUML-SCRIPT-E002"
            ScriptProblemCode.UNKNOWN_ANCHOR -> "KUML-SCRIPT-E003"
            ScriptProblemCode.RECEIVER_SCOPE -> "KUML-SCRIPT-E004"
            ScriptProblemCode.NO_DIAGRAM -> "KUML-SCRIPT-E005"
        }

    private fun diagramNameOf(e: ExtractedDiagram): String? =
        when (e) {
            is ExtractedDiagram.Uml -> e.diagram.name
            is ExtractedDiagram.C4 -> e.diagram.name
            is ExtractedDiagram.Sysml2 -> e.diagram.name
            is ExtractedDiagram.Erm -> e.diagram.name
            is ExtractedDiagram.Blueprint -> e.diagram.name
            is ExtractedDiagram.Bpmn -> null
            is ExtractedDiagram.Ui -> e.model.name
        }

    private fun layoutOf(e: ExtractedDiagram): Pair<SpecDiagramKind, LayoutSpec?> =
        when (e) {
            is ExtractedDiagram.Uml -> SpecDiagramKinds.of(e.diagram.type) to e.diagram.layout
            is ExtractedDiagram.C4 -> SpecDiagramKind.C4 to e.diagram.layout
            is ExtractedDiagram.Sysml2 -> SpecDiagramKinds.of(e.diagram) to e.diagram.layout
            is ExtractedDiagram.Erm -> SpecDiagramKind.ERM to e.diagram.layout
            is ExtractedDiagram.Blueprint ->
                (if (e.diagram is dev.kuml.blueprint.model.JourneyDiagram) SpecDiagramKind.JOURNEY else SpecDiagramKind.BLUEPRINT) to
                    e.diagram.layout
            is ExtractedDiagram.Bpmn -> SpecDiagramKind.BPMN_PROCESS to null
            // Unreachable: findingsOf returns early for UI models, which carry no LayoutSpec.
            is ExtractedDiagram.Ui -> error("UI models carry no layout spec")
        }

    /** Ids the layout of [e] will know; the same graph the render builds, but without running an engine. */
    private fun layoutGraphOf(e: ExtractedDiagram): LayoutGraph? =
        runCatching {
            when (e) {
                is ExtractedDiagram.Uml -> UmlLayoutBridge.toLayoutGraph(diagram = e.diagram)
                is ExtractedDiagram.C4 -> C4LayoutBridge.toLayoutGraph(diagram = e.diagram, model = e.model)
                is ExtractedDiagram.Erm ->
                    when (e.diagram.notation) {
                        ErmNotation.CHEN ->
                            ErmChenLayoutBridge.toChenLayoutGraph(
                                model = e.model,
                                diagram = e.diagram,
                                sizeProvider = ErmChenSizeProvider(model = e.model, diagram = e.diagram),
                            )
                        ErmNotation.IDEF1X ->
                            ErmIdef1xLayoutBridge.toLayoutGraph(
                                model = e.model,
                                diagram = e.diagram,
                                sizeProvider = ErmContentSizeProvider(model = e.model, diagram = e.diagram),
                            )
                        else ->
                            ErmLayoutBridge.toLayoutGraph(
                                model = e.model,
                                diagram = e.diagram,
                                sizeProvider = ErmContentSizeProvider(model = e.model, diagram = e.diagram),
                            )
                    }
                is ExtractedDiagram.Sysml2 ->
                    when (val d = e.diagram) {
                        is dev.kuml.sysml2.BdDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.IbdDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.UcDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.ReqDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.StmDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.ActDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.SeqDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.ParDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                        is dev.kuml.sysml2.Sysml2PackageDiagram -> Sysml2LayoutBridge.toLayoutGraph(model = e.model, diagram = d)
                    }
                // Bpmn, Blueprint and Ui have no layout graph here (a UI model has no layout anchors).
                else -> null
            }
        }.getOrNull()

    private fun layoutNodeIds(
        e: ExtractedDiagram,
        graph: LayoutGraph? = layoutGraphOf(e),
    ): Set<String>? {
        // Unknown graph (unsupported diagram art or bridge failure): do not guess, skip the unknown-id check.
        if (graph == null && e !is ExtractedDiagram.Blueprint) return null
        val fromGraph = graph?.let { g -> g.nodes.map { it.id.value } + g.groups.map { it.id.value } }.orEmpty()
        // Blueprint ids are step ids; the grid has no layout graph.
        val blueprint =
            (e as? ExtractedDiagram.Blueprint)
                ?.model
                ?.steps
                ?.map { it.id }
                .orEmpty()
        return (fromGraph + blueprint).toSet()
    }

    private fun nameOfAnchor(
        e: ExtractedDiagram,
        id: String,
    ): String? =
        when (e) {
            is ExtractedDiagram.Sysml2 ->
                e.model.definitions
                    .firstOrNull { it.id == id }
                    ?.name
                    ?: e.model.definitions.firstNotNullOfOrNull { d -> d.features.firstOrNull { it.id == id }?.name }
                    ?: e.model.usages
                        .firstOrNull { it.id == id }
                        ?.name
            is ExtractedDiagram.C4 ->
                e.model.elements
                    .firstOrNull { it.id == id }
                    ?.name
            is ExtractedDiagram.Blueprint ->
                e.model.steps
                    .firstOrNull { it.id == id }
                    ?.name
            is ExtractedDiagram.Erm ->
                e.model.entities
                    .firstOrNull { it.id == id }
                    ?.name
            // Bpmn, Sysml2 and Ui: no named anchors (a UI model has no layout anchors or notes).
            else -> null
        }
}
