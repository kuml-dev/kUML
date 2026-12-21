package dev.kuml.ui

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiModelConstructionTest {
    @Test
    fun constructionAndEquality() {
        fullModel() shouldBe fullModel()
        fullModel().schemaVersion shouldBe 1
    }

    @Test
    fun unknownSchemaVersionIsRejected() {
        shouldThrow<IllegalArgumentException> {
            UiModel(name = "x", lang = "de", schemaVersion = 2, screens = emptyList())
        }
    }

    @Test
    fun fillWeightMustBePositive() {
        shouldThrow<IllegalArgumentException> { UiSize.Fill(weight = 0) }
        UiSize.Fill(weight = 1) shouldBe UiSize.Fill()
    }

    @Test
    fun fixedDpMustBePositive() {
        shouldThrow<IllegalArgumentException> { UiSize.FixedDp(dp = 0) }
    }

    @Test
    fun adrRulesAreNotEnforcedByTheModel() {
        // Loaded models must stay checkable: the validator (later wave) owns these rules.
        UiModel(name = "", lang = "", screens = listOf(testScreen().copy(regions = emptyList()))) // no Content region
        SectionLayout.Grid(columns = 0)
        UiState.Error(message = "")
    }

    @Test
    fun dialogHasNoSizeFields() {
        // Constructible with exactly these parameters, without width/height (dialog width is theme-owned).
        testDialog().id shouldBe "dialog"
    }

    @Test
    fun dimensionIsTheTokenScale() {
        Dimension.M.name shouldBe "M"
    }
}
