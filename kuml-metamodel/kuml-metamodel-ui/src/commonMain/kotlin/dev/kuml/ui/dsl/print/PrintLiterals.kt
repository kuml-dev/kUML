package dev.kuml.ui.dsl.print

import dev.kuml.ui.A11yRole
import dev.kuml.ui.Dimension
import dev.kuml.ui.FieldKind
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.A11yOverride

/** Argument `name = Type.Entry`, or `null` when [actual] equals [default]. */
internal fun <E : Enum<E>> enumArg(
    name: String,
    type: String,
    actual: E,
    default: E,
): String? = if (actual == default) null else "$name = $type.${actual.name}"

/** Argument `name = <rendered value>`, or `null` when [actual] equals [default]. */
internal fun <T> diffArg(
    name: String,
    actual: T,
    default: T,
    render: (T) -> String,
): String? = if (actual == default) null else "$name = ${render(actual)}"

/** Literal of a size: `hug`, `fill()`, `fill(2)`, `fixed(Dimension.L)` or `fixed(dp = 120)`. */
internal fun sizeLiteral(size: UiSize): String =
    when (size) {
        UiSize.Hug -> "hug"
        is UiSize.Fill -> if (size.weight == 1) "fill()" else "fill(${size.weight})"
        is UiSize.FixedToken -> "fixed(${dimensionLiteral(token = size.token)})"
        is UiSize.FixedDp -> "fixed(dp = ${size.dp})"
    }

private fun dimensionLiteral(token: Dimension): String = "Dimension.${token.name}"

/** Literal of a section layout. */
internal fun layoutLiteral(layout: SectionLayout): String =
    when (layout) {
        SectionLayout.Stack -> "SectionLayout.Stack"
        is SectionLayout.Grid -> "grid(columns = ${layout.columns})"
    }

/** Literal of a state; the error message is the one positional argument. */
internal fun stateLiteral(state: UiState): String =
    when (state) {
        UiState.Default -> "UiState.Default"
        UiState.Disabled -> "UiState.Disabled"
        UiState.Loading -> "UiState.Loading"
        is UiState.Error -> "UiState.Error(${quote(value = state.message)})"
        UiState.Focused -> "UiState.Focused"
        UiState.Selected -> "UiState.Selected"
        UiState.Empty -> "UiState.Empty"
    }

/** Literal of a field kind; `Choice` and `Toggle` only name the parameters that differ from their defaults. */
internal fun fieldKindLiteral(kind: FieldKind): String =
    when (kind) {
        FieldKind.Text -> "FieldKind.Text"
        FieldKind.Secret -> "FieldKind.Secret"
        FieldKind.Email -> "FieldKind.Email"
        FieldKind.Number -> "FieldKind.Number"
        FieldKind.Date -> "FieldKind.Date"
        FieldKind.Multiline -> "FieldKind.Multiline"
        FieldKind.Search -> "FieldKind.Search"
        is FieldKind.Choice -> choiceLiteral(kind = kind)
        is FieldKind.Toggle -> if (kind.on) "FieldKind.Toggle(on = true)" else "FieldKind.Toggle()"
    }

private fun choiceLiteral(kind: FieldKind.Choice): String {
    val parts = mutableListOf("options = ${listLiteral(items = kind.options)}")
    if (kind.selection != SelectionMode.Single) parts += "selection = SelectionMode.${kind.selection.name}"
    if (kind.selected.isNotEmpty()) parts += "selected = ${listLiteral(items = kind.selected)}"
    return "FieldKind.Choice(${parts.joinToString(separator = ", ")})"
}

private fun listLiteral(items: List<String>): String =
    if (items.isEmpty()) "emptyList()" else items.joinToString(prefix = "listOf(", postfix = ")", separator = ", ") { quote(value = it) }

/** The `a11y(...)` call of an override; only the set fields are named, in parameter order. */
internal fun a11yLiteral(override: A11yOverride): String {
    val parts = mutableListOf<String>()
    override.role?.let { parts += "role = ${roleLiteral(role = it)}" }
    override.label?.let { parts += "label = ${quote(value = it)}" }
    override.description?.let { parts += "description = ${quote(value = it)}" }
    override.focusable?.let { parts += "focusable = $it" }
    override.tabIndex?.let { parts += "tabIndex = $it" }
    override.readingOrder?.let { parts += "readingOrder = $it" }
    override.hidden?.let { parts += "hidden = $it" }
    override.liveRegion?.let { parts += "liveRegion = ${liveRegionLiteral(region = it)}" }
    return "a11y(${parts.joinToString(separator = ", ")})"
}

private fun roleLiteral(role: A11yRole): String = "A11yRole.${role.name}"

private fun liveRegionLiteral(region: LiveRegion): String = "LiveRegion.${region.name}"
