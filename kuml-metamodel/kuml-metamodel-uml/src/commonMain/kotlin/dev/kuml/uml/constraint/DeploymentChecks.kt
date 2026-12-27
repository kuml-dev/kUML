package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlNodeKinds

/**
 * Checks for the deployment metamodel on type level (wave 80). Codes:
 *  - `KUML-UML-E062`: a manifestation whose `artifactId` is no artifact, or whose `utilizedElementId` resolves to nothing.
 *  - `KUML-UML-E063`: a `«deploy»` dependency between two types (no instance at either end) must run from an artifact
 *    to a node, device or execution environment. Between instances `KUML-UML-E023` applies.
 *  - `KUML-UML-E064`: an ID used twice inside the containment of a node (children and artifacts), or nodes nested deeper
 *    than [MAX_NODE_DEPTH].
 *  - `KUML-UML-W031` (warning): a `nodeKind` outside [UmlNodeKinds.ALL]; the renderer and the exporter treat it as `node`.
 *
 * Messages name IDs only; they are shortened. The walk is iterative, so a deeply nested model cannot overflow the stack.
 */
public object DeploymentChecks {
    public const val MANIFESTATION_INVALID: String = "KUML-UML-E062"
    public const val DEPLOY_TYPE_ENDPOINT_INVALID: String = "KUML-UML-E063"
    public const val NODE_CONTAINMENT_INVALID: String = "KUML-UML-E064"
    public const val NODE_KIND_UNKNOWN: String = "KUML-UML-W031"

    /** Deepest node nesting accepted; deeper structures are reported and not followed. */
    public const val MAX_NODE_DEPTH: Int = 256

    private const val DEPLOY_NAME = "«deploy»"
    private const val MAX_NAME = 80

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val nodes = all.filterIsInstance<UmlNode>()
        val manifestations = all.filterIsInstance<UmlManifestation>()
        val deployments = all.filterIsInstance<UmlDependency>().filter { it.name == DEPLOY_NAME }
        if (nodes.isEmpty() && manifestations.isEmpty() && deployments.isEmpty()) return emptyList()

        val byId = HashMap<String, KumlElement>()
        for (element in all) if (element.id !in byId) byId[element.id] = element

        val manifestationFindings = mutableListOf<UmlReferenceFinding>()
        for (m in manifestations) {
            if (byId[m.artifactId] !is UmlArtifact) {
                manifestationFindings +=
                    manifestationFinding(m = m, reason = "its artifact '${m.artifactId.take(MAX_NAME)}' is no artifact")
            }
            if (m.utilizedElementId !in byId) {
                manifestationFindings +=
                    manifestationFinding(m = m, reason = "its element '${m.utilizedElementId.take(MAX_NAME)}' does not exist")
            }
        }

        val deployFindings = mutableListOf<UmlReferenceFinding>()
        for (d in deployments) {
            val client = byId[d.clientId]
            val supplier = byId[d.supplierId]
            if (client == null || supplier == null) continue
            if (client is UmlInstanceSpecification || supplier is UmlInstanceSpecification) continue
            if (client !is UmlArtifact || supplier !is UmlNode) {
                deployFindings +=
                    UmlReferenceFinding(
                        code = DEPLOY_TYPE_ENDPOINT_INVALID,
                        subjectId = d.id,
                        message =
                            "Deployment '${d.id.take(MAX_NAME)}': it must run from an artifact to a node, device or " +
                                "execution environment (client '${d.clientId.take(MAX_NAME)}', supplier '${d.supplierId.take(MAX_NAME)}').",
                        isError = true,
                    )
            }
        }

        val containmentFindings = containment(nodes)

        val kindFindings =
            nodes
                .filter { it.nodeKind !in UmlNodeKinds.ALL }
                .map {
                    UmlReferenceFinding(
                        code = NODE_KIND_UNKNOWN,
                        subjectId = it.id,
                        message = "Node '${it.id.take(MAX_NAME)}' has an unknown node kind; it is drawn and exported as a plain node.",
                    )
                }

        return UmlReferenceChecks.capped(findings = manifestationFindings, code = MANIFESTATION_INVALID) +
            UmlReferenceChecks.capped(findings = deployFindings, code = DEPLOY_TYPE_ENDPOINT_INVALID) +
            UmlReferenceChecks.capped(findings = containmentFindings, code = NODE_CONTAINMENT_INVALID) +
            UmlReferenceChecks.capped(findings = kindFindings, code = NODE_KIND_UNKNOWN)
    }

    private fun manifestationFinding(
        m: UmlManifestation,
        reason: String,
    ): UmlReferenceFinding =
        UmlReferenceFinding(
            code = MANIFESTATION_INVALID,
            subjectId = m.id,
            message = "Manifestation '${m.id.take(MAX_NAME)}': $reason.",
            isError = true,
        )

    /**
     * `E064` over every node: repeated IDs in its containment and a nesting deeper than [MAX_NODE_DEPTH]. Every node is a
     * starting point (duplicate IDs can hide a node from a root-only walk); each walk is bounded by the depth limit.
     */
    private fun containment(nodes: List<UmlNode>): List<UmlReferenceFinding> {
        val findings = LinkedHashMap<String, UmlReferenceFinding>()
        for (root in nodes) {
            val seen = HashSet<String>()
            val pending = ArrayDeque<Pair<UmlNode, Int>>()
            pending.addLast(root to 0)
            seen += root.id
            while (pending.isNotEmpty()) {
                val (node, depth) = pending.removeLast()
                if (depth >= MAX_NODE_DEPTH) {
                    containmentFinding(
                        node = node,
                        reason = "it is nested deeper than $MAX_NODE_DEPTH levels",
                    ).also { if (it.message !in findings) findings[it.message] = it }
                    continue
                }
                val members: List<UmlNamedElement> = node.children + node.artifacts
                for (member in members) {
                    if (!seen.add(member.id)) {
                        containmentFinding(node = node, reason = "the ID '${member.id.take(MAX_NAME)}' is used twice in its containment")
                            .also { if (it.message !in findings) findings[it.message] = it }
                        continue
                    }
                    if (member is UmlNode) pending.addLast(member to depth + 1)
                }
            }
        }
        return findings.values.toList()
    }

    private fun containmentFinding(
        node: UmlNode,
        reason: String,
    ): UmlReferenceFinding =
        UmlReferenceFinding(
            code = NODE_CONTAINMENT_INVALID,
            subjectId = node.id,
            message = "Node '${node.id.take(MAX_NAME)}': $reason.",
            isError = true,
        )
}
