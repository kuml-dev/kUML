package dev.kuml.uml.constraint

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlConnectorEnds
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlInstanceValueFormat
import dev.kuml.uml.UmlPackage

/** Diagnostic codes of the UML reference checks. */
object UmlFindingCodes {
    const val UNRESOLVED_INSTANCE_REF: String = "KUML-UML-W001"
    const val CONNECTOR_NOT_DRAWN: String = "KUML-UML-W002"
    const val GSET_UNKNOWN_MEMBER: String = "KUML-UML-W003"
    const val GSET_MIXED_GENERAL: String = "KUML-UML-W004"
    const val GSET_UNKNOWN_POWERTYPE: String = "KUML-UML-W005"
    const val GSET_EMPTY: String = "KUML-UML-W006"
    const val GSET_SHARED_CONFLICT: String = "KUML-UML-W007"
}

/** One finding; [message] names IDs and feature names only, never values or note texts. */
data class UmlReferenceFinding(
    val code: String,
    val subjectId: String,
    val message: String,
)

/** Pure model checks for references that a renderer cannot draw as meant. */
object UmlReferenceChecks {
    /** Upper bound of findings per check; one summary finding replaces the rest. */
    const val MAX_FINDINGS: Int = 200

    /** `KUML-UML-W001`: a slot or the instance value refers to an instance that is not part of the diagram. */
    fun unresolvedInstanceRefs(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val instances: Map<String, UmlInstanceSpecification> = UmlInstanceValueFormat.instancesById(elements)

        fun unresolved(
            instance: UmlInstanceSpecification,
            value: UmlInstanceValue?,
            subject: String,
        ): UmlReferenceFinding? {
            val ref = value as? UmlInstanceValue.InstanceRef ?: return null
            if (ref.instanceId in instances) return null
            return UmlReferenceFinding(
                code = UmlFindingCodes.UNRESOLVED_INSTANCE_REF,
                subjectId = instance.id,
                message = "$subject of instance '${instance.id}' refers to '${ref.instanceId}', which is not an instance of this diagram.",
            )
        }
        val findings =
            instances.values.flatMap { instance ->
                listOfNotNull(unresolved(instance = instance, value = instance.specification, subject = "specification")) +
                    instance.slots.mapNotNull { slot ->
                        unresolved(instance = instance, value = slot.value, subject = "slot '${slot.featureName}'")
                    }
            }
        return capped(findings = findings, code = UmlFindingCodes.UNRESOLVED_INSTANCE_REF)
    }

    /**
     * `KUML-UML-W002`: a connector the diagram does not draw. In every diagram type: an end that names no
     * element, component or port. In composite structure and component diagrams also a connector that
     * touches a nested part but does not stay inside one top-level component (or joins a part to itself).
     */
    fun undrawableConnectors(
        elements: List<KumlElement>,
        diagramType: DiagramType,
    ): List<UmlReferenceFinding> {
        val connectors = elements.filterIsInstance<UmlConnector>()
        if (connectors.isEmpty()) return emptyList()
        val components = UmlConnectorEnds.componentsById(elements)
        val otherIds = elementIds(elements)
        val partOwners = UmlConnectorEnds.partOwnersById(elements)
        val composite = diagramType == DiagramType.COMPOSITE_STRUCTURE || diagramType == DiagramType.COMPONENT
        // Component ID to the top-level component that contains it, and the IDs of all nested parts.
        val rootOf = mutableMapOf<String, String>()
        val nested = mutableSetOf<String>()
        elements.filterIsInstance<UmlComponent>().forEach { root ->
            UmlConnectorEnds.componentsById(listOf(root)).keys.forEach { id -> rootOf[id] = root.id }
        }
        components.values.forEach { component -> component.nestedComponents.forEach { nested += it.id } }

        fun finding(
            connector: UmlConnector,
            reason: String,
        ) = UmlReferenceFinding(
            code = UmlFindingCodes.CONNECTOR_NOT_DRAWN,
            subjectId = connector.id,
            message = "connector '${connector.id}' is not drawn: $reason",
        )

        // UML-0009: a connector that touches a part must join two different parts of one class.
        fun partFinding(
            connector: UmlConnector,
            ends: List<String>,
        ): UmlReferenceFinding? {
            val portEnd = ends.firstOrNull { it !in partOwners && UmlConnectorEnds.partIdOf(endId = it, partOwners = partOwners) != null }
            val owners = ends.map { partOwners[it] }
            return when {
                portEnd != null -> finding(connector, "ports on parts are not supported ('$portEnd').")
                owners.any { it == null } || owners[0] != owners[1] ->
                    finding(connector, "'${ends[0]}' and '${ends[1]}' are not parts of the same class.")
                ends[0] == ends[1] -> finding(connector, "both ends are '${ends[0]}'.")
                else -> null
            }
        }

        val findings =
            connectors.mapNotNull { connector ->
                val ends = listOf(connector.end1Id, connector.end2Id)
                if (ends.any { UmlConnectorEnds.partIdOf(endId = it, partOwners = partOwners) != null }) {
                    return@mapNotNull partFinding(connector = connector, ends = ends)
                }
                val resolved = ends.map { UmlConnectorEnds.resolve(endId = it, componentsById = components) }
                val unknown = ends.indices.firstOrNull { resolved[it] == null && ends[it] !in otherIds }
                if (unknown != null) return@mapNotNull finding(connector, "end '${ends[unknown]}' names no element or port.")
                if (!composite) return@mapNotNull null
                val touched = resolved.mapNotNull { it?.componentId }
                if (touched.none { it in nested }) return@mapNotNull null
                val sameRoot = resolved.all { it != null } && touched.map { rootOf[it] }.distinct().let { it.size == 1 && it[0] != null }
                when {
                    !sameRoot ->
                        finding(connector, "'${ends[0]}' and '${ends[1]}' are not inside the same top-level component.")
                    resolved.all { it?.portName == null } && touched.distinct().size == 1 ->
                        finding(connector, "both ends are '${ends[0]}'.")
                    else -> null
                }
            }
        return capped(findings = findings, code = UmlFindingCodes.CONNECTOR_NOT_DRAWN)
    }

    internal fun elementIds(elements: List<KumlElement>): Set<String> {
        val ids = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            if (ids.add(element.id) && element is UmlPackage) pending.addAll(element.members)
        }
        return ids
    }

    internal fun capped(
        findings: List<UmlReferenceFinding>,
        code: String,
    ): List<UmlReferenceFinding> =
        if (findings.size <= MAX_FINDINGS) {
            findings
        } else {
            findings.take(MAX_FINDINGS) +
                UmlReferenceFinding(code = code, subjectId = "", message = "…and ${findings.size - MAX_FINDINGS} more.")
        }
}
