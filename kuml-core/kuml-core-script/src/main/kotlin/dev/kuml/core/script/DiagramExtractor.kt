package dev.kuml.core.script

import dev.kuml.blueprint.model.BlueprintDiagram
import dev.kuml.blueprint.model.BlueprintModel
import dev.kuml.bpmn.model.BpmnDiagram
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.diagnostics.ScriptProblems
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Diagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.UcDiagram
import dev.kuml.ui.UiModel
import java.io.File
import kotlin.script.experimental.api.ResultValue

/**
 * Result of [DiagramExtractor.extractAny] — a UML or C4 diagram together
 * with whatever supplementary context the renderer needs (for C4 that's the
 * enclosing [C4Model], which holds the elements + relationships that the
 * diagram references by ID).
 */
public sealed class ExtractedDiagram {
    /** A UML diagram from the `diagram { … }` / `classDiagram { … }` family. */
    public data class Uml(
        val diagram: KumlDiagram,
    ) : ExtractedDiagram()

    /** A C4 diagram with its parent [C4Model] (needed by `C4LayoutBridge`). */
    public data class C4(
        val model: C4Model,
        val diagram: C4Diagram,
    ) : ExtractedDiagram()

    /**
     * A SysML 2 diagram with its parent [Sysml2Model].
     *
     * `Sysml2LayoutBridge` needs both: the model holds all definitions/usages,
     * the diagram selects which slice to project. V2.0.4 introduced this for
     * BDD ([BdDiagram]); V2.0.6 widened `diagram` to any [Sysml2Diagram] so
     * IBD ([dev.kuml.sysml2.IbdDiagram]) flows through the same extraction
     * path. The render pipeline branches on the concrete diagram kind.
     */
    public data class Sysml2(
        val model: Sysml2Model,
        val diagram: Sysml2Diagram,
    ) : ExtractedDiagram()

    /**
     * A BPMN diagram with its parent [BpmnModel].
     *
     * `BpmnLayoutBridge` needs both the model (holds all processes, collaborations,
     * data stores) and the specific diagram view ([BpmnDiagram]) to determine
     * which elements to render. V3.1.6 introduced this for BPMN CLI support.
     */
    public data class Bpmn(
        val model: BpmnModel,
        val diagram: BpmnDiagram,
    ) : ExtractedDiagram()

    /**
     * A Blueprint / Journey-Map diagram with its parent [BlueprintModel].
     *
     * The blueprint renderer is geometry-driven (no ELK) and needs both the
     * model (holds phases, steps, touchpoints, connections) and the concrete
     * diagram view ([BlueprintDiagram]) to know which layers/lines to render.
     * V3.1.24 wires this into the CLI render pipeline.
     */
    public data class Blueprint(
        val model: BlueprintModel,
        val diagram: BlueprintDiagram,
    ) : ExtractedDiagram()

    /**
     * An ERM (Entity-Relationship-Model) diagram with its parent [ErmModel].
     *
     * The ERM renderer (V3.4.2) will need both the model (holds entities,
     * relationships, views) and the concrete diagram view ([ErmDiagram]) to
     * know which elements/notation to render. V3.4.1 wires only extraction
     * and `kuml validate`; rendering is a structured "not yet supported" stub
     * (see `RenderPipeline`/`DumpJsonCommand` in `kuml-cli`).
     */
    public data class Erm(
        val model: ErmModel,
        val diagram: ErmDiagram,
    ) : ExtractedDiagram()

    /**
     * A UI wireframe model (`ui("…", lang = "…") { screen(…) { … } }`, ADR-0019).
     *
     * A [UiModel] has no diagram list: all of its screens are the presentation, so unlike the other
     * variants there is no `diagram` property. Wave 1d-2 wired extraction and `kuml validate`; wave 1d-3a added
     * rendering (SVG and PNG) in `kuml render`, the web renderer, the desktop preview, the Gradle plugin, the
     * AsciiDoc macro and the MCP render tool.
     */
    public data class Ui(
        val model: UiModel,
    ) : ExtractedDiagram() {
        public companion object {
            /** Single wording for every pipeline that cannot process a UI model (export and generate, so far). */
            public fun notSupportedMessage(operation: String): String =
                "UI wireframe models (`ui(...) { }`) are not yet supported by $operation. " +
                    "Use `kuml validate`, or `kuml render` for svg and png; export and generate follow in a later wave."
        }
    }
}

/**
 * Extracts a diagram from a Kotlin Scripting evaluation result.
 * Used by the CLI render/validate commands and by the MCP server tools.
 *
 * The original [extract] returns a [KumlDiagram] (UML only) and is retained
 * for backwards compatibility. New callers that need C4 support should use
 * [extractAny], which returns a sealed [ExtractedDiagram] covering both.
 */
public object DiagramExtractor {
    /**
     * Extracts a [KumlDiagram] from the script's [ResultValue].
     *
     * The kUML DSL's `diagram(...)` top-level function returns a [KumlDiagram].
     * When used as the **last expression** in a script, the result is
     * [ResultValue.Value] with [ResultValue.Value.value] holding the diagram.
     *
     * When the last statement is an assignment (`val d = diagram(...)`), the
     * result is [ResultValue.Unit]. In that case we look for a `KumlDiagram`
     * property on the script instance via reflection.
     *
     * V1 always takes the **first** diagram found.
     *
     * @param returnValue The `ResultValue` from `EvaluationResult.returnValue`.
     * @param input The script file (used in error messages).
     * @return The extracted [KumlDiagram].
     * @throws ScriptEvaluationException if no diagram can be found.
     */
    public fun extract(
        returnValue: ResultValue,
        input: File,
    ): KumlDiagram {
        failIfScriptThrew(returnValue = returnValue, input = input)
        // Case 1: the script's last expression is the diagram itself
        if (returnValue is ResultValue.Value) {
            val value = returnValue.value
            if (value is KumlDiagram) return value
        }

        // Case 2: script ends with a statement — scan the script instance for a KumlDiagram property
        val instance = returnValue.scriptInstance
        if (instance != null) {
            val diagramProp =
                instance::class
                    .members
                    .filterIsInstance<kotlin.reflect.KProperty1<Any, *>>()
                    .firstOrNull { prop ->
                        try {
                            prop.get(instance) is KumlDiagram
                        } catch (_: Exception) {
                            false
                        }
                    }
            if (diagramProp != null) {
                @Suppress("UNCHECKED_CAST")
                return diagramProp.get(instance) as KumlDiagram
            }
        }

        throw ScriptEvaluationException(
            message =
                "Script '${input.name}' did not produce a KumlDiagram. " +
                    "Ensure the script ends with a `diagram { }` expression.",
        )
    }

    /** A script that threw has no instance to scan; report its cause instead of "no diagram" (UML-0022). */
    private fun failIfScriptThrew(
        returnValue: ResultValue,
        input: File,
    ) {
        if (returnValue is ResultValue.Error) {
            throw ScriptEvaluationException(
                message =
                    "Script '${input.name}' failed: " +
                        ScriptProblems.runtimeFailureMessage(error = returnValue.error, scriptFileName = input.name),
                cause = returnValue.error,
            )
        }
    }

    /**
     * Extracts either a UML [KumlDiagram] or a C4 [C4Diagram] (with its
     * parent [C4Model]) from the script's [ResultValue]. Resolution order:
     *
     *  1. Last expression is a [KumlDiagram] → [ExtractedDiagram.Uml]
     *  2. Last expression is a [C4Model] with at least one diagram
     *     → [ExtractedDiagram.C4] with the first diagram (V1 behaviour
     *     matches the UML path).
     *  3. Script instance has a [KumlDiagram] property → Uml
     *  4. Script instance has a [C4Model] property with diagrams → C4
     *
     * If none of the above match, throws [ScriptEvaluationException].
     *
     * V1.0.1 motivation: pure C4 scripts (`c4Model(name = "...") { … }`)
     * could compile but `kuml render` rejected them because [extract]
     * only knew about [KumlDiagram]. This method closes that gap without
     * breaking the legacy [extract] contract used by validate/generate/MCP.
     */
    public fun extractAny(
        returnValue: ResultValue,
        input: File,
    ): ExtractedDiagram {
        failIfScriptThrew(returnValue = returnValue, input = input)
        // Case 1: last expression is a KumlDiagram
        if (returnValue is ResultValue.Value) {
            val value = returnValue.value
            if (value is KumlDiagram) return ExtractedDiagram.Uml(value)
            if (value is C4Model) {
                value.firstDiagramOrNull()?.let {
                    return ExtractedDiagram.C4(model = value, diagram = it)
                }
            }
            if (value is C4Diagram) {
                // A bare C4Diagram has no parent model — not renderable.
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare C4Diagram. " +
                            "Wrap it inside `c4Model(name = \"…\") { systemContextDiagram(name = \"…\") { … } }` " +
                            "so the renderer has access to the surrounding C4Model.",
                )
            }
            if (value is Sysml2Model) {
                value.firstDiagramOrNull()?.let {
                    return ExtractedDiagram.Sysml2(model = value, diagram = it)
                }
            }
            if (value is BdDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare BdDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { bdd(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is IbdDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare IbdDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { ibd(\"…\", owner = …) { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is UcDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare UcDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { ucDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is ReqDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare ReqDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { reqDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is StmDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare StmDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { stmDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is ActDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare ActDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { actDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is SeqDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare SeqDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { seqDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is ParDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare ParDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { parDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is dev.kuml.sysml2.Sysml2PackageDiagram) {
                throw ScriptEvaluationException(
                    message =
                        "Script '${input.name}' returned a bare Sysml2PackageDiagram. " +
                            "Wrap it inside `sysml2Model(\"…\") { packageDiagram(\"…\") { … } }` " +
                            "so the renderer has access to the surrounding Sysml2Model.",
                )
            }
            if (value is BpmnModel) {
                value.firstDiagramOrNull()?.let {
                    return ExtractedDiagram.Bpmn(model = value, diagram = it)
                }
            }
            if (value is BlueprintModel) {
                value.firstDiagramOrNull()?.let {
                    return ExtractedDiagram.Blueprint(model = value, diagram = it)
                }
            }
            if (value is ErmModel) {
                value.firstDiagramOrNull()?.let {
                    return ExtractedDiagram.Erm(model = value, diagram = it)
                }
            }
            if (value is UiModel) return ExtractedDiagram.Ui(model = value)
        }

        // Case 2: scan script instance for properties
        val instance = returnValue.scriptInstance
        if (instance != null) {
            val properties =
                instance::class
                    .members
                    .filterIsInstance<kotlin.reflect.KProperty1<Any, *>>()

            // Prefer UML first to preserve historical behaviour.
            properties
                .firstOrNull { prop ->
                    try {
                        prop.get(instance) is KumlDiagram
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val diagram = prop.get(instance) as KumlDiagram
                    return ExtractedDiagram.Uml(diagram)
                }

            // C4Model property with at least one diagram.
            properties
                .firstOrNull { prop ->
                    try {
                        val v = prop.get(instance)
                        v is C4Model && v.firstDiagramOrNull() != null
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val model = prop.get(instance) as C4Model
                    return ExtractedDiagram.C4(model = model, diagram = model.firstDiagramOrNull()!!)
                }

            // Sysml2Model property with at least one diagram (BDD or IBD).
            properties
                .firstOrNull { prop ->
                    try {
                        val v = prop.get(instance)
                        v is Sysml2Model && v.firstDiagramOrNull() != null
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val model = prop.get(instance) as Sysml2Model
                    return ExtractedDiagram.Sysml2(model = model, diagram = model.firstDiagramOrNull()!!)
                }

            // BpmnModel property with at least one diagram (V3.1.6).
            properties
                .firstOrNull { prop ->
                    try {
                        val v = prop.get(instance)
                        v is BpmnModel && v.firstDiagramOrNull() != null
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val model = prop.get(instance) as BpmnModel
                    return ExtractedDiagram.Bpmn(model = model, diagram = model.firstDiagramOrNull()!!)
                }

            // BlueprintModel property with at least one diagram (V3.1.24).
            properties
                .firstOrNull { prop ->
                    try {
                        val v = prop.get(instance)
                        v is BlueprintModel && v.firstDiagramOrNull() != null
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val model = prop.get(instance) as BlueprintModel
                    return ExtractedDiagram.Blueprint(model = model, diagram = model.firstDiagramOrNull()!!)
                }

            // ErmModel property with at least one diagram (V3.4.1).
            properties
                .firstOrNull { prop ->
                    try {
                        val v = prop.get(instance)
                        v is ErmModel && v.firstDiagramOrNull() != null
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    @Suppress("UNCHECKED_CAST")
                    val model = prop.get(instance) as ErmModel
                    return ExtractedDiagram.Erm(model = model, diagram = model.firstDiagramOrNull()!!)
                }

            // UiModel property (ADR-0019 1d-2). Checked last: UML, C4, SysML 2, BPMN, Blueprint and ERM win.
            properties
                .firstOrNull { prop ->
                    try {
                        prop.get(instance) is UiModel
                    } catch (_: Exception) {
                        false
                    }
                }?.let { prop ->
                    return ExtractedDiagram.Ui(model = prop.get(instance) as UiModel)
                }
        }

        throw ScriptEvaluationException(
            message =
                "Script '${input.name}' did not produce a renderable diagram. " +
                    "End the script with a `classDiagram { … }` (UML), " +
                    "a `c4Model(name = \"…\") { systemContextDiagram(name = \"…\") { … } }` (C4), " +
                    "a `sysml2Model(\"…\") { bdd(\"…\") { … } }` (SysML 2 BDD) / " +
                    "`sysml2Model(\"…\") { ibd(\"…\", owner = …) { … } }` (SysML 2 IBD) / " +
                    "`sysml2Model(\"…\") { stmDiagram(\"…\") { … } }` (SysML 2 STM) / " +
                    "`sysml2Model(\"…\") { actDiagram(\"…\") { … } }` (SysML 2 ACT), " +
                    "a `bpmnModel(\"…\") { process(…) { … }; diagram(\"…\", processId = \"…\") }` (BPMN), " +
                    "a `blueprint(\"…\") { … ; journeyDiagram(\"…\") }` (Blueprint / Journey Map), " +
                    "an `ermModel(\"…\") { entity(\"…\") { … }; diagram(\"…\") }` (ERM), " +
                    "or a `ui(\"…\", lang = \"…\") { screen(…) { … } }` (UI wireframe) expression.",
        )
    }

    /**
     * Number of distinct renderable diagrams the script produced — the script's return value plus
     * all properties of the script instance, deduplicated by object identity (a model that is both
     * returned and bound to a `val` counts once).
     *
     * A [KumlDiagram] counts 1; [C4Model], [Sysml2Model], [BpmnModel], [BlueprintModel] and
     * [ErmModel] count their `diagrams.size` (an [ErmModel] at least 1, because its builder
     * synthesizes a default diagram). Bare sub-diagrams (e.g. [BdDiagram]) are not renderable on
     * their own and do not count. Never throws: property getters that throw are ignored.
     *
     * [extractAny] still renders only the first diagram; callers use this count to warn about
     * the ones that are silently dropped.
     */
    public fun countRenderableDiagrams(returnValue: ResultValue): Int {
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        var total = 0

        fun add(value: Any?) {
            if (value == null || seen.put(value, true) != null) return
            total +=
                try {
                    when (value) {
                        is KumlDiagram -> 1
                        is C4Model -> value.diagrams.size
                        is Sysml2Model -> value.diagrams.size
                        is BpmnModel -> value.diagrams.size
                        is BlueprintModel -> value.diagrams.size
                        is ErmModel -> maxOf(1, value.diagrams.size)
                        // A UiModel is rendered as a whole, not per screen.
                        is UiModel -> 1
                        else -> 0
                    }
                } catch (_: Throwable) {
                    0
                }
        }

        if (returnValue is ResultValue.Value) add(returnValue.value)

        val instance = returnValue.scriptInstance
        if (instance != null) {
            val properties =
                try {
                    instance::class.members.filterIsInstance<kotlin.reflect.KProperty1<Any, *>>()
                } catch (_: Throwable) {
                    emptyList()
                }
            for (prop in properties) {
                try {
                    add(prop.get(instance))
                } catch (_: Throwable) {
                    // ignore getters that throw (including Errors such as StackOverflowError from
                    // a recursive `by lazy` or ExceptionInInitializerError)
                }
            }
        }
        return total
    }

    private fun C4Model.firstDiagramOrNull(): C4Diagram? = diagrams.firstOrNull()

    /**
     * V2.0.6: picks the *first* diagram in declaration order, regardless of
     * BDD vs IBD. This preserves the V2.0.4 behaviour for scripts that only
     * declare a BDD (the BDD comes first) while letting IBD-only scripts
     * render through the same path.
     */
    private fun Sysml2Model.firstDiagramOrNull(): Sysml2Diagram? = diagrams.firstOrNull()

    /** V3.1.6: picks the first diagram in declaration order from a [BpmnModel]. */
    private fun BpmnModel.firstDiagramOrNull(): BpmnDiagram? = diagrams.firstOrNull()

    /** V3.1.24: picks the first diagram in declaration order from a [BlueprintModel]. */
    private fun BlueprintModel.firstDiagramOrNull(): BlueprintDiagram? = diagrams.firstOrNull()

    // V3.4.1: [ErmModel.firstDiagramOrNull] is a member of ErmModel itself (unlike the
    // other metamodels above), since in practice it is never null for models built via
    // `ermModel { … }` — ErmModelBuilder.build() synthesizes a default diagram when none
    // was declared explicitly. No local extension function needed here.
}
