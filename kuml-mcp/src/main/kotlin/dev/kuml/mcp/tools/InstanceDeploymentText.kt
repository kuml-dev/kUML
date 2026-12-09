package dev.kuml.mcp.tools

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.headerText

/** Upper bound of the instances searched or listed, so a huge model cannot produce a huge answer. */
private const val MAX_INSTANCES = 500

/** UML-0055: the instance [id] among [elements] and everything nested in node instances; iterative. */
internal fun findInstanceDeep(
    elements: List<KumlElement>,
    id: String,
): UmlInstanceSpecification? {
    val pending = ArrayDeque<UmlInstanceSpecification>(elements.filterIsInstance<UmlInstanceSpecification>())
    var seen = 0
    while (pending.isNotEmpty() && seen++ < MAX_INSTANCES) {
        val next = pending.removeFirst()
        if (next.id == id) return next
        pending.addAll(next.deployedInstances)
    }
    return null
}

/** `kind: node, type: Server, deployed: app (artifact), inner (node)`; empty for an ordinary instance. */
internal fun deploymentInstanceSummary(instance: UmlInstanceSpecification): String {
    val kind = instance.deploymentKind ?: return ""
    val parts = mutableListOf("kind=${kind.name.lowercase()}")
    if (instance.classifierNames.isNotEmpty()) parts += "type=${instance.classifierNames.joinToString(", ")}"
    if (instance.deployedInstances.isNotEmpty()) {
        parts +=
            "deployed=[${instance.deployedInstances.take(
                MAX_INSTANCES,
            ).joinToString("; ") { "${it.id} (${it.deploymentKind?.name?.lowercase() ?: "instance"})" }}]"
    }
    return parts.joinToString(" ")
}

/** The description lines of an instance for `kuml.describe`. */
internal fun describeInstance(instance: UmlInstanceSpecification): List<String> {
    val lines = mutableListOf("Instance: ${instance.headerText.ifEmpty { instance.id }} (id: ${instance.id})")
    instance.deploymentKind?.let { lines += "  kind: ${it.name.lowercase()}" }
    if (instance.classifierNames.isNotEmpty()) lines += "  type: ${instance.classifierNames.joinToString(", ")}"
    if (instance.slots.isNotEmpty()) {
        lines += "  Slots:"
        instance.slots.forEach { slot ->
            lines += "    - ${slot.featureName} = ${slot.values.joinToString(", ") { it.toString().take(MAX_VALUE) }}"
        }
    }
    if (instance.deployedInstances.isNotEmpty()) {
        lines += "  deployed instances:"
        instance.deployedInstances.take(MAX_INSTANCES).forEach {
            lines += "    - ${it.headerText.ifEmpty { it.id }} (id: ${it.id}, ${it.deploymentKind?.name?.lowercase() ?: "instance"})"
        }
    }
    return lines
}

private const val MAX_VALUE = 80
