package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/** One resolved connector end: a component and, for a port end, the port name. */
public data class ConnectorEnd(
    val componentId: String,
    val portName: String?,
)

/** Resolution of connector end IDs, shared by the SVG renderer and the validator. */
public object UmlConnectorEnds {
    public const val PORT_SEPARATOR: String = "::"

    /** Splits `"comp::port"` or a plain `"comp"`; `null` when the component (or its port) is unknown. */
    public fun resolve(
        endId: String,
        componentsById: Map<String, UmlComponent>,
    ): ConnectorEnd? {
        if (componentsById.containsKey(endId)) return ConnectorEnd(componentId = endId, portName = null)
        val separator = endId.lastIndexOf(PORT_SEPARATOR)
        if (separator < 0) return null
        val componentId = endId.substring(0, separator)
        val portName = endId.substring(separator + PORT_SEPARATOR.length)
        val component = componentsById[componentId] ?: return null
        if (component.ports.none { it.name == portName }) return null
        return ConnectorEnd(componentId = componentId, portName = portName)
    }

    /** Every component in [elements], packages and nested parts included; each ID is visited once. */
    public fun componentsById(elements: List<KumlElement>): Map<String, UmlComponent> {
        val out = mutableMapOf<String, UmlComponent>()
        val visitedPackages = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            when (val element = pending.removeFirst()) {
                is UmlComponent ->
                    if (element.id !in out) {
                        out[element.id] = element
                        pending.addAll(element.nestedComponents)
                    }
                is UmlPackage -> if (visitedPackages.add(element.id)) pending.addAll(element.members)
                else -> Unit
            }
        }
        return out
    }

    /** Part ID to the ID of the class that owns it, for every class in [elements], packages included. */
    public fun partOwnersById(elements: List<KumlElement>): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val visitedPackages = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            when (val element = pending.removeFirst()) {
                is UmlClass -> element.parts.forEach { part -> if (part.id !in out) out[part.id] = element.id }
                is UmlPackage -> if (visitedPackages.add(element.id)) pending.addAll(element.members)
                else -> Unit
            }
        }
        return out
    }

    /** The part an end refers to: the end itself, or the owner of a `part::port` end; `null` for anything else. */
    public fun partIdOf(
        endId: String,
        partOwners: Map<String, String>,
    ): String? {
        if (endId in partOwners) return endId
        val separator = endId.lastIndexOf(PORT_SEPARATOR)
        if (separator < 0) return null
        return endId.substring(0, separator).takeIf { it in partOwners }
    }
}
