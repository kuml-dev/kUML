package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlActivityNode

/**
 * Renders an activity parameter node (UML-0081): a sharp-cornered rectangle with the parameter name, drawn on the
 * frame edge by the layout. [description] is the accessibility text (`input parameter x`, `output parameter x`).
 */
@Composable
internal fun UmlActivityParameterNode(
    element: UmlActivityNode,
    description: String,
    theme: KumlTheme,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .background(theme.colors.background, RectangleShape)
                .border(width = theme.borders.thin, color = theme.colors.border, shape = RectangleShape)
                .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(
            text = element.name,
            style = theme.typography.body,
            color = theme.colors.foreground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
