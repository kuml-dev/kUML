package dev.kuml.ui

/** Context for spacing and padding defaults (ADR-0019 table 2.3). */
public enum class DefaultsContext {
    RegionContent,
    RegionHeader,
    RegionFooter,
    RegionNavigation,
    Section,
    Card,
    Dialog,
    Form,
    Column,
    Row,
    Box,
}

/** Default spacing and padding of a context; `null` means the context has no such parameter. */
public data class SpacingPadding(
    val spacing: Spacing?,
    val padding: Spacing?,
)

/** Default values of one schema version (data only; resolving is the builder's job). */
public data class UiDefaultsTable(
    val schemaVersion: Int,
    val screenDevice: Device,
    val screenShowTitle: Boolean,
    val screenState: UiState,
    val dialogOpen: Boolean,
    val dialogCloseOnEscape: Boolean,
    val dialogActions: DialogActions,
    val dialogInitialFocus: String?,
    /** State of every node and region whose state is not given. */
    val state: UiState,
    val width: UiSize,
    val height: UiSize,
    val collectionPresentation: CollectionView,
    val collectionDensity: RowDensity,
    val collectionRowTarget: String?,
    val actionIntent: ActionIntent,
    val actionEmphasis: ActionEmphasis,
    val formLayout: FormLayout,
    val formErrorSummary: ErrorSummary,
    val sectionLayout: SectionLayout,
    val cardElevation: Elevation,
    val alignRegion: CrossAlign,
    val alignSection: CrossAlign,
    val alignCard: CrossAlign,
    val alignForm: CrossAlign,
    val alignColumn: CrossAlign,
    val alignRow: CrossAlign,
    val alignBox: BoxAlign,
    val arrange: MainArrange,
    val noticeSeverity: Severity,
    val textStyle: TypeStyle,
    val fieldKind: FieldKind,
    val fieldRequired: Boolean,
    /** Derived `autocomplete` token of an `Email` field. */
    val autocompleteEmail: String?,
    /** Derived `autocomplete` token of a `Secret` field. */
    val autocompleteSecret: String?,
    val chipSelectable: Boolean,
    val tabSelected: Boolean,
    val placeholderKind: PlaceholderKind,
    val ratio: AspectRatio,
    val colWidth: UiSize,
    val colAlign: HAlign,
    /** When no tab is marked selected, the first one is. */
    val tabsDefaultSelectsFirst: Boolean,
    val spacingPadding: Map<DefaultsContext, SpacingPadding>,
) {
    /** Derived `autocomplete` token of a field of [kind] (`null`: none is derived). */
    public fun autocompleteFor(kind: FieldKind): String? =
        when (kind) {
            FieldKind.Email -> autocompleteEmail
            FieldKind.Secret -> autocompleteSecret
            else -> null
        }

    /** Context of a region of the given [kind]. */
    public fun contextFor(kind: RegionKind): DefaultsContext =
        when (kind) {
            RegionKind.Content -> DefaultsContext.RegionContent
            RegionKind.Header -> DefaultsContext.RegionHeader
            RegionKind.Footer -> DefaultsContext.RegionFooter
            RegionKind.Navigation -> DefaultsContext.RegionNavigation
        }
}

/** Defaults per `schemaVersion`. A changed default is a new schema version. */
public object UiDefaults {
    /** Schema versions known to this build. */
    public val supportedVersions: Set<Int> = setOf(1)

    private val version1: UiDefaultsTable =
        UiDefaultsTable(
            schemaVersion = 1,
            screenDevice = Device.Desktop,
            screenShowTitle = true,
            screenState = UiState.Default,
            dialogOpen = false,
            dialogCloseOnEscape = true,
            dialogActions = DialogActions.End,
            dialogInitialFocus = null,
            state = UiState.Default,
            width = UiSize.Hug,
            height = UiSize.Hug,
            collectionPresentation = CollectionView.Table,
            collectionDensity = RowDensity.Regular,
            collectionRowTarget = null,
            actionIntent = ActionIntent.Secondary,
            actionEmphasis = ActionEmphasis.Button,
            formLayout = FormLayout.Stacked,
            formErrorSummary = ErrorSummary.Top,
            sectionLayout = SectionLayout.Stack,
            cardElevation = Elevation.Flat,
            alignRegion = CrossAlign.Stretch,
            alignSection = CrossAlign.Stretch,
            alignCard = CrossAlign.Stretch,
            alignForm = CrossAlign.Stretch,
            alignColumn = CrossAlign.Stretch,
            alignRow = CrossAlign.Start,
            alignBox = BoxAlign.TopStart,
            arrange = MainArrange.Start,
            noticeSeverity = Severity.Info,
            textStyle = TypeStyle.Body,
            fieldKind = FieldKind.Text,
            fieldRequired = false,
            autocompleteEmail = "email",
            autocompleteSecret = "current-password",
            chipSelectable = false,
            tabSelected = false,
            placeholderKind = PlaceholderKind.Image,
            ratio = AspectRatio.R16x9,
            colWidth = UiSize.Fill(weight = 1),
            colAlign = HAlign.Start,
            tabsDefaultSelectsFirst = true,
            spacingPadding =
                mapOf(
                    DefaultsContext.RegionContent to SpacingPadding(spacing = Spacing.M, padding = Spacing.M),
                    DefaultsContext.RegionHeader to SpacingPadding(spacing = Spacing.M, padding = Spacing.S),
                    DefaultsContext.RegionFooter to SpacingPadding(spacing = Spacing.M, padding = Spacing.S),
                    DefaultsContext.RegionNavigation to SpacingPadding(spacing = Spacing.M, padding = Spacing.S),
                    DefaultsContext.Section to SpacingPadding(spacing = Spacing.M, padding = Spacing.None),
                    DefaultsContext.Card to SpacingPadding(spacing = Spacing.S, padding = Spacing.M),
                    DefaultsContext.Dialog to SpacingPadding(spacing = Spacing.M, padding = Spacing.L),
                    DefaultsContext.Form to SpacingPadding(spacing = Spacing.M, padding = null),
                    DefaultsContext.Column to SpacingPadding(spacing = Spacing.M, padding = Spacing.None),
                    DefaultsContext.Row to SpacingPadding(spacing = Spacing.M, padding = Spacing.None),
                    DefaultsContext.Box to SpacingPadding(spacing = null, padding = Spacing.None),
                ),
        )

    /** Defaults of [schemaVersion]; throws [IllegalArgumentException] for an unknown version. */
    public fun forVersion(schemaVersion: Int): UiDefaultsTable {
        require(schemaVersion in supportedVersions) {
            "Unsupported UI schemaVersion $schemaVersion; supported: $supportedVersions"
        }
        return version1
    }
}
