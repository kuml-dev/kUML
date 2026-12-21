package dev.kuml.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Layout of a section. `Grid(columns)` with `columns < 1` is constructible on purpose: the rule
 * belongs to the validator (UI-VOC-006), so loaded models stay checkable.
 */
@Serializable
sealed interface SectionLayout {
    /** Children stacked. */
    @Serializable
    @SerialName("stack")
    data object Stack : SectionLayout

    /** Children in a grid with [columns] columns. */
    @Serializable
    @SerialName("grid")
    data class Grid(
        val columns: Int,
    ) : SectionLayout
}

/** Kind of an input field. */
@Serializable
sealed interface FieldKind {
    /** Single-line text. */
    @Serializable
    @SerialName("text")
    data object Text : FieldKind

    /** Secret text (password). */
    @Serializable
    @SerialName("secret")
    data object Secret : FieldKind

    /** E-mail address. */
    @Serializable
    @SerialName("email")
    data object Email : FieldKind

    /** Number. */
    @Serializable
    @SerialName("number")
    data object Number : FieldKind

    /** Date. */
    @Serializable
    @SerialName("date")
    data object Date : FieldKind

    /** Multi-line text. */
    @Serializable
    @SerialName("multiline")
    data object Multiline : FieldKind

    /** Search input. */
    @Serializable
    @SerialName("search")
    data object Search : FieldKind

    /** Choice among [options]. */
    @Serializable
    @SerialName("choice")
    data class Choice(
        val options: List<String>,
        val selection: SelectionMode = SelectionMode.Single,
        val selected: List<String> = emptyList(),
    ) : FieldKind

    /** On/off toggle; carries [on] instead of a text value. */
    @Serializable
    @SerialName("toggle")
    data class Toggle(
        val on: Boolean = false,
    ) : FieldKind
}
