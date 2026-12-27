package dev.kuml.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Layout of a section. `Grid(columns)` with `columns < 1` is constructible on purpose: the rule
 * belongs to the validator (UI-VOC-006), so loaded models stay checkable.
 */
@Serializable
public sealed interface SectionLayout {
    /** Children stacked. */
    @Serializable
    @SerialName("stack")
    public data object Stack : SectionLayout

    /** Children in a grid with [columns] columns. */
    @Serializable
    @SerialName("grid")
    public data class Grid(
        val columns: Int,
    ) : SectionLayout
}

/** Kind of an input field. */
@Serializable
public sealed interface FieldKind {
    /** Single-line text. */
    @Serializable
    @SerialName("text")
    public data object Text : FieldKind

    /** Secret text (password). */
    @Serializable
    @SerialName("secret")
    public data object Secret : FieldKind

    /** E-mail address. */
    @Serializable
    @SerialName("email")
    public data object Email : FieldKind

    /** Number. */
    @Serializable
    @SerialName("number")
    public data object Number : FieldKind

    /** Date. */
    @Serializable
    @SerialName("date")
    public data object Date : FieldKind

    /** Multi-line text. */
    @Serializable
    @SerialName("multiline")
    public data object Multiline : FieldKind

    /** Search input. */
    @Serializable
    @SerialName("search")
    public data object Search : FieldKind

    /** Choice among [options]. */
    @Serializable
    @SerialName("choice")
    public data class Choice(
        val options: List<String>,
        val selection: SelectionMode = SelectionMode.Single,
        val selected: List<String> = emptyList(),
    ) : FieldKind

    /** On/off toggle; carries [on] instead of a text value. */
    @Serializable
    @SerialName("toggle")
    public data class Toggle(
        val on: Boolean = false,
    ) : FieldKind
}
