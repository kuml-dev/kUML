package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.theme.KumlTheme

/**
 * Renders a swimlane of an activity partition (UML-0091): an outline, a neutral header band of the lane's header height
 * and the lane name centred in it, wrapped to the lane width and never shortened (at most six lines). The Kuiver node
 * box already has the size of the lane.
 */
@Composable
internal fun UmlActivityLaneNode(
    lane: UmlActivityFrameGeometry.LaneBand,
    theme: KumlTheme,
) {
    val lines = UmlActivityFrameGeometry.laneTitleLines(title = lane.title, laneWidthPx = lane.rect.size.width)
    Box(modifier = Modifier.fillMaxSize().border(width = theme.borders.thin, color = theme.colors.border)) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(lane.headerHeight.dp)
                    .background(theme.colors.border.copy(alpha = 0.06f)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                text = lines.joinToString("\n"),
                style = theme.typography.title,
                color = theme.colors.foreground,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
