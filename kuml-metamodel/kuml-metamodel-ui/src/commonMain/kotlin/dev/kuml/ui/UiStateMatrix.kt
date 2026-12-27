package dev.kuml.ui

/** State kinds in ADR order: Default, Disabled, Loading, Error, Focused, Selected, Empty. */
public enum class UiStateKind { Default, Disabled, Loading, Error, Focused, Selected, Empty }

/** Kind of a state (the message of an error is ignored). */
public fun UiState.kind(): UiStateKind =
    when (this) {
        UiState.Default -> UiStateKind.Default
        UiState.Disabled -> UiStateKind.Disabled
        UiState.Loading -> UiStateKind.Loading
        is UiState.Error -> UiStateKind.Error
        UiState.Focused -> UiStateKind.Focused
        UiState.Selected -> UiStateKind.Selected
        UiState.Empty -> UiStateKind.Empty
    }

/** Building-block keys of the state matrix. */
public enum class UiBlock {
    Screen,
    Region,
    Section,
    Divider,
    Card,
    Dialog,
    Text,
    Icon,
    Spacer,
    Column,
    Row,
    Box,
    Image,
    Placeholder,
    Stat,
    Notice,
    Detail,
    Form,
    Field,
    Action,
    Collection,
    SampleRow,
    Col,
    Tabs,
    Tab,
    ChipSelectable,
    ChipPlain,
}

/** Building block of a node. A chip maps by its `selectable` flag. */
public fun UiNode.toBlock(): UiBlock =
    when (this) {
        is UiSection -> UiBlock.Section
        is UiDivider -> UiBlock.Divider
        is UiCard -> UiBlock.Card
        is UiText -> UiBlock.Text
        is UiIcon -> UiBlock.Icon
        is UiImage -> UiBlock.Image
        is UiPlaceholder -> UiBlock.Placeholder
        is UiStat -> UiBlock.Stat
        is UiNotice -> UiBlock.Notice
        is UiDetail -> UiBlock.Detail
        is UiForm -> UiBlock.Form
        is UiField -> UiBlock.Field
        is UiAction -> UiBlock.Action
        is UiCollection -> UiBlock.Collection
        is UiTabs -> UiBlock.Tabs
        is UiChip -> if (selectable) UiBlock.ChipSelectable else UiBlock.ChipPlain
        is UiColumn -> UiBlock.Column
        is UiRow -> UiBlock.Row
        is UiBox -> UiBlock.Box
        is UiSpacer -> UiBlock.Spacer
    }

/**
 * Which states each building block allows (ADR-0019 draft, section 3). This is the final matrix
 * (wave 1c). The builder and resolver enforce it for states and patches (UI-STA-001); the
 * non-empty message of `Error` (UI-STA-003) is not part of the matrix: `isAllowed` accepts `Error("")`.
 * The validator checks loaded models against it (UI-STA-001, wave 1d-0b).
 */
public object UiStateMatrix {
    private fun kinds(vararg kinds: UiStateKind): Set<UiStateKind> = kinds.toSet()

    private val default = kinds(UiStateKind.Default)

    /** The full table. */
    public val table: Map<UiBlock, Set<UiStateKind>> =
        mapOf(
            UiBlock.Screen to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error, UiStateKind.Empty),
            UiBlock.Region to kinds(UiStateKind.Default, UiStateKind.Loading),
            UiBlock.Section to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error, UiStateKind.Empty),
            UiBlock.Divider to default,
            UiBlock.Card to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error, UiStateKind.Empty),
            UiBlock.Dialog to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error),
            UiBlock.Text to default,
            UiBlock.Icon to default,
            UiBlock.Spacer to default,
            UiBlock.Column to default,
            UiBlock.Row to default,
            UiBlock.Box to default,
            UiBlock.Image to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error),
            UiBlock.Placeholder to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error),
            UiBlock.Stat to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Error, UiStateKind.Empty),
            UiBlock.Notice to default,
            UiBlock.Detail to kinds(UiStateKind.Default, UiStateKind.Loading, UiStateKind.Empty),
            UiBlock.Form to kinds(UiStateKind.Default, UiStateKind.Disabled, UiStateKind.Loading, UiStateKind.Error),
            UiBlock.Field to kinds(UiStateKind.Default, UiStateKind.Disabled, UiStateKind.Error, UiStateKind.Focused),
            UiBlock.Action to kinds(UiStateKind.Default, UiStateKind.Disabled, UiStateKind.Loading, UiStateKind.Focused),
            UiBlock.Collection to
                kinds(
                    UiStateKind.Default,
                    UiStateKind.Disabled,
                    UiStateKind.Loading,
                    UiStateKind.Error,
                    UiStateKind.Empty,
                ),
            UiBlock.SampleRow to kinds(UiStateKind.Default, UiStateKind.Selected),
            UiBlock.Col to default,
            UiBlock.Tabs to kinds(UiStateKind.Default, UiStateKind.Disabled),
            UiBlock.Tab to kinds(UiStateKind.Default, UiStateKind.Disabled, UiStateKind.Focused),
            UiBlock.ChipSelectable to
                kinds(UiStateKind.Default, UiStateKind.Disabled, UiStateKind.Focused, UiStateKind.Selected),
            UiBlock.ChipPlain to default,
        )

    /** Allowed state kinds of [block]. */
    public fun allowed(block: UiBlock): Set<UiStateKind> = table.getValue(block)

    /** Whether [state] is allowed on [block] (by kind; the error message is not looked at). */
    public fun isAllowed(
        block: UiBlock,
        state: UiState,
    ): Boolean = state.kind() in allowed(block)

    /**
     * Explains why [state] is not allowed on [block], with the hint that applies, as text for error
     * messages. Pure text, no rule of its own.
     */
    public fun explain(
        block: UiBlock,
        state: UiState,
    ): String {
        val kind = state.kind()
        val hint =
            when {
                block == UiBlock.Tab && kind == UiStateKind.Selected -> "use selectedTab on the tabs element"
                block == UiBlock.ChipPlain && kind == UiStateKind.Selected -> "only selectable chips can be selected"
                else -> null
            }
        val allowed = allowed(block = block).sortedBy { it.ordinal }.joinToString(separator = ", ") { it.name }
        return if (hint == null) "allowed: $allowed" else "$hint; allowed: $allowed"
    }
}
