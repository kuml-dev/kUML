package dev.kuml.sysml2

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.kerml.KermlMultiplicity
import dev.kuml.kerml.KermlNamespaceMember
import kotlinx.serialization.Serializable

/**
 * Sealed root for every SysML 2 **usage** — the "where is it used" side of
 * the definition/usage duality.
 *
 * A SysML 2 usage is structurally a KerML feature with the additional
 * `definitionId` reference. The MVP exposes the four usages that BDD
 * actually renders: [PartUsage], [AttributeUsage], [PortUsage],
 * [ConnectionUsage].
 *
 * Why a separate root from [Sysml2Definition]: definitions sit on the
 * KerML *type* side, usages on the *feature* side. They are both
 * [Sysml2Element]s but they specialise different KerML markers.
 */
@Serializable
public sealed interface Sysml2Usage :
    Sysml2Element,
    KermlNamespaceMember {
    /** Id of the [Sysml2Definition] this usage refers to. */
    public val definitionId: String

    /** Inherited from the underlying KerML feature. */
    public val multiplicity: KermlMultiplicity
}

/**
 * `engine : Engine` — a part-usage anchored on a [PartDefinition].
 *
 * The bread-and-butter element inside another `PartDefinition`: it states
 * that the containing part has a sub-part of the referenced type and
 * multiplicity.
 */
@Serializable
public data class PartUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /**
     * `true` for a reference part (`ref part`): the owner merely references the
     * part (aggregation, hollow diamond in a BDD) instead of owning it
     * (composition, filled diamond).
     */
    val isReference: Boolean = false,
) : Sysml2Usage

/**
 * `mass : Mass = 1500[kg]` — an attribute usage with an optional default
 * expression in raw source form.
 *
 * V2.0.3 stores the default as a string; a typed expression tree lands in
 * a follow-up V2.x wave alongside the action / constraint surfaces.
 */
@Serializable
public data class AttributeUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val defaultExpression: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `port inlet : Inlet` — a port usage typed by a [PortDefinition].
 *
 * The simplest port shape is enough for the BDD MVP. Directionality
 * (`in`/`out`/`inout`) and conjugation (`~Inlet`) are V2.x.
 */
@Serializable
public data class PortUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Declared direction of the port as drawn (`null` = undirected). */
    val direction: PortDirection? = null,
    /** `true` for a conjugated port (`~PortDef`): flow directions are inverted. */
    val isConjugated: Boolean = false,
    /** Label position hint (PAL Welle B); [PortLabelAt.Auto] = the label planner decides. */
    val labelAt: PortLabelAt = PortLabelAt.Auto,
    /** Script line of the `port(...)` call, recorded only when [labelAt] is not `Auto` (for the `KUML-IBD-W001` warning). */
    val labelAtLine: Int? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `in item fuel : Fuel` inside a port definition — a flow property.
 *
 * The [definitionId] references the item type (any definition id). The
 * [direction] is the declared direction; use
 * [effectiveDirection] to account for port conjugation.
 */
@Serializable
public data class FlowPropertyUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val direction: PortDirection,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `flow of Fuel from tank.out to engine.in` — an item flow between two
 * endpoints (qualified `Owner::part::port` ids). The [definitionId] is the
 * item type; [viaConnectionId] optionally names the connection usage the flow
 * is carried by (drawn as a mid-arrow on that connector).
 */
@Serializable
public data class FlowUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val sourceEndId: String,
    val targetEndId: String,
    val viaConnectionId: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage {
    /** Alias for [definitionId]: the id of the transported item type. */
    val itemTypeId: String get() = definitionId
}

/**
 * `allocate Behavior to Block` — an allocation of one element onto another.
 * Both ids must reference definitions or usages of the model.
 */
@Serializable
public data class AllocationUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.allocation",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val sourceId: String,
    val targetId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `connect inlet to outlet` — a connection-usage on a part definition.
 *
 * Endpoints reference the SysML 2 element ids of the two ends. Both ends
 * are usually [PortUsage]s in a BDD/IBD context, but in V2.0.3 we keep the
 * end model flexible (`String` id) so connections can reference other
 * element kinds without a metamodel rewrite.
 */
@Serializable
public data class ConnectionUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source endpoint (typically a [PortUsage]). */
    val sourceEndId: String,
    /** Id of the target endpoint (typically a [PortUsage]). */
    val targetEndId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /** Direction of the connection; [ConnectionDirection.FORWARD] draws an open arrow head at the target end. */
    val direction: ConnectionDirection = ConnectionDirection.NONE,
) : Sysml2Usage

/** Direction of a [ConnectionUsage] in the IBD (Nacharbeit 47): `NONE` = plain structural link, `FORWARD` = source to target. */
@Serializable
public enum class ConnectionDirection { NONE, FORWARD }

/**
 * `actor reader : Reader` — V2.0.7 actor-usage, typed by an
 * [dev.kuml.sysml2.ActorDefinition].
 *
 * Sits in the metamodel for symmetry with [PartUsage] and so that future
 * UC-Diagram polish (system-boundary frames hosting actor-usages on the
 * frame edge) has a clean attachment point. The V2.0.7 bridge does not
 * currently consume actor-usages — UC diagrams render *actor definitions*
 * directly via [dev.kuml.sysml2.UcDiagram.elementIds].
 */
@Serializable
public data class ActorUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `usecase borrowBook : BorrowBook` — V2.0.7 use-case-usage, typed by a
 * [dev.kuml.sysml2.UseCaseDefinition].
 *
 * Symmetric to [ActorUsage]; the V2.0.7 MVP renders [UseCaseDefinition]s
 * directly and does not consume use-case-usages from the bridge.
 */
@Serializable
public data class UseCaseUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `«include» BorrowBook ⟶ Authenticate` — V2.0.7 include-relationship-usage.
 *
 * Captures that the use case [sourceUseCaseId] *always* includes the
 * behaviour of [targetUseCaseId] (e.g. `BorrowBook` always runs
 * `Authenticate` as a prerequisite).
 *
 * `definitionId` carries the target use-case definition id so existing
 * KerML-aware tooling sees the include as "a usage typed by the included
 * use case". The V2.0.7 bridge primarily uses the diagram-level
 * [dev.kuml.sysml2.UcInclude] edge entries; this metamodel type exists for
 * future-proofing and symmetry with [ConnectionUsage].
 */
@Serializable
public data class IncludeUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source [UseCaseDefinition] (the *including* use case). */
    val sourceUseCaseId: String,
    /** Id of the target [UseCaseDefinition] (the *included* use case). */
    val targetUseCaseId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `«extend» PayLateFee ⟶ ReturnBook` — V2.0.7 extend-relationship-usage.
 *
 * Captures that the use case [sourceUseCaseId] *optionally* extends the
 * behaviour of [targetUseCaseId] (e.g. `PayLateFee` extends `ReturnBook`
 * only when there is an actual fee to settle).
 *
 * Same metamodel rationale as [IncludeUsage]; the bridge primarily uses
 * the diagram-level [dev.kuml.sysml2.UcExtend] entries.
 */
@Serializable
public data class ExtendUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source [UseCaseDefinition] (the *extending* use case). */
    val sourceUseCaseId: String,
    /** Id of the target [UseCaseDefinition] (the *extended* use case). */
    val targetUseCaseId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `requirement topSpeed : TopSpeedRequirement` — V2.0.8 requirement-usage,
 * typed by a [dev.kuml.sysml2.RequirementDefinition].
 *
 * Symmetric to [ActorUsage] / [UseCaseUsage]; the V2.0.8 MVP renders
 * [RequirementDefinition]s directly and does not consume requirement-usages
 * from the bridge. Lives in the metamodel for completeness so future
 * polish waves (nested requirement-usages, requirement specialisation) have
 * a clean attachment point. The SVG renderer falls back to the generic
 * usage-box dispatch (with `«requirement»` stereotype).
 */
@Serializable
public data class RequirementUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `state s1 : State1` — V2.0.9 state-usage, typed by a
 * [dev.kuml.sysml2.StateDefinition].
 *
 * Carried for symmetry with [ActorUsage] / [UseCaseUsage] /
 * [RequirementUsage]. The V2.0.9 MVP renders
 * [dev.kuml.sysml2.StateDefinition]s directly (via the diagram-level
 * [dev.kuml.sysml2.StmDiagram.elementIds]) and does not consume state-usages
 * from the bridge; the SVG renderer falls back to the generic usage-box
 * dispatch.
 *
 * Lives in the metamodel for completeness so future polish waves (nested
 * state-usages, state specialisation, composite state membership) have a
 * clean attachment point.
 */
@Serializable
public data class StateUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `action act1 : Action1` — V2.0.10 action-usage, typed by an
 * [dev.kuml.sysml2.ActionDefinition].
 *
 * Carried for symmetry with [ActorUsage] / [UseCaseUsage] /
 * [RequirementUsage] / [StateUsage]. The V2.0.10 MVP renders
 * [dev.kuml.sysml2.ActionDefinition]s directly (via the diagram-level
 * [dev.kuml.sysml2.ActDiagram.elementIds]) and does not consume action-usages
 * from the bridge; the SVG renderer falls back to the generic usage-box
 * dispatch.
 *
 * Lives in the metamodel for completeness so future polish waves (nested
 * action-usages, sub-activity refinement, pin-typed action ports) have a
 * clean attachment point.
 */
@Serializable
public data class ActionUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `partition p : Customer` — V2.0.16 activity-partition-usage, typed by an
 * [dev.kuml.sysml2.ActivityPartitionDefinition].
 *
 * Carried for symmetry with [ActorUsage] / [UseCaseUsage] / [RequirementUsage] /
 * [StateUsage] / [ActionUsage] / [LifelineUsage] / [ConstraintUsage]. The
 * V2.0.16 MVP renders [dev.kuml.sysml2.ActivityPartitionDefinition]s indirectly
 * via the layout-bridge's group emission (the renderer never draws a
 * partition-usage as a top-level node — partitions surface as lane
 * containers), but the dispatcher still needs a branch so a direct call from
 * a unit test does not fall back to the UML usage path. The SVG renderer
 * falls back to the generic usage-box dispatch.
 *
 * Lives in the metamodel for completeness so future polish waves (nested
 * partitions, partition-usage on a sub-activity, horizontal lanes) have a
 * clean attachment point.
 */
@Serializable
public data class ActivityPartitionUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `flow A → B` — V2.0.10 **control flow** edge between two
 * [dev.kuml.sysml2.ActionDefinition]s (or activity-node pseudo-nodes).
 *
 * Carries the SysML 2 token-passing semantics: a token leaves [sourceNodeId]
 * and arrives at [targetNodeId]. Optional [guard] expression (`[guard]`)
 * gates the flow at runtime; raw string in V2.0.10 MVP, identical reasoning
 * to the V2.0.9 transition guard.
 *
 * The default [definitionId] is the synthetic `"sysml2.controlFlow"` literal
 * so the [Sysml2Usage]-contract is satisfied without forcing callers to
 * declare a `ControlFlowDefinition` — control flows have no SysML 2
 * *definition* counterpart; they are pure usages between two activity-node
 * definitions.
 *
 * Edge id convention (set by the DSL):
 * `controlFlow:<sourceNodeId>::<targetNodeId>` — deterministic, readable,
 * collision-free for unique node-pairs. Callers can override the id when
 * two distinct control flows connect the same pair (e.g. when a Decision
 * fans out via two guarded edges to the same Merge).
 */
@Serializable
public data class ControlFlowUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.controlFlow",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source [dev.kuml.sysml2.ActionDefinition] (any activity-node kind). */
    val sourceNodeId: String,
    /** Id of the target [dev.kuml.sysml2.ActionDefinition] (any activity-node kind). */
    val targetNodeId: String,
    /** Optional guard expression (`"valid"`, `"!error"`). Raw string in V2.0.10 MVP. */
    val guard: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /** Wave C2 — interrupting flow: drawn with a lightning-bolt kink, cancels the enclosing region. */
    val interrupts: Boolean = false,
) : Sysml2Usage

/**
 * `flow A → B of Order` — V2.0.10 **object flow** edge between two
 * [dev.kuml.sysml2.ActionDefinition]s.
 *
 * Same shape as [ControlFlowUsage] plus an [objectType] slot that records
 * the type of the object the token carries (`"Order"`, `"Document"`). Raw
 * string in V2.0.10 MVP; a typed reference to a [PartDefinition] /
 * [AttributeDefinition] is V2.x polish — keeping the slot a string unblocks
 * rendering and Behaviour-Runtime hookup without committing to a typed
 * object-flow semantics that is still under discussion.
 *
 * The default [definitionId] is the synthetic `"sysml2.objectFlow"` literal
 * so the [Sysml2Usage]-contract is satisfied without forcing callers to
 * declare an `ObjectFlowDefinition`.
 *
 * Edge id convention (set by the DSL):
 * `objectFlow:<sourceNodeId>::<targetNodeId>`.
 */
@Serializable
public data class ObjectFlowUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.objectFlow",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source [dev.kuml.sysml2.ActionDefinition] (any activity-node kind). */
    val sourceNodeId: String,
    /** Id of the target [dev.kuml.sysml2.ActionDefinition] (any activity-node kind). */
    val targetNodeId: String,
    /**
     * Optional type of the object the token carries (`"Order"`, `"Document"`).
     * Raw string in V2.0.10 MVP; typed reference to a [PartDefinition] /
     * [AttributeDefinition] is V2.x polish.
     */
    val objectType: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /** Wave C2 — interrupting flow, see [ControlFlowUsage.interrupts]. */
    val interrupts: Boolean = false,
    /** Wave C2 — name of an output pin on the source action; the edge starts at that pin. */
    val sourcePin: String? = null,
    /** Wave C2 — name of an input pin on the target action; the edge ends at that pin. */
    val targetPin: String? = null,
) : Sysml2Usage

/**
 * Wave C2 — exception handler: when [protectedNodeId] raises an exception of type [exceptionType],
 * control passes to [handlerNodeId]. Drawn as a lightning-bolt edge labelled with the exception
 * type and a small pin square on the handler.
 *
 * Edge id convention: the handler usage id itself (`exceptionHandler:<protected>::<handler>`).
 */
@Serializable
public data class ExceptionHandlerUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.exceptionHandler",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the protected [dev.kuml.sysml2.ActionDefinition]. */
    val protectedNodeId: String,
    /** Id of the handler [dev.kuml.sysml2.ActionDefinition] (an action or call-behavior). */
    val handlerNodeId: String,
    /** Exception type label (`"IOError"`). */
    val exceptionType: String,
    /** Optional name of an input pin on the handler that receives the exception object. */
    val handlerPin: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `lifeline browser : Browser` — V2.0.11 lifeline-usage, typed by a
 * [dev.kuml.sysml2.LifelineDefinition].
 *
 * Carried for symmetry with [ActorUsage] / [UseCaseUsage] / [RequirementUsage]
 * / [StateUsage] / [ActionUsage]. The V2.0.11 MVP renders
 * [dev.kuml.sysml2.LifelineDefinition]s directly (via the diagram-level
 * [dev.kuml.sysml2.SeqDiagram.elementIds]) and does not consume
 * lifeline-usages from the bridge; the SVG renderer falls back to the generic
 * usage-box dispatch.
 *
 * Lives in the metamodel for completeness so future polish waves (nested
 * sub-interactions, lifeline specialisation, multi-actor scenarios) have a
 * clean attachment point.
 */
@Serializable
public data class LifelineUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `message login(user, pwd) : Browser → AuthService [seqNo=2]` — V2.0.11
 * message-usage between two [dev.kuml.sysml2.LifelineDefinition]s.
 *
 * Carries the four SysML 2 concrete-syntax slots of a sequence-diagram
 * message:
 *  - [sourceLifelineId] / [targetLifelineId] — the two endpoints. Self-calls
 *    (`sourceLifelineId == targetLifelineId`) render as a small U-shape
 *    arrow on the source lifeline (V2.0.11 MVP — richer execution-specification
 *    visuals are V2.x).
 *  - [seqNo] — primary ordering key. Determines the vertical Y position of
 *    the message arrow in the SEQ diagram. The renderer sorts by [seqNo]
 *    ascending; messages with the same [seqNo] are stably ordered by id.
 *  - [messageLabel] — human-readable label rendered above the arrow
 *    (e.g. `"login(user, pwd)"`, `"sessionToken"`). Raw string in V2.0.11
 *    MVP — typed signature parsing is V2.x.
 *  - [kind] — Sync / Async / Reply discriminator (see [MessageKind]).
 *
 * **Architecture note — Messages are NOT LayoutGraph edges.** Unlike STM
 * transitions or ACT flows, SEQ messages do not produce [dev.kuml.layout.LayoutEdge]
 * entries in the layout graph. The reason is that ELK's hierarchical layout
 * is unfit for sequence diagrams: messages are not "edges to route" — they
 * are horizontal arrows at sequence-indexed Y positions between fixed-X
 * lifeline lanes. The Bridge therefore emits only the lifelines as nodes
 * (ELK arranges them as a horizontal row), and the SVG renderer draws
 * messages **directly** after the standard node loop, computing Y from
 * [seqNo] and X from the source / target lifeline centres. See
 * [dev.kuml.layout.bridge.Sysml2LayoutBridge.toLayoutGraph] (SEQ overload)
 * and [dev.kuml.io.svg.sysml2.renderSysml2SeqMessage] for the full design.
 *
 * The default [definitionId] is the synthetic `"sysml2.message"` literal so
 * the [Sysml2Usage]-contract is satisfied without forcing callers to declare
 * a `MessageDefinition` — messages have no SysML 2 *definition* counterpart;
 * they are pure usages between two lifeline definitions.
 *
 * Edge id convention (set by the DSL):
 * `message:<sourceLifelineId>-<targetLifelineId>-<seqNo>` — deterministic,
 * readable, collision-free for unique (source, target, seqNo) triples. The
 * dash separator (vs `::`) keeps the id readable when the same lifeline pair
 * exchanges many messages.
 */
@Serializable
public data class MessageUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.message",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Source lifeline id (a [dev.kuml.sysml2.LifelineDefinition] id). */
    val sourceLifelineId: String,
    /** Target lifeline id (a [dev.kuml.sysml2.LifelineDefinition] id). */
    val targetLifelineId: String,
    /** Sequence index — primary ordering key for vertical position. */
    val seqNo: Int,
    /** Human-readable label rendered above the arrow (e.g. `"login(user, pwd)"`). */
    val messageLabel: String,
    /** Sync / Async / Reply. */
    val kind: MessageKind = MessageKind.Sync,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `transition Off → Red trigger 'powerOn' guard '…' effect '…'` — V2.0.9
 * transition usage between two [dev.kuml.sysml2.StateDefinition]s (or
 * pseudo-states).
 *
 * Carries the four SysML 2 concrete-syntax slots of a transition:
 *  - [sourceStateId] / [targetStateId] — the two endpoints. The bridge
 *    silently drops transitions whose endpoints aren't both in the diagram's
 *    visible node set (validator's job to flag dangling refs).
 *  - [trigger] — the optional event that fires the transition
 *    (`"timer60s"`, `"buttonPressed"`, …). Raw string in V2.0.9 MVP.
 *  - [guard] — the optional OCL-subset boolean guard
 *    (`"speed > 0"`, `"!charging"`). Raw string in V2.0.9 MVP.
 *  - [effect] — the optional action emitted when the transition fires
 *    (`"switchLights('green')"`). Raw string in V2.0.9 MVP.
 *
 * The default [definitionId] is the synthetic `"sysml2.transition"` literal
 * so the [Sysml2Usage]-contract is satisfied without forcing callers to
 * declare a `TransitionDefinition` — transitions have no SysML 2 *definition*
 * counterpart; they are pure usages between two state definitions.
 *
 * Edge id convention (set by the DSL):
 * `transition:<sourceStateId>::<targetStateId>` — deterministic, readable,
 * collision-free for unique state-pairs. Callers can override the id when
 * two distinct transitions connect the same pair of states.
 */
@Serializable
public data class TransitionUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.transition",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the source [dev.kuml.sysml2.StateDefinition] (or pseudo-state). */
    val sourceStateId: String,
    /** Id of the target [dev.kuml.sysml2.StateDefinition] (or pseudo-state). */
    val targetStateId: String,
    /** Optional event that fires the transition (e.g. `"timer60s"`). */
    val trigger: String? = null,
    /** Optional OCL-subset boolean guard (e.g. `"speed > 0"`). */
    val guard: String? = null,
    /** Optional action emitted when the transition fires. */
    val effect: String? = null,
    /**
     * Optional time trigger (`after` / `at`); combinable with [trigger]: either the trigger event or
     * the timer expiry fires the transition (wave 2D-a; the former checker code 124 was removed).
     */
    val timer: TransitionTimer? = null,
    /** Whether [guard] is an evaluable expression or free-text prose. */
    val guardKind: GuardKind = GuardKind.Expression,
    /** Show [name] as `name:` in front of the edge label (default `false`, omitted from JSON). */
    val showName: Boolean = false,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `constraint c1 : ConstraintDef` — V2.0.12 constraint-usage, typed by a
 * [dev.kuml.sysml2.ConstraintDefinition].
 *
 * Carried for symmetry with [ActorUsage] / [UseCaseUsage] / [RequirementUsage]
 * / [StateUsage] / [ActionUsage] / [LifelineUsage]. The V2.0.12 MVP renders
 * [dev.kuml.sysml2.ConstraintDefinition]s directly (via the diagram-level
 * [dev.kuml.sysml2.ParDiagram.elementIds]) and does not consume
 * constraint-usages from the bridge; the SVG renderer falls back to the
 * generic usage-box dispatch.
 *
 * Lives in the metamodel for completeness so future polish waves (composite
 * constraints — one constraint includes another via a constraint-usage,
 * parametric solver hookups, OCL-subset constraint expressions) have a clean
 * attachment point.
 */
@Serializable
public data class ConstraintUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String,
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * `bind c.F = v.force` — V2.0.12 **binding-connector usage** between a
 * constraint parameter pin and an attribute reference (or between two
 * constraint parameters, when a composite constraint forwards values to a
 * sub-constraint).
 *
 * Carries the SysML 2 concrete-syntax slots of a binding:
 *  - [sourceEndId] / [targetEndId] — the two endpoints. Typically the source
 *    is a constraint-parameter pin (`"NewtonsLaw::m"`) and the target is an
 *    attribute reference on a part (`"Vehicle::mass"`); the metamodel keeps
 *    both as raw strings so any endpoint shape works (composite-constraint
 *    parameter chaining, attribute → attribute bindings, …).
 *
 *    Endpoint resolution follows the **longest-prefix-match** convention from
 *    [ConnectionUsage] (V2.0.6 IBD): the bridge picks the longest visible
 *    element id that is a prefix of the endpoint id. So
 *    `"Vehicle::mass"` resolves to the visible `Vehicle` node (when the
 *    bridge has the constrained part visible), and `"NewtonsLaw::m"` resolves
 *    to the visible `NewtonsLaw` constraint node.
 *
 *    Dangling bindings (endpoints that resolve to nothing) are silently
 *    dropped by the bridge — validator's job to flag them.
 *
 * The default [definitionId] is the synthetic `"sysml2.bindingConnector"`
 * literal so the [Sysml2Usage]-contract is satisfied without forcing callers
 * to declare a `BindingConnectorDefinition` — bindings have no SysML 2
 * *definition* counterpart; they are pure usages between two endpoints.
 *
 * Edge id convention (set by the DSL):
 * `binding:<sourceEndId>::<targetEndId>` — deterministic, readable,
 * collision-free for unique (source, target) pairs. Callers can override the
 * id when two distinct bindings connect the same pair.
 *
 * V2.0.12 MVP scope:
 *  - Bindings render as plain edges between the two nodes resolved by
 *    longest-prefix-match. Parameter-pin endpoint anchoring (drawing the
 *    edge directly to the pin position rather than the node centroid) is
 *    V2.x polish — same `EdgeRendererDispatcher` lookup-miss limitation as
 *    UC / REQ / STM / ACT.
 *  - No typed binding semantics; the future parametric solver wave will
 *    introduce a typed BindingConnectorDefinition + propagation rules.
 */
@Serializable
public data class BindingConnectorUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.bindingConnector",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /**
     * Id of the source endpoint — typically a synthetic
     * `"<constraintId>::<paramName>"` for a constraint-parameter pin, or
     * a `"<partId>::<attrName>"` for an attribute usage. The bridge resolves
     * by longest-prefix-match against the visible-element ids.
     */
    val sourceEndId: String,
    /** Id of the target endpoint — same shape as [sourceEndId]. */
    val targetEndId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * Combined Fragment usage — a framed sub-region of a sequence diagram that
 * wraps a range of messages with an interaction operator (V2.0.15).
 *
 * V2.0.15 MVP: flat (no nesting). Nested CFs (alt within loop) are V2.x —
 * they need a tree representation and a recursive layout pass.
 *
 * The frame is rendered as a dashed rectangle enclosing all lifelines'
 * vertical lines from the first to the last operand's seqNo range, with
 * an operator-tag pentagon at the top-left and a horizontal separator
 * between operands.
 *
 * Architecture note — like [MessageUsage], CombinedFragments are NOT
 * LayoutGraph edges. The bridge only uses them to extend the lifeline
 * height calculation so the frame has vertical room. The SVG renderer
 * reads them directly from `model.usages` after rendering exec-specs +
 * before rendering messages (so messages appear on top of the frame).
 *
 * The default [definitionId] is the synthetic `"sysml2.combinedFragment"`
 * literal so the [Sysml2Usage]-contract is satisfied without forcing
 * callers to declare a `CombinedFragmentDefinition` — combined fragments
 * have no SysML 2 *definition* counterpart.
 *
 * V2.x — out of scope:
 *  - Nested combined fragments (CF inside CF).
 *  - The remaining 4 operators (assert / neg / consider / ignore).
 *  - LaTeX rendering — SVG-only in V2.0.15.
 */
@Serializable
public data class CombinedFragmentUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.combinedFragment",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** The interaction operator (`Alt` / `Opt` / `Loop` / etc.). */
    val operator: CombinedFragmentOperator,
    /** Operands ordered top-to-bottom. At least one is expected. */
    val operands: List<CombinedFragmentOperand>,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /**
     * C3: id of the enclosing [CombinedFragmentUsage] when this fragment is nested inside an operand
     * of another fragment; `null` for a top-level fragment (the default, also for all older models).
     */
    val parentFragmentId: String? = null,
    /** C3: index into the parent's [operands] that contains this fragment; only meaningful with [parentFragmentId]. */
    val parentOperandIndex: Int? = null,
) : Sysml2Usage

/**
 * Execution Specification — the thin vertical "activation bar" rendered on
 * a lifeline when it is actively processing a message (V2.0.15). Spans
 * [startSeqNo] to [endSeqNo] (inclusive) on the named lifeline.
 *
 * V2.0.15 MVP: flat (no nested exec-specs). Nested activations are V2.x.
 *
 * Architecture note — like [MessageUsage] and [CombinedFragmentUsage], the
 * exec-spec is NOT a LayoutGraph edge. The bridge only uses it to extend
 * the lifeline height calculation; the SVG renderer reads it directly from
 * `model.usages` before rendering messages so the activation bar sits
 * underneath message arrows.
 *
 * The default [definitionId] is the synthetic `"sysml2.executionSpec"`
 * literal so the [Sysml2Usage]-contract is satisfied without forcing
 * callers to declare an `ExecutionSpecificationDefinition` —
 * execution-specifications have no SysML 2 *definition* counterpart.
 *
 * V2.x — out of scope:
 *  - Nested exec-specs (overlapping activations on the same lifeline).
 *  - LaTeX rendering — SVG-only in V2.0.15.
 */
@Serializable
public data class ExecutionSpecificationUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.executionSpec",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Id of the lifeline that owns this activation. */
    val lifelineId: String,
    /** Sequence number when the activation starts (inclusive). */
    val startSeqNo: Int,
    /** Sequence number when the activation ends (inclusive). */
    val endSeqNo: Int,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * C3 — Interaction use (`ref`): a frame that references another interaction and spans the given
 * [lifelineIds] at row [seqNo]. The reference is plain text, never a link.
 */
@Serializable
public data class InteractionUseUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.interactionUse",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    /** Name of the referenced interaction (shown inside the frame). */
    val refersTo: String,
    /** Covered lifelines; the frame spans from the leftmost to the rightmost of them. */
    val lifelineIds: List<String>,
    val seqNo: Int,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/**
 * C3 — Duration constraint (`{0..3s}`) on one [lifelineId], drawn as a vertical bracket from row
 * [fromSeqNo] to row [toSeqNo] next to the lifeline.
 */
@Serializable
public data class DurationConstraintUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.durationConstraint",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val lifelineId: String,
    val fromSeqNo: Int,
    val toSeqNo: Int,
    /** Constraint text without braces, e.g. `0..3s`. */
    val expression: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage

/** C3 — Time observation (`t = now`): a small tick on [lifelineId] at row [seqNo], labelled with [name]. */
@Serializable
public data class TimeObservationUsage(
    override val id: String,
    override val name: String,
    override val qualifiedName: String = name,
    override val definitionId: String = "sysml2.timeObservation",
    override val multiplicity: KermlMultiplicity = KermlMultiplicity.EXACTLY_ONE,
    val lifelineId: String,
    val seqNo: Int,
    /** Optional text after the name (`name = label`); `null` shows only the name (PAL wave 2F). */
    val label: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : Sysml2Usage
