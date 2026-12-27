package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlNode
import dev.kuml.uml.ids.UmlIds

// ─────────────────────────────────────────────────────────────────────────────
// Instances of nodes and artifacts (UML-0055, UML 2.5.1 Figure 9.27).
//
// `nodeType(...)` / `artifactType(...)` declare the type without drawing it (like `classifier(...)` in an object
// diagram); `nodeInstance(...)` / `instanceOf(node = ...)` create the instance. An instance nested in a node instance
// is deployed on it by nesting; `deploy(artifactInstance, nodeInstance)` is the explicit «deploy» dependency.
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Scope inside `nodeInstance(...) { }`: slots, the instance value and nested (deployed) instances.
 * A nested instance is part of the enclosing instance, not of the diagram's element list.
 */
@KumlDsl
public class NodeInstanceScope internal constructor(
    private val takenIds: MutableSet<String>,
    private val parentId: String,
    private val diagramName: String,
    internal val slotBuilder: UmlInstanceSpecificationBuilder,
) {
    internal val deployed: MutableList<UmlInstanceSpecification> = mutableListOf()

    /** Adds a slot by feature name (no defining feature is known for a node or artifact type, so the slot has no type). */
    public fun slot(
        feature: String,
        value: UmlInstanceValue,
    ): Unit = slotBuilder.slot(feature = feature, value = value)

    /** Adds a slot with several values; see [UmlInstanceSpecificationBuilder.slot]. */
    public fun slot(
        feature: String,
        values: List<UmlInstanceValue>,
    ): Unit = slotBuilder.slot(feature = feature, values = values)

    /** Sets the value of the instance as a whole. */
    public fun value(value: UmlInstanceValue): Unit = slotBuilder.value(value)

    /** Creates a node instance deployed on this one (nesting). */
    public fun nodeInstance(
        instanceOf: UmlNode? = null,
        name: String = "",
        id: String? = null,
        block: NodeInstanceScope.() -> Unit = {},
    ): UmlInstanceSpecification =
        buildDeploymentNodeInstance(
            type = instanceOf,
            name = name,
            explicitId = id,
            containerId = parentId,
            takenIds = takenIds,
            diagramName = diagramName,
            block = block,
        ).also { deployed += it }

    /** Creates an artifact instance deployed on this node instance (nesting). */
    public fun artifactInstance(
        instanceOf: UmlArtifact? = null,
        name: String = "",
        id: String? = null,
        block: UmlInstanceSpecificationBuilder.() -> Unit = {},
    ): UmlInstanceSpecification =
        buildDeploymentArtifactInstance(
            type = instanceOf,
            name = name,
            explicitId = id,
            containerId = parentId,
            takenIds = takenIds,
            diagramName = diagramName,
            block = block,
        ).also { deployed += it }
}

private fun kindOf(
    type: UmlNode?,
    diagramName: String,
): UmlDeploymentInstanceKind =
    when (type?.nodeKind) {
        null, "node" -> UmlDeploymentInstanceKind.NODE
        "device" -> UmlDeploymentInstanceKind.DEVICE
        "executionEnvironment" -> UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT
        else ->
            throw IllegalArgumentException(
                "[$diagramName] node '${type.name.take(MAX_SHOWN)}' has the unknown kind '${type.nodeKind.take(MAX_SHOWN)}'; " +
                    "expected node, device or executionEnvironment.",
            )
    }

private const val MAX_SHOWN = 60

private fun instanceId(
    explicitId: String?,
    containerId: String?,
    name: String,
    typeName: String,
    takenIds: MutableSet<String>,
): String =
    explicitId ?: UmlIds.disambiguate(
        candidate = UmlIds.child(parentId = containerId, name = "${name.ifEmpty { "anon" }}@$typeName"),
        taken = takenIds,
    )

internal fun buildDeploymentNodeInstance(
    type: UmlNode?,
    name: String,
    explicitId: String?,
    containerId: String?,
    takenIds: MutableSet<String>,
    diagramName: String,
    block: NodeInstanceScope.() -> Unit,
): UmlInstanceSpecification {
    require(name.isNotEmpty() || type != null) {
        "[$diagramName] a node instance needs a name or a type (instanceOf = ...)."
    }
    val kind = kindOf(type = type, diagramName = diagramName)
    val id = instanceId(explicitId = explicitId, containerId = containerId, name = name, typeName = type?.name ?: "", takenIds = takenIds)
    takenIds += id
    val slots = UmlInstanceSpecificationBuilder(classifiers = emptyList<UmlClassifier>(), instanceName = name)
    val scope = NodeInstanceScope(takenIds = takenIds, parentId = id, diagramName = diagramName, slotBuilder = slots)
    scope.apply(block)
    return UmlInstanceSpecification(
        id = id,
        name = name,
        classifierIds = listOfNotNull(type?.id),
        classifierNames = listOfNotNull(type?.name),
        slots = slots.buildSlots(),
        specification = slots.buildSpecification(),
        deploymentKind = kind,
        deployedInstances = scope.deployed.toList(),
    )
}

internal fun buildDeploymentArtifactInstance(
    type: UmlArtifact?,
    name: String,
    explicitId: String?,
    containerId: String?,
    takenIds: MutableSet<String>,
    diagramName: String,
    block: UmlInstanceSpecificationBuilder.() -> Unit,
): UmlInstanceSpecification {
    require(name.isNotEmpty() || type != null) {
        "[$diagramName] an artifact instance needs a name or a type (instanceOf = ...)."
    }
    val id = instanceId(explicitId = explicitId, containerId = containerId, name = name, typeName = type?.name ?: "", takenIds = takenIds)
    takenIds += id
    val slots = UmlInstanceSpecificationBuilder(classifiers = emptyList<UmlClassifier>(), instanceName = name)
    slots.apply(block)
    return UmlInstanceSpecification(
        id = id,
        name = name,
        classifierIds = listOfNotNull(type?.id),
        classifierNames = listOfNotNull(type?.name),
        slots = slots.buildSlots(),
        specification = slots.buildSpecification(),
        deploymentKind = UmlDeploymentInstanceKind.ARTIFACT,
    )
}

// ── Type declarations (not part of the diagram) ──────────────────────────────

/**
 * Declares a node type for `instanceOf = ...`. It is NOT part of the diagram: not drawn, not serialised. Its ID is
 * derived from [name] and [id].
 */
public fun UmlContainerScope.nodeType(
    name: String,
    id: String? = null,
): UmlNode = UmlNode(id = id ?: UmlIds.child(parentId = containerId, name = name), name = name, nodeKind = "node")

/** Declares a device type; see [nodeType]. */
public fun UmlContainerScope.deviceType(
    name: String,
    id: String? = null,
): UmlNode = UmlNode(id = id ?: UmlIds.child(parentId = containerId, name = name), name = name, nodeKind = "device")

/** Declares an execution environment type; see [nodeType]. */
public fun UmlContainerScope.executionEnvironmentType(
    name: String,
    id: String? = null,
): UmlNode = UmlNode(id = id ?: UmlIds.child(parentId = containerId, name = name), name = name, nodeKind = "executionEnvironment")

/** Declares an artifact type for `instanceOf = ...`; see [nodeType]. */
public fun UmlContainerScope.artifactType(
    name: String,
    fileName: String? = null,
    id: String? = null,
): UmlArtifact = UmlArtifact(id = id ?: UmlIds.child(parentId = containerId, name = name), name = name, fileName = fileName)

// ── Instances in any container (package, model, object/deployment diagram) ───

/**
 * Creates an instance of the node type [node] and adds it to this container (a package, a model, or a diagram that
 * accepts it). Slots, the instance value and nested instances go into [block].
 */
public fun UmlContainerScope.instanceOf(
    node: UmlNode,
    name: String = "",
    id: String? = null,
    block: NodeInstanceScope.() -> Unit = {},
): UmlInstanceSpecification =
    buildDeploymentNodeInstance(
        type = node,
        name = name,
        explicitId = id,
        containerId = containerId,
        takenIds = takenIds,
        diagramName = containerId ?: "",
        block = block,
    ).also { addNamedElement(it) }

/** Creates an instance of the artifact type [artifact] and adds it to this container; see the node overload. */
public fun UmlContainerScope.instanceOf(
    artifact: UmlArtifact,
    name: String = "",
    id: String? = null,
    block: UmlInstanceSpecificationBuilder.() -> Unit = {},
): UmlInstanceSpecification =
    buildDeploymentArtifactInstance(
        type = artifact,
        name = name,
        explicitId = id,
        containerId = containerId,
        takenIds = takenIds,
        diagramName = containerId ?: "",
        block = block,
    ).also { addNamedElement(it) }

/**
 * Creates an instance of [classifier] as a member of this container, for example inside a package. (An object
 * diagram has its own `instanceOf` with the same shape.)
 */
public fun UmlContainerScope.instanceOf(
    classifier: UmlClassifier,
    name: String = "",
    id: String? = null,
    block: UmlInstanceSpecificationBuilder.() -> Unit = {},
): UmlInstanceSpecification {
    val instanceId = instanceId(explicitId = id, containerId = containerId, name = name, typeName = classifier.name, takenIds = takenIds)
    val builder = UmlInstanceSpecificationBuilder(classifiers = listOf(classifier), instanceName = name)
    builder.apply(block)
    val instance =
        UmlInstanceSpecification(
            id = instanceId,
            name = name,
            classifierIds = listOf(classifier.id),
            classifierNames = listOf(classifier.name),
            slots = builder.buildSlots(),
            specification = builder.buildSpecification(),
        )
    addNamedElement(instance)
    takenIds += instanceId
    return instance
}
