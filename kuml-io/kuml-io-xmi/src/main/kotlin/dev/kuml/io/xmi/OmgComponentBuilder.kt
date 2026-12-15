package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.collaborationUseTargetIds

/**
 * Maps components, ports, the parts of structured classes, connectors and collaborations of a kUML model to UML 2.5.1
 * nodes (UML-0086): `Component` with provided (`InterfaceRealization`) and required (`Usage`) interfaces, `Port`, a part as
 * composite `Property`, `Connector` with `ConnectorEnd`, `Collaboration` with its roles, and `CollaborationUse` with its
 * role bindings.
 *
 * The metamodel stores no owner and no part for a connector. A connector between two parts belongs to the class of the
 * parts. A connector between components belongs to their closest common enclosing component; for two components without
 * one it belongs to a synthesized component `Assembly`. For every end component other than the owner a synthesized
 * composite property typed by that component is the part of the end (documented assumption, reported in a warning).
 * The connector kind (assembly or delegation) is derived in UML and not written.
 *
 * All loops over model input are bounded and iterative.
 */
internal class OmgComponentBuilder(
    private val warnings: Warnings,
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
    private val typeNode: (owner: XNode, type: UmlTypeRef, label: String) -> Unit,
    private val multiplicityNode: (owner: XNode, multiplicity: Multiplicity, label: String) -> Unit,
    private val classifierNodeOf: (String) -> XNode?,
    private val elementNodeOf: (String) -> XNode?,
) {
    /** (implementing id, interface id) of the interface realizations the model declares itself; they are not written twice. */
    var explicitRealizations: Set<Pair<String, String>> = emptySet()

    /** Nodes that belong to the model itself (the synthesized assembly component). */
    val modelChildren = mutableListOf<XNode>()

    private val componentNodes = HashMap<String, XNode>()
    private val componentNames = HashMap<String, String>()
    private val parentOf = HashMap<String, String>()
    private val portById = HashMap<String, Pair<String, XNode>>()
    private val portsByComponent = HashMap<String, HashMap<String, XNode>>()
    private val partsById = HashMap<String, Pair<XNode, String>>()
    private val roleNodes = HashMap<String, HashMap<String, XNode>>()
    private val pendingUses = mutableListOf<PendingUses>()
    private val syntheticParts = HashMap<Pair<XNode, String>, XNode>()
    private var assembly: XNode? = null

    private class PendingUses(
        val owner: UmlCollaborationUseOwner,
        val node: XNode,
        val label: String,
    )

    private sealed interface End

    private class PartEnd(
        val partNode: XNode,
        val classId: String,
    ) : End

    private class ComponentEnd(
        val componentId: String,
        val port: XNode?,
    ) : End

    private class Resolved(
        val role: XNode,
        val partWithPort: XNode?,
    )

    // ── Components ─────────────────────────────────────────────────────────────

    fun fillComponent(
        component: UmlComponent,
        node: XNode,
        parentId: String?,
    ) {
        val label = "component '${warnings.safe(component.name)}'"
        if (component.id !in componentNodes) {
            componentNodes[component.id] = node
            componentNames[component.id] = component.name
            if (parentId != null && parentId != component.id) parentOf[component.id] = parentId
        }
        ports(component = component, node = node, label = label)
        provided(component = component, node = node, label = label)
        required(component = component, node = node, label = label)
    }

    private fun ports(
        component: UmlComponent,
        node: XNode,
        label: String,
    ) {
        if (component.ports.size > MAX_PORTS) {
            warnings.warn("$label has ${component.ports.size - MAX_PORTS} port(s) beyond the limit of $MAX_PORTS; left out")
        }
        for (port in component.ports.take(MAX_PORTS)) {
            val portLabel = "port '${warnings.safe(port.name)}' of $label"
            val xml = XNode(tag = "ownedAttribute", xmiType = "uml:Port", rawId = port.id)
            registerNode(port.id, xml, true)
            nameNode(xml, port, portLabel)
            if (port.isConjugated) setAttribute(xml, "isConjugated", "true", portLabel)
            port.type?.let { typeNode(xml, it, portLabel) }
            applyStereotypes(portLabel, port.stereotypes, port.appliedStereotypes, xml, "Port")
            node.add(xml)
            portById.putIfAbsent(port.id, component.id to xml)
            portsByComponent.getOrPut(component.id) { HashMap() }.putIfAbsent(port.name, xml)
        }
    }

    private fun provided(
        component: UmlComponent,
        node: XNode,
        label: String,
    ) {
        val seen = HashSet<String>()
        for (id in component.providedInterfaceIds.take(MAX_INTERFACES)) {
            val target = classifierNodeOf(id)
            if (target == null || target.xmiType != INTERFACE) {
                warnings.warn("$label: provided interface '${warnings.safe(id)}' is no exported interface; not written")
                continue
            }
            if ((component.id to id) in explicitRealizations || !seen.add(id)) continue
            val realization =
                XNode(tag = "interfaceRealization", xmiType = "uml:InterfaceRealization", rawId = "${component.id}::provides::$id")
            realization.ref(tag = "client", target = node)
            realization.ref(tag = "supplier", target = target)
            realization.ref(tag = "contract", target = target)
            node.add(realization)
        }
        if (component.providedInterfaceIds.size > MAX_INTERFACES) {
            warnings.warn("$label has more than $MAX_INTERFACES provided interfaces; the rest is left out")
        }
    }

    private fun required(
        component: UmlComponent,
        node: XNode,
        label: String,
    ) {
        val seen = HashSet<String>()
        for (id in component.requiredInterfaceIds.take(MAX_INTERFACES)) {
            val target = classifierNodeOf(id)
            if (target == null || target.xmiType != INTERFACE) {
                warnings.warn("$label: required interface '${warnings.safe(id)}' is no exported interface; not written")
                continue
            }
            if (!seen.add(id)) continue
            val usage = XNode(tag = "packagedElement", xmiType = "uml:Usage", rawId = "${component.id}::requires::$id")
            usage.ref(tag = "client", target = node)
            usage.ref(tag = "supplier", target = target)
            node.add(usage)
        }
        if (component.requiredInterfaceIds.size > MAX_INTERFACES) {
            warnings.warn("$label has more than $MAX_INTERFACES required interfaces; the rest is left out")
        }
    }

    // ── Parts of a structured class ────────────────────────────────────────────

    fun fillParts(
        owner: UmlClass,
        node: XNode,
        ownerLabel: String,
    ) {
        if (owner.parts.size > MAX_PARTS) {
            warnings.warn("$ownerLabel has ${owner.parts.size - MAX_PARTS} part(s) beyond the limit of $MAX_PARTS; left out")
        }
        for (part in owner.parts.take(MAX_PARTS)) {
            val label = "part '${warnings.safe(part.name)}' of $ownerLabel"
            val xml = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = part.id)
            registerNode(part.id, xml, true)
            if (part.name.isNotEmpty()) setAttribute(xml, "name", part.name, label)
            setAttribute(xml, "aggregation", "composite", label)
            countMetadata(part.metadata)
            typeNode(xml, part.type, label)
            multiplicityNode(xml, part.multiplicity, label)
            node.add(xml)
            partsById.putIfAbsent(part.id, xml to owner.id)
        }
    }

    // ── Collaborations ─────────────────────────────────────────────────────────

    fun fillCollaboration(
        collaboration: UmlCollaboration,
        node: XNode,
    ) {
        val label = "collaboration '${warnings.safe(collaboration.name)}'"
        val roles = roleNodes.getOrPut(collaboration.id) { HashMap() }
        if (collaboration.roles.size > MAX_ROLES) {
            warnings.warn("$label has ${collaboration.roles.size - MAX_ROLES} role(s) beyond the limit of $MAX_ROLES; left out")
        }
        val written = mutableListOf<XNode>()
        for (role in collaboration.roles.take(MAX_ROLES)) {
            val roleLabel = "role '${warnings.safe(role.name)}' of $label"
            val xml = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = role.id)
            registerNode(role.id, xml, true)
            nameNode(xml, role, roleLabel)
            typeNode(xml, role.type, roleLabel)
            multiplicityNode(xml, role.multiplicity, roleLabel)
            applyStereotypes(roleLabel, role.stereotypes, role.appliedStereotypes, xml, "Property")
            node.add(xml)
            roles.putIfAbsent(role.id, xml)
            written += xml
        }
        written.forEach { node.ref(tag = "collaborationRole", target = it) }
        applyStereotypes(label, collaboration.stereotypes, collaboration.appliedStereotypes, node, "Collaboration")
    }

    /** Collaboration uses are written in [finish], when every role and every feature they refer to exists. */
    fun queueUses(
        owner: UmlCollaborationUseOwner,
        node: XNode,
        label: String,
    ) {
        if (owner.collaborationUses.isNotEmpty() ||
            owner.representationId != null
        ) {
            pendingUses += PendingUses(owner = owner, node = node, label = label)
        }
    }

    // ── Connectors and collaboration uses ──────────────────────────────────────

    fun finish(connectors: List<UmlConnector>) {
        pendingUses.forEach(::uses)
        writeConnectors(connectors)
    }

    private fun uses(pending: PendingUses) {
        val owner = pending.owner
        val label = pending.label
        if (owner.collaborationUses.size > MAX_USES) {
            warnings.warn(
                "$label has ${owner.collaborationUses.size - MAX_USES} collaboration use(s) beyond the limit of $MAX_USES; left out",
            )
        }
        val targets = collaborationUseTargetIds(owner)
        val written = HashMap<String, XNode>()
        for (use in owner.collaborationUses.take(MAX_USES)) {
            val useLabel = "collaboration use '${warnings.safe(use.name)}' of $label"
            val collaboration = classifierNodeOf(use.typeId)
            if (collaboration == null || collaboration.xmiType != "uml:Collaboration") {
                warnings.warn("$useLabel names '${warnings.safe(use.typeId)}', which is no exported collaboration; left out")
                continue
            }
            val xml = XNode(tag = "collaborationUse", xmiType = "uml:CollaborationUse", rawId = use.id)
            registerNode(use.id, xml, true)
            if (use.name.isNotEmpty()) setAttribute(xml, "name", use.name, useLabel)
            if (use.visibility != Visibility.PUBLIC && use.visibility != Visibility.UNSPECIFIED) {
                setAttribute(xml, "visibility", use.visibility.name.lowercase(), useLabel)
            }
            countMetadata(use.metadata)
            xml.ref(tag = "type", target = collaboration)
            bindings(use = use, xml = xml, targets = targets, label = useLabel)
            pending.node.add(xml)
            written.putIfAbsent(use.id, xml)
        }
        owner.representationId?.let { id ->
            val target = written[id]
            if (target != null) {
                pending.node.ref(tag = "representation", target = target)
            } else {
                warnings.warn("$label: representation '${warnings.safe(id)}' is none of its collaboration uses; not written")
            }
        }
    }

    private fun bindings(
        use: UmlCollaborationUse,
        xml: XNode,
        targets: Set<String>,
        label: String,
    ) {
        if (use.roleBindings.size > MAX_BINDINGS) {
            warnings.warn("$label has ${use.roleBindings.size - MAX_BINDINGS} role binding(s) beyond the limit of $MAX_BINDINGS; left out")
        }
        val roles = classifierNodeOf(use.typeId)?.let { roleNodes[use.typeId] }.orEmpty()
        for ((index, binding) in use.roleBindings.take(MAX_BINDINGS).withIndex()) {
            val role = roles[binding.roleId]
            val target = if (binding.targetId in targets) elementNodeOf(binding.targetId) else null
            if (role == null) {
                warnings.warn("$label: role '${warnings.safe(binding.roleId)}' is no role of the collaboration; binding left out")
                continue
            }
            if (target == null) {
                warnings.warn("$label: target '${warnings.safe(binding.targetId)}' is no exported feature of the owner; binding left out")
                continue
            }
            val dependency = XNode(tag = "roleBinding", xmiType = "uml:Dependency", rawId = "${use.id}::bind$index")
            dependency.ref(tag = "client", target = target)
            dependency.ref(tag = "supplier", target = role)
            xml.add(dependency)
        }
    }

    private fun writeConnectors(connectors: List<UmlConnector>) {
        if (connectors.size > MAX_CONNECTORS) {
            warnings.warn("${connectors.size - MAX_CONNECTORS} connector(s) beyond the limit of $MAX_CONNECTORS; left out")
            repeat(connectors.size - MAX_CONNECTORS) { warnings.leftOut("UmlConnector") }
        }
        for (connector in connectors.take(MAX_CONNECTORS)) {
            connector(connector)
        }
        if (syntheticParts.isNotEmpty() || assembly != null) {
            val owner = if (assembly != null) " and a component 'Assembly' for connectors between unrelated components" else ""
            warnings.warn(
                "connectors between components: ${syntheticParts.size} part(s) were synthesized in the owning component$owner " +
                    "(the metamodel stores neither); the connector kind is not written",
            )
        }
    }

    private fun connector(connector: UmlConnector) {
        countMetadata(connector.metadata)
        val label = "connector '${warnings.safe(connector.name ?: connector.id)}'"
        val first = resolveEnd(id = connector.end1Id, label = label) ?: return leftOut()
        val second = resolveEnd(id = connector.end2Id, label = label) ?: return leftOut()
        val ownerNode: XNode
        val ownerId: String?
        when {
            first is PartEnd && second is PartEnd -> {
                if (first.classId != second.classId) return leftOut("$label left out: its parts belong to different classes")
                ownerNode = classifierNodeOf(first.classId) ?: return leftOut("$label left out: the owning class is not exported")
                ownerId = null
            }
            first is ComponentEnd && second is ComponentEnd -> {
                ownerId = commonOwner(a = first.componentId, b = second.componentId)
                ownerNode = ownerId?.let(componentNodes::get) ?: assemblyNode()
                val bare = listOf(first, second).firstOrNull { it.componentId == ownerId && it.port == null }
                if (bare != null) return leftOut("$label left out: an end names its own owning component without a port")
            }
            else -> return leftOut("$label left out: it connects a part and a component, which have no common owner")
        }
        val end1 = endOf(end = first, ownerId = ownerId, ownerNode = ownerNode)
        val end2 = endOf(end = second, ownerId = ownerId, ownerNode = ownerNode)
        val xml = XNode(tag = "ownedConnector", xmiType = "uml:Connector", rawId = connector.id)
        registerNode(connector.id, xml, true)
        connector.name?.takeIf { it.isNotBlank() }?.let { setAttribute(xml, "name", it, label) }
        applyStereotypes(label, emptyList(), connector.appliedStereotypes, xml, "Connector")
        listOf(end1, end2).forEachIndexed { index, resolved ->
            val end = XNode(tag = "end", xmiType = "uml:ConnectorEnd", rawId = "${connector.id}::end${index + 1}")
            end.ref(tag = "role", target = resolved.role)
            resolved.partWithPort?.let { end.ref(tag = "partWithPort", target = it) }
            xml.add(end)
        }
        ownerNode.add(xml)
    }

    private fun leftOut(reason: String? = null) {
        reason?.let(warnings::warn)
        warnings.leftOut("UmlConnector")
    }

    private fun resolveEnd(
        id: String,
        label: String,
    ): End? {
        partsById[id]?.let { return PartEnd(partNode = it.first, classId = it.second) }
        if (id in componentNodes) return ComponentEnd(componentId = id, port = null)
        portById[id]?.let { return ComponentEnd(componentId = it.first, port = it.second) }
        val separator = id.lastIndexOf(SEPARATOR)
        if (separator >= 0) {
            val head = id.substring(0, separator)
            val tail = id.substring(separator + SEPARATOR.length)
            if (head in partsById) {
                warnings.warn("$label left out: an end names a port of a part ('${warnings.safe(id)}'), which is not supported")
                return null
            }
            val port = portsByComponent[head]?.get(tail)
            if (port != null) return ComponentEnd(componentId = head, port = port)
        }
        warnings.warn("$label left out: end '${warnings.safe(id)}' is no exported component, port or part")
        return null
    }

    /** The id of the closest component that is an ancestor of both (or one of them, for a delegation); null without one. */
    private fun commonOwner(
        a: String,
        b: String,
    ): String? {
        val ofB = chain(b).toSet()
        return chain(a).firstOrNull { it in ofB }
    }

    /** The component and its enclosing components, innermost first; bounded and cycle-safe. */
    private fun chain(id: String): List<String> {
        val result = mutableListOf<String>()
        val seen = HashSet<String>()
        var current: String? = id
        while (current != null && seen.add(current) && result.size <= OmgXmi.MAX_PACKAGE_DEPTH + 1) {
            result += current
            current = parentOf[current]
        }
        return result
    }

    private fun endOf(
        end: End,
        ownerId: String?,
        ownerNode: XNode,
    ): Resolved =
        when (end) {
            is PartEnd -> Resolved(role = end.partNode, partWithPort = null)
            is ComponentEnd ->
                if (end.componentId == ownerId) {
                    Resolved(role = checkNotNull(end.port), partWithPort = null)
                } else {
                    val part = syntheticPart(ownerNode = ownerNode, componentId = end.componentId)
                    if (end.port != null) Resolved(role = end.port, partWithPort = part) else Resolved(role = part, partWithPort = null)
                }
        }

    /** A composite property of the owner typed by the component; one per owner and component. */
    private fun syntheticPart(
        ownerNode: XNode,
        componentId: String,
    ): XNode =
        syntheticParts.getOrPut(ownerNode to componentId) {
            val xml = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = "${ownerNode.rawId}::part::$componentId")
            val componentNode = checkNotNull(componentNodes[componentId])
            val name = componentNames[componentId].orEmpty()
            if (name.isNotEmpty()) setAttribute(xml, "name", name, "a synthesized part for component '${warnings.safe(name)}'")
            xml.attributes += "aggregation" to "composite"
            xml.ref(tag = "type", target = componentNode)
            ownerNode.add(xml)
            xml
        }

    private fun assemblyNode(): XNode =
        assembly ?: XNode(tag = "packagedElement", xmiType = "uml:Component", rawId = "kuml.assembly").also {
            it.attributes += "name" to "Assembly"
            modelChildren += it
            assembly = it
        }

    companion object {
        const val MAX_PORTS = 2000
        const val MAX_PARTS = 2000
        const val MAX_COMPONENTS = 5000
        const val MAX_CONNECTORS = 10000
        const val MAX_INTERFACES = 2000
        const val MAX_ROLES = 2000
        const val MAX_USES = 2000
        const val MAX_BINDINGS = 2000
        private const val SEPARATOR = "::"
        private const val INTERFACE = "uml:Interface"
    }
}
