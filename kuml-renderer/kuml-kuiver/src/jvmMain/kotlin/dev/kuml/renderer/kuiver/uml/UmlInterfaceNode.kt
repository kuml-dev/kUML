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
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation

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
    inherited: UmlInheritedMembers? = null,
    operationDetails: (UmlOperation) -> List<String> = { emptyList() },
) {
    val inheritedAttributes = inheritedAttributeTexts(inherited = inherited, id = element.id, showVisibility = showVisibility)
    val inheritedOperations = inheritedOperationTexts(inherited = inherited, id = element.id, showVisibility = showVisibility)
    val hasAttributes = element.attributes.isNotEmpty() || inheritedAttributes.isNotEmpty()
    val hasOperations = element.operations.isNotEmpty() || inheritedOperations.isNotEmpty()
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

        if (hasAttributes || hasOperations) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        element.attributes.forEach { attr ->
            Text(
                text = attr.format(showVisibility = showVisibility),
                style = theme.typography.body,
                color = theme.colors.foreground,
            )
        }

        inheritedAttributes.forEach { line ->
            Text(text = line, style = theme.typography.body, color = theme.colors.foreground)
        }

        if (hasAttributes && hasOperations) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        element.operations.forEach { op ->
            Text(
                text = op.format(showVisibility = showVisibility),
                style = theme.typography.body,
                color = theme.colors.foreground,
            )
            OperationDetailTexts(lines = operationDetails(op), theme = theme)
        }
        inheritedOperations.forEach { line ->
            Text(text = line, style = theme.typography.body, color = theme.colors.foreground)
        }
    }
}
