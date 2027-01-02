package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import dev.kuml.blueprint.model.BlueprintDiagram
import dev.kuml.blueprint.model.BlueprintModel
import dev.kuml.bpmn.model.BpmnDiagram
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import dev.kuml.sysml2.Sysml2Diagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.uml.UmlSerializersModule
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

/**
 * Dumps the JVM-computed diagram model + layout for a `.kuml.kts` script as
 * JSON files that the `kuml-wasm-playground` module can decode and render in
 * the browser (there is no `.kuml.kts` parser and no ELK on Kotlin/Wasm, so the
 * JVM does the parsing + layout and ships JSON).
 *
 * **Scope:** UML, C4, SysML 2, ERM, BPMN, Service Blueprint and UI wireframes. All layouts come from the stage `kuml render` uses
 * ([RenderPipeline.prepareAndReport]), including `layout { }`, so a wasm-vs-CLI SVG diff is meaningful. The JSON is the
 * input of the renderer: what the SVG renderer adjusts while drawing (notes, label room, SEQ and ACT normalisation,
 * IBD note room) and the theme and padding are not part of it. Layout diagnostics go to stderr.
 *
 * **Output files:**
 *  - `--diagram-out` — the diagram JSON.
 *    - UML: a `KumlDiagram`.
 *    - C4/SysML2/ERM/BPMN/Blueprint: the concrete diagram (`C4Diagram`,
 *      `Sysml2Diagram`, `ErmDiagram`, `BpmnDiagram`, `BlueprintDiagram`).
 *    - UI: an empty object `{}`, the model is the whole description.
 *  - `--layout-out` — the `LayoutResult` JSON. Written for UML/C4/SysML2/ERM/BPMN.
 *    UI has no `LayoutResult` either and gets `{}`. Blueprint is geometry-driven and has no `LayoutResult`; for Blueprint this
 *    file is written as an empty object `{}` so downstream tooling can rely on
 *    its presence, and the wasm `renderBlueprintDiagramJson` ignores it.
 *  - `--model-out` — the owning model JSON (`C4Model`, `Sysml2Model`, `ErmModel`,
 *    `BpmnModel`, `BlueprintModel`, the UI model). Required for every non-UML metamodel,
 *    because their renderers need the model. Not
 *    written for UML (a `KumlDiagram` is self-contained); if supplied for a UML
 *    script it is ignored.
 *
 * **Serialization config:** UML uses `serializersModule = UmlSerializersModule`
 * (its `KumlElement` base is an *open* polymorphic type needing an explicit
 * registry). C4/SysML2/ERM/BPMN/Blueprint models are `sealed` `@Serializable`
 * hierarchies that need no module. Both configs use `classDiscriminator =
 * "@type"` (the kotlinx default `"type"` collides with `KumlDiagram.type`).
 */
internal class DumpJsonCommand : CliktCommand(name = "dump-json") {
    private val input by argument(name = "SCRIPT", help = "Path to a *.kuml.kts script.")
    private val diagramOut by option("--diagram-out", help = "Output path for the diagram JSON.").required()
    private val layoutOut by option("--layout-out", help = "Output path for the LayoutResult JSON.").required()
    private val modelOut by
        option(
            "--model-out",
            help =
                "Output path for the owning model JSON (required for all types except UML " +
                    "(C4, SysML 2, ERM, BPMN, Service Blueprint, UI); ignored for UML).",
        )

    override fun help(context: com.github.ajalt.clikt.core.Context): String =
        "Dumps the parsed diagram, its owning model, and the computed LayoutResult as JSON " +
            "(prerequisite for the wasm playground render path). " +
            "Supports UML, C4, SysML 2, ERM, BPMN, Service Blueprint and UI wireframe models."

    /** UML needs the open-polymorphic element registry; sealed metamodels do not. */
    private val umlJson =
        Json {
            serializersModule = UmlSerializersModule
            ignoreUnknownKeys = true
            classDiscriminator = "@type"
        }

    private val modelJson =
        Json {
            ignoreUnknownKeys = true
            classDiscriminator = "@type"
        }

    /** The layout `kuml render` computes; its layout diagnostics go to stderr. */
    private fun layoutOf(extracted: ExtractedDiagram): LayoutResult =
        requireNotNull(RenderPipeline.prepareAndReport(extracted = extracted).layoutResult)

    // ── BPMN ─────────────────────────────────────────────────────────────
    private fun bpmnLayout(extracted: ExtractedDiagram.Bpmn): LayoutResult {
        val prepared = RenderPipeline.prepareAndReport(extracted = extracted)
        val layout = requireNotNull(prepared.layoutResult)
        return when (val diagram = extracted.diagram) {
            is ProcessDiagram ->
                BpmnLayoutRefinement.refineProcess(elements = requireNotNull(prepared.bpmnProcessView).elements, layout = layout)
            is CollaborationDiagram ->
                BpmnLayoutRefinement.refineCollaboration(model = extracted.model, diagram = diagram, layout = layout)
            is ChoreographyDiagram, is ConversationDiagram -> layout
        }
    }

    override fun run() {
        val scriptFile = File(input)
        val evalResult = KumlScriptHost.eval(file = scriptFile)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
            throw ScriptEvaluationException(message = "Script evaluation failed:\n${errors.joinToString("\n") { it.message }}")
        }
        val successResult =
            evalResult as? ResultWithDiagnostics.Success
                ?: throw ScriptEvaluationException(message = "Script evaluation did not produce a result")
        val extracted = DiagramExtractor.extractAny(returnValue = successResult.value.returnValue, input = scriptFile)

        when (extracted) {
            is ExtractedDiagram.Uml -> {
                val diagram = extracted.diagram
                val layout = layoutOf(extracted)
                writeDiagram(umlJson.encodeToString(KumlDiagram.serializer(), diagram))
                writeLayout(umlJson.encodeToString(LayoutResult.serializer(), layout))
                // No model file for UML; a KumlDiagram is self-contained.
            }
            is ExtractedDiagram.C4 -> {
                requireModelOut("C4")
                val layout = layoutOf(extracted)
                writeModel(modelJson.encodeToString(C4Model.serializer(), extracted.model))
                writeDiagram(modelJson.encodeToString(C4Diagram.serializer(), extracted.diagram))
                writeLayout(modelJson.encodeToString(LayoutResult.serializer(), layout))
            }
            is ExtractedDiagram.Sysml2 -> {
                requireModelOut("SysML 2")
                val layout = layoutOf(extracted)
                writeModel(modelJson.encodeToString(Sysml2Model.serializer(), extracted.model))
                writeDiagram(modelJson.encodeToString(Sysml2Diagram.serializer(), extracted.diagram))
                writeLayout(modelJson.encodeToString(LayoutResult.serializer(), layout))
            }
            is ExtractedDiagram.Bpmn -> {
                requireModelOut("BPMN")
                val layout = bpmnLayout(extracted)
                writeModel(modelJson.encodeToString(BpmnModel.serializer(), extracted.model))
                writeDiagram(modelJson.encodeToString(BpmnDiagram.serializer(), extracted.diagram))
                writeLayout(modelJson.encodeToString(LayoutResult.serializer(), layout))
            }
            is ExtractedDiagram.Blueprint -> {
                requireModelOut("Blueprint")
                // No layout to write; the call only reports the `layout { }` options that have no effect.
                RenderPipeline.prepareAndReport(extracted = extracted)
                writeModel(modelJson.encodeToString(BlueprintModel.serializer(), extracted.model))
                writeDiagram(modelJson.encodeToString(BlueprintDiagram.serializer(), extracted.diagram))
                // Blueprint is geometry-driven — no LayoutResult. Write an empty
                // object so downstream tooling can rely on the file existing.
                writeLayout("{}")
            }
            is ExtractedDiagram.Erm -> {
                requireModelOut("ERM")
                val layout = layoutOf(extracted)
                writeModel(modelJson.encodeToString(ErmModel.serializer(), extracted.model))
                writeDiagram(modelJson.encodeToString(ErmDiagram.serializer(), extracted.diagram))
                writeLayout(modelJson.encodeToString(LayoutResult.serializer(), layout))
            }
            is ExtractedDiagram.Ui -> {
                requireModelOut("UI")
                // The UI model is the whole description (ADR-0019): no separate diagram, no layout dump.
                writeModel(
                    dev.kuml.ui.UiJson
                        .encode(extracted.model),
                )
                writeDiagram("{}")
                writeLayout("{}")
            }
        }
    }

    private fun requireModelOut(metamodel: String) {
        if (modelOut == null) {
            throw ScriptEvaluationException(
                message = "$metamodel diagrams need a --model-out path (their renderers take a model + diagram + layout triple).",
            )
        }
    }

    private fun writeDiagram(json: String) = File(diagramOut).writeText(json)

    private fun writeLayout(json: String) = File(layoutOut).writeText(json)

    private fun writeModel(json: String) {
        modelOut?.let { File(it).writeText(json) }
    }
}
