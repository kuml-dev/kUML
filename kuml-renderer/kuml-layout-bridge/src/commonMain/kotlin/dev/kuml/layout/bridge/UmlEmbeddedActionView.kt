package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlPinExpressions

/**
 * The drawn view of an activity diagram with action input pins (wave D8): the actions that a pin owns are not drawn, and the
 * pin carries the text of its expression (`name = Display(args)`) in [dev.kuml.uml.UmlPin.resolvedExpression].
 *
 * The layout bridge, the size provider and every renderer apply [apply] to the diagram they get, like [UmlBoundNameView], so
 * all of them agree on the same nodes and labels. The model, the JSON and the XMI keep the owned actions.
 */
public object UmlEmbeddedActionView {
    /** Returns [diagram] unchanged when no pin of it has a `fromAction`. Idempotent. */
    public fun apply(diagram: KumlDiagram): KumlDiagram {
        val nodes = diagram.elements.filterIsInstance<UmlActivityNode>()
        if (nodes.none { n -> n.pins.any { it.fromActionId != null } }) return diagram
        val hidden = UmlPinExpressions.embeddedActionIds(nodes)
        val activities = diagram.elements.filterIsInstance<UmlActivity>().associateBy { it.id }
        val resolved = UmlPinExpressions.resolve(nodes = nodes, activitiesById = activities)
        val resolvedByIndex = nodes.indices.associate { nodes[it] to resolved[it] }
        val kept =
            diagram.elements.mapNotNull { e ->
                when (e) {
                    is UmlActivityNode -> if (e.id in hidden) null else resolvedByIndex[e] ?: e
                    is UmlActivityEdge -> if (e.sourceId in hidden || e.targetId in hidden) null else e
                    else -> e
                }
            }
        return diagram.copy(elements = kept)
    }
}
