package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.isDeployedArtifact
import dev.kuml.uml.isDeploymentTarget

/**
 * Checks for instances of nodes and artifacts (UML-0055). Codes: `KUML-UML-E023` (a `«deploy»` dependency that has an
 * instance at one end must run from an artifact instance to a node, device or execution environment instance),
 * `E024` (an instance nested in another is no node/artifact instance, or an artifact instance holds nested
 * instances), `W019` (a node or artifact instance without name and type, or with classifier IDs and names of
 * different length). Messages name IDs only; names are shortened.
 */
public object InstanceDeploymentChecks {
    public const val DEPLOY_ENDPOINT_INVALID: String = "KUML-UML-E023"
    public const val DEPLOYED_INSTANCE_INVALID: String = "KUML-UML-E024"
    public const val INSTANCE_UNTYPED_UNNAMED: String = "KUML-UML-W019"

    private const val DEPLOY_NAME = "«deploy»"

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val instances = all.filterIsInstance<UmlInstanceSpecification>()
        val deployments = all.filterIsInstance<UmlDependency>().filter { it.name == DEPLOY_NAME }
        if (instances.none { it.deploymentKind != null || it.deployedInstances.isNotEmpty() }) return emptyList()
        val byId = instances.associateBy { it.id }
        val invalidEnds = mutableListOf<UmlReferenceFinding>()
        val invalidNested = mutableListOf<UmlReferenceFinding>()
        val unnamed = mutableListOf<UmlReferenceFinding>()

        for (dependency in deployments) {
            val client = byId[dependency.clientId]
            val supplier = byId[dependency.supplierId]
            if (client == null && supplier == null) continue
            val clientOk = client?.isDeployedArtifact == true
            val supplierOk = supplier?.isDeploymentTarget == true
            if (!clientOk || !supplierOk) {
                invalidEnds +=
                    UmlReferenceFinding(
                        code = DEPLOY_ENDPOINT_INVALID,
                        subjectId = dependency.id,
                        message =
                            "Deployment '${dependency.id.take(MAX_NAME)}': it must run from an artifact instance to a node, " +
                                "device or execution environment instance (client '${dependency.clientId.take(MAX_NAME)}', " +
                                "supplier '${dependency.supplierId.take(MAX_NAME)}').",
                        isError = true,
                    )
            }
        }
        for (instance in instances) {
            for (nested in instance.deployedInstances) {
                if (nested.deploymentKind == null) {
                    invalidNested +=
                        UmlReferenceFinding(
                            code = DEPLOYED_INSTANCE_INVALID,
                            subjectId = nested.id,
                            message =
                                "Instance '${nested.id.take(MAX_NAME)}' is nested in '${instance.id.take(MAX_NAME)}' " +
                                    "but is no node or artifact instance.",
                            isError = true,
                        )
                }
            }
            if (instance.deployedInstances.isNotEmpty() && !instance.isDeploymentTarget) {
                invalidNested +=
                    UmlReferenceFinding(
                        code = DEPLOYED_INSTANCE_INVALID,
                        subjectId = instance.id,
                        message = "Instance '${instance.id.take(
                            MAX_NAME,
                        )}' holds nested instances but is not a node, device or execution environment instance.",
                        isError = true,
                    )
            }
            if (instance.deploymentKind != null &&
                (
                    (instance.name.isEmpty() && instance.classifierIds.isEmpty()) ||
                        instance.classifierIds.size != instance.classifierNames.size
                )
            ) {
                unnamed +=
                    UmlReferenceFinding(
                        code = INSTANCE_UNTYPED_UNNAMED,
                        subjectId = instance.id,
                        message = "Instance '${instance.id.take(
                            MAX_NAME,
                        )}' has no name and no type, or its type IDs and names differ in number.",
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = invalidEnds, code = DEPLOY_ENDPOINT_INVALID) +
            UmlReferenceChecks.capped(findings = invalidNested, code = DEPLOYED_INSTANCE_INVALID) +
            UmlReferenceChecks.capped(findings = unnamed, code = INSTANCE_UNTYPED_UNNAMED)
    }

    private const val MAX_NAME = 80
}
