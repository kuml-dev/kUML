package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/**
 * Text of a slot or instance value as drawn in an object box. Shared by the SVG renderer and the size estimate, so the box
 * is measured with exactly the text it shows.
 */
object UmlInstanceValueFormat {
    /** Index of every instance in [elements], packages included (recursive). */
    fun instancesById(elements: List<KumlElement>): Map<String, UmlInstanceSpecification> {
        val out = mutableMapOf<String, UmlInstanceSpecification>()
        val visited = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            when (val element = pending.removeFirst()) {
                is UmlInstanceSpecification -> out[element.id] = element
                is UmlPackage -> if (visited.add(element.id)) pending.addAll(element.members)
                else -> Unit
            }
        }
        return out
    }

    /** `feature = value` as drawn in the slot compartment. */
    fun slotText(
        slot: UmlSlot,
        instancesById: Map<String, UmlInstanceSpecification>,
    ): String = "${slot.featureName} = ${valueText(value = slot.value, instancesById = instancesById)}"

    /**
     * Right-hand side only. A reference shows the name of the instance, `:Classifier` for an anonymous one,
     * and the raw ID when it points to no instance (reported as `KUML-UML-W001`).
     */
    fun valueText(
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
                    target.name.isEmpty() -> ":${target.classifierName}"
                    else -> target.name
                }
            }
        }
}
