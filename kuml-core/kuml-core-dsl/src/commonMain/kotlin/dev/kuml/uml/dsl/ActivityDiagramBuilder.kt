package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.DiagramLayoutScope
import dev.kuml.core.model.ActivityDiagramConfig
import dev.kuml.core.model.ActivityOrientation
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutSpecCollector
import dev.kuml.profile.KumlProfile
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClause
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.UmlVariable
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a UML 2.x activity diagram (V1.1).
 *
 * Available builders:
 *  - [initialNode] / [finalNode] / [flowFinal] — control endpoints
 *  - [action] — a unit of work (rounded rectangle); the overload with a block adds `inputPin` / `outputPin` pins
 *  - [decision] / [merge] — diamonds
 *  - [fork] / [join] — bars
 *  - [objectNode] — data flowing between actions
 *  - [activity] — an activity frame with parameters (UML-0076); several side by side or nested (UML-0077), at most
 *    [UmlActivity.MAX_PER_DIAGRAM] per diagram; nodes created inside its block belong to the frame
 *  - [edge] — control flow (or `objectFlow = true` for object flow; always object flow at a parameter node)
 */
@KumlDsl
public class ActivityDiagramBuilder(
    private val name: String,
) : UmlModelScope,
    DiagramLayoutScope {
    override val layoutCollector: LayoutSpecCollector = LayoutSpecCollector()
    override val containerId: String? = null
    override val takenIds: MutableSet<String> = mutableSetOf()

    private val appliedProfilesList = mutableListOf<KumlProfile>()
    private val elements = mutableListOf<UmlElement>()
    private var activityCount: Int = 0

    public var showGuardLabels: Boolean = true
    public var orientation: ActivityOrientation = ActivityOrientation.TOP_DOWN

    override fun addNamedElement(element: UmlNamedElement) {
        require(element is UmlActivityNode || element is UmlActivity) {
            "[$name] ${element::class.simpleName} is not a valid element for an activity diagram."
        }
        elements += element
        takenIds += element.id
    }

    override fun addRelationship(relationship: UmlRelationship) {
        require(relationship is UmlActivityEdge || relationship is UmlCommentLink) {
            "[$name] ${relationship::class.simpleName} is not a valid relationship for an activity diagram."
        }
        elements += relationship
        takenIds += relationship.id
    }

    /**
     * Adds a [UmlComment] (UML note) to this diagram.
     *
     * Comment/Note support (V0.23.1+) is available for all UML diagram types
     * — see `UmlModelScope.addComment` KDoc.
     */
    override fun addComment(comment: UmlComment) {
        elements += comment
        takenIds += comment.id
    }

    public fun initialNode(name: String = "initial"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.INITIAL)

    public fun finalNode(name: String = "final"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.ACTIVITY_FINAL)

    public fun flowFinal(name: String = "flowFinal"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.FLOW_FINAL)

    public fun action(name: String): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.ACTION)

    /**
     * Adds an action with pins (UML-0074). Inside [block] declare `inputPin(...)` and `outputPin(...)`; a pin gets the
     * ID `"<actionId>.<pinName>"`. Input pins are drawn on the left, output pins on the right.
     */
    public fun action(
        name: String,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.ACTION, pinScope = ActionPinScope().apply(block))

    /**
     * Adds a call behavior action (UML-0083) that calls the activity with ID [calls]. An empty [name] shows the name
     * of the called activity. Whether the ID names an activity is checked by validation (`KUML-UML-E050`); the ID of
     * an activity declared by [activity] is the returned [UmlActivity.id], so prefer the overload taking the handle.
     */
    public fun callBehavior(
        name: String = "",
        calls: String,
    ): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls)

    /** Adds a call behavior action that calls [calls], see the overload taking an ID. */
    public fun callBehavior(
        name: String = "",
        calls: UmlActivity,
    ): UmlActivityNode = callBehavior(name = name, calls = calls.id)

    /**
     * Adds a call behavior action with pins (UML-0089). Declare `inputPin(...)` and `outputPin(...)` in [block]; a pin
     * gets the ID `"<actionId>.<pinName>"`. Pins are not derived from the parameters of the called activity; validation
     * warns (`KUML-UML-W023`) when they do not fit.
     */
    public fun callBehavior(
        name: String = "",
        calls: String,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.CALL_BEHAVIOR,
            calledActivityId = calls,
            pinScope = ActionPinScope().apply(block),
        )

    /** Adds a call behavior action with pins that calls [calls], see the overload taking an ID. */
    public fun callBehavior(
        name: String = "",
        calls: UmlActivity,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode = callBehavior(name = name, calls = calls.id, block = block)

    /**
     * Adds a send signal action (UML 2.5.1 16.10.3, wave 79) that sends the signal named [signal]. An empty [name] shows
     * the signal name. Drawn as a convex pentagon.
     */
    public fun sendSignal(
        name: String = "",
        signal: String,
    ): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = signal)

    /**
     * Adds an accept event action (UML 2.5.1 16.10.4, wave 79) that waits for the signal named [signal]. An empty [name]
     * shows the signal name. Drawn as a rectangle with a notch on the left. Place it in an interruptible region and mark
     * its outgoing edge with `interrupts(...)` to model an interrupting event.
     */
    public fun acceptEvent(
        name: String = "",
        signal: String,
    ): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = signal)

    /**
     * Adds an accept time event action (wave 79) that waits until the time expression [time] holds, for example
     * `"after 5 min"`. The parameter name matches the SysML 2 builder. An empty [name] shows the expression. Drawn as an hourglass with the label below.
     */
    public fun acceptTimeEvent(
        name: String = "",
        time: String,
    ): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = time)

    /**
     * Adds a create object action (UML 2.5.1 16.8.2, wave D3) that creates an instance of [classifier]; the output pin
     * `result` (typed [classifier]) is created. An empty [name] shows the classifier name.
     */
    public fun createObject(
        name: String = "",
        classifier: String,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.CREATE_OBJECT,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = classifier) },
            classifierName = classifier,
        )

    /**
     * Adds a read structural feature action (UML 2.5.1, wave D5) that reads [feature] (`"Class::attribute"`) of the object on
     * the input pin `object` (typed with the class); the output pin `result` is always created. The feature is named, not
     * referenced; validation resolves it against the classes of the model (`KUML-UML-W038` if it cannot).
     *
     * @throws IllegalArgumentException if [feature] is not of the form `Class::attribute`.
     */
    public fun readStructuralFeature(
        feature: String,
        name: String = "",
    ): UmlActivityNode = structuralNode(kind = UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, feature = feature, name = name)

    /** Adds a clear structural feature action (wave D5); with [result] the optional output pin `result` (the object) is created. */
    public fun clearStructuralFeature(
        feature: String,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(kind = UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE, feature = feature, name = name, result = result)

    /**
     * Adds an add structural feature value action (wave D5): input pins `object` and `value`, with [insertAt] the input pin
     * `insertAt` (UnlimitedNatural), with [result] the output pin `result`. [replaceAll] sets `isReplaceAll`. An ordered
     * feature without [insertAt] and [replaceAll] is reported by validation (`KUML-UML-E080`), not here.
     */
    public fun addStructuralFeatureValue(
        feature: String,
        replaceAll: Boolean = false,
        insertAt: Boolean = false,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(
            kind = UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            feature = feature,
            name = name,
            result = result,
            position = insertAt,
            replaceAll = replaceAll,
        )

    /**
     * Adds a remove structural feature value action (wave D5): input pin `object`, then `removeAt` (UnlimitedNatural) when
     * [removeAt] is set, else `value`; with [result] the output pin `result`. [removeDuplicates] sets `isRemoveDuplicates`.
     */
    public fun removeStructuralFeatureValue(
        feature: String,
        removeDuplicates: Boolean = false,
        removeAt: Boolean = false,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(
            kind = UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            feature = feature,
            name = name,
            result = result,
            position = removeAt,
            removeDuplicates = removeDuplicates,
        )

    private fun structuralNode(
        kind: UmlActivityNodeKind,
        feature: String,
        name: String,
        result: Boolean = false,
        position: Boolean = false,
        replaceAll: Boolean = false,
        removeDuplicates: Boolean = false,
    ): UmlActivityNode {
        val (cls, attribute) = parseStructuralFeature(feature)
        return addNode(
            name = name,
            kind = kind,
            pinScope = structuralFeaturePins(kind = kind, classifier = cls, result = result, position = position),
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
            featuringClassifierName = cls,
            structuralFeatureName = attribute,
        )
    }

    /**
     * Adds a read link action (UML 2.5.1, link actions, wave D6): reads the objects at the end [open] of [association] given
     * the objects at the other ends, which [block] declares with `end(...)` (one input pin per end). The open end gets no input
     * pin; the output pin `result` (typed [openType]) is always created. Association and end are named, not referenced;
     * validation resolves them (`KUML-UML-W040` if it cannot).
     *
     * @throws IllegalArgumentException on a blank or too long name, a repeated end, more than
     *   [UmlLinkEndData.MAX_PER_ACTION] ends, an end named `result` or a position pin on a read link.
     */
    public fun readLink(
        association: String,
        open: String,
        openType: String? = null,
        name: String = "",
        block: LinkEndsScope.() -> Unit = {},
    ): UmlActivityNode =
        linkNode(
            kind = UmlActivityNodeKind.READ_LINK,
            association = association,
            name = name,
            open = open,
            openType = openType,
            block = block,
        )

    /**
     * Adds a create link action (wave D6): one input pin per `end(...)` of [block] (named like the end), with `insertAt` the
     * extra pin `<end>.insertAt` (UnlimitedNatural). `replaceAll` of an end sets `isReplaceAll` of its end data.
     */
    public fun createLink(
        association: String,
        name: String = "",
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode = linkNode(kind = UmlActivityNodeKind.CREATE_LINK, association = association, name = name, block = block)

    /** Adds a destroy link action (wave D6): like [createLink], with `destroyAt` for the pin `<end>.destroyAt` and `destroyDuplicates` as the end flag. */
    public fun destroyLink(
        association: String,
        name: String = "",
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode = linkNode(kind = UmlActivityNodeKind.DESTROY_LINK, association = association, name = name, block = block)

    /** Adds a clear association action (wave D6): the input pin `object` (typed [objectType]) is created; no end data. */
    public fun clearAssociation(
        association: String,
        objectType: String? = null,
        name: String = "",
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
            pinScope = ActionPinScope().apply { inputPin(name = "object", type = objectType) },
            associationName = requireAssociationName(association),
        )

    private fun linkNode(
        kind: UmlActivityNodeKind,
        association: String,
        name: String,
        open: String? = null,
        openType: String? = null,
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode {
        val built = buildLinkEnds(kind = kind, open = open, openType = openType, scope = LinkEndsScope().apply(block))
        return addNode(
            name = name,
            kind = kind,
            pinScope = built.first,
            associationName = requireAssociationName(association),
            linkEnds = built.second,
        )
    }

    /**
     * Adds a destroy object action (UML 2.5.1 16.8.3, wave D3); the input pin `target` (typed [targetType]) is created.
     * [destroyLinks] and [destroyOwnedObjects] set the UML flags and are drawn as `{destroyLinks}`.
     */
    public fun destroyObject(
        name: String = "",
        targetType: String? = null,
        destroyLinks: Boolean = false,
        destroyOwnedObjects: Boolean = false,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.DESTROY_OBJECT,
            pinScope = ActionPinScope().apply { inputPin(name = "target", type = targetType) },
            isDestroyLinks = destroyLinks,
            isDestroyOwnedObjects = destroyOwnedObjects,
        )

    /** Adds a read self action (UML 2.5.1 16.8.4, wave D3); the output pin `result` (typed [type]) is created. */
    public fun readSelf(
        name: String = "",
        type: String? = null,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.READ_SELF,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = type) },
        )

    /**
     * Adds a value specification action (UML 2.5.1 16.8.5, wave D3) that outputs [value] (text) on the output pin
     * `result` (typed [type]). An empty [name] shows the value.
     */
    public fun valueSpecification(
        name: String = "",
        value: String,
        type: String? = null,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.VALUE_SPECIFICATION,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = type) },
            valueText = value,
        )

    /**
     * Adds a raise exception action (UML 2.5.1 16.11.3, wave D3); the input pin `exception` (typed [exceptionType]) is
     * created. The action never ends normally, so an outgoing edge draws warning `KUML-UML-W035`.
     */
    public fun raiseException(
        name: String = "",
        exceptionType: String? = null,
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.RAISE_EXCEPTION,
            pinScope = ActionPinScope().apply { inputPin(name = "exception", type = exceptionType) },
        )

    /**
     * Adds a broadcast signal action (UML 2.5.1 16.10.2, wave D3) that broadcasts the signal named [signal]. Declare the
     * argument input pins with `argument(...)` in [block]. An empty [name] shows the signal name.
     */
    public fun broadcastSignal(
        name: String = "",
        signal: String,
        block: BroadcastArgumentScope.() -> Unit = {},
    ): UmlActivityNode =
        addNode(
            name = name,
            kind = UmlActivityNodeKind.BROADCAST_SIGNAL,
            pinScope = BroadcastArgumentScope().apply(block).pinScope,
            signalName = signal,
        )

    public fun decision(name: String = "decision"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.DECISION)

    public fun merge(name: String = "merge"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.MERGE)

    public fun fork(name: String = "fork"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.FORK)

    public fun join(name: String = "join"): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.JOIN)

    public fun objectNode(name: String): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.OBJECT)

    /**
     * Adds a data store node (UML 2.5.1 16.3, wave D1): an object node that keeps its tokens and delivers copies. Drawn as
     * a rectangle with the stereotype line `«datastore»`. It takes object flows only and carries no pins; validation
     * reports a control flow or a pin (`KUML-UML-E065`).
     */
    public fun dataStore(name: String): UmlActivityNode = addNode(name = name, kind = UmlActivityNodeKind.DATA_STORE)

    /**
     * Adds an exception handler (UML 2.5.1 16.11, wave D1): if an exception of one of [exceptionTypes] occurs in
     * [protectedNode], control moves to [handlerBody]; the exception object arrives at the input pin [exceptionInput] of
     * the body. Without [exceptionInput] the single input pin of the body is used; a body with no or several input pins
     * leaves the pin open and validation reports it (`KUML-UML-E066`, "no input pin of the body"). The handler is stored
     * in the activity that owns [protectedNode] (the only activity of the diagram for a legacy node); it is no edge and is
     * drawn as a zigzag line. The handler ID is `handler:<protected>-><body>`, disambiguated.
     *
     * @throws IllegalArgumentException if [exceptionTypes] is empty, longer than [UmlExceptionHandler.MAX_EXCEPTION_TYPES],
     *   or names a type that is blank or longer than [UmlExceptionHandler.MAX_TYPE_NAME_CHARS].
     * @throws IllegalStateException if no activity frame owns [protectedNode] or the activity holds
     *   [UmlExceptionHandler.MAX_PER_ACTIVITY] handlers.
     */
    public fun exceptionHandler(
        protectedNode: UmlActivityNode,
        handlerBody: UmlActivityNode,
        exceptionTypes: List<String>,
        exceptionInput: String? = null,
    ): UmlExceptionHandler {
        val handler =
            buildHandler(
                protectedNode = protectedNode,
                handlerBody = handlerBody,
                exceptionTypes = exceptionTypes,
                exceptionInput = exceptionInput,
            )
        val owners = elements.withIndex().filter { (_, e) -> e is UmlActivity }
        val index =
            owners
                .firstOrNull { (_, e) -> (e as UmlActivity).id == protectedNode.ownerActivityId }
                ?.index
                ?: owners.singleOrNull()?.index.takeIf { protectedNode.ownerActivityId == null }
        checkNotNull(index) { "exceptionHandler needs an activity frame that owns '${protectedNode.id.take(80)}'." }
        val activity = elements[index] as UmlActivity
        check(activity.exceptionHandlers.size < UmlExceptionHandler.MAX_PER_ACTIVITY) {
            "too many exception handlers: at most ${UmlExceptionHandler.MAX_PER_ACTIVITY} per activity"
        }
        elements[index] = activity.copy(exceptionHandlers = activity.exceptionHandlers + handler)
        return handler
    }

    internal fun buildHandler(
        protectedNode: UmlActivityNode,
        handlerBody: UmlActivityNode,
        exceptionTypes: List<String>,
        exceptionInput: String?,
    ): UmlExceptionHandler {
        require(exceptionTypes.isNotEmpty()) { "an exception handler needs at least one exception type" }
        require(exceptionTypes.size <= UmlExceptionHandler.MAX_EXCEPTION_TYPES) {
            "too many exception types: at most ${UmlExceptionHandler.MAX_EXCEPTION_TYPES} per handler"
        }
        require(exceptionTypes.all { it.isNotBlank() && it.length <= UmlExceptionHandler.MAX_TYPE_NAME_CHARS }) {
            "an exception type name must be non-blank and at most ${UmlExceptionHandler.MAX_TYPE_NAME_CHARS} characters"
        }
        val inputs = handlerBody.pins.filter { it.direction == UmlPinDirection.IN }
        val pinId =
            when {
                exceptionInput != null -> "${handlerBody.id}.$exceptionInput"
                inputs.size == 1 -> inputs.single().id
                else -> ""
            }
        val id =
            UmlIds.disambiguate(
                candidate = "handler:${protectedNode.id}->${handlerBody.id}",
                taken = takenIds,
            )
        takenIds += id
        return UmlExceptionHandler(
            id = id,
            protectedNodeId = protectedNode.id,
            handlerBodyId = handlerBody.id,
            exceptionInputPinId = pinId,
            exceptionTypes = exceptionTypes,
        )
    }

    /**
     * Declares an activity of this diagram (UML-0076, UML-0077): a frame named [name] with the parameters declared in
     * [block] through [ActivityScope.parameter]. Inside [block] the node builders of [ActivityScope] (`action`,
     * `decision`, ...) create nodes that belong to this frame, and `activity(...)` nests a further frame. Edges are
     * added on the diagram builder. Activities are stored in preorder (outer before inner). A diagram with one
     * activity and no node builders used inside the block is the legacy single-frame form.
     *
     * @throws IllegalStateException if the diagram already has [UmlActivity.MAX_PER_DIAGRAM] activities.
     */
    public fun activity(
        name: String,
        block: ActivityScope.() -> Unit = {},
    ): UmlActivity = addActivity(name = name, parentActivityId = null, block = block)

    internal fun addActivity(
        name: String,
        parentActivityId: String?,
        block: ActivityScope.() -> Unit,
    ): UmlActivity {
        check(activityCount < UmlActivity.MAX_PER_DIAGRAM) { "too many activities: at most ${UmlActivity.MAX_PER_DIAGRAM} per diagram" }
        activityCount++
        val insertAt = elements.count { it is UmlActivity }
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = containerId, name = name), taken = takenIds)
        takenIds += id
        val scope = ActivityScope(owner = this, activityId = id)
        scope.block()
        val activity =
            UmlActivity(
                id = id,
                name = name,
                parameters = scope.parameters.toList(),
                ownerActivityId = parentActivityId,
                partitions = scope.partitions.toList(),
                regions = scope.regions.toList(),
                exceptionHandlers = scope.handlers.toList(),
                variables = scope.variables.toList(),
            )
        elements.add(insertAt, activity)
        return activity
    }

    /**
     * Adds an activity edge. With [fromPin] / [toPin] (pin names, UML-0075) the edge starts at an output pin of [from]
     * and/or ends at an input pin of [to], for example `edge(a, b, fromPin = "result", toPin = "input")`. The builder
     * does not check the names; validation reports unknown pins (`KUML-UML-E037`) and wrong directions (`E038`).
     * Object flow is not set automatically, except at a parameter node (UML-0076), where it is always set. A pin name
     * at a parameter node is not refused here; validation reports it (`E037`). At an expansion region [fromPin] / [toPin]
     * may name an expansion node, see [ActivityScope.expansion].
     *
     * [weight] (UML-0082) is the edge weight, a positive integer up to [UmlActivityEdge.MAX_WEIGHT]; [weightAll] = `true`
     * sets the weight `*` (all tokens). The edge ID does not depend on the weight.
     *
     * @throws IllegalArgumentException if [weight] is outside `1..1000000` or both [weight] and [weightAll] are set.
     */
    public fun edge(
        from: UmlActivityNode,
        to: UmlActivityNode,
        guard: String? = null,
        objectFlow: Boolean = false,
        fromPin: String? = null,
        toPin: String? = null,
        weight: Int? = null,
        weightAll: Boolean = false,
    ): UmlActivityEdge {
        require(!(weight != null && weightAll)) { "weight and weightAll are mutually exclusive." }
        require(weight == null || weight in 1..UmlActivityEdge.MAX_WEIGHT) {
            "weight must be between 1 and ${UmlActivityEdge.MAX_WEIGHT}."
        }
        val sourcePinId = fromPin?.let { "${from.id}.$it" }
        val targetPinId = toPin?.let { "${to.id}.$it" }
        val id =
            UmlIds.disambiguate(
                candidate = "edge::${sourcePinId ?: from.id}-->${targetPinId ?: to.id}",
                taken = takenIds,
            )
        val e =
            UmlActivityEdge(
                id = id,
                sourceId = from.id,
                targetId = to.id,
                guard = guard,
                isObjectFlow =
                    objectFlow ||
                        from.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER ||
                        to.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER,
                sourcePinId = sourcePinId,
                targetPinId = targetPinId,
                weight = if (weightAll) UmlActivityEdge.WEIGHT_ALL else weight?.toString(),
            )
        addRelationship(e)
        return e
    }

    internal fun addNode(
        name: String,
        kind: UmlActivityNodeKind,
        pinScope: ActionPinScope? = null,
        parameterId: String? = null,
        ownerActivityId: String? = null,
        parameterRole: UmlParameterNodeRole? = null,
        calledActivityId: String? = null,
        signalName: String? = null,
        timeExpression: String? = null,
        partitionIds: List<String> = emptyList(),
        regionIds: List<String> = emptyList(),
        isStructured: Boolean = false,
        parentNodeId: String? = null,
        expansionMode: UmlExpansionKind? = null,
        expansionNodes: List<UmlExpansionNode> = emptyList(),
        classifierName: String? = null,
        valueText: String? = null,
        isDestroyLinks: Boolean = false,
        isDestroyOwnedObjects: Boolean = false,
        variableId: String? = null,
        isReplaceAll: Boolean = false,
        isRemoveDuplicates: Boolean = false,
        featuringClassifierName: String? = null,
        structuralFeatureName: String? = null,
        associationName: String? = null,
        linkEnds: List<UmlLinkEndData> = emptyList(),
    ): UmlActivityNode {
        val idName =
            when {
                kind == UmlActivityNodeKind.CALL_BEHAVIOR && name.isBlank() -> "call"
                kind == UmlActivityNodeKind.SEND_SIGNAL && name.isBlank() -> "send"
                kind == UmlActivityNodeKind.ACCEPT_EVENT && name.isBlank() -> "accept"
                kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT && name.isBlank() -> "wait"
                kind == UmlActivityNodeKind.CREATE_OBJECT && name.isBlank() -> "create"
                kind == UmlActivityNodeKind.DESTROY_OBJECT && name.isBlank() -> "destroy"
                kind == UmlActivityNodeKind.READ_SELF && name.isBlank() -> "readSelf"
                kind == UmlActivityNodeKind.VALUE_SPECIFICATION && name.isBlank() -> "value"
                kind == UmlActivityNodeKind.RAISE_EXCEPTION && name.isBlank() -> "raise"
                kind == UmlActivityNodeKind.BROADCAST_SIGNAL && name.isBlank() -> "broadcast"
                kind == UmlActivityNodeKind.READ_VARIABLE && name.isBlank() -> "readVariable"
                kind == UmlActivityNodeKind.ADD_VARIABLE_VALUE && name.isBlank() -> "addVariableValue"
                kind == UmlActivityNodeKind.REMOVE_VARIABLE_VALUE && name.isBlank() -> "removeVariableValue"
                kind == UmlActivityNodeKind.CLEAR_VARIABLE && name.isBlank() -> "clearVariable"
                kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE && name.isBlank() -> "readFeature"
                kind == UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE && name.isBlank() -> "clearFeature"
                kind == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE && name.isBlank() -> "addFeatureValue"
                kind == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE && name.isBlank() -> "removeFeatureValue"
                kind == UmlActivityNodeKind.READ_LINK && name.isBlank() -> "readLink"
                kind == UmlActivityNodeKind.CREATE_LINK && name.isBlank() -> "createLink"
                kind == UmlActivityNodeKind.DESTROY_LINK && name.isBlank() -> "destroyLink"
                kind == UmlActivityNodeKind.CLEAR_ASSOCIATION && name.isBlank() -> "clearAssociation"
                kind == UmlActivityNodeKind.CONDITIONAL_NODE && name.isBlank() -> "conditional"
                kind == UmlActivityNodeKind.LOOP_NODE && name.isBlank() -> "loop"
                kind == UmlActivityNodeKind.SEQUENCE_NODE && name.isBlank() -> "sequence"
                expansionMode != null && name.isBlank() -> "expansion"
                else -> name
            }
        // A blank expansion region is named after its activity, so that two activities do not fight for "expansion".
        val idParent = if (expansionMode != null && name.isBlank()) ownerActivityId ?: containerId else containerId
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = idParent, name = idName), taken = takenIds)
        val pins = pinScope?.pins.orEmpty().map { it.copy(id = "$id.${it.name}") }
        val n =
            UmlActivityNode(
                id = id,
                name = name,
                kind = kind,
                pins = pins,
                parameterId = parameterId,
                parameterRole = parameterRole,
                ownerActivityId = ownerActivityId,
                calledActivityId = calledActivityId,
                signalName = signalName,
                timeExpression = timeExpression,
                partitionIds = partitionIds,
                regionIds = regionIds,
                isStructured = isStructured,
                parentNodeId = parentNodeId,
                expansionMode = expansionMode,
                expansionNodes = expansionNodes.map { it.copy(id = "$id.${it.name}") },
                classifierName = classifierName,
                valueText = valueText,
                isDestroyLinks = isDestroyLinks,
                isDestroyOwnedObjects = isDestroyOwnedObjects,
                variableId = variableId,
                isReplaceAll = isReplaceAll,
                isRemoveDuplicates = isRemoveDuplicates,
                featuringClassifierName = featuringClassifierName,
                structuralFeatureName = structuralFeatureName,
                associationName = associationName,
                linkEnds =
                    linkEnds.map {
                        it.copy(
                            valuePinId = it.valuePinId?.let { pin -> "$id.$pin" },
                            positionPinId = it.positionPinId?.let { pin -> "$id.$pin" },
                        )
                    },
            )
        addNamedElement(n)
        return n
    }

    /** Replaces the node with the ID of [node] by [node] (used by the structured control builders, wave D7). */
    internal fun replaceNode(node: UmlActivityNode) {
        val index = elements.indexOfFirst { it is UmlActivityNode && it.id == node.id }
        check(index >= 0) { "unknown node: ${node.id.take(80)}" }
        elements[index] = node
    }

    /**
     * Marks [edge] as an interrupting edge of [region] (UML `interruptingEdge`, UML-0090). The edge should start inside
     * the region and end outside it; validation reports violations (`KUML-UML-E055`). Idempotent: a repeated call with the
     * same pair changes nothing.
     *
     * @throws IllegalArgumentException if [region] belongs to no activity of this diagram, [edge] is not an edge of this
     *   diagram, or the region already has [UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES] interrupting edges.
     */
    public fun interrupts(
        region: UmlInterruptibleRegion,
        edge: UmlActivityEdge,
    ) {
        require(elements.any { it === edge || (it is UmlActivityEdge && it.id == edge.id) }) { "unknown edge: ${edge.id.take(80)}" }
        val index = elements.indexOfFirst { it is UmlActivity && it.regions.any { r -> r.id == region.id } }
        require(index >= 0) { "unknown region: ${region.id.take(80)}" }
        val activity = elements[index] as UmlActivity
        val updated =
            activity.regions.map { r ->
                if (r.id != region.id || edge.id in r.interruptingEdgeIds) {
                    r
                } else {
                    require(r.interruptingEdgeIds.size < UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES) {
                        "too many interrupting edges: at most ${UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES} per region"
                    }
                    r.copy(interruptingEdgeIds = r.interruptingEdgeIds + edge.id)
                }
            }
        elements[index] = activity.copy(regions = updated)
    }

    /**
     * Adds [edge] to [partition] (UML `ActivityPartition.edge`, UML-0090). Both ends of the edge should be nodes of the
     * partition's activity; validation reports violations (`KUML-UML-E051`). Idempotent: a repeated call with the same
     * pair changes nothing. The partition is looked up by its ID, so the handle returned by [ActivityScope.partition] works.
     *
     * @throws IllegalArgumentException if [partition] belongs to no activity of this diagram, [edge] is not an edge of
     *   this diagram, or the partition already has [UmlActivityPartition.MAX_EDGES_PER_PARTITION] edges.
     */
    public fun inPartition(
        partition: UmlActivityPartition,
        edge: UmlActivityEdge,
    ) {
        require(elements.any { it === edge || (it is UmlActivityEdge && it.id == edge.id) }) { "unknown edge: ${edge.id.take(80)}" }
        val index = elements.indexOfFirst { it is UmlActivity && it.partitions.any { p -> p.id == partition.id } }
        require(index >= 0) { "unknown partition: ${partition.id.take(80)}" }
        val activity = elements[index] as UmlActivity
        val updated =
            activity.partitions.map { p ->
                if (p.id != partition.id || edge.id in p.edgeIds) {
                    p
                } else {
                    require(p.edgeIds.size < UmlActivityPartition.MAX_EDGES_PER_PARTITION) {
                        "too many partition edges: at most ${UmlActivityPartition.MAX_EDGES_PER_PARTITION} per partition"
                    }
                    p.copy(edgeIds = p.edgeIds + edge.id)
                }
            }
        elements[index] = activity.copy(partitions = updated)
    }

    override fun addAppliedProfile(profile: KumlProfile) {
        appliedProfilesList += profile
    }

    override fun appliedProfiles(): List<KumlProfile> = appliedProfilesList.toList()

    public fun build(): KumlDiagram =
        KumlDiagram(
            layout = layoutCollector.result(),
            name = name,
            type = DiagramType.ACTIVITY,
            elements = elements.toList(),
            config =
                ActivityDiagramConfig(
                    showGuardLabels = showGuardLabels,
                    orientation = orientation,
                ),
        )
}

/** How an `INOUT` activity parameter is shown (UML-0078). */
public enum class InoutNodes {
    /** An input node (left frame edge) and an output node (right frame edge). Default. */
    SPLIT,

    /**
     * One node without a role, drawn on the left (the form before UML-0078). Deprecated (validation warning
     * `KUML-UML-W025`) but still fully supported.
     */
    COMBINED,
}

/** The two nodes of an `INOUT` activity parameter (UML-0078). */
public data class InoutParameterNodes(
    val input: UmlActivityNode,
    val output: UmlActivityNode,
)

/** Collects the pins of one action (UML-0074); see [ActivityDiagramBuilder.action]. */
@KumlDsl
public class ActionPinScope internal constructor(
    private val host: ActivityScope? = null,
) {
    internal val pins = mutableListOf<UmlPin>()

    /**
     * Adds a value pin (UML `ValuePin`, wave D8): an input pin whose value is the constant text [value]. It takes no edge and
     * is drawn as `name : Type = value`. The text is not interpreted.
     *
     * @throws IllegalArgumentException if [value] is longer than [UmlActivityNode.MAX_EVENT_TEXT_CHARS] characters.
     */
    public fun valuePin(
        name: String,
        value: String,
        type: String? = null,
        multiplicity: String? = null,
    ) {
        require(value.length <= UmlActivityNode.MAX_EVENT_TEXT_CHARS) {
            "value of pin '${name.take(80)}' is too long: at most ${UmlActivityNode.MAX_EVENT_TEXT_CHARS} characters"
        }
        pins +=
            UmlPin(
                id = name,
                name = name,
                direction = UmlPinDirection.IN,
                type = type,
                multiplicity = multiplicity,
                valueText = value,
            )
    }

    /**
     * Adds an action input pin (UML `ActionInputPin`, wave D8): an input pin whose value is computed by an action that the pin
     * owns. [from] creates exactly that action (for example `readVariable(x)`, or an `action` with its own `actionInputPin`s)
     * and returns it; the action has no edges and is not drawn on its own, the pin is drawn as `name : Type = Display(args)`.
     * Only available for actions that are declared inside an `activity { }` block.
     *
     * @throws IllegalArgumentException if [from] does not create exactly one node, or returns another node.
     * @throws IllegalStateException if the pin is not declared inside an `activity { }` block, or if action input pins are
     *   nested deeper than [UmlPin.MAX_FROM_ACTION_DEPTH] levels.
     */
    public fun actionInputPin(
        name: String,
        type: String? = null,
        multiplicity: String? = null,
        from: ActivityScope.() -> UmlActivityNode,
    ) {
        val scope = checkNotNull(host) { "actionInputPin is only available for actions declared inside an activity { } block" }
        val owned = scope.embedAction(from)
        pins +=
            UmlPin(
                id = name,
                name = name,
                direction = UmlPinDirection.IN,
                type = type,
                multiplicity = multiplicity,
                fromActionId = owned.id,
            )
    }

    /** Adds an input pin (drawn on the left). */
    public fun inputPin(
        name: String,
        type: String? = null,
        multiplicity: String? = null,
        effect: ParameterEffectKind? = null,
        isStream: Boolean = false,
    ) {
        pins +=
            UmlPin(
                id = name,
                name = name,
                direction = UmlPinDirection.IN,
                type = type,
                multiplicity = multiplicity,
                effect = effect,
                isStream = isStream,
            )
    }

    /** Adds an output pin (drawn on the right); [isException] draws a filled triangle next to it. */
    public fun outputPin(
        name: String,
        type: String? = null,
        multiplicity: String? = null,
        effect: ParameterEffectKind? = null,
        isException: Boolean = false,
        isStream: Boolean = false,
    ) {
        pins +=
            UmlPin(
                id = name,
                name = name,
                direction = UmlPinDirection.OUT,
                type = type,
                multiplicity = multiplicity,
                effect = effect,
                isException = isException,
                isStream = isStream,
            )
    }
}

/** Reference to a variable declared with [ActivityScope.variable] (wave D4); pass it to the variable actions. */
public class VariableRef internal constructor(
    internal val variable: UmlVariable,
) {
    /** ID of the variable (`"<activityId>.var.<name>"`). */
    public val id: String get() = variable.id
}

/** Collects the argument input pins of a broadcast signal action (wave D3); see [ActivityDiagramBuilder.broadcastSignal]. */
@KumlDsl
public class BroadcastArgumentScope internal constructor() {
    internal val pinScope = ActionPinScope()

    /** Adds an argument input pin (drawn on the left). */
    public fun argument(
        name: String,
        type: String? = null,
        multiplicity: String? = null,
    ) {
        pinScope.inputPin(name = name, type = type, multiplicity = multiplicity)
    }
}

/**
 * Collects the parameters of an activity (UML-0076) and offers the node builders whose nodes belong to its frame
 * (UML-0077); see [ActivityDiagramBuilder.activity].
 */
@KumlDsl
public class ActivityScope internal constructor(
    private val owner: ActivityDiagramBuilder,
    private val activityId: String,
) {
    internal val parameters = mutableListOf<UmlParameter>()
    internal val partitions = mutableListOf<UmlActivityPartition>()
    private var currentPartition: String? = null
    internal val regions = mutableListOf<UmlInterruptibleRegion>()
    internal val handlers = mutableListOf<UmlExceptionHandler>()
    internal val variables = mutableListOf<UmlVariable>()
    private val currentRegions = ArrayList<String>()
    private val currentParents = ArrayList<String>()
    private val sections = ArrayList<SectionSink>()
    private val embedFrames = ArrayList<EmbedFrame>()

    /** Counts the nodes that one `from` block of an action input pin creates (wave D8). */
    private class EmbedFrame {
        var created: Int = 0
        var lastId: String? = null
    }

    /**
     * Runs the `from` block of an action input pin: the block must create exactly one node, which is owned by the pin. It is a
     * node of the activity (it counts against the node limits) but belongs to no partition, region or structured node.
     */
    internal fun embedAction(from: ActivityScope.() -> UmlActivityNode): UmlActivityNode {
        check(embedFrames.size < UmlPin.MAX_FROM_ACTION_DEPTH) {
            "action input pins nested too deeply: at most ${UmlPin.MAX_FROM_ACTION_DEPTH} levels"
        }
        val frame = EmbedFrame()
        embedFrames += frame
        val result =
            try {
                this.from()
            } finally {
                embedFrames.removeAt(embedFrames.lastIndex)
            }
        require(frame.created == 1 && result.id == frame.lastId) {
            "the from block of an action input pin must create exactly one action and return it (created ${frame.created})"
        }
        return result
    }

    private class SectionSink(
        val ownerId: String,
        val ids: MutableList<String>,
    )

    /** Runs [block] and records the direct children of [ownerId] it creates in [ids] (wave D7). */
    internal fun inSection(
        ownerId: String,
        ids: MutableList<String>,
        block: ActivityScope.() -> Unit,
    ) {
        sections += SectionSink(ownerId = ownerId, ids = ids)
        try {
            this.block()
        } finally {
            sections.removeAt(sections.lastIndex)
        }
    }

    /**
     * Declares an activity partition (swimlane) named [name] (UML-0082); every node created in [block] is a member of it.
     * The ID is `"<activityId>.<name>"`, disambiguated for equal names. A `partition` inside a `partition` is a
     * sub-partition (UML-0090) with the ID `"<superPartitionId>.<name>"`; a node is a member of the innermost one. At most
     * [dev.kuml.uml.UmlActivityPartition.MAX_PARTITION_DEPTH] sub-levels are valid, deeper ones are reported by
     * validation (`KUML-UML-E051`). Partitions are data in the activity; SVG, LaTeX and Kuiver draw them as swimlanes
     * (UML-0091).
     *
     * [isDimension] (UML `isDimension`) marks a top-level partition that groups its sub-partitions, [isExternal] one that
     * stands for something outside the classifier; SVG and LaTeX draw both. [represents] names the model element the
     * partition stands for. Only its ID is stored; an element that is not part of the diagram is reported by validation
     * (`KUML-UML-W030`). Add edges with [ActivityDiagramBuilder.inPartition].
     *
     * @return the partition, to pass to [ActivityDiagramBuilder.inPartition] (a snapshot without edge IDs).
     * @throws IllegalStateException if the activity already has [UmlActivity.MAX_PARTITIONS] partitions (all levels).
     */
    public fun partition(
        name: String,
        isDimension: Boolean = false,
        isExternal: Boolean = false,
        represents: KumlElement? = null,
        block: ActivityScope.() -> Unit,
    ): UmlActivityPartition {
        check(partitions.size < UmlActivity.MAX_PARTITIONS) {
            "too many partitions: at most ${UmlActivity.MAX_PARTITIONS} per activity"
        }
        val parent = currentPartition
        val id =
            UmlIds.disambiguate(
                candidate = if (parent == null) "$activityId.$name" else "$parent.$name",
                taken = partitions.mapTo(HashSet()) { it.id },
            )
        val partition =
            UmlActivityPartition(
                id = id,
                name = name,
                superPartitionId = parent,
                isDimension = isDimension,
                isExternal = isExternal,
                representsId = represents?.id,
            )
        partitions += partition
        currentPartition = id
        try {
            block()
        } finally {
            currentPartition = parent
        }
        return partition
    }

    /**
     * Declares an interruptible activity region named [name] (UML-0090); every node created in [block] is a member.
     * `region` blocks may be nested; a node then belongs to all enclosing regions. The ID is
     * `"<activityId>.region.<name>"`, disambiguated for equal names. Mark the interrupting edge with
     * [ActivityDiagramBuilder.interrupts]. Regions are data in the activity; they are not drawn yet (UML-0093).
     *
     * @return the region, to pass to [ActivityDiagramBuilder.interrupts].
     * @throws IllegalStateException if the activity already has [UmlActivity.MAX_REGIONS] regions or the nesting is
     *   deeper than [UmlActivityNode.MAX_REGIONS_PER_NODE].
     */
    public fun region(
        name: String,
        block: ActivityScope.() -> Unit,
    ): UmlInterruptibleRegion {
        check(regions.size < UmlActivity.MAX_REGIONS) { "too many regions: at most ${UmlActivity.MAX_REGIONS} per activity" }
        check(currentRegions.size < UmlActivityNode.MAX_REGIONS_PER_NODE) {
            "regions nested too deeply: at most ${UmlActivityNode.MAX_REGIONS_PER_NODE} levels"
        }
        val id = UmlIds.disambiguate(candidate = "$activityId.region.$name", taken = regions.mapTo(HashSet()) { it.id })
        val region = UmlInterruptibleRegion(id = id, name = name)
        regions += region
        currentRegions += id
        try {
            block()
        } finally {
            currentRegions.removeAt(currentRegions.lastIndex)
        }
        return region
    }

    /**
     * Declares a structured activity node named [name] (UML-0090): an action that owns the nodes created in [block].
     * Structured nodes may be nested. The node itself belongs to the enclosing partition, regions and structured node.
     * Renderers draw it as a plain action (UML-0093).
     *
     * @throws IllegalStateException if the nesting is deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH].
     */
    public fun structured(
        name: String,
        block: ActivityScope.() -> Unit,
    ): UmlActivityNode = container(name = name, block = block)

    /**
     * Declares an expansion region (UML 2.5.1 16.12): a structured node whose body runs once per element of the input
     * lists. [inputs] and [outputs] name the expansion nodes; a node gets the ID `"<regionId>.<name>"`, so edges address
     * it with `toPin` / `fromPin` (`edge(a, region, toPin = "lines")`, `edge(region, b, fromPin = "checked")`). Inside the
     * region an edge starts at an input node with `edge(region, child, fromPin = "lines")` and ends at an output node with
     * `edge(child, region, toPin = "checked")`. A blank [name] gives the ID `"<activityId>.expansion"`. Empty or
     * repeated node names are reported by validation (`KUML-UML-E059`), a region without input by `E058`.
     *
     * @throws IllegalArgumentException if there are more than [UmlExpansionNode.MAX_EXPANSION_NODES] expansion nodes.
     * @throws IllegalStateException if the nesting is deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH].
     */
    public fun expansion(
        name: String = "",
        mode: UmlExpansionKind = UmlExpansionKind.ITERATIVE,
        inputs: List<String>,
        outputs: List<String> = emptyList(),
        block: ActivityScope.() -> Unit,
    ): UmlActivityNode {
        require(inputs.size + outputs.size <= UmlExpansionNode.MAX_EXPANSION_NODES) {
            "too many expansion nodes: at most ${UmlExpansionNode.MAX_EXPANSION_NODES} per region"
        }
        val nodes =
            inputs.map { UmlExpansionNode(id = it, name = it, direction = UmlPinDirection.IN) } +
                outputs.map { UmlExpansionNode(id = it, name = it, direction = UmlPinDirection.OUT) }
        return container(name = name, expansionMode = mode, expansionNodes = nodes, block = block)
    }

    private fun container(
        name: String,
        expansionMode: UmlExpansionKind? = null,
        expansionNodes: List<UmlExpansionNode> = emptyList(),
        block: ActivityScope.() -> Unit,
    ): UmlActivityNode {
        check(currentParents.size < UmlActivityNode.MAX_STRUCTURE_DEPTH) {
            "structured nodes nested too deeply: at most ${UmlActivityNode.MAX_STRUCTURE_DEPTH} levels"
        }
        val node =
            node(
                name = name,
                kind = UmlActivityNodeKind.ACTION,
                isStructured = true,
                expansionMode = expansionMode,
                expansionNodes = expansionNodes,
            )
        currentParents += node.id
        try {
            block()
        } finally {
            currentParents.removeAt(currentParents.lastIndex)
        }
        return node
    }

    /**
     * Declares a conditional node (UML 2.5.1 16.11, wave D7): a structured node with one or more `clause { test { … } body { … } decider(…) }`
     * blocks and `result(…)` pins. The nodes created in a `test` or `body` block become the nodes of that section.
     * [determinate] and [assured] set the UML flags of the same name. At most [UmlClause.MAX_PER_NODE] clauses and
     * [UmlClause.MAX_SECTION_NODES] nodes per section.
     *
     * @throws IllegalArgumentException if a limit is exceeded.
     * @throws IllegalStateException if the nesting is deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH].
     */
    public fun conditional(
        name: String = "",
        determinate: Boolean = false,
        assured: Boolean = false,
        block: ConditionalScope.() -> Unit,
    ): UmlActivityNode =
        control(name = name, kind = UmlActivityNodeKind.CONDITIONAL_NODE) { node ->
            val scope = ConditionalScope(host = this, node = node)
            scope.block()
            node.copy(pins = scope.pins.toList(), clauses = scope.clauses.toList(), isDeterminate = determinate, isAssured = assured)
        }

    /**
     * Declares a loop node (UML 2.5.1 16.11, wave D7) with `setup`, `test` and `body` sections, a `decider`, `loopVariable`
     * pins and `result` pins. With [testedFirst] the test runs before the first body run (a while loop), otherwise after it.
     *
     * @throws IllegalArgumentException if a limit is exceeded.
     * @throws IllegalStateException if the nesting is deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH].
     */
    public fun loop(
        name: String = "",
        testedFirst: Boolean = false,
        block: LoopScope.() -> Unit,
    ): UmlActivityNode =
        control(name = name, kind = UmlActivityNodeKind.LOOP_NODE) { node ->
            val scope = LoopScope(host = this, node = node)
            scope.block()
            node.copy(
                pins = scope.pins.toList(),
                setupNodeIds = scope.setup.toList(),
                testNodeIds = scope.test.toList(),
                bodyNodeIds = scope.body.toList(),
                isTestedFirst = testedFirst,
                deciderPinId = scope.deciderPinId,
                bodyOutputPinIds = scope.bodyOutputPinIds.toList(),
                loopVariablePinIds = scope.variablePinIds.toList(),
            )
        }

    /**
     * Declares a sequence node (UML 2.5.1 16.11, wave D7): the nodes created directly in [block] run in the order of their
     * creation (`executableNodeIds`).
     *
     * @throws IllegalArgumentException if there are more than [UmlClause.MAX_SECTION_NODES] children.
     * @throws IllegalStateException if the nesting is deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH].
     */
    public fun sequence(
        name: String = "",
        block: ActivityScope.() -> Unit,
    ): UmlActivityNode =
        control(name = name, kind = UmlActivityNodeKind.SEQUENCE_NODE) { node ->
            val order = mutableListOf<String>()
            inSection(ownerId = node.id, ids = order, block = block)
            node.copy(executableNodeIds = order.toList())
        }

    private fun control(
        name: String,
        kind: UmlActivityNodeKind,
        finish: ActivityScope.(UmlActivityNode) -> UmlActivityNode,
    ): UmlActivityNode {
        check(currentParents.size < UmlActivityNode.MAX_STRUCTURE_DEPTH) {
            "structured nodes nested too deeply: at most ${UmlActivityNode.MAX_STRUCTURE_DEPTH} levels"
        }
        val node = node(name = name, kind = kind, isStructured = true)
        currentParents += node.id
        val result =
            try {
                finish(node)
            } finally {
                currentParents.removeAt(currentParents.lastIndex)
            }
        owner.replaceNode(result)
        return result
    }

    public fun initial(name: String = "initial"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.INITIAL)

    public fun activityFinal(name: String = "final"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.ACTIVITY_FINAL)

    public fun flowFinal(name: String = "flowFinal"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.FLOW_FINAL)

    public fun action(name: String): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.ACTION)

    /** An action with pins, as [ActivityDiagramBuilder.action]. */
    public fun action(
        name: String,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.ACTION, pinScope = ActionPinScope(host = this).apply(block))

    /** A call behavior action, as [ActivityDiagramBuilder.callBehavior]; the node belongs to this frame. */
    public fun callBehavior(
        name: String = "",
        calls: String,
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls)

    /** A call behavior action calling [calls], as [ActivityDiagramBuilder.callBehavior]. */
    public fun callBehavior(
        name: String = "",
        calls: UmlActivity,
    ): UmlActivityNode = callBehavior(name = name, calls = calls.id)

    /** A call behavior action with pins, as [ActivityDiagramBuilder.callBehavior]. */
    public fun callBehavior(
        name: String = "",
        calls: String,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.CALL_BEHAVIOR,
            calledActivityId = calls,
            pinScope = ActionPinScope(host = this).apply(block),
        )

    /** A call behavior action with pins calling [calls]. */
    public fun callBehavior(
        name: String = "",
        calls: UmlActivity,
        block: ActionPinScope.() -> Unit,
    ): UmlActivityNode = callBehavior(name = name, calls = calls.id, block = block)

    /** A send signal action, as [ActivityDiagramBuilder.sendSignal]; the node belongs to this frame. */
    public fun sendSignal(
        name: String = "",
        signal: String,
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = signal)

    /** An accept event action, as [ActivityDiagramBuilder.acceptEvent]; the node belongs to this frame. */
    public fun acceptEvent(
        name: String = "",
        signal: String,
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = signal)

    /** An accept time event action, as [ActivityDiagramBuilder.acceptTimeEvent]; the node belongs to this frame. */
    public fun acceptTimeEvent(
        name: String = "",
        time: String,
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = time)

    /**
     * Adds a create object action (UML 2.5.1 16.8.2, wave D3) that creates an instance of [classifier]; the output pin
     * `result` (typed [classifier]) is created. An empty [name] shows the classifier name.
     * The node belongs to this frame.
     */
    public fun createObject(
        name: String = "",
        classifier: String,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.CREATE_OBJECT,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = classifier) },
            classifierName = classifier,
        )

    /**
     * Adds a read structural feature action (UML 2.5.1, wave D5) that reads [feature] (`"Class::attribute"`) of the object on
     * the input pin `object` (typed with the class); the output pin `result` is always created. The feature is named, not
     * referenced; validation resolves it against the classes of the model (`KUML-UML-W038` if it cannot).
     *
     * @throws IllegalArgumentException if [feature] is not of the form `Class::attribute`.
     */
    public fun readStructuralFeature(
        feature: String,
        name: String = "",
    ): UmlActivityNode = structuralNode(kind = UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, feature = feature, name = name)

    /** Adds a clear structural feature action (wave D5); with [result] the optional output pin `result` (the object) is created. */
    public fun clearStructuralFeature(
        feature: String,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(kind = UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE, feature = feature, name = name, result = result)

    /**
     * Adds an add structural feature value action (wave D5): input pins `object` and `value`, with [insertAt] the input pin
     * `insertAt` (UnlimitedNatural), with [result] the output pin `result`. [replaceAll] sets `isReplaceAll`. An ordered
     * feature without [insertAt] and [replaceAll] is reported by validation (`KUML-UML-E080`), not here.
     */
    public fun addStructuralFeatureValue(
        feature: String,
        replaceAll: Boolean = false,
        insertAt: Boolean = false,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(
            kind = UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            feature = feature,
            name = name,
            result = result,
            position = insertAt,
            replaceAll = replaceAll,
        )

    /**
     * Adds a remove structural feature value action (wave D5): input pin `object`, then `removeAt` (UnlimitedNatural) when
     * [removeAt] is set, else `value`; with [result] the output pin `result`. [removeDuplicates] sets `isRemoveDuplicates`.
     */
    public fun removeStructuralFeatureValue(
        feature: String,
        removeDuplicates: Boolean = false,
        removeAt: Boolean = false,
        result: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        structuralNode(
            kind = UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            feature = feature,
            name = name,
            result = result,
            position = removeAt,
            removeDuplicates = removeDuplicates,
        )

    private fun structuralNode(
        kind: UmlActivityNodeKind,
        feature: String,
        name: String,
        result: Boolean = false,
        position: Boolean = false,
        replaceAll: Boolean = false,
        removeDuplicates: Boolean = false,
    ): UmlActivityNode {
        val (cls, attribute) = parseStructuralFeature(feature)
        return node(
            name = name,
            kind = kind,
            pinScope = structuralFeaturePins(kind = kind, classifier = cls, result = result, position = position),
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
            featuringClassifierName = cls,
            structuralFeatureName = attribute,
        )
    }

    /**
     * Adds a read link action (UML 2.5.1, link actions, wave D6): reads the objects at the end [open] of [association] given
     * the objects at the other ends, which [block] declares with `end(...)` (one input pin per end). The open end gets no input
     * pin; the output pin `result` (typed [openType]) is always created. Association and end are named, not referenced;
     * validation resolves them (`KUML-UML-W040` if it cannot).
     *
     * @throws IllegalArgumentException on a blank or too long name, a repeated end, more than
     *   [UmlLinkEndData.MAX_PER_ACTION] ends, an end named `result` or a position pin on a read link.
     */
    public fun readLink(
        association: String,
        open: String,
        openType: String? = null,
        name: String = "",
        block: LinkEndsScope.() -> Unit = {},
    ): UmlActivityNode =
        linkNode(
            kind = UmlActivityNodeKind.READ_LINK,
            association = association,
            name = name,
            open = open,
            openType = openType,
            block = block,
        )

    /**
     * Adds a create link action (wave D6): one input pin per `end(...)` of [block] (named like the end), with `insertAt` the
     * extra pin `<end>.insertAt` (UnlimitedNatural). `replaceAll` of an end sets `isReplaceAll` of its end data.
     */
    public fun createLink(
        association: String,
        name: String = "",
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode = linkNode(kind = UmlActivityNodeKind.CREATE_LINK, association = association, name = name, block = block)

    /** Adds a destroy link action (wave D6): like [createLink], with `destroyAt` for the pin `<end>.destroyAt` and `destroyDuplicates` as the end flag. */
    public fun destroyLink(
        association: String,
        name: String = "",
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode = linkNode(kind = UmlActivityNodeKind.DESTROY_LINK, association = association, name = name, block = block)

    /** Adds a clear association action (wave D6): the input pin `object` (typed [objectType]) is created; no end data. */
    public fun clearAssociation(
        association: String,
        objectType: String? = null,
        name: String = "",
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
            pinScope = ActionPinScope().apply { inputPin(name = "object", type = objectType) },
            associationName = requireAssociationName(association),
        )

    private fun linkNode(
        kind: UmlActivityNodeKind,
        association: String,
        name: String,
        open: String? = null,
        openType: String? = null,
        block: LinkEndsScope.() -> Unit,
    ): UmlActivityNode {
        val built = buildLinkEnds(kind = kind, open = open, openType = openType, scope = LinkEndsScope().apply(block))
        return node(
            name = name,
            kind = kind,
            pinScope = built.first,
            associationName = requireAssociationName(association),
            linkEnds = built.second,
        )
    }

    /**
     * Adds a destroy object action (UML 2.5.1 16.8.3, wave D3); the input pin `target` (typed [targetType]) is created.
     * [destroyLinks] and [destroyOwnedObjects] set the UML flags and are drawn as `{destroyLinks}`.
     */
    public fun destroyObject(
        name: String = "",
        targetType: String? = null,
        destroyLinks: Boolean = false,
        destroyOwnedObjects: Boolean = false,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.DESTROY_OBJECT,
            pinScope = ActionPinScope().apply { inputPin(name = "target", type = targetType) },
            isDestroyLinks = destroyLinks,
            isDestroyOwnedObjects = destroyOwnedObjects,
        )

    /** Adds a read self action (UML 2.5.1 16.8.4, wave D3); the output pin `result` (typed [type]) is created. */
    public fun readSelf(
        name: String = "",
        type: String? = null,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.READ_SELF,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = type) },
        )

    /**
     * Adds a value specification action (UML 2.5.1 16.8.5, wave D3) that outputs [value] (text) on the output pin
     * `result` (typed [type]). An empty [name] shows the value.
     */
    public fun valueSpecification(
        name: String = "",
        value: String,
        type: String? = null,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.VALUE_SPECIFICATION,
            pinScope = ActionPinScope().apply { outputPin(name = "result", type = type) },
            valueText = value,
        )

    /**
     * Adds a raise exception action (UML 2.5.1 16.11.3, wave D3); the input pin `exception` (typed [exceptionType]) is
     * created. The action never ends normally, so an outgoing edge draws warning `KUML-UML-W035`.
     */
    public fun raiseException(
        name: String = "",
        exceptionType: String? = null,
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.RAISE_EXCEPTION,
            pinScope = ActionPinScope().apply { inputPin(name = "exception", type = exceptionType) },
        )

    /**
     * Adds a broadcast signal action (UML 2.5.1 16.10.2, wave D3) that broadcasts the signal named [signal]. Declare the
     * argument input pins with `argument(...)` in [block]. An empty [name] shows the signal name.
     */
    public fun broadcastSignal(
        name: String = "",
        signal: String,
        block: BroadcastArgumentScope.() -> Unit = {},
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.BROADCAST_SIGNAL,
            pinScope = BroadcastArgumentScope().apply(block).pinScope,
            signalName = signal,
        )

    public fun decision(name: String = "decision"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.DECISION)

    public fun merge(name: String = "merge"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.MERGE)

    public fun fork(name: String = "fork"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.FORK)

    public fun join(name: String = "join"): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.JOIN)

    public fun objectNode(name: String): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.OBJECT)

    /** A data store node, as [ActivityDiagramBuilder.dataStore]; the node belongs to this frame. */
    public fun dataStore(name: String): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.DATA_STORE)

    /**
     * An exception handler of this frame, as [ActivityDiagramBuilder.exceptionHandler]. Both nodes should belong to this
     * frame (validation reports others, `KUML-UML-E066`).
     */
    public fun exceptionHandler(
        protectedNode: UmlActivityNode,
        handlerBody: UmlActivityNode,
        exceptionTypes: List<String>,
        exceptionInput: String? = null,
    ): UmlExceptionHandler {
        check(handlers.size < UmlExceptionHandler.MAX_PER_ACTIVITY) {
            "too many exception handlers: at most ${UmlExceptionHandler.MAX_PER_ACTIVITY} per activity"
        }
        return owner
            .buildHandler(
                protectedNode = protectedNode,
                handlerBody = handlerBody,
                exceptionTypes = exceptionTypes,
                exceptionInput = exceptionInput,
            ).also { handlers += it }
    }

    /** Nests a further activity frame inside this one (UML-0077). */
    public fun activity(
        name: String,
        block: ActivityScope.() -> Unit = {},
    ): UmlActivity = owner.addActivity(name = name, parentActivityId = activityId, block = block)

    private fun node(
        name: String,
        kind: UmlActivityNodeKind,
        pinScope: ActionPinScope? = null,
        calledActivityId: String? = null,
        signalName: String? = null,
        timeExpression: String? = null,
        isStructured: Boolean = false,
        expansionMode: UmlExpansionKind? = null,
        expansionNodes: List<UmlExpansionNode> = emptyList(),
        classifierName: String? = null,
        valueText: String? = null,
        isDestroyLinks: Boolean = false,
        isDestroyOwnedObjects: Boolean = false,
        variableId: String? = null,
        isReplaceAll: Boolean = false,
        isRemoveDuplicates: Boolean = false,
        featuringClassifierName: String? = null,
        structuralFeatureName: String? = null,
        associationName: String? = null,
        linkEnds: List<UmlLinkEndData> = emptyList(),
    ): UmlActivityNode {
        val created =
            createNode(
                name = name,
                kind = kind,
                pinScope = pinScope,
                calledActivityId = calledActivityId,
                signalName = signalName,
                timeExpression = timeExpression,
                isStructured = isStructured,
                expansionMode = expansionMode,
                expansionNodes = expansionNodes,
                classifierName = classifierName,
                valueText = valueText,
                isDestroyLinks = isDestroyLinks,
                isDestroyOwnedObjects = isDestroyOwnedObjects,
                variableId = variableId,
                isReplaceAll = isReplaceAll,
                isRemoveDuplicates = isRemoveDuplicates,
                featuringClassifierName = featuringClassifierName,
                structuralFeatureName = structuralFeatureName,
                associationName = associationName,
                linkEnds = linkEnds,
            )
        val sink = sections.lastOrNull()
        if (embedFrames.isEmpty() && sink != null && sink.ownerId == currentParents.lastOrNull()) {
            require(sink.ids.size < UmlClause.MAX_SECTION_NODES) {
                "too many nodes in a section: at most ${UmlClause.MAX_SECTION_NODES}"
            }
            sink.ids += created.id
        }
        return created
    }

    private fun createNode(
        name: String,
        kind: UmlActivityNodeKind,
        pinScope: ActionPinScope?,
        calledActivityId: String?,
        signalName: String?,
        timeExpression: String?,
        isStructured: Boolean,
        expansionMode: UmlExpansionKind?,
        expansionNodes: List<UmlExpansionNode>,
        classifierName: String?,
        valueText: String?,
        isDestroyLinks: Boolean,
        isDestroyOwnedObjects: Boolean,
        variableId: String?,
        isReplaceAll: Boolean,
        isRemoveDuplicates: Boolean,
        featuringClassifierName: String?,
        structuralFeatureName: String?,
        associationName: String?,
        linkEnds: List<UmlLinkEndData>,
    ): UmlActivityNode =
        owner
            .addNode(
                name = name,
                kind = kind,
                pinScope = pinScope,
                ownerActivityId = activityId,
                calledActivityId = calledActivityId,
                signalName = signalName,
                timeExpression = timeExpression,
                partitionIds = if (embedFrames.isEmpty()) listOfNotNull(currentPartition) else emptyList(),
                regionIds = if (embedFrames.isEmpty()) currentRegions.toList() else emptyList(),
                isStructured = isStructured,
                parentNodeId = if (embedFrames.isEmpty()) currentParents.lastOrNull() else null,
                expansionMode = expansionMode,
                expansionNodes = expansionNodes,
                classifierName = classifierName,
                valueText = valueText,
                isDestroyLinks = isDestroyLinks,
                isDestroyOwnedObjects = isDestroyOwnedObjects,
                variableId = variableId,
                isReplaceAll = isReplaceAll,
                isRemoveDuplicates = isRemoveDuplicates,
                featuringClassifierName = featuringClassifierName,
                structuralFeatureName = structuralFeatureName,
                associationName = associationName,
                linkEnds = linkEnds,
            ).also { node ->
                embedFrames.lastOrNull()?.let {
                    it.created++
                    it.lastId = node.id
                }
            }

    /**
     * Declares a variable of the activity (UML 2.5.1 16.9, wave D4) and returns a reference for the variable actions
     * [readVariable], [addVariableValue], [removeVariableValue] and [clearVariable]. The ID is `"<activityId>.var.<name>"`.
     *
     * @param multiplicity multiplicity as text, for example `0..*`; invalid text throws [IllegalArgumentException].
     *   `1` (the default) is not drawn.
     * @throws IllegalArgumentException if [name] is blank or already declared in this activity, or [multiplicity] is invalid.
     * @throws IllegalStateException if the activity already has [UmlActivity.MAX_VARIABLES] variables.
     */
    public fun variable(
        name: String,
        type: String? = null,
        multiplicity: String = "1",
        ordered: Boolean = false,
        unique: Boolean = true,
    ): VariableRef {
        require(name.isNotBlank()) { "A variable needs a name." }
        require(variables.none { it.name == name }) { "Variable '$name' is already declared in this activity." }
        check(variables.size < UmlActivity.MAX_VARIABLES) { "too many variables: at most ${UmlActivity.MAX_VARIABLES} per activity" }
        val parsed = parseMultiplicity(multiplicity)
        val text = multiplicity.trim().takeUnless { parsed == dev.kuml.uml.Multiplicity() }
        val v =
            UmlVariable(
                id = "$activityId.var.$name",
                name = name,
                type = type,
                multiplicity = text,
                isOrdered = ordered,
                isUnique = unique,
            )
        variables += v
        return VariableRef(variable = v)
    }

    /** Adds a read variable action (UML 2.5.1 16.9.3.1, wave D4); the output pin `result` carries the variable type and multiplicity. */
    public fun readVariable(
        variable: VariableRef,
        name: String = "",
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.READ_VARIABLE,
            pinScope =
                ActionPinScope().apply {
                    outputPin(name = "result", type = variable.variable.type, multiplicity = variable.variable.multiplicity)
                },
            variableId = variable.variable.id,
        )

    /**
     * Adds an add variable value action (UML 2.5.1 16.9.3.3, wave D4): the input pin `value`, and with [insertAt] the
     * input pin `insertAt` (UnlimitedNatural). [replaceAll] sets `isReplaceAll`. An ordered variable without [insertAt]
     * and without [replaceAll] is reported by validation (`KUML-UML-E076`), not here.
     */
    public fun addVariableValue(
        variable: VariableRef,
        replaceAll: Boolean = false,
        insertAt: Boolean = false,
        name: String = "",
    ): UmlActivityNode =
        node(
            name = name,
            kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
            pinScope =
                ActionPinScope().apply {
                    inputPin(name = "value", type = variable.variable.type)
                    if (insertAt) inputPin(name = "insertAt", type = "UnlimitedNatural")
                },
            variableId = variable.variable.id,
            isReplaceAll = replaceAll,
        )

    /**
     * Adds a remove variable value action (UML 2.5.1 16.9.3.4, wave D4). For an ordered, non-unique variable and
     * [removeDuplicates] = `false` the input pin `removeAt` (UnlimitedNatural) is created, else the input pin `value`.
     */
    public fun removeVariableValue(
        variable: VariableRef,
        removeDuplicates: Boolean = false,
        name: String = "",
    ): UmlActivityNode {
        val v = variable.variable
        val byPosition = v.isOrdered && !v.isUnique && !removeDuplicates
        return node(
            name = name,
            kind = UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
            pinScope =
                ActionPinScope().apply {
                    if (byPosition) {
                        inputPin(name = "removeAt", type = "UnlimitedNatural")
                    } else {
                        inputPin(name = "value", type = v.type)
                    }
                },
            variableId = v.id,
            isRemoveDuplicates = removeDuplicates,
        )
    }

    /** Adds a clear variable action (UML 2.5.1 16.9.3.2, wave D4); it carries no pins. */
    public fun clearVariable(
        variable: VariableRef,
        name: String = "",
    ): UmlActivityNode = node(name = name, kind = UmlActivityNodeKind.CLEAR_VARIABLE, variableId = variable.variable.id)

    /**
     * Adds a parameter of the activity. With [node] = `true` (default) a parameter node is created and returned; it is
     * drawn on the frame edge (left for `IN`, right for `OUT`/`RETURN`) and takes edges like an object node.
     * An `INOUT` parameter gets two nodes with the same name (UML-0078): an input node (left) and an output node
     * (right); the input node is returned. [inoutNodes] = [InoutNodes.COMBINED] creates the single legacy node instead.
     * With `node = false` only the parameter exists; the frame header lists it. The parameter gets the ID
     * `"<activityId>.<name>"`.
     *
     * @param multiplicity multiplicity as text, for example `0..*`; invalid text throws [IllegalArgumentException].
     * @throws IllegalArgumentException if [inoutNodes] is [InoutNodes.COMBINED] and [direction] is not `INOUT`.
     */
    public fun parameter(
        name: String,
        type: String,
        direction: ParameterDirection = ParameterDirection.IN,
        multiplicity: String? = null,
        effect: ParameterEffectKind? = null,
        isStream: Boolean = false,
        isException: Boolean = false,
        node: Boolean = true,
        inoutNodes: InoutNodes = InoutNodes.SPLIT,
    ): UmlActivityNode? =
        addParameter(
            name = name,
            type = type,
            direction = direction,
            multiplicity = multiplicity,
            effect = effect,
            isStream = isStream,
            isException = isException,
            node = node,
            inoutNodes = inoutNodes,
        ).firstOrNull()

    private fun addParameter(
        name: String,
        type: String,
        direction: ParameterDirection,
        multiplicity: String?,
        effect: ParameterEffectKind?,
        isStream: Boolean,
        isException: Boolean,
        node: Boolean,
        inoutNodes: InoutNodes,
    ): List<UmlActivityNode> {
        require(inoutNodes == InoutNodes.SPLIT || direction == ParameterDirection.INOUT) {
            "InoutNodes.COMBINED only applies to INOUT parameters, not $direction."
        }
        val id = UmlIds.disambiguate(candidate = "$activityId.$name", taken = parameters.mapTo(HashSet()) { it.id })
        parameters +=
            UmlParameter(
                id = id,
                name = name,
                type = UmlTypeRef(name = type),
                direction = direction,
                multiplicity = multiplicity?.let { parseMultiplicity(it) } ?: dev.kuml.uml.Multiplicity(),
                effect = effect,
                isStream = isStream,
                isException = isException,
            )
        if (!node) return emptyList()
        val role =
            when {
                direction != ParameterDirection.INOUT || inoutNodes == InoutNodes.COMBINED -> null
                else -> UmlParameterNodeRole.INPUT
            }
        val nodes =
            mutableListOf(owner.addNode(name = name, kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = id, parameterRole = role))
        if (role != null) {
            nodes +=
                owner.addNode(
                    name = name,
                    kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                    parameterId = id,
                    parameterRole = UmlParameterNodeRole.OUTPUT,
                )
        }
        return nodes
    }

    /**
     * Adds an `INOUT` parameter with an input and an output node (UML-0078), for `val (kIn, kOut) = inoutParameter(...)`.
     * The nodes have the same name; the output node gets the deterministic ID suffix.
     */
    public fun inoutParameter(
        name: String,
        type: String,
        multiplicity: String? = null,
        effect: ParameterEffectKind? = null,
        isStream: Boolean = false,
        isException: Boolean = false,
    ): InoutParameterNodes {
        val nodes =
            addParameter(
                name = name,
                type = type,
                direction = ParameterDirection.INOUT,
                multiplicity = multiplicity,
                effect = effect,
                isStream = isStream,
                isException = isException,
                node = true,
                inoutNodes = InoutNodes.SPLIT,
            )
        return InoutParameterNodes(input = nodes[0], output = nodes[1])
    }
}

/** Splits `Class::attribute` for the structural feature actions (wave D5); both parts must be non-blank and at most 200 characters. */
internal fun parseStructuralFeature(feature: String): Pair<String, String> {
    val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
    require(feature.length <= 2 * max + 2) { "A structural feature must be written Class::attribute (at most $max characters per part)." }
    val parts = feature.split("::")
    require(parts.size == 2 && parts.all { it.isNotBlank() && it.length <= max }) {
        "A structural feature must be written Class::attribute (at most $max characters per part), got a different form."
    }
    return parts[0].trim() to parts[1].trim()
}

/** The pins of a structural feature action (wave D5): `object`, then `value` / `insertAt` / `removeAt`, then `result`. */
internal fun structuralFeaturePins(
    kind: UmlActivityNodeKind,
    classifier: String,
    result: Boolean,
    position: Boolean,
): ActionPinScope =
    ActionPinScope().apply {
        inputPin(name = "object", type = classifier)
        when (kind) {
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> {
                inputPin(name = "value")
                if (position) inputPin(name = "insertAt", type = "UnlimitedNatural")
            }
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE ->
                if (position) inputPin(name = "removeAt", type = "UnlimitedNatural") else inputPin(name = "value")
            else -> Unit
        }
        if (result || kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE) {
            outputPin(name = "result", type = if (kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE) null else classifier)
        }
    }

/** Collects the ends of a link action (wave D6); see [ActivityDiagramBuilder.readLink], [ActivityDiagramBuilder.createLink] and [ActivityDiagramBuilder.destroyLink]. */
@KumlDsl
public class LinkEndsScope internal constructor() {
    internal class End(
        val name: String,
        val type: String?,
        val replaceAll: Boolean,
        val destroyDuplicates: Boolean,
        val position: Boolean,
    )

    internal val ends = mutableListOf<End>()

    /**
     * Declares the end [endName] (its role, or else its classifier name) with the input pin of that name, typed [type]. With
     * [insertAt] (create link) or [destroyAt] (destroy link) the pin `<end>.insertAt` / `<end>.destroyAt` (UnlimitedNatural) is added.
     */
    public fun end(
        endName: String,
        type: String? = null,
        replaceAll: Boolean = false,
        insertAt: Boolean = false,
        destroyDuplicates: Boolean = false,
        destroyAt: Boolean = false,
    ) {
        ends +=
            End(
                name = endName,
                type = type,
                replaceAll = replaceAll,
                destroyDuplicates = destroyDuplicates,
                position =
                    insertAt || destroyAt,
            )
    }
}

internal fun requireAssociationName(association: String): String {
    val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
    require(association.isNotBlank() && association.length <= max) { "An association name must be 1..$max characters." }
    return association.trim()
}

private const val LINK_RESULT_PIN = "result"

/** The pins and the end data (pin names as placeholders for the IDs) of a link action of wave D6. */
internal fun buildLinkEnds(
    kind: UmlActivityNodeKind,
    open: String?,
    openType: String?,
    scope: LinkEndsScope,
): Pair<ActionPinScope, List<UmlLinkEndData>> {
    val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
    val total = scope.ends.size + if (kind == UmlActivityNodeKind.READ_LINK) 1 else 0
    require(total <= UmlLinkEndData.MAX_PER_ACTION) { "A link action has at most ${UmlLinkEndData.MAX_PER_ACTION} ends." }
    if (kind == UmlActivityNodeKind.READ_LINK) {
        require(!open.isNullOrBlank() && open.length <= max) { "The open end of a read link action must be 1..$max characters." }
        require(scope.ends.none { it.position }) { "A read link action has no insertAt or destroyAt pin." }
        require(scope.ends.none { it.name == open }) { "The open end '${open.take(80)}' must not be declared with end(...)." }
    }
    val pins = ActionPinScope()
    val data = mutableListOf<UmlLinkEndData>()
    val names = mutableSetOf<String>()
    for (e in scope.ends) {
        require(e.name.isNotBlank() && e.name.length <= max) { "An end name must be 1..$max characters." }
        require(names.add(e.name)) { "The end '${e.name.take(80)}' is declared twice." }
        require(!(kind == UmlActivityNodeKind.READ_LINK && e.name == LINK_RESULT_PIN)) {
            "An end of a read link action must not be named '$LINK_RESULT_PIN' (it is the name of the output pin)."
        }
        require(
            !(kind == UmlActivityNodeKind.CREATE_LINK && e.destroyDuplicates),
        ) { "destroyDuplicates only applies to a destroy link action." }
        require(!(kind != UmlActivityNodeKind.CREATE_LINK && e.replaceAll)) { "replaceAll only applies to a create link action." }
        pins.inputPin(name = e.name, type = e.type)
        var positionPin: String? = null
        if (e.position) {
            positionPin = e.name + (if (kind == UmlActivityNodeKind.CREATE_LINK) ".insertAt" else ".destroyAt")
            pins.inputPin(name = positionPin, type = "UnlimitedNatural")
        }
        data +=
            UmlLinkEndData(
                endName = e.name,
                valuePinId = e.name,
                positionPinId = positionPin,
                isReplaceAll = e.replaceAll,
                isDestroyDuplicates = e.destroyDuplicates,
            )
    }
    if (kind == UmlActivityNodeKind.READ_LINK) {
        data += UmlLinkEndData(endName = open.orEmpty().trim())
        pins.outputPin(name = LINK_RESULT_PIN, type = openType)
    }
    val pinNames = pins.pins.map { it.name }
    require(pinNames.toSet().size == pinNames.size) { "Two pins of the link action would have the same name." }
    require(pinNames.size <= UmlPin.MAX_PER_ACTION) { "A link action has at most ${UmlPin.MAX_PER_ACTION} pins." }
    return pins to data
}

private fun requirePinRoom(pins: List<UmlPin>) {
    require(pins.size < UmlPin.MAX_PER_ACTION) { "too many pins: at most ${UmlPin.MAX_PER_ACTION} per node" }
}

/** Collects the clauses and the result pins of a conditional node (wave D7); see [ActivityScope.conditional]. */
@KumlDsl
public class ConditionalScope internal constructor(
    private val host: ActivityScope,
    private val node: UmlActivityNode,
) {
    internal val clauses = mutableListOf<UmlClause>()
    internal val pins = mutableListOf<UmlPin>()

    /**
     * Adds a clause. Its ID is `"<conditionalId>#c<n>"`. A clause needs a `test` and a `body` section and a `decider`;
     * validation reports the rest (`KUML-UML-E085`, `E086`).
     *
     * @throws IllegalArgumentException if the node already has [UmlClause.MAX_PER_NODE] clauses.
     */
    public fun clause(block: ClauseScope.() -> Unit): UmlClause {
        require(clauses.size < UmlClause.MAX_PER_NODE) { "too many clauses: at most ${UmlClause.MAX_PER_NODE} per conditional node" }
        val scope = ClauseScope(host = host, ownerId = node.id, id = "${node.id}#c${clauses.size + 1}")
        scope.block()
        return scope.build().also { clauses += it }
    }

    /** Adds a result output pin of the conditional node (ID `"<id>.<name>"`). */
    public fun result(
        name: String,
        type: String? = null,
    ): UmlPin {
        requirePinRoom(pins)
        return UmlPin(id = "${node.id}.$name", name = name, direction = UmlPinDirection.OUT, type = type).also { pins += it }
    }

    /** Adds an input pin of the conditional node (ID `"<id>.<name>"`). */
    public fun input(
        name: String,
        type: String? = null,
    ): UmlPin {
        requirePinRoom(pins)
        return UmlPin(id = "${node.id}.$name", name = name, direction = UmlPinDirection.IN, type = type).also { pins += it }
    }
}

/** Collects the sections of one clause of a conditional node (wave D7); see [ConditionalScope.clause]. */
@KumlDsl
public class ClauseScope internal constructor(
    private val host: ActivityScope,
    private val ownerId: String,
    private val id: String,
) {
    private val testIds = mutableListOf<String>()
    private val bodyIds = mutableListOf<String>()
    private var deciderPinId: String = ""
    private var bodyOutputs: List<String> = emptyList()
    private val predecessors = mutableListOf<String>()

    /** The nodes created in [block] form the test section. */
    public fun test(block: ActivityScope.() -> Unit) {
        host.inSection(ownerId = ownerId, ids = testIds, block = block)
    }

    /** The nodes created in [block] form the body section. */
    public fun body(block: ActivityScope.() -> Unit) {
        host.inSection(ownerId = ownerId, ids = bodyIds, block = block)
    }

    /** Sets the decider: the ID of an output pin of a test node. */
    public fun decider(pinId: String) {
        deciderPinId = pinId
    }

    /** Sets the decider pin. */
    public fun decider(pin: UmlPin) {
        decider(pin.id)
    }

    /** Sets the body output pins (IDs of output pins of body nodes), one per result pin of the conditional. */
    public fun bodyOutputs(vararg pinIds: String) {
        require(pinIds.size <= UmlPin.MAX_PER_ACTION) { "too many body outputs: at most ${UmlPin.MAX_PER_ACTION}" }
        bodyOutputs = pinIds.toList()
    }

    /** Sets the body output pins. */
    public fun bodyOutputs(vararg pins: UmlPin) {
        bodyOutputs(*pins.map { it.id }.toTypedArray())
    }

    /** Declares that the clause with ID [clauseId] must be tested before this one. */
    public fun after(clauseId: String) {
        require(predecessors.size < UmlClause.MAX_PER_NODE) { "too many predecessors: at most ${UmlClause.MAX_PER_NODE}" }
        predecessors += clauseId
    }

    /** Declares that [clause] must be tested before this one. */
    public fun after(clause: UmlClause) {
        after(clause.id)
    }

    internal fun build(): UmlClause =
        UmlClause(
            id = id,
            testNodeIds = testIds.toList(),
            bodyNodeIds = bodyIds.toList(),
            deciderPinId = deciderPinId,
            bodyOutputPinIds = bodyOutputs,
            predecessorClauseIds = predecessors.toList(),
        )
}

/** Collects the sections, decider, loop variables and result pins of a loop node (wave D7); see [ActivityScope.loop]. */
@KumlDsl
public class LoopScope internal constructor(
    private val host: ActivityScope,
    private val node: UmlActivityNode,
) {
    internal val setup = mutableListOf<String>()
    internal val test = mutableListOf<String>()
    internal val body = mutableListOf<String>()
    internal val pins = mutableListOf<UmlPin>()
    internal val variablePinIds = mutableListOf<String>()
    internal var bodyOutputPinIds: List<String> = emptyList()
    internal var deciderPinId: String? = null

    /** The nodes created in [block] form the setup section. */
    public fun setup(block: ActivityScope.() -> Unit) {
        host.inSection(ownerId = node.id, ids = setup, block = block)
    }

    /** The nodes created in [block] form the test section. */
    public fun test(block: ActivityScope.() -> Unit) {
        host.inSection(ownerId = node.id, ids = test, block = block)
    }

    /** The nodes created in [block] form the body section. */
    public fun body(block: ActivityScope.() -> Unit) {
        host.inSection(ownerId = node.id, ids = body, block = block)
    }

    /** Sets the decider: the ID of an output pin of a test node. */
    public fun decider(pinId: String) {
        deciderPinId = pinId
    }

    /** Sets the decider pin. */
    public fun decider(pin: UmlPin) {
        decider(pin.id)
    }

    /** Sets the body output pins (IDs of output pins of body nodes), one per loop variable. */
    public fun bodyOutputs(vararg pinIds: String) {
        require(pinIds.size <= UmlPin.MAX_PER_ACTION) { "too many body outputs: at most ${UmlPin.MAX_PER_ACTION}" }
        bodyOutputPinIds = pinIds.toList()
    }

    /** Sets the body output pins. */
    public fun bodyOutputs(vararg pins: UmlPin) {
        bodyOutputs(*pins.map { it.id }.toTypedArray())
    }

    /**
     * Adds a loop variable: an input pin `"<id>.<name>"` (the initial value) and an output pin `"<id>.<name>.var"` (the
     * current value, addressed inside the loop with `fromPin = "<name>.var"`). The output pin is not drawn on the border.
     *
     * @return the input pin.
     */
    public fun loopVariable(
        name: String,
        type: String? = null,
    ): UmlPin {
        require(pins.size + 2 <= UmlPin.MAX_PER_ACTION) { "too many pins: at most ${UmlPin.MAX_PER_ACTION} per node" }
        val input = UmlPin(id = "${node.id}.$name", name = name, direction = UmlPinDirection.IN, type = type)
        val variable = UmlPin(id = "${node.id}.$name.var", name = "$name.var", direction = UmlPinDirection.OUT, type = type)
        pins += input
        pins += variable
        variablePinIds += variable.id
        return input
    }

    /** Adds a result output pin of the loop node (ID `"<id>.<name>"`). */
    public fun result(
        name: String,
        type: String? = null,
    ): UmlPin {
        requirePinRoom(pins)
        return UmlPin(id = "${node.id}.$name", name = name, direction = UmlPinDirection.OUT, type = type).also { pins += it }
    }
}
