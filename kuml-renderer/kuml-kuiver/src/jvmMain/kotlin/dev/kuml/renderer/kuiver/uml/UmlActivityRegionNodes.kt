package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.theme.KumlTheme

private val REGION_COLOR = Color(0xFF666666)
private val STRUCT_COLOR = Color(0xFF555555)
private val BOLT_COLOR = Color(0xFF333333)
private val HEADER_FILL = Color(0xFFFAFAFA)

/**
 * An interruptible region (UML-0093): a dashed rounded rectangle without fill, the name wrapped at the top left. The
 * Kuiver node box already has the size of the region. Same numbers and colours as the SVG output.
 */
@Composable
internal fun UmlActivityRegionNode(
    region: UmlActivityFrameGeometry.RegionBand,
    theme: KumlTheme,
) {
    Box(
        modifier =
            Modifier.fillMaxSize().drawBehind {
                drawRoundRect(
                    color = REGION_COLOR,
                    cornerRadius = CornerRadius(UmlActivityFrameGeometry.REGION_RADIUS.dp.toPx()),
                    style =
                        Stroke(
                            width = UmlActivityFrameGeometry.REGION_STROKE.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                        ),
                )
            },
    ) {
        if (region.labelLines.isNotEmpty()) {
            val atEnd = region.labelAlign == UmlActivityFrameGeometry.HeaderAlign.END
            val placed =
                if (atEnd) {
                    Modifier.align(Alignment.TopEnd).padding(end = UmlActivityFrameGeometry.REGION_PAD.dp, top = 2.dp)
                } else {
                    Modifier.padding(start = UmlActivityFrameGeometry.REGION_PAD.dp, top = 2.dp)
                }
            Text(
                text = region.labelLines.joinToString("\n"),
                style = theme.typography.small,
                color = REGION_COLOR,
                fontStyle = FontStyle.Italic,
                textAlign = if (atEnd) TextAlign.End else TextAlign.Start,
                modifier = if (region.labelKnockout) placed.background(Color.White) else placed,
            )
        }
    }
}

internal fun structHeaderAlignment(align: UmlActivityFrameGeometry.HeaderAlign): Alignment.Horizontal =
    when (align) {
        UmlActivityFrameGeometry.HeaderAlign.CENTER -> Alignment.CenterHorizontally
        UmlActivityFrameGeometry.HeaderAlign.START -> Alignment.Start
        UmlActivityFrameGeometry.HeaderAlign.END -> Alignment.End
    }

internal fun structHeaderTextAlign(align: UmlActivityFrameGeometry.HeaderAlign): TextAlign =
    when (align) {
        UmlActivityFrameGeometry.HeaderAlign.CENTER -> TextAlign.Center
        UmlActivityFrameGeometry.HeaderAlign.START -> TextAlign.Start
        UmlActivityFrameGeometry.HeaderAlign.END -> TextAlign.End
    }

/**
 * A structured activity node drawn as a frame around its children (UML-0093): outline, a header band with
 * `<<structured>>` and the name. The body has no fill, so the children (drawn after it) stay visible.
 */
@Composable
internal fun UmlStructuredNodeFrame(
    band: UmlActivityFrameGeometry.StructuredBand,
    theme: KumlTheme,
) {
    val shape = RoundedCornerShape(UmlActivityFrameGeometry.STRUCT_RADIUS.dp)
    Box(modifier = Modifier.fillMaxSize().border(width = UmlActivityFrameGeometry.STRUCT_STROKE.dp, color = STRUCT_COLOR, shape = shape)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(band.headerHeight.dp)
                    .background(
                        HEADER_FILL,
                        RoundedCornerShape(
                            topStart = UmlActivityFrameGeometry.STRUCT_RADIUS.dp,
                            topEnd = UmlActivityFrameGeometry.STRUCT_RADIUS.dp,
                        ),
                    ),
            horizontalAlignment = structHeaderAlignment(band.labelAlign),
        ) {
            // UML-0094: the text steps aside where an edge crosses the centre; in an emergency each line gets its own box.
            val textBlock =
                if (band.labelAlign == UmlActivityFrameGeometry.HeaderAlign.CENTER) {
                    Modifier
                } else {
                    Modifier.padding(horizontal = UmlActivityFrameGeometry.STRUCT_LABEL_INSET.dp)
                }
            val lineRects = if (band.labelKnockout) UmlActivityFrameGeometry.structLabelLineRects(band) else emptyList()

            fun lineBox(i: Int): Modifier =
                lineRects.getOrNull(i)?.let { Modifier.width(it.size.width.dp).background(HEADER_FILL) } ?: Modifier

            Column(modifier = textBlock, horizontalAlignment = structHeaderAlignment(band.labelAlign)) {
                Text(
                    modifier = lineBox(0),
                    text = band.keyword,
                    style = theme.typography.small,
                    color = theme.colors.foreground,
                    textAlign = structHeaderTextAlign(band.labelAlign),
                )
                Text(
                    modifier = lineBox(1),
                    text = band.name,
                    style = theme.typography.title,
                    color = theme.colors.foreground,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = structHeaderTextAlign(band.labelAlign),
                )
            }
        }
        band.control?.let { UmlStructuredControlOverlay(band = band, details = it, theme = theme) }
    }
}

/**
 * Wave D7: the section dividers, section labels and sequence badges of a conditional, loop or sequence node. The details are in
 * diagram coordinates; the node box starts at the band origin. Dividers are solid hairlines (no dash).
 */
@Composable
private fun UmlStructuredControlOverlay(
    band: UmlActivityFrameGeometry.StructuredBand,
    details: UmlActivityFrameGeometry.ControlDetails,
    theme: KumlTheme,
) {
    val ox = band.rect.origin.x
    val oy = band.rect.origin.y
    Canvas(modifier = Modifier.fillMaxSize()) {
        for (line in details.lines) {
            drawLine(
                color = CONTROL_COLOR,
                start = Offset((line.from.x - ox).dp.toPx(), (line.from.y - oy).dp.toPx()),
                end = Offset((line.to.x - ox).dp.toPx(), (line.to.y - oy).dp.toPx()),
                strokeWidth = line.strokeWidth.dp.toPx(),
            )
        }
        for (badge in details.badges) {
            val r = UmlActivityFrameGeometry.CONTROL_BADGE_RADIUS.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = r,
                center = Offset((badge.center.x - ox).dp.toPx(), (badge.center.y - oy).dp.toPx()),
            )
            drawCircle(
                color = CONTROL_COLOR,
                radius = r,
                center = Offset((badge.center.x - ox).dp.toPx(), (badge.center.y - oy).dp.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
    for (label in details.labels) {
        Text(
            modifier = Modifier.offset(x = (label.origin.x - ox).dp, y = (label.origin.y - oy - CONTROL_LABEL_ASCENT).dp),
            text = label.text,
            style = theme.typography.small,
            color = CONTROL_COLOR,
            fontStyle = FontStyle.Italic,
        )
    }
    for (badge in details.badges) {
        val r = UmlActivityFrameGeometry.CONTROL_BADGE_RADIUS
        Text(
            modifier = Modifier.offset(x = (badge.center.x - ox - r).dp, y = (badge.center.y - oy - r).dp).width((2 * r).dp),
            text = badge.ordinal.toString(),
            style = theme.typography.small,
            color = CONTROL_COLOR,
            textAlign = TextAlign.Center,
        )
    }
}

/** Text and line colour of the control details; #555555 on white has a contrast of 7.46 (the SVG renderer uses the same). */
private val CONTROL_COLOR = Color(0xFF555555)

/** Distance from the top of a text box to its baseline, in dp, for the small label font. */
private const val CONTROL_LABEL_ASCENT = 10f

/** The lightning bolt of an interrupting edge (UML-0093); never rotated. The node box has the size of the bolt. */
@Composable
internal fun UmlInterruptBoltNode() {
    val pts = UmlActivityFrameGeometry.boltPoints()
    Canvas(modifier = Modifier.fillMaxSize()) {
        val path = Path()
        pts.forEachIndexed { i, p ->
            val o = Offset(p.x.dp.toPx(), p.y.dp.toPx())
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        path.close()
        drawPath(path = path, color = BOLT_COLOR)
        drawPath(path = path, color = Color.White, style = Stroke(width = 1.dp.toPx()))
    }
}
