package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/**
 * Text of a slot or instance value as drawn in an object box. Shared by the SVG renderer and the size estimate, so the box
 * is measured with exactly the text it shows.
 */
public object UmlInstanceValueFormat {
    /** Index of every instance in [elements], packages included (recursive). */
    public fun instancesById(elements: List<KumlElement>): Map<String, UmlInstanceSpecification> {
        val out = mutableMapOf<String, UmlInstanceSpecification>()
        val visited = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            when (val element = pending.removeFirst()) {
                is UmlInstanceSpecification -> {
                    out[element.id] = element
                    pending.addAll(element.deployedInstances)
                }
                is UmlNode -> if (visited.add(element.id)) pending.addAll(element.children)
                is UmlPackage -> if (visited.add(element.id)) pending.addAll(element.members)
                else -> Unit
            }
        }
        return out
    }

    /** `feature [: Type] = value` as drawn in the slot compartment; the type is omitted when unknown or [showType] is false. */
    public fun slotText(
        slot: UmlSlot,
        instancesById: Map<String, UmlInstanceSpecification>,
        showType: Boolean = true,
    ): String {
        val value = slot.values.joinToString(", ") { valueText(value = it, instancesById = instancesById) }
        val type = slot.featureType?.takeIf { showType && it.isNotBlank() }
        return if (type != null) "${slot.featureName} : $type = $value" else "${slot.featureName} = $value"
    }

    /**
     * Right-hand side only. A reference shows the name of the instance, `:Classifier` for an anonymous one,
     * and the raw ID when it points to no instance (reported as `KUML-UML-W001`).
     */
    public fun valueText(
        value: UmlInstanceValue,
        instancesById: Map<String, UmlInstanceSpecification>,
    ): String =
        when (value) {
            is UmlInstanceValue.Literal -> value.text
            is UmlInstanceValue.Null -> "null"
            is UmlInstanceValue.InstanceRef -> {
                val target = instancesById[value.instanceId]
                when {
                    target == null -> value.instanceId
                    target.name.isEmpty() -> ":${target.classifierNames.joinToString(", ")}"
                    else -> target.name
                }
            }
        }
}
