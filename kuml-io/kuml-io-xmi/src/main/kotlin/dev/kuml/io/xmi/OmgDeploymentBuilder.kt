package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlNodeKinds

/**
 * Maps the deployment metamodel of a kUML model to UML 2.5.1 nodes (wave 80): `Node`, `Device` and `ExecutionEnvironment`
 * with `nestedNode` and `nestedClassifier`, `Artifact` (with `fileName`), `Deployment`, `Manifestation` and
 * `CommunicationPath`.
 *
 * kUML stores a deployment as a [UmlDependency] named `«deploy»` that runs from the artifact (client) to the node
 * (supplier). In UML a `Deployment` is a dependency whose client is the deployment target and whose supplier is the
 * deployed artifact, so the direction is reversed on export. Only a deployment between an exported artifact and an
 * exported node becomes a `uml:Deployment`; every other `«deploy»` dependency (for instance between instance
 * specifications) stays a `uml:Dependency` written by the caller. Artifacts nested in a node ([UmlNode.artifacts]) are
 * deployed by nesting and get a synthesized `Deployment` (id `<node>::deploy::<artifact>`) unless the model declares the
 * same deployment itself.
 *
 * Nested nodes are walked with an explicit work list, so a deeply nested model cannot overflow the stack; every kind has
 * a cap, and anything above is named in a warning and left out. Multiplicities at the ends of
 * a communication path and deployments between instances are not written.
 *
 * A [UmlDeploymentSpecification] is written as `uml:DeploymentSpecification` owned by its `Deployment` (the composite
 * `Deployment::configuration`), with `fileName`, `deploymentLocation`, `executionLocation` and one `ownedAttribute` per
 * property (the type text of a property is not exported: kUML keeps it as free text, UML wants a type element; a warning
 * says so). A specification without a written deployment is a plain `packagedElement` of its package.
 */
internal class OmgDeploymentBuilder(
    private val warnings: Warnings,
    private val model: XNode,
    private val registerNode: (id: String, node: XNode, isNamed: Boolean) -> Unit,
    private val nameNode: (node: XNode, element: UmlNamedElement, label: String) -> Unit,
    private val applyStereotypes: (
        label: String,
        names: List<String>,
        applied: List<AppliedStereotype>,
        node: XNode?,
        metaclass: String?,
    ) -> Unit,
    private val countMetadata: (Map<String, *>) -> Unit,
    private val setAttribute: (node: XNode, name: String, value: String, label: String) -> Unit,
    private val elementNodeOf: (String) -> XNode?,
    private val nestedClassifier: (element: UmlClassifier, owner: XNode) -> Unit,
) {
    private val nodeById = HashMap<String, XNode>()
    private val artifactById = HashMap<String, XNode>()
    private val writtenDeployments = HashSet<Pair<XNode, XNode>>()
    private val nestedArtifacts = mutableListOf<Pair<XNode, XNode>>()
    private var nodeCount = 0
    private var artifactCount = 0
    private var deploymentCount = 0
    private var manifestationCount = 0
    private var pathCount = 0
    private var specCount = 0
    private val deploymentXmlById = HashMap<String, XNode>()
    private val pendingSpecs = mutableListOf<Pair<UmlDeploymentSpecification, XNode>>()

    private class Work(
        val node: UmlNode,
        val xml: XNode,
        val ownerPackage: XNode,
        val depth: Int,
    )

    // ── Nodes and artifacts ─────────────────────────────────────────────────────

    /** Writes [root] and everything nested in it below [parent]. */
    fun nodeShell(
        root: UmlNode,
        parent: XNode,
    ) {
        val pending = ArrayDeque<Work>()
        val first = newNode(node = root, tag = "packagedElement", depth = 0) ?: return
        parent.add(first)
        pending.addLast(Work(node = root, xml = first, ownerPackage = parent, depth = 0))
        while (pending.isNotEmpty()) {
            val work = pending.removeFirst()
            for (child in work.node.children) {
                when (child) {
                    is UmlNode -> {
                        val xml = newNode(node = child, tag = "nestedNode", depth = work.depth + 1) ?: continue
                        work.xml.add(xml)
                        pending.addLast(Work(node = child, xml = xml, ownerPackage = work.ownerPackage, depth = work.depth + 1))
                    }
                    is UmlClassifier -> nestedClassifier(child, work.xml)
                    else -> {
                        warnings.warn(
                            "${nodeLabel(work.node)}: nested element '${warnings.safe(child.id)}' is no node or classifier; left out",
                        )
                        warnings.leftOut(child::class.simpleName ?: "element")
                    }
                }
            }
            for (artifact in work.node.artifacts) {
                val xml = newArtifact(artifact = artifact, parent = work.ownerPackage) ?: continue
                nestedArtifacts += work.xml to xml
            }
        }
    }

    fun artifactShell(
        artifact: UmlArtifact,
        parent: XNode,
    ) {
        newArtifact(artifact = artifact, parent = parent)
    }

    private fun nodeLabel(node: UmlNode): String = "node '${warnings.safe(node.name)}'"

    private fun newNode(
        node: UmlNode,
        tag: String,
        depth: Int,
    ): XNode? {
        if (depth > MAX_DEPTH) {
            warnings.warn("${nodeLabel(node)}: nested deeper than $MAX_DEPTH levels; left out")
            warnings.leftOut("UmlNode")
            return null
        }
        if (nodeCount >= MAX_NODES) {
            if (nodeCount == MAX_NODES) warnings.warn("more than $MAX_NODES nodes; the rest is left out")
            nodeCount++
            warnings.leftOut("UmlNode")
            return null
        }
        nodeCount++
        val label = nodeLabel(node)
        val (xmiType, metaclass) =
            when (node.nodeKind) {
                UmlNodeKinds.EXECUTION_ENVIRONMENT -> "uml:ExecutionEnvironment" to "ExecutionEnvironment"
                UmlNodeKinds.DEVICE -> "uml:Device" to "Device"
                UmlNodeKinds.NODE -> "uml:Node" to "Node"
                else -> {
                    warnings.warn("$label has the unknown node kind '${warnings.safe(node.nodeKind)}'; written as a plain node")
                    "uml:Node" to "Node"
                }
            }
        val xml = XNode(tag = tag, xmiType = xmiType, rawId = node.id)
        registerNode(node.id, xml, true)
        nameNode(xml, node, label)
        applyStereotypes(label, node.stereotypes, node.appliedStereotypes, xml, metaclass)
        nodeById.putIfAbsent(node.id, xml)
        return xml
    }

    private fun newArtifact(
        artifact: UmlArtifact,
        parent: XNode,
    ): XNode? {
        if (artifactCount >= MAX_ARTIFACTS) {
            if (artifactCount == MAX_ARTIFACTS) warnings.warn("more than $MAX_ARTIFACTS artifacts; the rest is left out")
            artifactCount++
            warnings.leftOut("UmlArtifact")
            return null
        }
        artifactCount++
        val label = "artifact '${warnings.safe(artifact.name)}'"
        val xml = XNode(tag = "packagedElement", xmiType = "uml:Artifact", rawId = artifact.id)
        registerNode(artifact.id, xml, true)
        nameNode(xml, artifact, label)
        artifact.fileName?.takeIf { it.isNotEmpty() }?.let { setAttribute(xml, "fileName", it, label) }
        applyStereotypes(label, artifact.stereotypes, artifact.appliedStereotypes, xml, "Artifact")
        artifactById.putIfAbsent(artifact.id, xml)
        parent.add(xml)
        return xml
    }

    // ── Relationships ───────────────────────────────────────────────────────────

    /**
     * Writes [dependency] as a `Deployment` (a `«deploy»` dependency from an exported artifact to an exported node) or as a
     * `CommunicationPath` (a `«communicationPath»` dependency between two exported nodes). Returns `false` for every other
     * dependency; the caller writes it as `uml:Dependency` as before.
     */
    fun dependency(dependency: UmlDependency): Boolean {
        val artifact = artifactById[dependency.clientId]
        val target = nodeById[dependency.supplierId]
        if (dependency.name == DEPLOY && artifact != null && target != null) {
            countMetadata(dependency.metadata)
            deployment(
                id = dependency.id,
                target = target,
                artifact = artifact,
                name = null,
                applied = dependency.appliedStereotypes,
            )
            return true
        }
        val end1 = nodeById[dependency.clientId]
        val end2 = nodeById[dependency.supplierId]
        if (dependency.name == COMMUNICATION_PATH && end1 != null && end2 != null) {
            countMetadata(dependency.metadata)
            path(id = dependency.id, end1 = end1, end2 = end2, name = null, applied = dependency.appliedStereotypes)
            return true
        }
        return false
    }

    fun communicationPath(path: UmlCommunicationPath) {
        countMetadata(path.metadata)
        val end1 = nodeById[path.end1Id]
        val end2 = nodeById[path.end2Id]
        if (end1 == null || end2 == null) {
            warnings.warn("communication path '${warnings.safe(path.name ?: path.id)}' was left out: an end is no exported node")
            return
        }
        path(id = path.id, end1 = end1, end2 = end2, name = path.name, applied = path.appliedStereotypes)
    }

    private fun path(
        id: String,
        end1: XNode,
        end2: XNode,
        name: String?,
        applied: List<AppliedStereotype>,
    ) {
        val label = "communication path '${warnings.safe(name ?: id)}'"
        if (pathCount >= MAX_PATHS) {
            if (pathCount == MAX_PATHS) warnings.warn("more than $MAX_PATHS communication paths; the rest is left out")
            pathCount++
            warnings.leftOut("UmlCommunicationPath")
            return
        }
        pathCount++
        val xml = XNode(tag = "packagedElement", xmiType = "uml:CommunicationPath", rawId = id)
        registerNode(id, xml, true)
        name?.takeIf { it.isNotBlank() }?.let { setAttribute(xml, "name", it, label) }
        val ends =
            listOf(end1, end2).mapIndexed { index, type ->
                XNode(
                    tag = "ownedEnd",
                    xmiType = "uml:Property",
                    rawId = "$id::end${index + 1}",
                ).also { it.ref(tag = "type", target = type) }
            }
        ends.forEach { xml.ref(tag = "memberEnd", target = it) }
        ends.forEach(xml::add)
        applyStereotypes(label, emptyList(), applied, xml, "CommunicationPath")
        model.add(xml)
    }

    fun manifestation(manifestation: UmlManifestation) {
        countMetadata(manifestation.metadata)
        val label = "manifestation '${warnings.safe(manifestation.name ?: manifestation.id)}'"
        val artifact = artifactById[manifestation.artifactId]
        val element = elementNodeOf(manifestation.utilizedElementId)
        if (artifact == null || element == null) {
            val reason = if (artifact == null) "its artifact is not exported" else "its element is not exported"
            warnings.warn("$label was left out: $reason")
            return
        }
        if (manifestationCount >= MAX_MANIFESTATIONS) {
            if (manifestationCount ==
                MAX_MANIFESTATIONS
            ) {
                warnings.warn("more than $MAX_MANIFESTATIONS manifestations; the rest is left out")
            }
            manifestationCount++
            warnings.leftOut("UmlManifestation")
            return
        }
        manifestationCount++
        val xml = XNode(tag = "manifestation", xmiType = "uml:Manifestation", rawId = manifestation.id)
        registerNode(manifestation.id, xml, true)
        manifestation.name?.takeIf { it.isNotBlank() }?.let { setAttribute(xml, "name", it, label) }
        xml.ref(tag = "client", target = artifact)
        xml.ref(tag = "supplier", target = element)
        xml.ref(tag = "utilizedElement", target = element)
        applyStereotypes(label, emptyList(), manifestation.appliedStereotypes, xml, "Manifestation")
        artifact.add(xml)
    }

    /** Takes a specification: one without a deployment is written now, the others once the deployments exist ([finishSpecifications]). */
    fun specification(
        spec: UmlDeploymentSpecification,
        parent: XNode,
    ) {
        if (spec.deploymentId == null) {
            writeSpecification(spec = spec, owner = parent, tag = "packagedElement")
        } else {
            pendingSpecs += spec to parent
        }
    }

    /** Writes the specifications that belong to a deployment below it; call after [finish]. */
    fun finishSpecifications() {
        for ((spec, parent) in pendingSpecs) {
            val owner = spec.deploymentId?.let { deploymentXmlById[it] }
            if (owner == null) {
                warnings.warn(
                    "deployment specification '${warnings.safe(spec.name)}': its deployment is not exported; " +
                        "written as a plain element of its package",
                )
                writeSpecification(spec = spec, owner = parent, tag = "packagedElement")
            } else {
                writeSpecification(spec = spec, owner = owner, tag = "configuration")
            }
        }
        pendingSpecs.clear()
    }

    private fun writeSpecification(
        spec: UmlDeploymentSpecification,
        owner: XNode,
        tag: String,
    ) {
        countMetadata(spec.metadata)
        val label = "deployment specification '${warnings.safe(spec.name)}'"
        if (specCount >= MAX_SPECIFICATIONS) {
            if (specCount ==
                MAX_SPECIFICATIONS
            ) {
                warnings.warn("more than $MAX_SPECIFICATIONS deployment specifications; the rest is left out")
            }
            specCount++
            warnings.leftOut("UmlDeploymentSpecification")
            return
        }
        specCount++
        val xml = XNode(tag = tag, xmiType = "uml:DeploymentSpecification", rawId = spec.id)
        registerNode(spec.id, xml, true)
        nameNode(xml, spec, label)
        spec.fileName?.takeIf { it.isNotEmpty() }?.let { setAttribute(xml, "fileName", it, label) }
        spec.deploymentLocation?.let { setAttribute(xml, "deploymentLocation", it, label) }
        spec.executionLocation?.let { setAttribute(xml, "executionLocation", it, label) }
        applyStereotypes(label, spec.stereotypes, spec.appliedStereotypes, xml, "DeploymentSpecification")
        var typeDropped = false
        spec.properties.take(MAX_SPEC_PROPERTIES).forEachIndexed { index, property ->
            val attribute = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = "${spec.id}::property$index")
            setAttribute(attribute, "name", property.name, label)
            property.value?.let { text ->
                val literal = XNode(tag = "defaultValue", xmiType = "uml:LiteralString", rawId = "${spec.id}::property$index::default")
                setAttribute(literal, "value", text, label)
                attribute.add(literal)
            }
            if (property.type != null) typeDropped = true
            xml.add(attribute)
        }
        if (spec.properties.size > MAX_SPEC_PROPERTIES) {
            warnings.warn("$label has more than $MAX_SPEC_PROPERTIES properties; the rest is left out")
        }
        if (typeDropped) warnings.warn("$label: the type text of its properties is not exported (UML wants a type element)")
        owner.add(xml)
    }

    /** Writes the deployments of artifacts nested in a node; after the explicit ones, so an explicit one wins. */
    fun finish() {
        for ((target, artifact) in nestedArtifacts) {
            deployment(
                id = "${target.rawId}::deploy::${artifact.rawId}",
                target = target,
                artifact = artifact,
                name = null,
                applied = emptyList(),
            )
        }
    }

    private fun deployment(
        id: String,
        target: XNode,
        artifact: XNode,
        name: String?,
        applied: List<AppliedStereotype>,
    ) {
        if (!writtenDeployments.add(target to artifact)) return
        if (deploymentCount >= MAX_DEPLOYMENTS) {
            if (deploymentCount == MAX_DEPLOYMENTS) warnings.warn("more than $MAX_DEPLOYMENTS deployments; the rest is left out")
            deploymentCount++
            warnings.leftOut("UmlDeployment")
            return
        }
        deploymentCount++
        val label = "deployment '${warnings.safe(id)}'"
        val xml = XNode(tag = "deployment", xmiType = "uml:Deployment", rawId = id)
        registerNode(id, xml, true)
        name?.takeIf { it.isNotBlank() && it != DEPLOY }?.let { setAttribute(xml, "name", it, label) }
        xml.ref(tag = "client", target = target)
        xml.ref(tag = "supplier", target = artifact)
        xml.ref(tag = "deployedArtifact", target = artifact)
        applyStereotypes(label, emptyList(), applied, xml, "Deployment")
        target.add(xml)
        deploymentXmlById.putIfAbsent(id, xml)
    }

    companion object {
        const val MAX_SPECIFICATIONS = 10000
        const val MAX_SPEC_PROPERTIES = 256
        const val MAX_NODES = 5000
        const val MAX_ARTIFACTS = 5000
        const val MAX_DEPLOYMENTS = 10000
        const val MAX_MANIFESTATIONS = 10000
        const val MAX_PATHS = 10000
        const val MAX_DEPTH = 256
        private const val DEPLOY = "«deploy»"
        private const val COMMUNICATION_PATH = "«communicationPath»"
    }
}
