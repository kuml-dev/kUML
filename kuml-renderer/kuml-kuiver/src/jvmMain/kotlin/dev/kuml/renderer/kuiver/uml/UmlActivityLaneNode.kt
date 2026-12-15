package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.theme.KumlTheme

/**
 * Renders a swimlane of an activity partition (UML-0091): an outline, a neutral header band of the lane's header height
 * and the lane name centred in it, wrapped to the lane width and never shortened (at most six lines). The Kuiver node
 * box already has the size of the lane. A row (UML-0092) has the header strip at its left side, with the name turned by
 * 90 degrees and wrapped to the row height.
 */
@Composable
internal fun UmlActivityLaneNode(
    lane: UmlActivityFrameGeometry.LaneBand,
    theme: KumlTheme,
) {
    val row = lane.orientation == UmlActivityFrameGeometry.LaneOrientation.ROW
    val along = if (row) lane.rect.size.height else lane.rect.size.width
    val lines = UmlActivityFrameGeometry.laneTitleLines(title = lane.title, laneWidthPx = along)
    val header = if (row) Modifier.fillMaxHeight().width(lane.headerHeight.dp) else Modifier.fillMaxWidth().height(lane.headerHeight.dp)
    Box(modifier = Modifier.fillMaxSize().border(width = theme.borders.thin, color = theme.colors.border)) {
        Box(
            modifier = header.background(theme.colors.border.copy(alpha = 0.06f)),
            contentAlignment = if (row) Alignment.CenterStart else Alignment.TopCenter,
        ) {
            Text(
                text = lines.joinToString("\n"),
                style = theme.typography.title,
                color = theme.colors.foreground,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 6,
                modifier =
                    (if (row) Modifier.rotatedCounterClockwise() else Modifier)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** Lays the content out with width and height swapped and turns it by 90 degrees, so it reads from bottom to top. */
private fun Modifier.rotatedCounterClockwise(): Modifier =
    layout { measurable, constraints ->
        val placeable =
            measurable.measure(
                Constraints(
                    minWidth = constraints.minHeight,
                    maxWidth = constraints.maxHeight,
                    minHeight = constraints.minWidth,
                    maxHeight = constraints.maxWidth,
                ),
            )
        layout(placeable.height, placeable.width) {
            val shift = (placeable.width - placeable.height) / 2
            placeable.placeWithLayer(x = -shift, y = shift) { rotationZ = -90f }
        }
    }
