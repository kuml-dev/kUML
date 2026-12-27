package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlDeploymentSpecLink
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlManifestation
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlNodeKinds

/**
 * Checks for deployment specifications (UML 2.5.1, 19.3.2). Codes:
 *  - `KUML-UML-E067`: the `deploymentId` of a specification names no `«deploy»` dependency, or a link between a
 *    specification and an artifact does not match it.
 *  - `KUML-UML-E068`: the target of the deployment is no execution environment.
 *  - `KUML-UML-E069`: a specification configures a deployment whose client is a specification again, in a cycle
 *    or in a chain longer than [MAX_CHAIN].
 *  - `KUML-UML-E070`: a name used twice at one deployment, a property name used twice in one specification, or one
 *    of the limits [MAX_SPECS_PER_DEPLOYMENT], [MAX_SPEC_PROPERTIES], [MAX_PROPERTY_VALUE_LENGTH] exceeded.
 *  - `KUML-UML-W033` (warning): a specification that is attached to no deployment.
 *  - `KUML-UML-W034` (warning): the deployed artifact manifests no component.
 *
 * Messages name IDs only; they are shortened. All lookups use indexes built once and the chain walk is iterative.
 */
public object DeploymentSpecificationChecks {
    public const val REFERENCE_INVALID: String = "KUML-UML-E067"
    public const val TARGET_INVALID: String = "KUML-UML-E068"
    public const val CYCLE: String = "KUML-UML-E069"
    public const val DUPLICATE_OR_LIMIT: String = "KUML-UML-E070"
    public const val UNATTACHED: String = "KUML-UML-W033"
    public const val UNCONFIGURED_COMPONENT: String = "KUML-UML-W034"

    public const val MAX_SPECS_PER_DEPLOYMENT: Int = 64
    public const val MAX_SPEC_PROPERTIES: Int = 256
    public const val MAX_PROPERTY_VALUE_LENGTH: Int = 4096
    public const val MAX_CHAIN: Int = 256

    private const val DEPLOY_NAME = "«deploy»"

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val specs = all.filterIsInstance<UmlDeploymentSpecification>()
        val links = all.filterIsInstance<UmlDeploymentSpecLink>()
        if (specs.isEmpty() && links.isEmpty()) return emptyList()

        val byId = HashMap<String, KumlElement>()
        for (element in all) if (element.id !in byId) byId[element.id] = element
        val specIds = specs.mapTo(HashSet()) { it.id }
        val manifestsComponent = HashSet<String>()
        for (m in all.filterIsInstance<UmlManifestation>()) {
            if (byId[m.utilizedElementId] is UmlComponent) manifestsComponent += m.artifactId
        }

        val reference = mutableListOf<UmlReferenceFinding>()
        val target = mutableListOf<UmlReferenceFinding>()
        val cycle = mutableListOf<UmlReferenceFinding>()
        val duplicate = mutableListOf<UmlReferenceFinding>()
        val unattached = mutableListOf<UmlReferenceFinding>()
        val unconfigured = mutableListOf<UmlReferenceFinding>()

        fun deploymentOf(spec: UmlDeploymentSpecification): UmlDependency? =
            (spec.deploymentId?.let { byId[it] } as? UmlDependency)?.takeIf { it.name == DEPLOY_NAME }

        val perDeployment = HashMap<String, MutableList<UmlDeploymentSpecification>>()
        for (spec in specs) {
            val deploymentId = spec.deploymentId
            if (deploymentId == null) {
                unattached +=
                    finding(
                        code = UNATTACHED,
                        subjectId = spec.id,
                        message = "Deployment specification '${short(spec.id)}' belongs to no deployment.",
                        isError = false,
                    )
                continue
            }
            val deployment = deploymentOf(spec)
            if (deployment == null) {
                reference +=
                    finding(
                        code = REFERENCE_INVALID,
                        subjectId = spec.id,
                        message = "Deployment specification '${short(spec.id)}': '${short(deploymentId)}' is no «deploy» dependency.",
                        isError = true,
                    )
                continue
            }
            perDeployment.getOrPut(deploymentId) { mutableListOf() } += spec
            checkTarget(spec = spec, deployment = deployment, byId = byId)?.let { target += it }
            checkChain(spec = spec, byId = byId, specIds = specIds)?.let { cycle += it }
            val client = byId[deployment.clientId]
            val artifactId =
                when (client) {
                    is UmlArtifact -> client.id
                    is UmlInstanceSpecification ->
                        client.classifierIds.firstOrNull()?.takeIf { client.deploymentKind == UmlDeploymentInstanceKind.ARTIFACT }
                    else -> null
                }
            if (artifactId != null && byId[artifactId] is UmlArtifact && artifactId !in manifestsComponent) {
                unconfigured +=
                    finding(
                        code = UNCONFIGURED_COMPONENT,
                        subjectId = spec.id,
                        message = "Deployment specification '${short(spec.id)}': artifact '${short(artifactId)}' manifests no component.",
                        isError = false,
                    )
            }
        }

        for ((deploymentId, group) in perDeployment) {
            if (group.size > MAX_SPECS_PER_DEPLOYMENT) {
                duplicate +=
                    finding(
                        code = DUPLICATE_OR_LIMIT,
                        subjectId = deploymentId,
                        message = "Deployment '${short(
                            deploymentId,
                        )}' has ${group.size} specifications; the limit is $MAX_SPECS_PER_DEPLOYMENT.",
                        isError = true,
                    )
            }
            val names = HashSet<String>()
            for (spec in group.take(MAX_SPECS_PER_DEPLOYMENT + 1)) {
                if (!names.add(spec.name)) {
                    duplicate +=
                        finding(
                            code = DUPLICATE_OR_LIMIT,
                            subjectId = spec.id,
                            message = "Deployment '${short(deploymentId)}': the specification name '${short(spec.name)}' is used twice.",
                            isError = true,
                        )
                }
            }
        }

        for (spec in specs) {
            if (spec.properties.size > MAX_SPEC_PROPERTIES) {
                duplicate +=
                    finding(
                        code = DUPLICATE_OR_LIMIT,
                        subjectId = spec.id,
                        message = "Deployment specification '${short(
                            spec.id,
                        )}' has ${spec.properties.size} properties; the limit is $MAX_SPEC_PROPERTIES.",
                        isError = true,
                    )
            }
            val seen = HashSet<String>()
            for (property in spec.properties.take(MAX_SPEC_PROPERTIES)) {
                if (!seen.add(property.name)) {
                    duplicate +=
                        finding(
                            code = DUPLICATE_OR_LIMIT,
                            subjectId = spec.id,
                            message = "Deployment specification '${short(spec.id)}': the property '${short(property.name)}' is used twice.",
                            isError = true,
                        )
                }
                if ((property.value?.length ?: 0) > MAX_PROPERTY_VALUE_LENGTH) {
                    duplicate +=
                        finding(
                            code = DUPLICATE_OR_LIMIT,
                            subjectId = spec.id,
                            message =
                                "Deployment specification '${short(spec.id)}': the value of '${short(property.name)}' is longer than " +
                                    "$MAX_PROPERTY_VALUE_LENGTH characters.",
                            isError = true,
                        )
                }
            }
        }

        for (link in links) {
            val spec = byId[link.specId] as? UmlDeploymentSpecification
            val deployment = spec?.let { deploymentOf(it) }
            val reason =
                when {
                    spec == null -> "'${short(link.specId)}' is no deployment specification"
                    deployment == null -> "its specification is attached to no «deploy» dependency"
                    deployment.clientId != link.clientId -> "its artifact '${short(link.clientId)}' is not the client of the deployment"
                    else -> null
                }
            if (reason != null) {
                reference +=
                    finding(
                        code = REFERENCE_INVALID,
                        subjectId = link.id,
                        message = "Specification link '${short(link.id)}': $reason.",
                        isError = true,
                    )
            }
        }

        return UmlReferenceChecks.capped(findings = reference, code = REFERENCE_INVALID) +
            UmlReferenceChecks.capped(findings = target, code = TARGET_INVALID) +
            UmlReferenceChecks.capped(findings = cycle, code = CYCLE) +
            UmlReferenceChecks.capped(findings = duplicate, code = DUPLICATE_OR_LIMIT) +
            UmlReferenceChecks.capped(findings = unattached, code = UNATTACHED) +
            UmlReferenceChecks.capped(findings = unconfigured, code = UNCONFIGURED_COMPONENT)
    }

    /** `E068`: the supplier of the deployment must be an execution environment; an unresolvable supplier is reported elsewhere. */
    private fun checkTarget(
        spec: UmlDeploymentSpecification,
        deployment: UmlDependency,
        byId: Map<String, KumlElement>,
    ): UmlReferenceFinding? {
        val ok =
            when (val supplier = byId[deployment.supplierId]) {
                null -> return null
                is UmlNode -> supplier.nodeKind == UmlNodeKinds.EXECUTION_ENVIRONMENT
                is UmlInstanceSpecification -> supplier.deploymentKind == UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT
                else -> false
            }
        if (ok) return null
        return finding(
            code = TARGET_INVALID,
            subjectId = spec.id,
            message = "Deployment specification '${short(
                spec.id,
            )}': the target '${short(deployment.supplierId)}' is no execution environment.",
            isError = true,
        )
    }

    /** `E069`: follows spec -> deployment -> client while the client is a specification again; iterative and bounded. */
    private fun checkChain(
        spec: UmlDeploymentSpecification,
        byId: Map<String, KumlElement>,
        specIds: Set<String>,
    ): UmlReferenceFinding? {
        val visited = HashSet<String>()
        var current: UmlDeploymentSpecification = spec
        while (true) {
            if (!visited.add(current.id)) {
                return finding(
                    code = CYCLE,
                    subjectId = spec.id,
                    message = "Deployment specification '${short(spec.id)}' configures itself through a cycle.",
                    isError = true,
                )
            }
            if (visited.size > MAX_CHAIN) {
                return finding(
                    code = CYCLE,
                    subjectId = spec.id,
                    message = "Deployment specification '${short(spec.id)}' starts a chain longer than $MAX_CHAIN.",
                    isError = true,
                )
            }
            val deployment = (current.deploymentId?.let { byId[it] } as? UmlDependency) ?: return null
            if (deployment.clientId !in specIds) return null
            current = byId[deployment.clientId] as? UmlDeploymentSpecification ?: return null
        }
    }

    private fun short(text: String): String = text.take(MAX_NAME)

    private const val MAX_NAME = 80

    private fun finding(
        code: String,
        subjectId: String,
        message: String,
        isError: Boolean,
    ) = UmlReferenceFinding(code = code, subjectId = subjectId, message = message, isError = isError)
}
