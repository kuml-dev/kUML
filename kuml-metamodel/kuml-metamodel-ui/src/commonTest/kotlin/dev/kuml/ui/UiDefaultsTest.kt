package dev.kuml.ui

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiDefaultsTest {
    private val v1 = UiDefaults.forVersion(schemaVersion = 1)

    @Test
    fun versionHandling() {
        UiModel.DEFAULT_SCHEMA_VERSION shouldBe 1
        UiDefaults.supportedVersions shouldBe setOf(1)
        v1.schemaVersion shouldBe 1
        shouldThrow<IllegalArgumentException> { UiDefaults.forVersion(schemaVersion = 2) }
    }

    @Test
    fun modelAndScreenLevel() {
        v1.screenDevice shouldBe Device.Desktop
        v1.screenShowTitle shouldBe true
        v1.screenState shouldBe UiState.Default
        v1.dialogOpen shouldBe false
        v1.dialogCloseOnEscape shouldBe true
        v1.dialogActions shouldBe DialogActions.End
        v1.dialogInitialFocus shouldBe null
    }

    @Test
    fun layoutIntents() {
        v1.width shouldBe UiSize.Hug
        v1.height shouldBe UiSize.Hug
        v1.collectionPresentation shouldBe CollectionView.Table
        v1.collectionDensity shouldBe RowDensity.Regular
        v1.collectionRowTarget shouldBe null
        v1.actionIntent shouldBe ActionIntent.Secondary
        v1.actionEmphasis shouldBe ActionEmphasis.Button
        v1.formLayout shouldBe FormLayout.Stacked
        v1.formErrorSummary shouldBe ErrorSummary.Top
        v1.sectionLayout shouldBe SectionLayout.Stack
        v1.cardElevation shouldBe Elevation.Flat
        listOf(v1.alignRegion, v1.alignSection, v1.alignCard, v1.alignForm, v1.alignColumn).forEach { it shouldBe CrossAlign.Stretch }
        v1.alignRow shouldBe CrossAlign.Start
        v1.alignBox shouldBe BoxAlign.TopStart
        v1.arrange shouldBe MainArrange.Start
        v1.noticeSeverity shouldBe Severity.Info
        v1.textStyle shouldBe TypeStyle.Body
        v1.fieldKind shouldBe FieldKind.Text
        v1.placeholderKind shouldBe PlaceholderKind.Image
        v1.ratio shouldBe AspectRatio.R16x9
        v1.colWidth shouldBe UiSize.Fill(weight = 1)
        v1.colAlign shouldBe HAlign.Start
        v1.tabsDefaultSelectsFirst shouldBe true
    }

    @Test
    fun builderSideDefaults() {
        v1.state shouldBe UiState.Default
        v1.fieldRequired shouldBe false
        v1.chipSelectable shouldBe false
        v1.tabSelected shouldBe false
        v1.autocompleteEmail shouldBe "email"
        v1.autocompleteSecret shouldBe "current-password"
    }

    @Test
    fun autocompleteDerivation() {
        v1.autocompleteFor(kind = FieldKind.Email) shouldBe "email"
        v1.autocompleteFor(kind = FieldKind.Secret) shouldBe "current-password"
        v1.autocompleteFor(kind = FieldKind.Text) shouldBe null
        v1.autocompleteFor(kind = FieldKind.Search) shouldBe null
        v1.autocompleteFor(kind = FieldKind.Toggle(on = true)) shouldBe null
        v1.autocompleteFor(kind = FieldKind.Choice(options = listOf("a"))) shouldBe null
    }

    @Test
    fun spacingAndPaddingPerContext() {
        val expected =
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
            )
        v1.spacingPadding shouldBe expected
        DefaultsContext.entries.size shouldBe expected.size
        for (kind in RegionKind.entries) {
            val ctx = v1.contextFor(kind = kind)
            v1.spacingPadding.getValue(ctx).padding shouldBe if (kind == RegionKind.Content) Spacing.M else Spacing.S
        }
    }
}
