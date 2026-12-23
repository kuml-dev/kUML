package dev.kuml.io.svg.uml

import dev.kuml.io.svg.pins.UmlPinLayout
import dev.kuml.io.svg.sysml2.Sysml2PinRouting
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.port.PortAttachment
import dev.kuml.layout.bridge.port.PortFace
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isVariableAction

/**
 * Binds activity edges to action pins (UML-0075). The layout knows no pins, so this runs after the layout and after the
 * activity clipper: an edge with a `sourcePinId` / `targetPinId` gets its end point on the outer border of the pin
 * square and an axis-parallel route with a stub, like SysML 2 pin edges. Anything that cannot be resolved (unknown pin,
 * wrong direction, node that is no action, pin beyond [UmlPin.MAX_PER_ACTION]) falls back silently to the unchanged
 * route; validation reports those cases (`KUML-UML-E037` / `E038`).
 */
internal object UmlActivityPinBinding {
    /**
     * The pin attachment for [pinId] on [node], whose shifted [bounds] are given; `null` if the pin cannot be bound.
     * [expected] is the direction the edge end needs (OUT at the source, IN at the target).
     */
    fun attachment(
        node: UmlActivityNode?,
        bounds: Rect?,
        pinId: String?,
        expected: UmlPinDirection,
    ): PortAttachment? {
        if (pinId == null ||
            node == null ||
            bounds == null ||
            (
                node.kind != UmlActivityNodeKind.ACTION &&
                    node.kind != UmlActivityNodeKind.CALL_BEHAVIOR &&
                    !node.kind.isSimpleAction &&
                    !node.kind.isVariableAction &&
                    !node.kind.isStructuralFeatureAction &&
                    !node.kind.isAssociationAction
            )
        ) {
            return null
        }
        val capped = node.pins.take(UmlPin.MAX_PER_ACTION)
        val pin = capped.firstOrNull { it.id == pinId } ?: return null
        if (pin.direction != expected) return null
        val reserve = if (node.kind == UmlActivityNodeKind.CALL_BEHAVIOR) UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE else 0f
        val placed =
            UmlPinLayout.sideCentres(
                capped = capped,
                direction = expected,
                w = bounds.size.width,
                h = bounds.size.height,
                bottomReserve = reserve,
            )
        val centre = placed.firstOrNull { it.first.id == pinId }?.second ?: return null
        val half = UmlPin.SIZE / 2f
        val rect =
            Rect(
                origin = Point(x = bounds.origin.x + centre.first - half, y = bounds.origin.y + centre.second - half),
                size = Size(width = UmlPin.SIZE, height = UmlPin.SIZE),
            )
        return PortAttachment(rect = rect, face = if (expected == UmlPinDirection.IN) PortFace.Left else PortFace.Right)
    }

    /**
     * [route] with its ends moved onto the bound pins of [edge]; [route] itself (same instance) when the edge has no
     * pin binding or none of the bindings resolves. [boundsById] holds the shifted node bounds.
     */
    fun apply(
        route: EdgeRoute,
        edge: UmlActivityEdge,
        nodes: Map<String, UmlActivityNode>,
        boundsById: Map<String, Rect>,
    ): EdgeRoute {
        if (edge.sourcePinId == null && edge.targetPinId == null) return route
        val source =
            attachment(
                node = nodes[edge.sourceId],
                bounds = boundsById[edge.sourceId],
                pinId = edge.sourcePinId,
                expected = UmlPinDirection.OUT,
            )
        val target =
            attachment(
                node = nodes[edge.targetId],
                bounds = boundsById[edge.targetId],
                pinId = edge.targetPinId,
                expected = UmlPinDirection.IN,
            )
        if (source == null && target == null) return route
        val obstacles =
            boundsById
                .filterKeys { it != edge.sourceId && it != edge.targetId }
                .entries
                .sortedBy { it.key }
                .map { it.value }
        return Sysml2PinRouting.orthogonalize(route = route, source = source, target = target, obstacles = obstacles)
    }
}
