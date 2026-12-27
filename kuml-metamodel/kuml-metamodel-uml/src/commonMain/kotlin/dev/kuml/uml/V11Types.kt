package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// ─────────────────────────────────────────────────────────────────────────────
// V1.1 — new metamodel types added to support the remaining UML 2.x diagram
// types. Kept in a single file so the addition is easy to spot in git blame.
//
// Each section below holds the minimum types needed to make its diagram
// renderable in the V1.1 first-cut. More exotic UML 2.x specialisations
// (e.g. structured activities, ports on nodes, full collaboration roles)
// remain deferred to V2.
// ─────────────────────────────────────────────────────────────────────────────

// ── Deployment ───────────────────────────────────────────────────────────────

/**
 * A UML 2.x deployment node — a runtime execution environment that hosts
 * artifacts. Renders as a 3D cube. Nested [children] are supported (e.g. a
 * "Cluster" node containing several "Pod" nodes).
 *
 * @property nodeKind `"node"` for hardware, `"executionEnvironment"` for a
 *  software container (renders with the `«executionEnvironment»` stereotype), `"device"` for a
 *  physical device; see [UmlNodeKinds].
 */
@Serializable
public data class UmlNode(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val nodeKind: String = "node",
    val children: List<UmlNamedElement> = emptyList(),
    val artifacts: List<UmlArtifact> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

/** The node kinds the exporters and the validator know (`KUML-UML-W031` for any other value). */
public object UmlNodeKinds {
    public const val NODE: String = "node"
    public const val EXECUTION_ENVIRONMENT: String = "executionEnvironment"
    public const val DEVICE: String = "device"
    public val ALL: Set<String> = setOf(NODE, EXECUTION_ENVIRONMENT, DEVICE)
}

/**
 * A UML 2.x artifact — a physical piece of information that can be deployed
 * onto a [UmlNode] (e.g. a JAR, a Docker image, a config file).
 */
@Serializable
public data class UmlArtifact(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val fileName: String? = null,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

/**
 * A deployment specification (UML 2.5.1, 19.3.2): a set of deployment properties ([properties], plus the
 * [deploymentLocation] and [executionLocation] strings) that configures the deployment of an artifact onto an
 * execution environment. Drawn as a box with the keyword [KEYWORD], the name and a compartment of the properties,
 * connected to the deployed artifact by a dashed arrow ([UmlDeploymentSpecLink]).
 *
 * The specification belongs to one deployment: [deploymentId] is the ID of the `«deploy»` [UmlDependency].
 * Without it the specification is not attached (`KUML-UML-W033`).
 *
 * @property fileName Name of the file the specification is stored in, if any.
 * @property deploymentId ID of the `«deploy»` dependency this specification configures.
 * @property deploymentLocation Where the artifact is placed on the target, as text.
 * @property executionLocation Where the artifact is executed, as text.
 * @property properties Deployment properties in declaration order.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlDeploymentSpecification(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fileName: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val deploymentId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val deploymentLocation: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val executionLocation: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val properties: List<UmlDeploymentSpecProperty> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable {
    public companion object {
        /** The keyword in the header of the box and on the line to the artifact. */
        public const val KEYWORD: String = "«deployment spec»"
    }
}

/** One deployment property of a [UmlDeploymentSpecification]: `name: type = value`, type and value are optional text. */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlDeploymentSpecProperty(
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val type: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val value: String? = null,
)

/** The compartment lines of a deployment specification, shared by the size calculation and all renderers. */
public fun UmlDeploymentSpecification.compartmentLines(): List<String> =
    buildList {
        deploymentLocation?.let { add("deploymentLocation: $it") }
        executionLocation?.let { add("executionLocation: $it") }
        for (p in properties) {
            add(p.name + (p.type?.let { ": $it" } ?: "") + (p.value?.let { " = $it" } ?: ""))
        }
    }

// ── Profile ──────────────────────────────────────────────────────────────────

/**
 * A UML 2.x stereotype — a profile extension that can be applied to instances
 * of a metaclass via the `«stereotype»` label.
 */
@Serializable
public data class UmlStereotype(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    /** Metaclass names this stereotype may extend (e.g. `Class`, `Property`). */
    val metaclasses: List<String> = emptyList(),
    /** Tagged-value properties defined on this stereotype. */
    val tagDefinitions: List<UmlProperty> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlNamedElement

// ── Activity ─────────────────────────────────────────────────────────────────

/** Mode of an expansion region (UML 2.5.1 16.12, `ExpansionKind`): how the element executions relate in time. */
@Serializable
public enum class UmlExpansionKind { PARALLEL, ITERATIVE, STREAM }

/**
 * An expansion node of an expansion region (UML 2.5.1 16.12): the element list that goes into the region
 * ([UmlPinDirection.IN]) or comes out of it ([UmlPinDirection.OUT]). Drawn as a row of small cells on the frame.
 *
 * @property type Element type name as text, if any.
 */
@Serializable
public data class UmlExpansionNode(
    val id: String,
    val name: String,
    val direction: UmlPinDirection,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val type: String? = null,
) {
    public companion object {
        /** Upper bound of expansion nodes of one region that validation, XMI, layout and renderers honour. */
        public const val MAX_EXPANSION_NODES: Int = 8
    }
}

/** `true` for an expansion region: a structured action with a mode. Single source for all modules. */
public val UmlActivityNode.isExpansionRegion: Boolean
    get() = expansionMode != null && kind == UmlActivityNodeKind.ACTION && isStructured

/** The expansion node with ID [pinId] of this region (only the first [UmlExpansionNode.MAX_EXPANSION_NODES]), or `null`. */
public fun UmlActivityNode.expansionNode(pinId: String?): UmlExpansionNode? =
    if (pinId == null || !isExpansionRegion) {
        null
    } else {
        expansionNodes.take(UmlExpansionNode.MAX_EXPANSION_NODES).firstOrNull { it.id == pinId }
    }

/**
 * One clause of a conditional node (UML 2.5.1 16.11, wave D7): the nodes of the test section, the nodes of the body section,
 * the decider pin (an output pin of a test node), the body output pins (one per result pin of the conditional) and the
 * clauses that must be tested before this one (`predecessorClauseIds`).
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlClause(
    val id: String,
    val testNodeIds: List<String>,
    val bodyNodeIds: List<String>,
    val deciderPinId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val bodyOutputPinIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val predecessorClauseIds: List<String> = emptyList(),
) {
    public companion object {
        /** Upper bound of clauses of one conditional node (DoS cap). */
        public const val MAX_PER_NODE: Int = 16

        /** Upper bound of nodes of one section (test, body, setup) and of pin ID lists (DoS cap). */
        public const val MAX_SECTION_NODES: Int = 64
    }
}

/** `true` for the three structured control kinds of wave D7: conditional, loop and sequence node. */
public val UmlActivityNodeKind.isStructuredControlKind: Boolean
    get() =
        this == UmlActivityNodeKind.CONDITIONAL_NODE ||
            this == UmlActivityNodeKind.LOOP_NODE ||
            this == UmlActivityNodeKind.SEQUENCE_NODE

/** `true` for a conditional, loop or sequence node (wave D7). */
public val UmlActivityNode.isStructuredControlNode: Boolean
    get() = kind.isStructuredControlKind

/** `true` if this node can own child nodes: a structured action or a structured control node (wave D7). */
public val UmlActivityNode.canOwnChildren: Boolean
    get() = isStructured && (kind == UmlActivityNodeKind.ACTION || kind.isStructuredControlKind)

/** Kind discriminator for [UmlActivityNode] variants. */
@Serializable
public enum class UmlActivityNodeKind {
    /** A unit of executable work (rounded rectangle). */
    ACTION,

    /** Initial pseudo-node (filled circle). */
    INITIAL,

    /** Final activity node (filled circle inside a ring). */
    ACTIVITY_FINAL,

    /** Flow final (circle with X). */
    FLOW_FINAL,

    /** Decision node (diamond). */
    DECISION,

    /** Merge node (diamond, n inputs / 1 output). */
    MERGE,

    /** Fork node (vertical bar). */
    FORK,

    /** Join node (vertical bar, n inputs / 1 output). */
    JOIN,

    /** Object node (rectangle, datum flowing). */
    OBJECT,

    /** Parameter node on the activity frame (UML-0076); needs `parameterId`. */
    ACTIVITY_PARAMETER,

    /**
     * Call behavior action (UML-0083): an action that invokes another activity; needs `calledActivityId`. Drawn like
     * an action with the rake symbol.
     */
    CALL_BEHAVIOR,

    /**
     * Send signal action (UML 2.5.1 16.10.3, wave 79): sends the signal named by `signalName`. Drawn as a convex pentagon
     * pointing right.
     */
    SEND_SIGNAL,

    /**
     * Accept event action (UML 2.5.1 16.10.4, wave 79) with one signal trigger: waits for the signal (signal event)
     * named by `signalName`. Drawn as a rectangle with a notch on the left (concave pentagon).
     */
    ACCEPT_EVENT,

    /**
     * Accept event action with one time-event trigger (UML 2.5.1 13.3.3/16.10.4, wave 79): waits until the time
     * expression `timeExpression` holds. Drawn as an hourglass with the label below.
     */
    ACCEPT_TIME_EVENT,

    /**
     * Data store node (UML 2.5.1 16.3, wave D1): an object node that keeps its tokens and delivers copies. Drawn as a
     * rectangle with the stereotype line `«datastore»`. Carries no pins; only object flows connect to it.
     */
    DATA_STORE,

    /** Create object action (UML 2.5.1 16.8.2, wave D3): creates an instance of the classifier named by `classifierName`. Output pin `result`. */
    CREATE_OBJECT,

    /** Destroy object action (UML 2.5.1 16.8.3, wave D3): destroys the object on the input pin `target`; flags `isDestroyLinks`, `isDestroyOwnedObjects`. */
    DESTROY_OBJECT,

    /** Read self action (UML 2.5.1 16.8.4, wave D3): outputs the context object on the output pin `result`. */
    READ_SELF,

    /** Value specification action (UML 2.5.1 16.8.5, wave D3): outputs the value `valueText` on the output pin `result`. */
    VALUE_SPECIFICATION,

    /** Raise exception action (UML 2.5.1 16.11.3, wave D3): raises the exception object on the input pin `exception`; never ends normally. */
    RAISE_EXCEPTION,

    /** Broadcast signal action (UML 2.5.1 16.10.2, wave D3): broadcasts the signal named by `signalName` with argument input pins. */
    BROADCAST_SIGNAL,

    /** Read variable action (UML 2.5.1 16.9.3.1, wave D4): reads the activity variable `variableId` onto the output pin `result`. */
    READ_VARIABLE,

    /** Add variable value action (UML 2.5.1 16.9.3.3, wave D4): adds the input pin `value` to the variable; `isReplaceAll`, optional pin `insertAt`. */
    ADD_VARIABLE_VALUE,

    /** Remove variable value action (UML 2.5.1 16.9.3.4, wave D4): removes the input pin `value` (or the position `removeAt`) from the variable; `isRemoveDuplicates`. */
    REMOVE_VARIABLE_VALUE,

    /** Clear variable action (UML 2.5.1 16.9.3.2, wave D4): removes all values of the variable; carries no pins. */
    CLEAR_VARIABLE,

    /**
     * Read structural feature action (UML 2.5.1, structural feature actions, wave D5): reads the feature named by
     * `featuringClassifierName` and `structuralFeatureName` of the object on the input pin `object` onto the output pin `result`.
     */
    READ_STRUCTURAL_FEATURE,

    /** Clear structural feature action (wave D5): removes all values of the feature of the object on `object`; optional output pin `result` (the object). */
    CLEAR_STRUCTURAL_FEATURE,

    /**
     * Add structural feature value action (wave D5): adds the input pin `value` to the feature of the object on `object`;
     * `isReplaceAll`, optional pin `insertAt`, optional output pin `result` (the object).
     */
    ADD_STRUCTURAL_FEATURE_VALUE,

    /**
     * Remove structural feature value action (wave D5): removes the input pin `value` (or the position `removeAt`) from the
     * feature of the object on `object`; `isRemoveDuplicates`; optional output pin `result` (the object).
     */
    REMOVE_STRUCTURAL_FEATURE_VALUE,

    /**
     * Read link action (UML 2.5.1, link actions, wave D6): reads the objects at the open end of the association named by
     * `associationName`, given the objects at the other ends (`linkEnds` with a `valuePinId`), onto the output pin `result`.
     */
    READ_LINK,

    /** Create link action (wave D6): creates a link of the association named by `associationName` from the end values in `linkEnds`. */
    CREATE_LINK,

    /** Destroy link action (wave D6): destroys the link of the association named by `associationName` that matches the end values in `linkEnds`. */
    DESTROY_LINK,

    /**
     * Clear association action (wave D6): destroys all links of the association named by `associationName` that the object on
     * the input pin `object` takes part in. It is no link action in UML 2.5.1 (it has no end data).
     */
    CLEAR_ASSOCIATION,

    /**
     * Conditional node (UML 2.5.1 16.11, wave D7): a structured node with [UmlActivityNode.clauses]; the first clause whose
     * test section yields a true decider runs its body section.
     */
    CONDITIONAL_NODE,

    /**
     * Loop node (UML 2.5.1 16.11, wave D7): a structured node with setup, test and body sections, a decider pin and loop
     * variables ([UmlActivityNode.loopVariablePinIds]).
     */
    LOOP_NODE,

    /** Sequence node (UML 2.5.1 16.11, wave D7): a structured node whose direct children run in the order of [UmlActivityNode.executableNodeIds]. */
    SEQUENCE_NODE,
}

/**
 * A UML activity as a frame with parameters (UML-0076). By design the frame is the activity. A diagram holds up to
 * [MAX_PER_DIAGRAM] activities (UML-0077); an activity may sit inside another through [ownerActivityId], up to
 * [MAX_NESTING_DEPTH] levels deep. Activities are listed in preorder (outer before inner). Parameter nodes
 * ([UmlActivityNodeKind.ACTIVITY_PARAMETER]) refer to an entry of [parameters] through `parameterId`.
 *
 * The SVG, LaTeX and Kuiver renderers draw the frames, and Kuiver draws the other activity nodes, pins and edges too
 * (UML-0087; limits: no stereotypes, and an edge bound to a pin ends at the node centre); a call behavior action
 * (UML-0083) shows the rake symbol; the activity script renderer
 * writes them as `activity { … }` blocks. The BPMN export writes a top-level frame as
 * a process and turns the parameters into data inputs and outputs of its `ioSpecification` (UML-0088). XMI carries the activity with its nodes, pins
 * and edges (UML-0080). Partitions ([partitions], UML-0082) and the edge `weight` are in the metamodel and in XMI. Interruptible regions ([regions]) and structured
 * activity nodes ([UmlActivityNode.isStructured]) are in the metamodel, validation, DSL and XMI (UML-0090, wave 54); expansion regions,
 * sub-partitions are in the metamodel, validation, DSL, XMI and drawn as nested swimlanes (UML-0090, wave 63); partition
 * `edge`/`represents`/`isDimension`/`isExternal` are in the metamodel, validation, DSL and XMI (UML-0090, wave 64);
 * drawing of regions and structured nodes: UML-0093. The SVG, LaTeX and Kuiver renderers
 * draw partitions as swimlanes and `weight` as `{weight = n}` (UML-0091; one frame, direction Down). The SVG renderer draws at most
 * [MAX_PARAMETERS] parameters; further ones are ignored silently.
 */
@Serializable
public data class UmlActivity(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameters: List<UmlParameter> = emptyList(),
    /** ID of the activity this activity is nested in (UML-0077); `null` for a top-level activity. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val ownerActivityId: String? = null,
    /**
     * Activity partitions (swimlanes) of this activity (UML-0082). Membership lives at the node, see
     * [UmlActivityNode.partitionIds]. At most [MAX_PARTITIONS] over all levels; sub-partitions are entries of this list
     * that name their super partition ([UmlActivityPartition.superPartitionId], UML-0090). Read the hierarchy through
     * [ActivityPartitionTree].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val partitions: List<UmlActivityPartition> = emptyList(),
    /**
     * Interruptible activity regions of this activity (UML-0090). Membership lives at the node, see
     * [UmlActivityNode.regionIds]; the interrupting edges live at the region. At most [MAX_REGIONS].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val regions: List<UmlInterruptibleRegion> = emptyList(),
    /**
     * Exception handlers of this activity (UML 2.5.1 16.11, wave D1). A handler is not an activity edge; it names the
     * protected node, the handler body and the exception input pin of the body. At most [UmlExceptionHandler.MAX_PER_ACTIVITY].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val exceptionHandlers: List<UmlExceptionHandler> = emptyList(),
    /**
     * Variables of this activity (UML 2.5.1 16.9, wave D4), read and written by the variable actions through
     * [UmlActivityNode.variableId]. At most [MAX_VARIABLES].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val variables: List<UmlVariable> = emptyList(),
) : UmlNamedElement,
    Stereotypable {
    public companion object {
        /** Upper bound of variables per activity that validation, XMI export and import honour (wave D4, DoS cap). */
        public const val MAX_VARIABLES: Int = 64

        /** Upper bound of partitions per activity that validation, XMI export and import honour (UML-0082, DoS cap). */
        public const val MAX_PARTITIONS: Int = 32

        /** Upper bound of interruptible regions per activity that validation, XMI export and import honour (UML-0090, DoS cap). */
        public const val MAX_REGIONS: Int = 32

        /** Upper bound of activities per diagram that validation accepts (UML-0077, DoS cap). */
        public const val MAX_PER_DIAGRAM: Int = 64

        /** Upper bound of nesting levels of activities (UML-0077); a top-level activity has depth 1. */
        public const val MAX_NESTING_DEPTH: Int = 4

        /** Upper bound of parameters that layout and renderer honour (DoS cap). */
        public const val MAX_PARAMETERS: Int = 32

        /** Upper bound of nodes per activity that the XMI export and import honour (DoS cap). */
        public const val MAX_NODES: Int = 2000

        /** Upper bound of edges per activity that the XMI export and import honour (DoS cap). */
        public const val MAX_EDGES: Int = 4000
    }
}

/**
 * A UML 2.x activity-diagram node. The single [kind] discriminator keeps the
 * renderer dispatch on a flat sealed-class equivalent without proliferating
 * specific data classes for each variant.
 */
@Serializable
public data class UmlActivityNode(
    override val id: String,
    override val name: String,
    val kind: UmlActivityNodeKind,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val pins: List<UmlPin> = emptyList(),
    /** Full [UmlParameter.id] of the activity parameter this node shows (kind [UmlActivityNodeKind.ACTIVITY_PARAMETER]). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameterId: String? = null,
    /**
     * Role of this node for an `INOUT` activity parameter shown by two nodes (UML-0078): [UmlParameterNodeRole.INPUT]
     * (left frame edge) or [UmlParameterNodeRole.OUTPUT] (right). `null` = derived from the parameter direction, see
     * [effectiveParameterRole]; also the legacy single `INOUT` node (deprecated, warning `KUML-UML-W025`; an explicit role
     * on a single `INOUT` node gives `KUML-UML-W024`).
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parameterRole: UmlParameterNodeRole? = null,
    /**
     * ID of the activity whose frame holds this node (UML-0077). `null` in a diagram with at most one activity and no
     * nesting (legacy: all nodes belong to that activity); for a parameter node the owner is derived from the parameter.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val ownerActivityId: String? = null,
    /**
     * ID of the activity a [UmlActivityNodeKind.CALL_BEHAVIOR] node calls (UML-0083). Recursion is allowed. An empty
     * [name] shows the name of the called activity, see [displayName]. `null` for every other node kind.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val calledActivityId: String? = null,
    /**
     * Name of the signal (wave 79): the signal a [UmlActivityNodeKind.SEND_SIGNAL] node sends, or the signal of the
     * signal-event trigger of a [UmlActivityNodeKind.ACCEPT_EVENT] node. kUML has no signal classifier in the UML
     * metamodel yet, so the signal is named, not referenced. `null` for every other node kind.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val signalName: String? = null,
    /**
     * Time expression of the time-event trigger of a [UmlActivityNodeKind.ACCEPT_TIME_EVENT] node (wave 79), as text,
     * for example `after 5 min` or `at 18:00`. `null` for every other node kind.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val timeExpression: String? = null,
    /**
     * IDs of the [UmlActivityPartition]s of the owning activity that contain this node (UML-0082). A node may be in
     * several partitions (UML `node.inPartition` is 0..*). At most [MAX_PARTITIONS_PER_NODE], no duplicates.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val partitionIds: List<String> = emptyList(),
    /**
     * IDs of the [UmlInterruptibleRegion]s of the owning activity that contain this node (UML-0090). At most
     * [MAX_REGIONS_PER_NODE], no duplicates.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val regionIds: List<String> = emptyList(),
    /**
     * `true` for a structured activity node (UML-0090): a node of kind [UmlActivityNodeKind.ACTION] that owns child nodes
     * through [parentNodeId]. Renderers and layouts treat it as a plain action (drawing: UML-0093). Only valid on ACTION.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isStructured: Boolean = false,
    /**
     * ID of the structured activity node that owns this node (UML-0090); `null` for a top-level node. The owner must be a
     * node with [isStructured] of the same activity; nesting is at most [MAX_STRUCTURE_DEPTH] levels deep.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parentNodeId: String? = null,
    /**
     * Mode of an expansion region (UML 2.5.1 16.12, UML-0090). Non-null only on a structured action, see
     * [isExpansionRegion]; `null` for every other node.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val expansionMode: UmlExpansionKind? = null,
    /**
     * Expansion nodes (input and output element lists) of an expansion region, at most
     * [UmlExpansionNode.MAX_EXPANSION_NODES]. An edge addresses one through [UmlActivityEdge.sourcePinId] or
     * [UmlActivityEdge.targetPinId] (ID `"<regionId>.<name>"`).
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val expansionNodes: List<UmlExpansionNode> = emptyList(),
    /** Classifier created by a [UmlActivityNodeKind.CREATE_OBJECT] node (wave D3), named, not referenced. `null` otherwise. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val classifierName: String? = null,
    /** Value of a [UmlActivityNodeKind.VALUE_SPECIFICATION] node as text (wave D3). `null` otherwise. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val valueText: String? = null,
    /** UML `DestroyObjectAction.isDestroyLinks` (wave D3); only valid on [UmlActivityNodeKind.DESTROY_OBJECT]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDestroyLinks: Boolean = false,
    /** UML `DestroyObjectAction.isDestroyOwnedObjects` (wave D3); only valid on [UmlActivityNodeKind.DESTROY_OBJECT]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDestroyOwnedObjects: Boolean = false,
    /** ID of the [UmlVariable] of the owning activity that a variable action (wave D4) reads or writes. `null` on other kinds. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val variableId: String? = null,
    /** UML `AddVariableValueAction.isReplaceAll` (wave D4); only valid on [UmlActivityNodeKind.ADD_VARIABLE_VALUE]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isReplaceAll: Boolean = false,
    /** UML `RemoveVariableValueAction.isRemoveDuplicates` (wave D4); only valid on [UmlActivityNodeKind.REMOVE_VARIABLE_VALUE]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isRemoveDuplicates: Boolean = false,
    /** Name of the class that owns the feature a structural feature action (wave D5) accesses; named, not referenced. `null` on other kinds. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val featuringClassifierName: String? = null,
    /** Name of the structural feature (attribute) a structural feature action (wave D5) accesses; named, not referenced. `null` on other kinds. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val structuralFeatureName: String? = null,
    /** Name of the association a link action or clear association action (wave D6) works on; named, not referenced. `null` on other kinds. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val associationName: String? = null,
    /** End data of a link action (wave D6), at most [UmlLinkEndData.MAX_PER_ACTION]; empty on other kinds and on clear association. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val linkEnds: List<UmlLinkEndData> = emptyList(),
    /** Clauses of a [UmlActivityNodeKind.CONDITIONAL_NODE] (wave D7), at most [UmlClause.MAX_PER_NODE]; empty on other kinds. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val clauses: List<UmlClause> = emptyList(),
    /** UML `ConditionalNode.isDeterminate` (wave D7); only valid on a conditional node. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDeterminate: Boolean = false,
    /** UML `ConditionalNode.isAssured` (wave D7); only valid on a conditional node. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isAssured: Boolean = false,
    /** IDs of the setup section nodes of a loop node (wave D7); direct children. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val setupNodeIds: List<String> = emptyList(),
    /** IDs of the test section nodes of a loop node (wave D7); direct children. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val testNodeIds: List<String> = emptyList(),
    /** IDs of the body section nodes of a loop node (wave D7); direct children. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val bodyNodeIds: List<String> = emptyList(),
    /** UML `LoopNode.isTestedFirst` (wave D7); only valid on a loop node. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isTestedFirst: Boolean = false,
    /** ID of the decider pin of a loop node (wave D7): an output pin of a test node. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val deciderPinId: String? = null,
    /** IDs of the body output pins of a loop node (wave D7), one per loop variable. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val bodyOutputPinIds: List<String> = emptyList(),
    /**
     * IDs of the loop variable pins of a loop node (wave D7): output pins of the container that are not drawn on its border.
     * The input pins of the loop node are its loop variable inputs.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val loopVariablePinIds: List<String> = emptyList(),
    /** Execution order of the direct children of a sequence node (wave D7), at most [UmlClause.MAX_SECTION_NODES]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val executableNodeIds: List<String> = emptyList(),
) : UmlNamedElement,
    Stereotypable {
    public companion object {
        /** Upper bound of partition memberships of one node (UML-0082, DoS cap). */
        public const val MAX_PARTITIONS_PER_NODE: Int = 8

        /** Upper bound of region memberships of one node (UML-0090, DoS cap). */
        public const val MAX_REGIONS_PER_NODE: Int = 8

        /** Upper bound of the nesting depth of structured activity nodes (UML-0090); a top-level node has depth 0. */
        public const val MAX_STRUCTURE_DEPTH: Int = 8

        /** Upper bound of the length of [signalName] and [timeExpression] that validation and the exports honour (DoS cap). */
        public const val MAX_EVENT_TEXT_CHARS: Int = 200
    }
}

/** `true` for the event actions of wave 79: send signal, accept event and accept time event. */
public val UmlActivityNodeKind.isEventAction: Boolean
    get() =
        this == UmlActivityNodeKind.SEND_SIGNAL ||
            this == UmlActivityNodeKind.ACCEPT_EVENT ||
            this == UmlActivityNodeKind.ACCEPT_TIME_EVENT

/** `true` for the six simple actions of wave D3: create object, destroy object, read self, value specification, raise exception, broadcast signal. */
public val UmlActivityNodeKind.isSimpleAction: Boolean
    get() =
        this == UmlActivityNodeKind.CREATE_OBJECT ||
            this == UmlActivityNodeKind.DESTROY_OBJECT ||
            this == UmlActivityNodeKind.READ_SELF ||
            this == UmlActivityNodeKind.VALUE_SPECIFICATION ||
            this == UmlActivityNodeKind.RAISE_EXCEPTION ||
            this == UmlActivityNodeKind.BROADCAST_SIGNAL

/** `true` for the four variable actions of wave D4: read variable, add variable value, remove variable value, clear variable. */
public val UmlActivityNodeKind.isVariableAction: Boolean
    get() =
        this == UmlActivityNodeKind.READ_VARIABLE ||
            this == UmlActivityNodeKind.ADD_VARIABLE_VALUE ||
            this == UmlActivityNodeKind.REMOVE_VARIABLE_VALUE ||
            this == UmlActivityNodeKind.CLEAR_VARIABLE

/** `true` for the four structural feature actions of wave D5: read, clear, add value, remove value. */
public val UmlActivityNodeKind.isStructuralFeatureAction: Boolean
    get() =
        this == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE ||
            this == UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE ||
            this == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE ||
            this == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE

/**
 * `true` for the two write structural feature actions of wave D5 (add and remove value). UML 2.5.1 has an abstract
 * `WriteStructuralFeatureAction`; kUML models it only as this predicate, not as a node kind.
 */
public val UmlActivityNodeKind.isWriteStructuralFeatureAction: Boolean
    get() =
        this == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE ||
            this == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE

/**
 * End data of a link action (UML `LinkEndData`, `LinkEndCreationData`, `LinkEndDestructionData`; wave D6).
 *
 * @property endName Name of the association end: its role, or else the name of its classifier.
 * @property valuePinId ID of the input pin (of the owning action) that carries the object at this end; `null` for the open end of a read link action.
 * @property positionPinId ID of the input pin `insertAt` (create link) or `destroyAt` (destroy link) of this end; `null` if there is none.
 * @property isReplaceAll UML `LinkEndCreationData.isReplaceAll`; only on create link.
 * @property isDestroyDuplicates UML `LinkEndDestructionData.isDestroyDuplicates`; only on destroy link.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlLinkEndData(
    val endName: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val valuePinId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val positionPinId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isReplaceAll: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDestroyDuplicates: Boolean = false,
) {
    public companion object {
        /** Upper bound of end data of one link action (DoS cap; the only source of this limit). */
        public const val MAX_PER_ACTION: Int = 8
    }
}

/** `true` for the three link actions of wave D6: read link, create link, destroy link. Clear association is no link action. */
public val UmlActivityNodeKind.isLinkAction: Boolean
    get() =
        this == UmlActivityNodeKind.READ_LINK ||
            this == UmlActivityNodeKind.CREATE_LINK ||
            this == UmlActivityNodeKind.DESTROY_LINK

/** `true` for the two write link actions of wave D6 (create link, destroy link). */
public val UmlActivityNodeKind.isWriteLinkAction: Boolean
    get() = this == UmlActivityNodeKind.CREATE_LINK || this == UmlActivityNodeKind.DESTROY_LINK

/** `true` for the four association actions of wave D6: the three link actions and clear association. Groups them in renderers, pin binding and exports. */
public val UmlActivityNodeKind.isAssociationAction: Boolean
    get() = isLinkAction || this == UmlActivityNodeKind.CLEAR_ASSOCIATION

private const val ASSOCIATION_LABEL_MAX_CHARS: Int = 120

/**
 * The text of an association action (wave D6): `Name`, for read link `Name::<open end>`, and for create/destroy link the
 * flags per end as ` {end: replaceAll}`. Shortened to a bounded length. Single source for all renderers.
 */
public fun UmlActivityNode.associationLinkLabel(): String {
    val name =
        associationName
            ?.trim()
            .orEmpty()
            .take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
            .ifEmpty { "?" }
    val text =
        when (kind) {
            UmlActivityNodeKind.READ_LINK -> {
                val open =
                    linkEnds
                        .firstOrNull { it.valuePinId == null }
                        ?.endName
                        ?.trim()
                        ?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
                "$name::${open?.ifEmpty { "?" } ?: "?"}"
            }
            UmlActivityNodeKind.CREATE_LINK, UmlActivityNodeKind.DESTROY_LINK -> {
                val flags =
                    linkEnds.mapNotNull { end ->
                        val flag =
                            when {
                                end.isReplaceAll -> "replaceAll"
                                end.isDestroyDuplicates -> "destroyDuplicates"
                                else -> null
                            }
                        flag?.let { "${end.endName.trim().take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)}: $it" }
                    }
                if (flags.isEmpty()) name else "$name {${flags.joinToString(", ")}}"
            }
            else -> name
        }
    return shortenActivityLabel(s = text, max = ASSOCIATION_LABEL_MAX_CHARS)
}

/** The association an association action names, looked up by name; `null` if there is no or more than one association of that name. */
public fun UmlActivityNode.associationOf(associationsByName: Map<String, List<UmlAssociation>>): UmlAssociation? =
    associationsByName[associationName ?: return null]?.singleOrNull()

/**
 * The end of this association that [endName] denotes: the end with this role, or else the end without role whose classifier
 * (from [classifierNamesById]) has this name. `null` if no end or more than one end matches (e.g. a self association without roles).
 */
public fun UmlAssociation.resolveEnd(
    endName: String,
    classifierNamesById: Map<String, String>,
): UmlAssociationEnd? {
    val byRole = ends.filter { it.role == endName }
    if (byRole.isNotEmpty()) return byRole.singleOrNull()
    return ends.filter { it.role.isNullOrBlank() && classifierNamesById[it.typeId] == endName }.singleOrNull()
}

/**
 * The text `Class::feature` of a structural feature action (wave D5), each part shortened to
 * [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; an empty part is shown as `?`. Single source for all renderers.
 */
public fun UmlActivityNode.structuralFeatureLabel(): String {
    val cls =
        featuringClassifierName
            ?.trim()
            .orEmpty()
            .take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
            .ifEmpty { "?" }
    val feature =
        structuralFeatureName
            ?.trim()
            .orEmpty()
            .take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
            .ifEmpty { "?" }
    return "$cls::$feature"
}

/** The attribute a structural feature action names, looked up by class name in [classesByName]; `null` if it cannot be resolved. */
public fun UmlActivityNode.structuralFeatureOf(classesByName: Map<String, UmlClass>): UmlProperty? {
    val cls = classesByName[featuringClassifierName ?: return null] ?: return null
    val feature = structuralFeatureName ?: return null
    return cls.attributes.firstOrNull { it.name == feature }
}

/**
 * An activity partition (swimlane) of a [UmlActivity] (UML-0082). Embedded in the activity, not a diagram element, so
 * no diagram element list carries it; the renderers read it from the activity. The ID follows `<activityId>.<name>` from the DSL,
 * `<superPartitionId>.<name>` for a sub-partition. Drawn as swimlanes by SVG, LaTeX and Kuiver (UML-0091). SVG and LaTeX
 * also draw [isExternal] and [isDimension]; [representsId] and [edgeIds] are not drawn (UML-0090).
 */
@Serializable
public data class UmlActivityPartition(
    val id: String,
    val name: String,
    /**
     * ID of the partition of the same activity that contains this one (UML `superPartition`, UML-0090); `null` for a
     * top-level partition. At most [MAX_PARTITION_DEPTH] levels below a top-level partition, see [ActivityPartitionTree].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val superPartitionId: String? = null,
    /** UML `isDimension` (UML-0090): the partition groups its sub-partitions. Only a top-level partition (`KUML-UML-E051`). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDimension: Boolean = false,
    /** UML `isExternal` (UML-0090): the partition stands for something outside the classifier; drawn with `«external»`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isExternal: Boolean = false,
    /** ID of the model element this partition represents (UML `represents`, UML-0090); warning `KUML-UML-W030`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val representsId: String? = null,
    /** IDs of the activity edges that belong to this partition (UML `edge`, UML-0090). At most [MAX_EDGES_PER_PARTITION]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val edgeIds: List<String> = emptyList(),
) {
    public companion object {
        /** Upper bound of edges per partition that validation, DSL, XMI export and import honour (UML-0090, DoS cap). */
        public const val MAX_EDGES_PER_PARTITION: Int = 256

        /** Upper bound of the name length that import honours (DoS cap). */
        public const val MAX_NAME_CHARS: Int = 80

        /** Upper bound of sub-partition levels below a top-level partition (UML-0090, DoS cap). */
        public const val MAX_PARTITION_DEPTH: Int = 2
    }
}

/**
 * An exception handler of a [UmlActivity] (UML 2.5.1 16.11 `ExceptionHandler`, wave D1). The handler guards
 * [protectedNodeId]; if an exception of one of the [exceptionTypes] occurs there, control moves to [handlerBodyId]
 * and the exception object arrives at the input pin [exceptionInputPinId] of the body. Embedded in the activity like a
 * region. Drawn as a zigzag line with an open arrowhead at the pin, labelled with the exception types. It never
 * takes part in token flow and is no [UmlActivityEdge].
 *
 * @property id Handler ID; from the DSL `handler:<protected>-><body>`.
 * @property exceptionTypes Names of the exception types (the UML `exceptionType` classifiers), 1..[MAX_EXCEPTION_TYPES].
 */
@Serializable
public data class UmlExceptionHandler(
    val id: String,
    val protectedNodeId: String,
    val handlerBodyId: String,
    val exceptionInputPinId: String,
    val exceptionTypes: List<String>,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val metadata: Map<String, KumlMetaValue> = emptyMap(),
) {
    public companion object {
        /** Upper bound of exception types per handler (DoS cap). */
        public const val MAX_EXCEPTION_TYPES: Int = 8

        /** Upper bound of the length of one exception type name (DoS cap). */
        public const val MAX_TYPE_NAME_CHARS: Int = 128

        /** Upper bound of handlers per activity that validation, DSL and the exports honour (DoS cap). */
        public const val MAX_PER_ACTIVITY: Int = 256
    }
}

/** `true` for the node kinds a handler may protect or use as body (UML `ExecutableNode`, restricted to the five actions of wave D1). */
public val UmlActivityNodeKind.isHandlerExecutable: Boolean
    get() =
        this == UmlActivityNodeKind.ACTION ||
            this == UmlActivityNodeKind.CALL_BEHAVIOR ||
            this == UmlActivityNodeKind.SEND_SIGNAL ||
            this == UmlActivityNodeKind.ACCEPT_EVENT ||
            this == UmlActivityNodeKind.ACCEPT_TIME_EVENT

/**
 * An interruptible activity region of a [UmlActivity] (UML-0090). Embedded in the activity like a partition. The ID
 * follows `<activityId>.region.<name>` from the DSL. [interruptingEdgeIds] lists the edges that leave the region and
 * interrupt it (UML `interruptingEdge`). Not drawn yet (UML-0093).
 */
@Serializable
public data class UmlInterruptibleRegion(
    val id: String,
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val interruptingEdgeIds: List<String> = emptyList(),
) {
    public companion object {
        /** Upper bound of the name length that import honours (DoS cap). */
        public const val MAX_NAME_CHARS: Int = 80

        /** Upper bound of interrupting edges per region (DoS cap). */
        public const val MAX_INTERRUPTING_EDGES: Int = 64
    }
}

/** The [UmlVariable] a variable action (wave D4) names, looked up in the activity that owns the node; `null` if it cannot be resolved. */
public fun UmlActivityNode.variableOf(activitiesById: Map<String, UmlActivity>): UmlVariable? {
    val vid = variableId ?: return null
    val owner = ownerActivityId?.let { activitiesById[it] }
    return (owner?.variables ?: activitiesById.values.flatMap { it.variables }).firstOrNull { it.id == vid }
}

/**
 * The name to show for this node (UML-0083): for a call behavior action with a blank [UmlActivityNode.name] the name of
 * the called activity from [activitiesById]; for a send signal or accept event action with a blank name the signal name,
 * for an accept time event action the time expression (wave 79); else the node name. Single source for all renderers.
 */
public fun UmlActivityNode.displayName(activitiesById: Map<String, UmlActivity>): String =
    when {
        name.isNotBlank() -> name
        kind == UmlActivityNodeKind.CALL_BEHAVIOR -> calledActivityId?.let { activitiesById[it]?.name } ?: name
        kind == UmlActivityNodeKind.SEND_SIGNAL ||
            kind == UmlActivityNodeKind.ACCEPT_EVENT ||
            kind == UmlActivityNodeKind.BROADCAST_SIGNAL ->
            signalName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS) ?: name
        kind == UmlActivityNodeKind.CREATE_OBJECT -> classifierName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS) ?: name
        kind == UmlActivityNodeKind.VALUE_SPECIFICATION -> valueText?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS) ?: name
        kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT -> timeExpression?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS) ?: name
        kind.isVariableAction -> variableOf(activitiesById)?.name ?: name
        kind.isStructuralFeatureAction -> name
        kind.isAssociationAction -> name
        else -> name
    }

/** Role of an activity parameter node (UML-0078): input nodes sit on the left frame edge, output nodes on the right. */
@Serializable
public enum class UmlParameterNodeRole { INPUT, OUTPUT }

/**
 * The role this parameter node plays: the explicit [UmlActivityNode.parameterRole], else derived from the [parameter]
 * direction (`IN`/`INOUT`/unknown: input; `OUT`/`RETURN`: output). Single source for validation, layout, rendering and XMI.
 */
public fun UmlActivityNode.effectiveParameterRole(parameter: UmlParameter?): UmlParameterNodeRole =
    parameterRole
        ?: when (parameter?.direction) {
            ParameterDirection.OUT, ParameterDirection.RETURN -> UmlParameterNodeRole.OUTPUT
            else -> UmlParameterNodeRole.INPUT
        }

/** Direction of a [UmlPin]: an input pin takes a value into an action, an output pin hands one out (UML-0074). */
@Serializable
public enum class UmlPinDirection { IN, OUT }

/**
 * A pin of an action (UML-0074): a typed input or output of an action node. Only nodes of kind
 * [UmlActivityNodeKind.ACTION] and [UmlActivityNodeKind.CALL_BEHAVIOR] may carry pins. An input pin is drawn on the left, an output pin on the right.
 *
 * @property type Type name as text, if any.
 * @property multiplicity Multiplicity as text (for example `0..*`); shown when set.
 * @property effect Effect of the action on the value; shown in braces.
 * @property isException `true` for an exception output pin; drawn with a filled triangle. Not allowed on input pins.
 * @property isStream `true` for a stream pin; shown as `stream`.
 */
@Serializable
public data class UmlPin(
    val id: String,
    val name: String,
    val direction: UmlPinDirection,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val type: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val multiplicity: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val effect: ParameterEffectKind? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isException: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isStream: Boolean = false,
    /**
     * Wave D8, UML `ValuePin`: the value of this input pin as text (an opaque expression or a literal); the pin needs no
     * incoming edge. At most [UmlActivityNode.MAX_EVENT_TEXT_CHARS] characters. Only on input pins; not together with [fromActionId].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val valueText: String? = null,
    /**
     * Wave D8, UML `ActionInputPin`: the ID of the action (a node of the same activity) whose single output is the value of
     * this input pin. That node is owned by the pin: it is no part of the control or object flow and is not drawn on its
     * own (see [embeddedActionIds]). Only on input pins; not together with [valueText].
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val fromActionId: String? = null,
    /**
     * The expression text of an action input pin as resolved by [UmlPinExpressions.resolve]; part of the drawn view, never
     * serialized and never part of the model. `null` until the view resolved it.
     */
    @Transient val resolvedExpression: String? = null,
) {
    /** `true` for a UML `ValuePin`. */
    val isValuePin: Boolean get() = valueText != null

    /** `true` for a UML `ActionInputPin`. */
    val isActionInputPin: Boolean get() = fromActionId != null

    /**
     * The label text of this pin: `name : Type [mult] {effect, stream}`. The exception flag has no text (it is a
     * triangle). Shared by the SVG renderer, the layout (text width) and the script renderer.
     */
    public fun labelText(): String =
        activityLabelText(name = name, type = type, multiplicity = multiplicity, effect = effect, isStream = isStream)

    /**
     * [labelText] shortened to [MAX_LABEL_CHARS] characters; what is drawn and measured. A value pin adds ` = value` and an
     * action input pin ` = Display(args)`, each expression shortened to [MAX_EXPR_CHARS] characters.
     */
    public fun displayLabel(): String {
        val head = shortenActivityLabel(s = labelText())
        val expr = expressionText() ?: return head
        return "$head = ${shortenExpression(expr)}"
    }

    /** The untruncated label (at most [UmlActivityNode.MAX_EVENT_TEXT_CHARS] characters of the expression), for tooltips. */
    public fun fullLabel(): String {
        val expr = expressionText() ?: return labelText()
        return "${labelText()} = ${expr.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)}"
    }

    private fun expressionText(): String? =
        when {
            valueText != null -> cleanExpression(valueText)
            fromActionId != null -> resolvedExpression?.let { cleanExpression(it) } ?: "\u2026"
            else -> null
        }

    public companion object {
        /** Upper bound of pins per action that validation accepts and layout honours (UML-0074). */
        public const val MAX_PER_ACTION: Int = 32

        /** Longest pin label that is drawn; longer labels end in an ellipsis. */
        public const val MAX_LABEL_CHARS: Int = 48

        /** Side of the pin square in layout pixels; layout and renderer share the geometry. */
        public const val SIZE: Float = 10f

        /** Smallest distance between two neighbouring pin centres on one side of an action. */
        public const val PITCH: Float = 18f

        /** Distance of the first and last pin centre from the top and bottom edge of the action. */
        public const val EDGE_PAD: Float = 13f

        /** Upper bound of the nesting depth of action input pins (wave D8); a first `fromAction` has depth 1. */
        public const val MAX_FROM_ACTION_DEPTH: Int = 8

        /** Longest value or expression that is drawn after the pin name; longer text ends in an ellipsis. */
        public const val MAX_EXPR_CHARS: Int = 40

        /** Number of levels of an action input pin expression that are written out; deeper levels show an ellipsis. */
        public const val MAX_EXPR_LEVELS: Int = 3
    }
}

/** Replaces control characters by blanks (a value is user text and must not break lines in drawn labels). */
internal fun cleanExpression(s: String): String {
    var dirty = false
    for (c in s) if (c < ' ' || c == '\u007f') dirty = true
    if (!dirty) return s
    return buildString(s.length) { for (c in s) append(if (c < ' ' || c == '\u007f') ' ' else c) }
}

/** Shortens an expression to [UmlPin.MAX_EXPR_CHARS] characters, ending in an ellipsis. */
internal fun shortenExpression(s: String): String =
    if (s.length <= UmlPin.MAX_EXPR_CHARS) s else s.take(UmlPin.MAX_EXPR_CHARS - 1) + "\u2026"

/**
 * A variable of a [UmlActivity] (UML 2.5.1 16.9, wave D4). Typed like a pin: [type] is a type name, [multiplicity]
 * is the multiplicity text (`null` = exactly one, not drawn). The ID follows `"<activityId>.var.<name>"` from the DSL.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlVariable(
    val id: String,
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val type: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val multiplicity: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isOrdered: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isUnique: Boolean = true,
) {
    /** The label text `name : Type [mult] {ordered, nonunique}`; the flags are only shown when they differ from the default. */
    public fun labelText(): String =
        buildString {
            append(name)
            if (!type.isNullOrBlank()) append(" : ").append(type)
            if (!multiplicity.isNullOrBlank()) append(" [").append(multiplicity).append(']')
            val flags = listOfNotNull(if (isOrdered) "ordered" else null, if (isUnique) null else "nonunique")
            if (flags.isNotEmpty()) append(" {").append(flags.joinToString(", ")).append('}')
        }

    /** [labelText] shortened to [UmlPin.MAX_LABEL_CHARS] characters. */
    public fun displayLabel(): String = shortenActivityLabel(s = labelText())
}

/** Shared label format `name : Type [mult] {effect, stream}` of pins and activity parameters. */
internal fun activityLabelText(
    name: String,
    type: String?,
    multiplicity: String?,
    effect: ParameterEffectKind?,
    isStream: Boolean,
): String =
    buildString {
        append(name)
        if (!type.isNullOrBlank()) append(" : ").append(type)
        if (!multiplicity.isNullOrBlank()) append(" [").append(multiplicity).append(']')
        val flags = listOfNotNull(effect?.name?.lowercase(), if (isStream) "stream" else null)
        if (flags.isNotEmpty()) append(" {").append(flags.joinToString(", ")).append('}')
    }

/** Shortens [s] to [max] characters, ending in an ellipsis. */
internal fun shortenActivityLabel(
    s: String,
    max: Int = UmlPin.MAX_LABEL_CHARS,
): String = if (s.length > max) s.take(max - 1) + "…" else s

/** Label of an activity parameter: `name : Type [mult] {effect, stream}`; multiplicity only if not the default. */
public fun UmlParameter.activityLabelText(): String =
    activityLabelText(
        name = name,
        type = type.name,
        multiplicity = multiplicityLabel(multiplicity = multiplicity, explicit = false),
        effect = effect,
        isStream = isStream,
    )

/** [activityLabelText] shortened to [UmlPin.MAX_LABEL_CHARS] characters; what is drawn and measured. */
public fun UmlParameter.displayLabel(): String = shortenActivityLabel(s = activityLabelText())

/**
 * A UML 2.x activity edge — control flow or object flow between two activity
 * nodes. The optional [guard] is a boolean expression rendered as `[guard]`,
 * and [isObjectFlow] flips between solid (control) and dashed (object) lines.
 *
 * @property sourcePinId Full [UmlPin.id] of the output pin of the source action where the edge starts (UML-0075);
 *   `null` = the edge starts at the node border.
 * @property targetPinId Full [UmlPin.id] of the input pin of the target action where the edge ends (UML-0075);
 *   `null` = the edge ends at the node border.
 * @property weight Edge weight (UML-0082): a positive integer up to [MAX_WEIGHT] as text, or `*` (all tokens,
 *   `LiteralUnlimitedNatural`); `null` = default weight 1. Text because of `*`. Validated by `KUML-UML-E052`.
 */
@Serializable
public data class UmlActivityEdge(
    override val id: String,
    val sourceId: String,
    val targetId: String,
    val guard: String? = null,
    val isObjectFlow: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sourcePinId: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val targetPinId: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val weight: String? = null,
) : UmlRelationship {
    public companion object {
        /** Upper bound of the weight text length (UML-0082, DoS cap). */
        public const val MAX_WEIGHT_CHARS: Int = 8

        /** Largest accepted numeric weight. */
        public const val MAX_WEIGHT: Int = 1_000_000

        /** Weight text for "all tokens" (UML `*`). */
        public const val WEIGHT_ALL: String = "*"

        /** `true` if [text] is `*` or a plain positive integer up to [MAX_WEIGHT] (digits only, no sign or spaces). */
        public fun isValidWeight(text: String): Boolean {
            if (text == WEIGHT_ALL) return true
            if (text.isEmpty() || text.length > MAX_WEIGHT_CHARS) return false
            if (!text.all { it in '0'..'9' }) return false
            val v = text.toIntOrNull() ?: return false
            return v in 1..MAX_WEIGHT
        }
    }
}

// ── Timing ───────────────────────────────────────────────────────────────────

/**
 * A UML 2.x timing-diagram lifeline — a participant whose state changes are
 * tracked over time. The [states] list is the discrete set of state values
 * the lifeline can take.
 */
@Serializable
public data class UmlTimingLifeline(
    override val id: String,
    override val name: String,
    val states: List<String> = emptyList(),
    val timeline: List<UmlTimingTick> = emptyList(),
    override val visibility: Visibility = Visibility.PUBLIC,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

/**
 * A point on a [UmlTimingLifeline]'s timeline. Each tick records the
 * lifeline's state at time [t]. The rendering joins consecutive ticks with
 * a step-line.
 */
@Serializable
public data class UmlTimingTick(
    val t: Int,
    val state: String,
)

// ── Interaction Overview ─────────────────────────────────────────────────────

/** Kind discriminator for [UmlInteractionOverviewFrame] variants. */
@Serializable
public enum class UmlInteractionFrameKind {
    /** An inline interaction snippet (rounded rectangle with `ref` label). */
    INTERACTION_REF,

    /** A control-flow decision point (diamond). */
    DECISION,

    /** A control-flow merge point. */
    MERGE,

    /** Initial pseudo-node. */
    INITIAL,

    /** Final node. */
    FINAL,
}

/**
 * A node in a UML 2.x interaction-overview diagram. Mixes activity-style
 * control flow (initial / final / decision) with `ref InteractionName` frames
 * that point at full sequence/communication diagrams elsewhere.
 */
@Serializable
public data class UmlInteractionOverviewFrame(
    override val id: String,
    override val name: String,
    val kind: UmlInteractionFrameKind,
    val referencedInteractionId: String? = null,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlNamedElement
