package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.theme.KumlTheme

/**
 * Renders an activity frame (UML-0081): a rounded rectangle without fill, the activity name at the top left and,
 * below it, the parameters that have no node (`plan.extraLine`). The Kuiver node box already has the size of the frame.
 */
@Composable
internal fun UmlActivityFrameNode(
    plan: UmlActivityFrameGeometry.Plan,
    theme: KumlTheme,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .border(
                    width = theme.borders.regular,
                    color = theme.colors.border,
                    shape = RoundedCornerShape(UmlActivityFrameGeometry.FRAME_CORNER_RADIUS.dp),
                ),
    ) {
        Column(modifier = Modifier.padding(start = 8.dp, top = 4.dp, end = 8.dp)) {
            Text(
                text = plan.activity.name,
                style = theme.typography.title,
                color = theme.colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            plan.extraLine?.let { line ->
                Text(
                    text = line,
                    style = theme.typography.small,
                    color = theme.colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            plan.variablesLine?.let { line ->
                Text(
                    text = line,
                    style = theme.typography.small,
                    color = theme.colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
