package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.layout.bridge.uml.UmlLinkActionGeometry
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.layout.bridge.uml.UmlStructuralFeatureActionGeometry
import dev.kuml.layout.bridge.uml.UmlVariableActionGeometry
import dev.kuml.renderer.kuiver.KuiverActivityNodes
import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlPin

/**
 * Renders an activity node other than a parameter node (UML-0087): an action (rounded rectangle with the name and its
 * pins), an object node (rectangle), the initial, activity final and flow final nodes, the decision/merge diamond and
 * the fork/join bar. The sizes equal the SVG renderer's (dp equals the layout pixel). Decision and merge diamonds carry
 * no label and no stereotypes are drawn, as in SVG. [description] is the accessibility text.
 */
@Composable
internal fun UmlActivityNodeContent(
    element: UmlActivityNode,
    description: String,
    theme: KumlTheme,
    displayName: String = element.name,
    partitionLine: String? = null,
) {
    val shape = KuiverActivityNodes.shapeOf(element.kind)
    val base = Modifier.fillMaxSize().semantics { contentDescription = description }
    when (shape) {
        Shape.ACTION ->
            ActionNode(element = element, title = element.name, partitionLine = partitionLine, theme = theme, modifier = base)
        Shape.SIMPLE_ACTION ->
            ActionNode(
                element = element,
                title = displayName,
                partitionLine = partitionLine,
                theme = theme,
                modifier = base,
                keyword = UmlSimpleActionGeometry.keyword(element.kind),
                bodyLines =
                    UmlSimpleActionGeometry.titleLines(node = element, activitiesById = emptyMap()).drop(1) +
                        listOfNotNull(UmlSimpleActionGeometry.flagLine(element)),
            )
        Shape.VARIABLE_ACTION ->
            ActionNode(
                element = element,
                title = displayName,
                partitionLine = partitionLine,
                theme = theme,
                modifier = base,
                keyword = UmlVariableActionGeometry.keyword(element.kind),
                bodyLines = UmlVariableActionGeometry.titleLines(node = element, activitiesById = emptyMap()).drop(1),
            )
        Shape.STRUCTURAL_FEATURE_ACTION ->
            ActionNode(
                element = element,
                title = UmlStructuralFeatureActionGeometry.titleLines(node = element).first(),
                partitionLine = partitionLine,
                theme = theme,
                modifier = base,
                keyword = UmlStructuralFeatureActionGeometry.keyword(element.kind),
                bodyLines = UmlStructuralFeatureActionGeometry.titleLines(node = element).drop(1),
            )
        Shape.LINK_ACTION ->
            ActionNode(
                element = element,
                title = UmlLinkActionGeometry.titleLines(node = element).first(),
                partitionLine = partitionLine,
                theme = theme,
                modifier = base,
                keyword = UmlLinkActionGeometry.keyword(element.kind),
                bodyLines = UmlLinkActionGeometry.titleLines(node = element).drop(1),
            )
        Shape.CALL_BEHAVIOR ->
            ActionNode(
                element = element,
                title = displayName,
                partitionLine = partitionLine,
                theme = theme,
                modifier = base,
                rake = true,
            )
        Shape.OBJECT ->
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    base
                        .background(theme.colors.background, RectangleShape)
                        .border(width = theme.borders.thin, color = theme.colors.border, shape = RectangleShape)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                TitleBlock(title = element.name, partitionLine = partitionLine, theme = theme)
            }
        Shape.DATA_STORE ->
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    base
                        .background(theme.colors.background, RectangleShape)
                        .border(width = theme.borders.thin, color = theme.colors.border, shape = RectangleShape)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = dev.kuml.layout.bridge.uml.UmlDataStoreGeometry.STEREOTYPE,
                        style = theme.typography.stereotype.copy(fontSize = 12.sp),
                        color = theme.colors.foreground,
                        maxLines = 1,
                    )
                    TitleBlock(title = element.name, partitionLine = partitionLine, theme = theme)
                }
            }
        Shape.SEND_SIGNAL, Shape.ACCEPT_EVENT, Shape.ACCEPT_TIME_EVENT ->
            EventActionNode(element = element, displayName = displayName, shape = shape, theme = theme, modifier = base)
        null -> Box(modifier = base)
        else -> Canvas(modifier = base) { drawSymbol(shape = shape, theme = theme) }
    }
}

/** The name of a node; with a [partitionLine] the line stands above it in the style of a stereotype line. */
@Composable
private fun TitleBlock(
    title: String,
    partitionLine: String?,
    theme: KumlTheme,
) {
    if (partitionLine == null) {
        NodeTitle(text = title, theme = theme)
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = partitionLine,
                style = theme.typography.stereotype.copy(fontSize = 12.sp),
                color = theme.colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            NodeTitle(text = title, theme = theme)
        }
    }
}

@Composable
private fun NodeTitle(
    text: String,
    theme: KumlTheme,
) {
    Text(
        text = text,
        style = theme.typography.title,
        color = theme.colors.foreground,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun DrawScope.drawSymbol(
    shape: Shape,
    theme: KumlTheme,
) {
    val w = size.width
    val h = size.height
    if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) return
    val fill = theme.colors.foreground
    val line = theme.colors.border
    val stroke = theme.borders.regular.toPx()
    val centre = Offset(w / 2f, h / 2f)
    when (shape) {
        Shape.INITIAL -> drawCircle(color = fill, radius = KuiverActivityNodes.INITIAL_R.dp.toPx(), center = centre)
        Shape.ACTIVITY_FINAL -> {
            drawCircle(color = line, radius = KuiverActivityNodes.FINAL_RING_R.dp.toPx(), center = centre, style = Stroke(width = stroke))
            drawCircle(color = fill, radius = KuiverActivityNodes.FINAL_CORE_R.dp.toPx(), center = centre)
        }
        Shape.FLOW_FINAL -> {
            drawCircle(color = line, radius = KuiverActivityNodes.FLOW_FINAL_R.dp.toPx(), center = centre, style = Stroke(width = stroke))
            val d = KuiverActivityNodes.FLOW_FINAL_X.dp.toPx()
            drawLine(
                color = line,
                start = Offset(centre.x - d, centre.y - d),
                end = Offset(centre.x + d, centre.y + d),
                strokeWidth = stroke,
            )
            drawLine(
                color = line,
                start = Offset(centre.x - d, centre.y + d),
                end = Offset(centre.x + d, centre.y - d),
                strokeWidth = stroke,
            )
        }
        Shape.DIAMOND -> {
            val path =
                Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w, h / 2f)
                    lineTo(w / 2f, h)
                    lineTo(0f, h / 2f)
                    close()
                }
            drawPath(path = path, color = theme.colors.background)
            drawPath(path = path, color = line, style = Stroke(width = stroke))
        }
        Shape.BAR -> {
            // UML-0092: a bar taller than wide stands across a horizontal flow.
            val upright = h > w
            val t =
                KuiverActivityNodes.BAR_THICKNESS.dp
                    .toPx()
                    .coerceAtMost(if (upright) w else h)
            if (upright) {
                drawRect(color = fill, topLeft = Offset((w - t) / 2f, 0f), size = Size(t, h))
            } else {
                drawRect(color = fill, topLeft = Offset(0f, (h - t) / 2f), size = Size(w, t))
            }
        }
        Shape.ACTION,
        Shape.SIMPLE_ACTION,
        Shape.VARIABLE_ACTION,
        Shape.STRUCTURAL_FEATURE_ACTION,
        Shape.LINK_ACTION,
        Shape.CALL_BEHAVIOR,
        Shape.OBJECT,
        Shape.DATA_STORE,
        Shape.SEND_SIGNAL,
        Shape.ACCEPT_EVENT,
        Shape.ACCEPT_TIME_EVENT,
        -> Unit
    }
}

@Composable
private fun ActionNode(
    element: UmlActivityNode,
    title: String,
    partitionLine: String?,
    theme: KumlTheme,
    modifier: Modifier,
    rake: Boolean = false,
    keyword: String? = null,
    bodyLines: List<String> = emptyList(),
) {
    val corner = RoundedCornerShape(KuiverActivityNodes.ACTION_CORNER.dp)
    BoxWithConstraints(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(theme.colors.background, corner)
                    .border(width = theme.borders.thin, color = theme.colors.border, shape = corner)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            if (keyword == null) {
                TitleBlock(title = title, partitionLine = partitionLine, theme = theme)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = keyword,
                        style = theme.typography.stereotype.copy(fontSize = 12.sp),
                        color = theme.colors.foreground,
                        maxLines = 1,
                    )
                    TitleBlock(title = title, partitionLine = partitionLine, theme = theme)
                    for (line in bodyLines) {
                        Text(text = line, style = theme.typography.body, color = theme.colors.foreground, maxLines = 1)
                    }
                }
            }
        }
        val w = maxWidth.value
        val h = maxHeight.value
        if (rake) {
            // UML-0083: the rake from the shared geometry; dp equals the layout pixel. Not covered by a UI test, the segments are.
            val segments = UmlCallBehaviorGeometry.rakeSegments(w = w, h = h)
            if (segments.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for ((a, b) in segments) {
                        drawLine(
                            color = theme.colors.border,
                            start = Offset(a.x.dp.toPx(), a.y.dp.toPx()),
                            end = Offset(b.x.dp.toPx(), b.y.dp.toPx()),
                            strokeWidth = theme.borders.thin.toPx(),
                        )
                    }
                }
            }
        }
        val placed =
            KuiverActivityNodes.pinCentres(
                pins = element.pins,
                w = w,
                h = h,
                bottomReserve = if (rake) UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE else 0f,
            )
        if (placed.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val side = UmlPin.SIZE.dp.toPx()
                val half = UmlPin.SIZE / 2f
                for (p in placed) {
                    val cx =
                        p.centre.x.dp
                            .toPx()
                    val cy =
                        p.centre.y.dp
                            .toPx()
                    drawRect(color = theme.colors.background, topLeft = Offset(cx - side / 2f, cy - side / 2f), size = Size(side, side))
                    drawRect(
                        color = theme.colors.border,
                        topLeft = Offset(cx - side / 2f, cy - side / 2f),
                        size = Size(side, side),
                        style = Stroke(width = theme.borders.thin.toPx()),
                    )
                    if (p.pin.isException && !p.isInput) {
                        val tx = (p.centre.x - (half + KuiverActivityNodes.PIN_LABEL_GAP) - 3f).dp.toPx()
                        val a = KuiverActivityNodes.EXCEPTION_TRIANGLE_HALF.dp.toPx()
                        val tri =
                            Path().apply {
                                moveTo(tx - a, cy + a)
                                lineTo(tx + a, cy + a)
                                lineTo(tx, cy - a)
                                close()
                            }
                        drawPath(path = tri, color = theme.colors.foreground)
                    }
                }
            }
            for (p in placed) {
                PinLabel(placed = p, boxWidth = w, theme = theme)
            }
        }
    }
}

@Composable
private fun PinLabel(
    placed: KuiverActivityNodes.PlacedPin,
    boxWidth: Float,
    theme: KumlTheme,
) {
    val inner = UmlPin.SIZE / 2f + KuiverActivityNodes.PIN_LABEL_GAP
    val rowHeight = 16f
    val top = (placed.centre.y - rowHeight / 2f).dp
    if (placed.isInput) {
        val labelX = placed.centre.x + inner
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.offset(x = labelX.dp, y = top).width((boxWidth - labelX).coerceAtLeast(0f).dp).height(rowHeight.dp),
        ) {
            PinText(text = placed.pin.displayLabel(), align = TextAlign.Start, theme = theme)
        }
    } else {
        val labelEnd = placed.centre.x - inner - if (placed.pin.isException) KuiverActivityNodes.PIN_EXCEPTION_ROOM else 0f
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.offset(x = 0.dp, y = top).width(labelEnd.coerceAtLeast(0f).dp).height(rowHeight.dp),
        ) {
            PinText(text = placed.pin.displayLabel(), align = TextAlign.End, theme = theme)
        }
    }
}

@Composable
private fun PinText(
    text: String,
    align: TextAlign,
    theme: KumlTheme,
) {
    Text(
        text = text,
        style = theme.typography.small,
        color = theme.colors.foreground,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Wave 79: a send signal action (convex pentagon), an accept event action (notch on the left) or an accept time event
 * action (hourglass with the label below), with the geometry the SVG renderer uses ([UmlEventActionGeometry]).
 */
@Composable
private fun EventActionNode(
    element: UmlActivityNode,
    displayName: String,
    shape: Shape,
    theme: KumlTheme,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val w = maxWidth.value
        val h = maxHeight.value
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = if (w > 0f) size.width / w else 1f
            val stroke = theme.borders.regular.toPx()

            fun outline(points: List<dev.kuml.layout.Point>) {
                if (points.isEmpty()) return
                val path =
                    Path().apply {
                        moveTo(points.first().x * scale, points.first().y * scale)
                        for (p in points.drop(1)) lineTo(p.x * scale, p.y * scale)
                        close()
                    }
                drawPath(path = path, color = theme.colors.background)
                drawPath(path = path, color = theme.colors.border, style = Stroke(width = stroke))
            }
            if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) return@Canvas
            if (shape == Shape.ACCEPT_TIME_EVENT) {
                val (upper, lower) = UmlEventActionGeometry.hourglass(w)
                outline(upper)
                outline(lower)
            } else {
                outline(UmlEventActionGeometry.signalOutline(w = w, h = h, send = shape == Shape.SEND_SIGNAL))
            }
        }
        if (shape == Shape.ACCEPT_TIME_EVENT) {
            Text(
                text = UmlEventActionGeometry.timeLines(element).joinToString("\n"),
                style = theme.typography.body.copy(fontSize = UmlEventActionGeometry.TIME_FONT.sp),
                color = theme.colors.foreground,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .offset(y = (UmlEventActionGeometry.HOURGLASS_H + UmlEventActionGeometry.TIME_LABEL_GAP).dp)
                        .width(maxWidth),
            )
        } else {
            val send = shape == Shape.SEND_SIGNAL
            val n = minOf(UmlEventActionGeometry.NOTCH, w / 3f)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(start = (if (send) 4f else n + 4f).dp, end = (if (send) n + 4f else 4f).dp),
            ) {
                val lines = UmlEventActionGeometry.signalLines(node = element, displayName = displayName)
                val nameCount = UmlEventActionGeometry.nameLineCount(displayName)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = lines.take(nameCount).joinToString(" "),
                        style = theme.typography.title,
                        color = theme.colors.foreground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (lines.size > nameCount) {
                        Text(
                            text = lines.drop(nameCount).joinToString(" "),
                            style = theme.typography.body,
                            color = theme.colors.foreground,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
