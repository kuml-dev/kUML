package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlInterface

/**
 * Renders a [UmlInterface] as a three-section rectangle with a `«interface»` stereotype header.
 *
 * @param element the UML interface to render
 * @param theme active visual theme
 */
@Composable
internal fun UmlInterfaceNode(
    element: UmlInterface,
    theme: KumlTheme,
    showVisibility: Boolean = true,
) {
    Column(
        modifier =
            Modifier
                .border(theme.borders.regular, theme.colors.border)
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = "«interface»",
            style = theme.typography.stereotype.copy(fontSize = 12.sp),
            color = theme.colors.foreground,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = element.name,
            style = theme.typography.title,
            color = theme.colors.foreground,
            modifier = Modifier.fillMaxWidth(),
        )

        if (element.attributes.isNotEmpty() || element.operations.isNotEmpty()) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        element.attributes.forEach { attr ->
            Text(
                text = attr.format(showVisibility = showVisibility),
                style = theme.typography.body,
                color = theme.colors.foreground,
            )
        }

        if (element.attributes.isNotEmpty() && element.operations.isNotEmpty()) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        element.operations.forEach { op ->
            Text(
                text = op.format(showVisibility = showVisibility),
                style = theme.typography.body,
                color = theme.colors.foreground,
            )
        }
    }
}
