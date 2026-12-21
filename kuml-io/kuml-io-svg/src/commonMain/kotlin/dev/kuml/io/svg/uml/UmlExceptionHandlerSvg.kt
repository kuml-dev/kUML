package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry
import dev.kuml.uml.UmlExceptionHandler

/** A handler to draw: the model, the route in drawn coordinates (from the protected node to the input pin) and the end labels. */
internal data class UmlHandlerDrawing(
    val handler: UmlExceptionHandler,
    val route: List<Point>,
    val protectedLabel: String,
    val bodyLabel: String,
)

/** The polyline of [route]. */
internal fun routePoints(route: EdgeRoute): List<Point> =
    when (route) {
        is EdgeRoute.Direct -> listOf(route.source, route.target)
        is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
        is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
        is EdgeRoute.Bezier -> listOf(route.source, route.target)
    }

/**
 * Exception handlers of wave D1 (UML 2.5.1 16.11): a zigzag on the longest segment of the route, an open arrowhead at the
 * exception input pin and the exception types as label. The line is the theme edge colour (class `kuml-edge`), the zigzag
 * is the cue that tells it from a normal edge and from the filled bolt of an interrupting edge (`kuml-interrupt-bolt`),
 * which this function never uses. Every handler is a group `umlHandler:<id>` with a `<title>` that names both ends and the
 * full type list (the label is shortened).
 */
internal fun renderUmlExceptionHandlers(
    builder: SvgBuilder,
    drawings: List<UmlHandlerDrawing>,
) {
    for (d in drawings) {
        if (d.route.size < 2) continue
        val pts = UmlExceptionHandlerGeometry.zigzag(d.route)
        val path = "M" + pts.joinToString(" L") { "${fmt2(it.x)} ${fmt2(it.y)}" }
        val tip = pts.last()
        val arms = UmlExceptionHandlerGeometry.arrowArms(from = pts[pts.size - 2], tip = tip)
        val anchor = UmlExceptionHandlerGeometry.labelAnchor(d.route)
        builder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to UmlExceptionHandlerGeometry.edgeId(d.handler),
                    "class" to "kuml-exception-handler-group",
                    "data-kuml-handler" to d.handler.id,
                ),
        ) {
            tag(name = "title") {
                text("exception handler: ${d.protectedLabel} -> ${d.bodyLabel} (${UmlExceptionHandlerGeometry.fullTypes(d.handler)})")
            }
            tag(name = "path", attrs = mapOf("d" to path, "fill" to "none", "class" to "kuml-exception-handler kuml-edge"))
            if (arms != null) {
                tag(
                    name = "path",
                    attrs =
                        mapOf(
                            "d" to
                                "M${fmt2(
                                    arms.first.x,
                                )} ${fmt2(arms.first.y)} L${fmt2(tip.x)} ${fmt2(tip.y)} L${fmt2(arms.second.x)} ${fmt2(arms.second.y)}",
                            "fill" to "none",
                            "class" to "kuml-exception-handler-arrow kuml-edge",
                        ),
                )
            }
            if (anchor != null) {
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-edge-label kuml-exception-handler-label",
                            "x" to fmt2(anchor.point.x),
                            "y" to fmt2(anchor.point.y),
                            "text-anchor" to if (anchor.horizontal) "middle" else "start",
                        ),
                ) { text(UmlExceptionHandlerGeometry.label(d.handler)) }
            }
        }
    }
}
