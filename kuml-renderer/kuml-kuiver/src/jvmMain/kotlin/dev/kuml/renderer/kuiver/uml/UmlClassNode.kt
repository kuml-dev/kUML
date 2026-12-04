package dev.kuml.renderer.kuiver.uml

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.displayLine

/**
 * Renders a [UmlClass] as a three-section rectangle:
 * - Top: class name (bold), italic when the class is abstract (UML 2.5)
 * - Middle: attributes list (`name: Type`)
 * - Bottom: operations list (`name(…): ReturnType`)
 *
 * @param element the UML class to render
 * @param theme active visual theme
 */
@Composable
internal fun UmlClassNode(
    element: UmlClass,
    theme: KumlTheme,
    showVisibility: Boolean = true,
) {
    Column(
        modifier =
            Modifier
                .border(theme.borders.regular, theme.colors.border)
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        // Header — name, italicized when the class is abstract (UML 2.5)
        Text(
            text = element.name,
            style =
                if (element.isAbstract) {
                    theme.typography.title.copy(fontStyle = FontStyle.Italic)
                } else {
                    theme.typography.title
                },
            color = theme.colors.foreground,
            modifier = Modifier.fillMaxWidth(),
        )

        if (element.attributes.isNotEmpty() || element.operations.isNotEmpty()) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        // Attributes section
        element.attributes.forEach { attr ->
            Text(
                text = attr.format(showVisibility = showVisibility),
                style =
                    if (attr.isStatic) {
                        theme.typography.body.copy(textDecoration = TextDecoration.Underline)
                    } else {
                        theme.typography.body
                    },
                color = theme.colors.foreground,
            )
        }

        if (element.attributes.isNotEmpty() && element.operations.isNotEmpty()) {
            HorizontalDivider(color = theme.colors.border, thickness = theme.borders.thin)
        }

        // Operations section
        element.operations.forEach { op ->
            Text(
                text = op.format(showVisibility = showVisibility),
                style =
                    if (op.isStatic) {
                        theme.typography.body.copy(textDecoration = TextDecoration.Underline)
                    } else {
                        theme.typography.body
                    },
                color = theme.colors.foreground,
            )
        }
    }
}

// ── Formatting helpers ────────────────────────────────────────────────────────

internal fun UmlProperty.format(showVisibility: Boolean = true): String = displayLine(showVisibility = showVisibility)

internal fun UmlOperation.format(showVisibility: Boolean = true): String = displayLine(showVisibility = showVisibility)
