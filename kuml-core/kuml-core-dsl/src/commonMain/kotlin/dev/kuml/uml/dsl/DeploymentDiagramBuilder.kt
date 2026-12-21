package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.DiagramLayoutScope
import dev.kuml.core.model.DeploymentDiagramConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutSpecCollector
import dev.kuml.profile.KumlProfile
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecProperty
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.ids.UmlIds
import dev.kuml.uml.isDeployedArtifact
import dev.kuml.uml.isDeploymentTarget

/**
 * Builder for a UML 2.x deployment diagram (V1.1).
 *
 * Available builders inside the lambda:
 *  - [node] / [executionEnvironment] / [device] — deployment nodes
 *  - [artifact] — an artifact (e.g. JAR, image)
 *  - [deploy] — a `«deploy»` dependency from an artifact to a node
 *  - [communicationPath] — a connection between two nodes
 *  - [manifest] — an artifact manifests a model element, for example a component (wave 80)
 *  - [deploymentSpec] — a deployment specification that configures a `«deploy»` dependency (wave D2)
 */
@KumlDsl
public class DeploymentDiagramBuilder(
    private val name: String,
) : UmlModelScope,
    DiagramLayoutScope {
    override val layoutCollector: LayoutSpecCollector = LayoutSpecCollector()
    override val containerId: String? = null
    override val takenIds: MutableSet<String> = mutableSetOf()

    private val appliedProfilesList = mutableListOf<KumlProfile>()
    private val elements = mutableListOf<UmlElement>()

    public var showHardwareStereotype: Boolean = true
    public var showArtifactStereotype: Boolean = true

    override fun addNamedElement(element: UmlNamedElement) {
        when (element) {
            is UmlNode, is UmlArtifact, is UmlComponent, is UmlDeploymentSpecification -> {}
            is UmlInstanceSpecification ->
                require(element.deploymentKind != null) {
                    "[$name] an instance in a deployment diagram must be a node or artifact instance " +
                        "(nodeInstance / artifactInstance); use objectDiagram { } for other instances."
                }
            else ->
                require(false) {
                    "[$name] ${element::class.simpleName} is not a valid element for a deployment diagram."
                }
        }
        elements += element
        takenIds += element.id
    }

    override fun addRelationship(relationship: UmlRelationship) {
        when (relationship) {
            is UmlDependency, is UmlCommunicationPath, is UmlManifestation, is UmlCommentLink, is UmlDeploymentSpecLink -> {}
            else ->
                require(false) {
                    "[$name] ${relationship::class.simpleName} is not a valid relationship for a deployment diagram."
                }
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

    public fun node(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildNode(name = name, kind = "node", block = block)

    public fun executionEnvironment(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildNode(name = name, kind = "executionEnvironment", block = block)

    public fun device(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildNode(name = name, kind = "device", block = block)

    private fun buildNode(
        name: String,
        kind: String,
        block: NodeScope.() -> Unit,
    ): UmlNode {
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = containerId, name = name), taken = takenIds)
        val scope = NodeScope(takenIds = takenIds, parentId = id)
        scope.apply(block)
        val n =
            UmlNode(
                id = id,
                name = name,
                nodeKind = kind,
                artifacts = scope.artifacts.toList(),
                children = scope.children.toList(),
            )
        addNamedElement(n)
        return n
    }

    public fun artifact(
        name: String,
        fileName: String? = null,
    ): UmlArtifact {
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = containerId, name = name), taken = takenIds)
        val a = UmlArtifact(id = id, name = name, fileName = fileName)
        addNamedElement(a)
        return a
    }

    public fun deploy(
        artifact: UmlArtifact,
        node: UmlNode,
    ): UmlDependency {
        val id = UmlIds.disambiguate(candidate = "deploy::${artifact.id}-->${node.id}", taken = takenIds)
        val d = UmlDependency(id = id, clientId = artifact.id, supplierId = node.id, name = "«deploy»")
        addRelationship(d)
        return d
    }

    /**
     * Creates an instance of a node, device or execution environment (UML-0055, Figure 9.27). [instanceOf] is the
     * type, usually declared with [nodeType]; the kind (node, device, execution environment) follows its
     * `nodeKind`. Instances nested in [block] are deployed on this instance by nesting.
     */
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
            containerId = containerId,
            takenIds = takenIds,
            diagramName = this.name,
            block = block,
        ).also { addNamedElement(it) }

    /** Creates an artifact instance (UML-0055); [instanceOf] is the type, usually declared with [artifactType]. */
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
            containerId = containerId,
            takenIds = takenIds,
            diagramName = this.name,
            block = block,
        ).also { addNamedElement(it) }

    /** A `«deploy»` dependency from an artifact instance to a node instance (UML-0055). */
    public fun deploy(
        artifact: UmlInstanceSpecification,
        target: UmlInstanceSpecification,
    ): UmlDependency {
        require(artifact.isDeployedArtifact) { "[$name] deploy(): the first argument must be an artifact instance." }
        require(target.isDeploymentTarget) {
            "[$name] deploy(): the target must be a node, device or execution environment instance."
        }
        val id = UmlIds.disambiguate(candidate = "deploy::${artifact.id}-->${target.id}", taken = takenIds)
        val d = UmlDependency(id = id, clientId = artifact.id, supplierId = target.id, name = "«deploy»")
        addRelationship(d)
        return d
    }

    /**
     * Adds a manifestation (UML 2.5.1, 19.3.3): [artifact] physically embodies [element], for example a
     * component. Drawn as a dashed line with an open arrowhead at [element], labelled `«manifest»`
     * (followed by [name] when given).
     */
    public fun manifest(
        artifact: UmlArtifact,
        element: UmlNamedElement,
        name: String? = null,
    ): UmlManifestation {
        val id = UmlIds.disambiguate(candidate = UmlIds.manifestation(artifactId = artifact.id, elementId = element.id), taken = takenIds)
        val m = UmlManifestation(id = id, artifactId = artifact.id, utilizedElementId = element.id, name = name)
        addRelationship(m)
        return m
    }

    /**
     * Adds a deployment specification (UML 2.5.1, 19.3.2) that configures the deployment [deployment] (the result of
     * [deploy]). It is drawn as a box with the keyword, the [name] and the properties declared in [block], joined by a
     * dashed arrow to the deployed artifact. Without [deployment] the box stands alone (`KUML-UML-W033`).
     */
    public fun deploymentSpec(
        name: String,
        deployment: UmlDependency? = null,
        fileName: String? = null,
        deploymentLocation: String? = null,
        executionLocation: String? = null,
        block: DeploymentSpecScope.() -> Unit = {},
    ): UmlDeploymentSpecification {
        require(deployment == null || deployment.name == "«deploy»") {
            "[${this.name}] deploymentSpec(): the deployment must be the result of deploy(...)."
        }
        val scope = DeploymentSpecScope().apply(block)
        val candidate =
            deployment?.let { UmlIds.deploymentSpec(deploymentId = it.id, name = name) }
                ?: UmlIds.child(parentId = containerId, name = name)
        val id = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
        val spec =
            UmlDeploymentSpecification(
                id = id,
                name = name,
                fileName = fileName,
                deploymentId = deployment?.id,
                deploymentLocation = deploymentLocation,
                executionLocation = executionLocation,
                properties = scope.properties.toList(),
            )
        addNamedElement(spec)
        if (deployment != null) {
            val linkId =
                UmlIds.disambiguate(
                    candidate = UmlIds.deploymentSpecLink(specId = id, clientId = deployment.clientId),
                    taken = takenIds,
                )
            addRelationship(UmlDeploymentSpecLink(id = linkId, specId = id, clientId = deployment.clientId))
        }
        return spec
    }

    /**
     * Adds a communication path between two nodes: a plain solid line without
     * arrowheads. Only [name] (if given) is drawn as a label.
     */
    public fun communicationPath(
        end1: UmlNode,
        end2: UmlNode,
        name: String? = null,
    ): UmlCommunicationPath {
        val id = UmlIds.disambiguate(candidate = "commPath::${end1.id}--${end2.id}", taken = takenIds)
        val p = UmlCommunicationPath(id = id, end1Id = end1.id, end2Id = end2.id, name = name)
        addRelationship(p)
        return p
    }

    override fun addAppliedProfile(profile: KumlProfile) {
        appliedProfilesList += profile
    }

    override fun appliedProfiles(): List<KumlProfile> = appliedProfilesList.toList()

    public fun build(): KumlDiagram =
        KumlDiagram(
            layout = layoutCollector.result(),
            name = name,
            type = DiagramType.DEPLOYMENT,
            elements = elements.toList(),
            config =
                DeploymentDiagramConfig(
                    showHardwareStereotype = showHardwareStereotype,
                    showArtifactStereotype = showArtifactStereotype,
                ),
        )
}

/** Scope inside a `node(…)`, `device(…)` or `executionEnvironment(…)` block — nested nodes + artifacts. */
@KumlDsl
public class NodeScope internal constructor(
    internal val takenIds: MutableSet<String>,
    private val parentId: String,
) {
    internal val children: MutableList<UmlNamedElement> = mutableListOf()
    internal val artifacts: MutableList<UmlArtifact> = mutableListOf()

    public fun artifact(
        name: String,
        fileName: String? = null,
    ): UmlArtifact {
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = parentId, name = name), taken = takenIds)
        val a = UmlArtifact(id = id, name = name, fileName = fileName)
        artifacts += a
        takenIds += id
        return a
    }

    public fun node(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildChild(name = name, kind = "node", block = block)

    /** A nested execution environment, for example a JVM on a device. */
    public fun executionEnvironment(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildChild(name = name, kind = "executionEnvironment", block = block)

    /** A nested device, for example a disk array inside a server rack node. */
    public fun device(
        name: String,
        block: NodeScope.() -> Unit = {},
    ): UmlNode = buildChild(name = name, kind = "device", block = block)

    private fun buildChild(
        name: String,
        kind: String,
        block: NodeScope.() -> Unit,
    ): UmlNode {
        val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = parentId, name = name), taken = takenIds)
        val nested = NodeScope(takenIds = takenIds, parentId = id)
        nested.apply(block)
        val n =
            UmlNode(
                id = id,
                name = name,
                nodeKind = kind,
                children = nested.children.toList(),
                artifacts = nested.artifacts.toList(),
            )
        children += n
        takenIds += id
        return n
    }
}

/** Scope inside a `deploymentSpec(…)` block: the deployment properties in declaration order. */
@KumlDsl
public class DeploymentSpecScope internal constructor() {
    internal val properties: MutableList<UmlDeploymentSpecProperty> = mutableListOf()

    /** Adds the property `name: type = value`; [type] and [value] are optional text. */
    public fun property(
        name: String,
        type: String? = null,
        value: String? = null,
    ) {
        properties += UmlDeploymentSpecProperty(name = name, type = type, value = value)
    }
}
