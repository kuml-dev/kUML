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
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.displayLine
import dev.kuml.uml.inheritedLine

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

        if (hasAttributes || hasOperations) {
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

        inheritedAttributes.forEach { line ->
            Text(text = line, style = theme.typography.body, color = theme.colors.foreground)
        }

        if (hasAttributes && hasOperations) {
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
            OperationDetailTexts(lines = operationDetails(op), theme = theme)
        }
        inheritedOperations.forEach { line ->
            Text(text = line, style = theme.typography.body, color = theme.colors.foreground)
        }
    }
}

/** UML-0050: the `{parameterSets: …}` / `{method: …}` lines under an operation, indented and muted. */
@Composable
internal fun OperationDetailTexts(
    lines: List<String>,
    theme: KumlTheme,
) {
    lines.forEach { line ->
        Text(
            text = line,
            style = theme.typography.small,
            color = theme.colors.muted,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

// ── Formatting helpers ────────────────────────────────────────────────────────

internal fun UmlProperty.format(showVisibility: Boolean = true): String = displayLine(showVisibility = showVisibility)

internal fun UmlOperation.format(showVisibility: Boolean = true): String = displayLine(showVisibility = showVisibility)

/** UML-0016: the `^` lines of the inherited attributes of [id]; empty when [inherited] is `null` (switch off). */
internal fun inheritedAttributeTexts(
    inherited: UmlInheritedMembers?,
    id: String,
    showVisibility: Boolean,
): List<String> = inherited?.attributesOf(id).orEmpty().map { inheritedLine(it.property.format(showVisibility = showVisibility)) }

/** UML-0016: the `^` lines of the inherited operations of [id]; empty when [inherited] is `null` (switch off). */
internal fun inheritedOperationTexts(
    inherited: UmlInheritedMembers?,
    id: String,
    showVisibility: Boolean,
): List<String> = inherited?.operationsOf(id).orEmpty().map { inheritedLine(it.operation.format(showVisibility = showVisibility)) }
