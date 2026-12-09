package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.UmlCollaborationUseGeometry
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUseOwner

/** The items of the band of [owner], from the geometry that the size provider uses too. */
internal fun collaborationUseItems(
    owner: UmlCollaborationUseOwner,
    collaborations: Map<String, UmlCollaboration>,
): List<UmlCollaborationUseGeometry.Item> = UmlCollaborationUseGeometry.items(owner = owner, collaborations = collaborations)

/**
 * UML-0045: draws the collaboration use band at the bottom of a box of width [w] and height [h], in the local frame of
 * the box. Each use is a dashed ellipse `name : Collaboration`, a representation has a `«represents»` line above it,
 * bindings are text lines `role -> target` below the ellipse. [partRects] are the part boxes of a column layout; a
 * binding that the geometry marks as a line is drawn from the bottom of its part to the top of the first ellipse.
 */
internal fun SvgBuilder.renderCollaborationUseBand(
    items: List<UmlCollaborationUseGeometry.Item>,
    w: Float,
    h: Float,
    partRects: Map<String, Rect> = emptyMap(),
) {
    if (items.isEmpty()) return
    var y = h - UmlCollaborationUseGeometry.bandHeight(items) + UmlCollaborationUseGeometry.TOP_GAP
    val cx = w / 2f
    for (item in items) {
        val ry = UmlCollaborationUseGeometry.ELLIPSE_H / 2f
        val rx = minOf(UmlCollaborationUseGeometry.ellipseWidth(item), w - 2 * UmlCollaborationUseGeometry.SIDE_PAD) / 2f
        val part = item.linePartId?.let { partRects[it] }
        val role = item.lineRole
        if (part != null && role != null) {
            val top = part.origin.y + part.size.height
            if (top < y) {
                tag(
                    name = "line",
                    attrs =
                        mapOf(
                            "x1" to fmt2(cx),
                            "y1" to fmt2(top),
                            "x2" to fmt2(cx),
                            "y2" to fmt2(y),
                            "class" to "kuml-collaboration kuml-collaboration-use",
                            "fill" to "none",
                            "stroke-dasharray" to "4 4",
                        ),
                )
                tag(
                    name = "text",
                    attrs = mapOf("class" to "kuml-connector-label", "x" to fmt2(cx + 4f), "y" to fmt2((top + y) / 2f + 3f)),
                ) { text(role) }
            }
        }
        if (item.isRepresentation) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-keyword",
                        "x" to fmt2(cx),
                        "y" to fmt2(y + UmlCollaborationUseGeometry.REPRESENTS_LINE_H - 3f),
                        "text-anchor" to "middle",
                    ),
            ) { text("«represents»") }
            y += UmlCollaborationUseGeometry.REPRESENTS_LINE_H
        }
        tag(
            name = "ellipse",
            attrs =
                mapOf(
                    "cx" to fmt2(cx),
                    "cy" to fmt2(y + ry),
                    "rx" to fmt2(rx),
                    "ry" to fmt2(ry),
                    "class" to "kuml-collaboration kuml-collaboration-use",
                    "fill" to "none",
                    "stroke-dasharray" to "4 4",
                ),
        )
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-body", "x" to fmt2(cx), "y" to fmt2(y + ry + 4f), "text-anchor" to "middle"),
        ) { text(item.head) }
        y += UmlCollaborationUseGeometry.ELLIPSE_H
        for (line in item.textLines) {
            y += UmlCollaborationUseGeometry.TEXT_LINE_H
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-connector-label", "x" to fmt2(cx), "y" to fmt2(y - 3f), "text-anchor" to "middle"),
            ) { text(line) }
        }
        y += UmlCollaborationUseGeometry.USE_GAP
    }
}
