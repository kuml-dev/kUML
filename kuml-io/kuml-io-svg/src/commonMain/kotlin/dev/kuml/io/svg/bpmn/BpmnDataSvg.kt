package dev.kuml.io.svg.bpmn

import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataStore
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import dev.kuml.renderer.theme.core.KumlTheme

/**
 * Rendert ein [BpmnDataObject] als Dokumenten-Symbol mit geknickter oberer rechter Ecke.
 *
 * Bei Collection-DataObjects werden drei vertikale Striche am unteren Rand ergänzt.
 * Das optionale Label erscheint unterhalb des Symbols; hat die Verfeinerung ein Label-Rechteck geplant, zeichnet der
 * Renderer das Label dort (über den Kanten).
 *
 * V3.1.3 — BPMN Process SVG-Renderer
 */
internal fun renderBpmnDataObject(
    data: BpmnDataObject,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    // The layout box holds the label below the shape.
    val h = minOf(layout.bounds.size.height, BpmnLayoutBridge.BPMN_DATA_OBJECT_SHAPE_H)
    val foldSize = 10f

    val nodeFill = theme.colors.effectiveNodeFill.toHex()
    val borderColor = theme.colors.border.toHex()
    val textColor = theme.colors.foreground.toHex()
    val fontFamily = theme.typography.body.family

    builder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr(data.id))) {
        // Dokumenten-Pfad mit geknickter oberer rechter Ecke
        rawXml(
            """<path d="M${fmtF(x)},${fmtF(y)} L${fmtF(x + w - foldSize)},${fmtF(y)} """ +
                """L${fmtF(x + w)},${fmtF(y + foldSize)} L${fmtF(x + w)},${fmtF(y + h)} """ +
                """L${fmtF(x)},${fmtF(y + h)} Z" fill="$nodeFill" stroke="$borderColor" stroke-width="1.5"/>""",
        )
        // Fold-Dreieck: die überstehende Ecke
        rawXml(
            """<polyline points="${fmtF(x + w - foldSize)},${fmtF(y)} """ +
                """${fmtF(x + w - foldSize)},${fmtF(y + foldSize)} """ +
                """${fmtF(x + w)},${fmtF(y + foldSize)}" fill="none" stroke="$borderColor" stroke-width="1"/>""",
        )

        if (data.collection) {
            // Collection: drei vertikale Striche am unteren Rand
            val cx = x + w / 2f
            val my = y + h - 8f
            listOf(-3f, 0f, 3f).forEach { dx ->
                rawXml(
                    """<line x1="${fmtF(cx + dx)}" y1="${fmtF(my)}" """ +
                        """x2="${fmtF(cx + dx)}" y2="${fmtF(my + 6f)}" """ +
                        """stroke="$borderColor" stroke-width="1"/>""",
                )
            }
        }

        // Label unterhalb des DataObjects
        val label = data.name
        if (!label.isNullOrBlank() && BpmnLayoutRefinement.NODE_LABEL_KEY !in layout.labels) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "x" to fmtF(x + w / 2f),
                        "y" to fmtF(y + h + 12f),
                        "text-anchor" to "middle",
                        "font-family" to fontFamily,
                        "font-size" to "10",
                        "fill" to textColor,
                    ),
            ) { text(label) }
        }
    }
}

/** Lid ellipse half height and the offsets of the three lid arcs from the top of a data store. */
private const val STORE_LID_HALF_H = 7f
private val STORE_LID_ARCS = listOf(7f, 11f, 15f)

/**
 * Rendert einen [BpmnDataStore] als Zylinder mit drei Deckelbögen. Das Label steht wie beim DataObject unterhalb der
 * Form, sofern die Verfeinerung keins geplant hat.
 */
internal fun renderBpmnDataStore(
    store: BpmnDataStore,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = minOf(layout.bounds.size.height, BpmnLayoutBridge.BPMN_DATA_STORE_SHAPE_H)
    val rx = fmtF(w / 2f)
    val ry = fmtF(STORE_LID_HALF_H)
    val right = fmtF(x + w)
    val top = fmtF(y + STORE_LID_HALF_H)
    val bottom = fmtF(y + h - STORE_LID_HALF_H)

    val nodeFill = theme.colors.effectiveNodeFill.toHex()
    val borderColor = theme.colors.border.toHex()

    builder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr(store.id))) {
        rawXml(
            """<path d="M${fmtF(x)},$top A$rx,$ry 0 0 1 $right,$top L$right,$bottom """ +
                """A$rx,$ry 0 0 1 ${fmtF(x)},$bottom Z" fill="$nodeFill" stroke="$borderColor" stroke-width="1.5"/>""",
        )
        for (offset in STORE_LID_ARCS) {
            val arcY = fmtF(y + offset)
            rawXml(
                """<path d="M${fmtF(x)},$arcY A$rx,$ry 0 0 0 $right,$arcY" """ +
                    """fill="none" stroke="$borderColor" stroke-width="1"/>""",
            )
        }
        val label = store.name
        if (!label.isNullOrBlank() && BpmnLayoutRefinement.NODE_LABEL_KEY !in layout.labels) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "x" to fmtF(x + w / 2f),
                        "y" to fmtF(y + h + 12f),
                        "text-anchor" to "middle",
                        "font-family" to theme.typography.body.family,
                        "font-size" to "10",
                        "fill" to theme.colors.foreground.toHex(),
                    ),
            ) { text(label) }
        }
    }
}

private fun fmtF(v: Float): String = fmt2(v)
