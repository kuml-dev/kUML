package dev.kuml.sysml2

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.Serializable

/**
 * Top-level container for a SysML 2 model.
 *
 * Holds all definitions ([definitions]) and standalone usages ([usages]) that
 * the model declares, plus any diagrams ([diagrams]) the author has tagged
 * for rendering.
 *
 * For V2.0.3, "diagram" started with a Block Definition Diagram ([BdDiagram])
 * that selects which definitions to show; V2.0.6 added [IbdDiagram] (Internal
 * Block Diagram) for the wiring view of a single [PartDefinition]; V2.0.7
 * added [UcDiagram] (Use Case); V2.0.8 added [ReqDiagram] (Requirement);
 * V2.0.9 added [StmDiagram] (State Transition); V2.0.10 added [ActDiagram]
 * (Activity); V2.0.11 added [SeqDiagram] (Sequence); V2.0.12 closes the
 * series at 8/8 with [ParDiagram] (Parametric Diagram). The model itself is
 * diagram-agnostic — a single model can drive many diagrams.
 */
@Serializable
public data class Sysml2Model(
    /** Human-readable model name, e.g. `"HybridVehicle"`. */
    val name: String,
    /** All definitions in the model — parts, attributes, ports, connections. */
    val definitions: List<Sysml2Definition> = emptyList(),
    /** Top-level usages (rare; usages are usually nested in definitions). */
    val usages: List<Sysml2Usage> = emptyList(),
    /** Diagrams tagged for rendering. */
    val diagrams: List<Sysml2Diagram> = emptyList(),
    val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /** Free-text comments (notes). Shown per diagram, see [notesVisibleIn]. */
    val comments: List<Sysml2Comment> = emptyList(),
    /** Anchor links from [comments] to definitions / usages. */
    val commentLinks: List<Sysml2CommentLink> = emptyList(),
    /** Packages (wave 2I-a); empty for models without packages. */
    val packages: List<Sysml2Package> = emptyList(),
    /** Imports declared inside [packages] (wave 2I-a). */
    val imports: List<Sysml2Import> = emptyList(),
    /** Viewpoints (wave 2I-a). */
    val viewpoints: List<Sysml2Viewpoint> = emptyList(),
    /** Views (wave 2I-a). */
    val views: List<Sysml2View> = emptyList(),
) {
    /** Lookup helper over [packages] (qualified names, owners, import resolution; wave 2I-a). */
    public fun packageIndex(): Sysml2PackageIndex = Sysml2PackageIndex(this)

    /** Indexed lookup by element id. Computed lazily; rebuilt per instance. */
    public fun elementById(id: String): Sysml2Element? {
        // Search definitions, their owned features (re-cast through Usages), and
        // top-level usages. Returns the first match — ids are expected unique.
        definitions.firstOrNull { it.id == id }?.let { return it }
        usages.firstOrNull { it.id == id }?.let { return it }
        comments.firstOrNull { it.id == id }?.let { return it }
        return null
    }

    /**
     * Ids a comment may be anchored to: all definitions, their owned features
     * (the part usages an IBD shows) and the top-level usages.
     */
    public fun allAnchorableIds(): Set<String> =
        buildSet {
            definitions.forEach { def ->
                add(def.id)
                def.features.forEach { add(it.id) }
            }
            usages.forEach { add(it.id) }
        }

    /**
     * Notes shown in [diagram], given the ids of the nodes the layout shows
     * ([visibleNodeIds]). A comment is visible when its id is listed in
     * [Sysml2Diagram.noteIds] or when at least one of its anchors is visible.
     * Links to invisible targets are dropped.
     */
    public fun notesVisibleIn(
        diagram: Sysml2Diagram,
        visibleNodeIds: Set<String>,
    ): Sysml2VisibleNotes = notesVisibleIn(diagram = diagram, isAnchorVisible = { it in visibleNodeIds })

    /**
     * Like [notesVisibleIn] with a predicate instead of a node-id set: [isAnchorVisible] says whether the layout can
     * show an anchor target. This covers everything the layout draws, not only nodes: transitions and connections
     * (edges), ports, owner frames, partitions and nested constraints (groups). An anchor that is not visible does
     * not hide a note that is listed in [Sysml2Diagram.noteIds]; it shows up as a warning (`KUML-NOTE-W001/W002`).
     */
    public fun notesVisibleIn(
        diagram: Sysml2Diagram,
        isAnchorVisible: (String) -> Boolean,
    ): Sysml2VisibleNotes {
        if (comments.isEmpty()) return Sysml2VisibleNotes.EMPTY
        val explicit = diagram.noteIds.toSet()
        val anchored = commentLinks.filter { isAnchorVisible(it.link.targetId) }
        val anchoredNoteIds = anchored.map { it.link.noteId }.toSet()
        val shown = comments.filter { it.id in explicit || it.id in anchoredNoteIds }
        val shownIds = shown.map { it.id }.toSet()
        return Sysml2VisibleNotes(comments = shown, links = anchored.filter { it.link.noteId in shownIds })
    }
}

/**
 * Sealed root for every SysML 2 diagram kind. V2.0.3 implements [BdDiagram],
 * V2.0.6 adds [IbdDiagram], V2.0.7 adds [UcDiagram], V2.0.8 adds [ReqDiagram],
 * V2.0.9 adds [StmDiagram], V2.0.10 adds [ActDiagram], V2.0.11 adds
 * [SeqDiagram], V2.0.12 closes the series at 8/8 with [ParDiagram] (Parametric
 * Diagram). Polish topics (edge labels, PNG export, typed expression AST,
 * Behaviour-Runtime hookup) remain as explicit V2.x or separate-line waves.
 */
@Serializable
public sealed interface Sysml2Diagram {
    /** Human-readable diagram title. */
    public val name: String

    /** Ids of the SysML 2 elements the diagram is allowed to display. */
    public val elementIds: List<String>

    /**
     * Ids of [Sysml2Comment]s the diagram shows explicitly. Kept apart from
     * [elementIds] because an empty [elementIds] means "show everything" for
     * some diagram kinds.
     */
    public val noteIds: List<String>

    /** Layout steering hints (wave C3); `null` = none. */
    public val layout: Sysml2LayoutSpec?
}

/**
 * **Block Definition Diagram** — the SysML 2 analogue of the UML class
 * diagram and the natural starting point for any structural modelling.
 * Shows [PartDefinition]s, their attributes, their ports, and their
 * specialisations.
 *
 * The diagram is a *projection*: the model owns the truth, the BDD just
 * names which definitions to render and how. Other diagram kinds will
 * share this projection pattern.
 */
@Serializable
public data class BdDiagram(
    override val name: String,
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/**
 * **Internal Block Diagram** (IBD) — the structural sibling of [BdDiagram]
 * that zooms *inside* a single [PartDefinition] (`ownerId`) and shows its
 * internal wiring:
 *
 *  - every owned `PartUsage` becomes a nested box,
 *  - every owned `PortUsage` surfaces as a compartment entry (V2.0.6 MVP —
 *    boundary port markers on the IBD frame are deferred to V2.x),
 *  - every owned `ConnectionUsage` becomes an edge between the two part-usage
 *    boxes its endpoints fall under.
 *
 * Whereas a BDD shows *types* (Vehicle, Engine, Battery), an IBD shows *the
 * wiring of one type* (inside Vehicle: `engine : Engine`, `battery : Battery`,
 * and a `PowerLine` connection between them).
 *
 * V2.0.6 MVP scope (per the wave plan):
 *  - One IBD per [PartDefinition]; nested IBDs (drilling further into a
 *    contained part) land in V2.x.
 *  - Boundary ports on the IBD frame: V2.x — needs port-position layout hints.
 *  - Typed connection styles per `ConnectionDefinition`: V2.x.
 *  - PNG export: V2.x (same as BDD).
 */
@Serializable
public data class IbdDiagram(
    override val name: String,
    /** Id of the [PartDefinition] whose internals are projected. */
    val ownerId: String,
    /**
     * Optional filter — if empty, *all* of the owner's part-usages render.
     * If non-empty, only the listed usage ids survive the bridge's selection.
     */
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
    /** Show the attributes of each part in a compartment below its title (PAL wave 2C-b2). */
    val showAttributes: Boolean = true,
) : Sysml2Diagram

/**
 * **Use Case Diagram** (UC) — the SysML 2 / UML capability view.
 *
 * Shows three primary kinds of elements (V2.0.7 MVP):
 *  - [ActorDefinition]s as stick-figure nodes — the external entities that
 *    interact with the system,
 *  - [UseCaseDefinition]s as ellipse nodes — the capabilities the system
 *    offers,
 *  - three kinds of edges between them:
 *    - [UcAssociation] — an actor participates in a use case
 *      (the canonical "stick figure connected to ellipse" line),
 *    - [UcInclude] — `«include»` from one use case to another (always
 *      executed as part of the source),
 *    - [UcExtend] — `«extend»` from one use case to another (optional
 *      extension of the target's behaviour).
 *
 * The diagram captures the edges directly (instead of deriving them from
 * usages) because UC-edge semantics are diagram-specific: an actor-to-
 * use-case association is not a structural feature of either side, and an
 * `«include»`/`«extend»` is a diagram-level relationship between two
 * use-case definitions. A richer [IncludeUsage]/[ExtendUsage] metamodel
 * lives in [Usages.kt] for future polish waves, but V2.0.7 reads the
 * edges off the diagram itself.
 *
 * V2.0.7 MVP scope (per the wave plan):
 *  - Flat graph: no system-boundary frame around use cases.
 *  - All three edge kinds render with the same plain solid line in SVG +
 *    TikZ. The dashed-line styling and the `«include»`/`«extend»` stereotype
 *    labels are deferred to V2.x.
 *  - No actor specialisation arrows, no use-case generalisation.
 *  - PNG export: V2.x (same as BDD + IBD).
 */
@Serializable
public data class UcDiagram(
    override val name: String,
    /**
     * Ids of the [ActorDefinition]s + [UseCaseDefinition]s the diagram is
     * allowed to display. Order is preserved so layout / serialisation /
     * diff stay deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    /** Actor ↔ UseCase associations (the classical UML "participates in" line). */
    val associations: List<UcAssociation> = emptyList(),
    /** `«include»` relationships between two use-case definitions. */
    val includes: List<UcInclude> = emptyList(),
    /** `«extend»` relationships between two use-case definitions. */
    val extends: List<UcExtend> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    /** C1: system-boundary frames; contained use cases are drawn inside, actors outside. */
    val subjects: List<UcSubject> = emptyList(),
    /** C1: actor-to-actor generalisation arrows (hollow triangle). */
    val actorGeneralizations: List<UcActorGeneralization> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/**
 * System boundary (subject frame) of a [UcDiagram] (C1).
 *
 * Id convention: `ucsubject:<sanitised name>`; members reference use-case ids.
 */
@Serializable
public data class UcSubject(
    val id: String,
    val name: String,
    val useCaseIds: List<String> = emptyList(),
)

/**
 * Actor generalisation in a [UcDiagram] (C1): [specificId] specialises [generalId].
 * Edge id convention: `generalization:<specific>::<general>`.
 */
@Serializable
public data class UcActorGeneralization(
    val id: String,
    val specificId: String,
    val generalId: String,
)

/**
 * Actor ↔ use-case association edge in a [UcDiagram].
 *
 * Endpoints reference SysML 2 element ids by string so the diagram can be
 * authored before the referenced definitions exist (forward refs are fine).
 * The bridge silently drops associations whose endpoints aren't both in
 * the diagram's visible node set — validator's job to flag dangling refs.
 *
 * Edge id convention (set by the DSL): `assoc:<actorId>::<useCaseId>` —
 * deterministic, readable, collision-free for unique actor/use-case pairs.
 */
@Serializable
public data class UcAssociation(
    val id: String,
    /** Id of the [ActorDefinition] that participates in the use case. */
    val actorId: String,
    /** Id of the [UseCaseDefinition] the actor participates in. */
    val useCaseId: String,
)

/**
 * `«include»` relationship between two use-case definitions in a
 * [UcDiagram].
 *
 * Semantics: the source use case *always* executes the target as part of
 * its own behaviour (`BorrowBook` includes `Authenticate` → every borrow
 * authenticates first).
 *
 * Edge id convention (set by the DSL): `include:<source>::<target>`.
 */
@Serializable
public data class UcInclude(
    val id: String,
    /** Id of the *including* (source) [UseCaseDefinition]. */
    val sourceUseCaseId: String,
    /** Id of the *included* (target) [UseCaseDefinition]. */
    val targetUseCaseId: String,
)

/**
 * `«extend»` relationship between two use-case definitions in a
 * [UcDiagram].
 *
 * Semantics: the source use case *optionally* extends the target's
 * behaviour (`PayLateFee` extends `ReturnBook` only when there is a fee).
 *
 * Edge id convention (set by the DSL): `extend:<source>::<target>`.
 */
@Serializable
public data class UcExtend(
    val id: String,
    /** Id of the *extending* (source) [UseCaseDefinition]. */
    val sourceUseCaseId: String,
    /** Id of the *extended* (target) [UseCaseDefinition]. */
    val targetUseCaseId: String,
    /** Optional guard shown as `[condition]` below the «extend» keyword. */
    val condition: String? = null,
    /** Optional name of the extension point of the target use case this extend hooks into. */
    val extensionPoint: String? = null,
)

/**
 * **Activity Diagram** (ACT) — V2.0.10 token-flow / workflow view.
 *
 * Shows the token flow through a workflow:
 *  - [ActionDefinition]s appear as one of seven shapes (regular Action,
 *    Initial / Final / FlowFinal pseudo-nodes, Decision / Merge diamonds,
 *    Fork / Join bars) — dispatch on [dev.kuml.sysml2.ActivityNodeKind].
 *  - [dev.kuml.sysml2.ControlFlowUsage]s and [dev.kuml.sysml2.ObjectFlowUsage]s
 *    are auto-included from `Sysml2Model.usages` whenever both endpoints are
 *    in [elementIds] — the same **Pattern A** the V2.0.6 IBD / V2.0.9 STM
 *    use. Flows live on the *model* (not on the diagram) because they are
 *    part of the activity's runtime identity, which the future
 *    Behaviour-Runtime wave needs.
 *
 * This follows the V2.0.9 STM convention (transitions on the model) rather
 * than the V2.0.7 UC / V2.0.8 REQ convention (edges on the diagram). The
 * decision rule is the same: edges that ARE the model round-trip through
 * the runtime; edges that are diagram-only assertions live on the diagram.
 * Token flow is firmly in the first camp.
 *
 * V2.0.10 MVP scope (per the wave plan):
 *  - Flat activity: no Activity-Partition (swimlanes), no interruptible
 *    regions, no pin notation on actions.
 *  - All seven node kinds, both edge kinds (control flow + object flow).
 *  - Edges render as plain solid lines; guard / objectType labels are V2.x
 *    polish (same `EdgeRendererDispatcher` lookup-miss limitation as UC /
 *    REQ / STM — the synthetic `KumlDiagram` hull has no `UmlRelationship`
 *    for `ControlFlowUsage` / `ObjectFlowUsage`).
 *  - Stream-flow / multicast semantics on Object Flow are V2.x polish.
 *  - PNG export: V2.x (same as BDD / IBD / UC / REQ / STM).
 *  - Token-Flow runtime execution: separate Behaviour-Runtime wave per the
 *    V2.0 roadmap; V2.0.10 only captures the structural projection.
 */
@Serializable
public data class ActDiagram(
    override val name: String,
    /**
     * Ids of activity-node [ActionDefinition]s to display. Control flows and
     * object flows from [Sysml2Model.usages] whose
     * [dev.kuml.sysml2.ControlFlowUsage.sourceNodeId] AND `targetNodeId`
     * (resp. [dev.kuml.sysml2.ObjectFlowUsage.sourceNodeId] AND
     * `targetNodeId`) are both in this set are auto-included by the bridge.
     * Order is preserved so layout / serialisation / diff stay deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/**
 * **State Transition Diagram** (STM) — V2.0.9 dynamic-behaviour view that
 * bridges to the upcoming Behaviour-Runtime line.
 *
 * Shows the lifecycle of a system part as a finite state machine:
 *  - [StateDefinition]s appear as rounded boxes (regular states) or as
 *    pseudo-state shapes (filled circle for initial, donut for final).
 *  - [dev.kuml.sysml2.TransitionUsage]s are auto-included from
 *    `Sysml2Model.usages` whenever both endpoints are in [elementIds] —
 *    transitions live on the *model* (not on the diagram) because they
 *    are part of the state-machine's runtime identity, which the future
 *    Behaviour-Runtime wave needs.
 *
 * This is the **inverse** convention from the V2.0.7 [UcDiagram] / V2.0.8
 * [ReqDiagram], whose edges are captured at the diagram level. Rationale:
 * UC associations and REQ traceability edges are *diagram-only* assertions,
 * whereas STM transitions ARE the model — they must round-trip end-to-end
 * through any runtime / animation / verification pipeline that the
 * V2.x-Behaviour-Runtime layer introduces.
 *
 * V2.0.9 MVP scope (per the wave plan):
 *  - Flat state machines: no composite / orthogonal / history states.
 *  - Initial + final pseudo-states only; fork / join are V2.x.
 *  - Transitions render as plain solid edges; the `trigger [guard] / effect`
 *    label is V2.x polish (the synthetic [KumlDiagram] hull has no
 *    `UmlRelationship` for TransitionUsages, so the edge dispatcher's
 *    element lookup misses and the edge falls back to the plain path —
 *    same limitation as UC / REQ).
 *  - PNG export: V2.x (same as BDD / IBD / UC / REQ).
 *  - Live Behaviour-Runtime hookup: separate "Executable Behaviour Runtime"
 *    wave per the V2.0 roadmap; V2.0.9 only captures the structural
 *    projection.
 */
@Serializable
public data class StmDiagram(
    override val name: String,
    /**
     * Ids of the [StateDefinition]s to display. Transitions from
     * [Sysml2Model.usages] whose [dev.kuml.sysml2.TransitionUsage.sourceStateId]
     * AND [dev.kuml.sysml2.TransitionUsage.targetStateId] are both in this set
     * are auto-included by the bridge. Order is preserved so layout /
     * serialisation / diff stay deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/**
 * **Requirement Diagram** (REQ) — V2.0.8 traceability view over the
 * structural ([BdDiagram] / [IbdDiagram]) and capability ([UcDiagram]) layers.
 *
 * Shows two primary kinds of elements (V2.0.8 MVP):
 *  - [RequirementDefinition]s as three-compartment boxes (`«requirement»` +
 *    optional `R-NNN ::`-prefixed name + word-wrapped requirement text).
 *  - [PartDefinition] / [UseCaseDefinition] / [ActorDefinition] nodes as the
 *    *subjects* / *satisfiers* / *verifiers* of those requirements (rendered
 *    as their usual BDD-box / use-case-ellipse / actor-stickfigur form).
 *
 * Plus four edge kinds between them:
 *  - [ReqSatisfy] — a part/use-case **satisfies** a requirement (design ⟶ req).
 *  - [ReqVerify] — a test/use-case **verifies** a requirement (test ⟶ req).
 *  - [ReqDerive] — a requirement is **derived** from another requirement
 *    (child ⟵ parent in the trace hierarchy).
 *  - [ReqContains] — a parent requirement **contains** a sub-requirement
 *    (decomposition).
 *
 * The diagram captures these edges directly (instead of deriving them from
 * usages) for the same reason the [UcDiagram] does: an edge between a
 * `Vehicle` and `R-001 TopSpeedRequirement` is not a structural feature of
 * either side — it is a diagram-level traceability assertion. A richer
 * `SatisfyUsage`/`VerifyUsage` metamodel lives in [Usages.kt] only for
 * future polish; V2.0.8 reads the edges off the diagram itself.
 *
 * V2.0.8 MVP scope (per the wave plan):
 *  - Flat graph: no requirement-group frame; subject-of relationships are
 *    captured via [RequirementDefinition.subject] but the bridge does not
 *    yet infer subject-edges automatically (V2.x).
 *  - All four edge kinds render with the same plain solid line in SVG +
 *    TikZ. The `«satisfy»` / `«verify»` / `«deriveReqt»` stereotype labels
 *    and dashed-line styling are deferred to V2.x.
 *  - PNG export: V2.x (same as BDD / IBD / UC).
 */
@Serializable
public data class ReqDiagram(
    override val name: String,
    /**
     * Ids of the [RequirementDefinition]s plus any other node-bearing
     * definitions (parts, use-cases, actors) the diagram is allowed to
     * display. Order is preserved so layout / serialisation / diff stay
     * deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    /** Part/UseCase/Component that satisfies a Requirement. */
    val satisfies: List<ReqSatisfy> = emptyList(),
    /** TestCase/UseCase that verifies a Requirement. */
    val verifies: List<ReqVerify> = emptyList(),
    /** Requirement derived from a parent Requirement. */
    val derives: List<ReqDerive> = emptyList(),
    /** Parent Requirement containing a sub-Requirement. */
    val contains: List<ReqContains> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    /** C1: `«refine»` edges (element refines a requirement). */
    val refines: List<ReqRefine> = emptyList(),
    /** C1: `«trace»` edges (free trace between two elements). */
    val traces: List<ReqTrace> = emptyList(),
    /** C1: `«copy»` edges (slave requirement copies the master text). */
    val copies: List<ReqCopy> = emptyList(),
    /** C1: nested requirement groups (packages), drawn as frames with a tab. */
    val groups: List<RequirementGroup> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/** **Refine** edge (C1): [sourceId] refines requirement [requirementId]. Id: `refine:<src>::<tgt>`. */
@Serializable
public data class ReqRefine(
    val id: String,
    val sourceId: String,
    val requirementId: String,
)

/** **Trace** edge (C1): free traceability link. Id: `trace:<src>::<tgt>`. */
@Serializable
public data class ReqTrace(
    val id: String,
    val sourceId: String,
    val targetId: String,
)

/** **Copy** edge (C1): [sourceRequirementId] copies [targetRequirementId] (identical text). Id: `copy:<src>::<tgt>`. */
@Serializable
public data class ReqCopy(
    val id: String,
    val sourceRequirementId: String,
    val targetRequirementId: String,
)

/**
 * Requirement group (C1) — a labelled frame around [memberIds]; nested via
 * [childGroupIds]. Id convention: `group:<path>` (names joined by `/`).
 */
@Serializable
public data class RequirementGroup(
    val id: String,
    val name: String,
    val memberIds: List<String> = emptyList(),
    val childGroupIds: List<String> = emptyList(),
    /** Nacharbeit 49: group-local column count of the member grid (`group("G") { layout { wrapColumns = 3 } }`); `null` = diagram value. */
    val wrapColumns: Int? = null,
)

/**
 * **Satisfy** edge in a [ReqDiagram] — a design element (Part / UseCase /
 * Component) satisfies a [RequirementDefinition].
 *
 * Semantics: the [sourceId] (the implementation / design / behaviour) fulfils
 * the requirement [requirementId]. Endpoints reference SysML 2 element ids
 * by string so the diagram can be authored before the referenced definitions
 * exist (forward refs are fine). The bridge silently drops satisfies whose
 * endpoints aren't both in the diagram's visible node set — validator's job
 * to flag dangling refs.
 *
 * Edge id convention (set by the DSL): `satisfy:<sourceId>::<requirementId>`.
 */
@Serializable
public data class ReqSatisfy(
    val id: String,
    /** Id of the satisfying element (Part / UseCase / Component). */
    val sourceId: String,
    /** Id of the [RequirementDefinition] being satisfied. */
    val requirementId: String,
)

/**
 * **Verify** edge in a [ReqDiagram] — a verification element (TestCase /
 * UseCase) verifies a [RequirementDefinition].
 *
 * Semantics: the [sourceId] (typically a test case or verification use case)
 * checks that the requirement [requirementId] holds. Same forward-ref +
 * silent-drop conventions as [ReqSatisfy].
 *
 * Edge id convention (set by the DSL): `verify:<sourceId>::<requirementId>`.
 */
@Serializable
public data class ReqVerify(
    val id: String,
    /** Id of the verifying element (TestCase / UseCase). */
    val sourceId: String,
    /** Id of the [RequirementDefinition] being verified. */
    val requirementId: String,
)

/**
 * **Derive** edge in a [ReqDiagram] — a child [RequirementDefinition] is
 * derived from a parent [RequirementDefinition].
 *
 * Semantics: the [sourceRequirementId] requirement was derived from
 * [targetRequirementId] — i.e. it is a refinement / consequence / corollary
 * of the parent. Captures the trace hierarchy of requirements engineering.
 *
 * Edge id convention (set by the DSL):
 * `derive:<sourceRequirementId>::<targetRequirementId>`.
 */
@Serializable
public data class ReqDerive(
    val id: String,
    /** Id of the *derived* (child) [RequirementDefinition]. */
    val sourceRequirementId: String,
    /** Id of the *parent* [RequirementDefinition] the source derives from. */
    val targetRequirementId: String,
)

/**
 * **Sequence Diagram** (SEQ) — V2.0.11 interaction view: the time-ordered
 * exchange of messages between participants. Last of the seven SysML 2
 * behavioural diagrams and **structurally different** from the other six:
 * instead of a free-form graph, SEQ has a time-ordered, axis-constrained
 * layout — lifelines on a horizontal axis at the top, time flowing
 * vertically downward, messages as horizontal arrows ordered by sequence
 * number.
 *
 * Shows:
 *  - [dev.kuml.sysml2.LifelineDefinition]s as vertical lanes — a `«lifeline»`
 *    box at the top with a dashed time-axis extending below.
 *  - [dev.kuml.sysml2.MessageUsage]s as horizontal arrows between lifelines,
 *    ordered by [dev.kuml.sysml2.MessageUsage.seqNo]. Auto-included from
 *    `Sysml2Model.usages` whenever both endpoints are in [elementIds] — the
 *    same **Pattern A** the V2.0.6 IBD / V2.0.9 STM / V2.0.10 ACT uses.
 *    Messages live on the *model* (not on the diagram) because they ARE the
 *    interaction's runtime identity, which the future Behaviour-Runtime
 *    wave needs for replay.
 *
 * **Architecture divergence — Messages are Renderer-direct, not LayoutGraph
 * edges.** Unlike STM transitions or ACT flows, SEQ messages do not produce
 * [dev.kuml.layout.LayoutEdge] entries. The reason: ELK's hierarchical
 * layout is unfit for sequence diagrams — messages are not "edges to route"
 * but horizontal arrows at sequence-indexed Y positions between fixed-X
 * lifeline lanes. The Bridge emits only the lifelines as nodes (so ELK
 * arranges them as a horizontal row, which IS the SEQ convention), and the
 * SVG renderer draws messages directly after the standard node loop. This
 * is the **second deliberate pattern divergence** in the SysML 2 line; the
 * first was V2.0.9 STM choosing Pattern A (transitions on the model) over
 * UC / REQ's Pattern B (edges on the diagram). See
 * [dev.kuml.layout.bridge.Sysml2LayoutBridge.toLayoutGraph] (SEQ overload)
 * KDoc for the full reasoning.
 *
 * V2.0.11 MVP scope (per the wave plan):
 *  - Flat interaction: no Combined Fragments (`alt` / `opt` / `loop` /
 *    `par` / `strict`) — separate V2.x wave because layout-engine work.
 *  - No Execution Specifications (the activation rectangles on a lifeline).
 *  - No `Create` / `Destroy` message kinds (lifecycle messages).
 *  - No Found / Lost messages (arrows to/from outside the diagram).
 *  - No co-region / general-ordering constraints.
 *  - No time / duration constraint annotations.
 *  - PNG export: V2.x.
 *  - Behaviour-Runtime replay: separate V2.x wave.
 */
@Serializable
public data class SeqDiagram(
    override val name: String,
    /**
     * Ids of the [dev.kuml.sysml2.LifelineDefinition]s to display, in
     * left-to-right order. Messages from [Sysml2Model.usages] whose
     * [dev.kuml.sysml2.MessageUsage.sourceLifelineId] AND
     * [dev.kuml.sysml2.MessageUsage.targetLifelineId] are both in this set
     * are auto-included by the bridge. Order is preserved so layout /
     * serialisation / diff stay deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram

/**
 * **Contains** edge in a [ReqDiagram] — a parent [RequirementDefinition]
 * contains a sub-[RequirementDefinition] (decomposition).
 *
 * Semantics: the [parentRequirementId] requirement decomposes into
 * sub-requirements; [childRequirementId] is one of them. Distinct from
 * [ReqDerive]: containment is "is part of", derivation is "follows from".
 *
 * Edge id convention (set by the DSL):
 * `contains:<parentRequirementId>::<childRequirementId>`.
 */
@Serializable
public data class ReqContains(
    val id: String,
    /** Id of the *parent* (containing) [RequirementDefinition]. */
    val parentRequirementId: String,
    /** Id of the *child* (contained) [RequirementDefinition]. */
    val childRequirementId: String,
)

/**
 * **Parametric Diagram** (PAR) — V2.0.12 closing wave of the SysML 2
 * diagram-type series at 8/8.
 *
 * Shows the *constraint topology* of a system — which mathematical
 * relationships hold between attributes of different parts:
 *  - [dev.kuml.sysml2.ConstraintDefinition]s appear as three-compartment
 *    boxes (`«constraint»` stereotype + name + expression body + parameter
 *    list). Each constraint exposes typed parameter *pins* on its edge with
 *    [dev.kuml.sysml2.ConstraintParameterDirection] (in / out / inout).
 *  - [PartDefinition]s appear as regular BDD-style boxes — they carry the
 *    attribute references that the constraint pins bind to. Parametric
 *    diagrams routinely include the constrained parts so attributes can be
 *    referenced; without the parts visible, only constraint-to-constraint
 *    bindings can be drawn (which is rare for an MVP).
 *  - [dev.kuml.sysml2.BindingConnectorUsage]s are auto-included from
 *    `Sysml2Model.usages` whenever both endpoints resolve (via
 *    **longest-prefix-match**, the IBD convention from V2.0.6) to visible
 *    elements — **Pattern A**, the same convention as V2.0.6 IBD /
 *    V2.0.9 STM / V2.0.10 ACT. Bindings live on the *model* (not on the
 *    diagram) because they ARE the constraint topology's runtime identity,
 *    which the future parametric solver wave needs.
 *
 * Classical example: Newton's second law `F = m·a` parametrically bound to
 * a vehicle's `force`, `mass`, `acceleration` attributes. Three bindings
 * (`m ↔ Vehicle.mass`, `a ↔ Vehicle.acceleration`, `F ↔ Vehicle.force`)
 * make the constraint topology explicit so a future parametric solver can
 * propagate values from the inputs to the outputs.
 *
 * V2.0.12 MVP scope (per the wave plan):
 *  - Flat constraint topology: no nested / composite constraints (one
 *    constraint that includes another via a constraint-usage). The
 *    [dev.kuml.sysml2.ConstraintUsage] metamodel type exists for that future
 *    polish; the bridge does not currently consume it.
 *  - Raw-string constraint expression (see [dev.kuml.sysml2.ConstraintDefinition]
 *    KDoc for the architecture decision rationale — typed expression AST is
 *    a separate cross-cutting V2.x wave).
 *  - Bindings render as plain solid edges between the two nodes resolved by
 *    longest-prefix-match. Parameter-pin endpoint anchoring (drawing the
 *    edge directly to the pin position rather than the node centroid) is
 *    V2.x polish — same `EdgeRendererDispatcher` lookup-miss limitation as
 *    UC / REQ / STM / ACT.
 *  - Equation rendering with MathJax / KaTeX in SVG is V2.x; today the
 *    expression body is monospaced raw text.
 *  - Solver hookup — parametric value propagation belongs to the
 *    Behaviour-Runtime line; V2.0.12 only captures the structural projection.
 *  - PNG export: V2.x (same as every other SysML 2 diagram type).
 */
@Serializable
public data class ParDiagram(
    override val name: String,
    /**
     * Ids of [dev.kuml.sysml2.ConstraintDefinition]s and [PartDefinition]s
     * (whose attributes are referenced by constraint parameters) to display.
     * Bindings from [Sysml2Model.usages] whose
     * [dev.kuml.sysml2.BindingConnectorUsage.sourceEndId] AND `targetEndId`
     * both resolve via longest-prefix-match to elements in this set are
     * auto-included by the bridge. Order is preserved so layout /
     * serialisation / diff stay deterministic.
     */
    override val elementIds: List<String> = emptyList(),
    override val noteIds: List<String> = emptyList(),
    override val layout: Sysml2LayoutSpec? = null,
) : Sysml2Diagram
