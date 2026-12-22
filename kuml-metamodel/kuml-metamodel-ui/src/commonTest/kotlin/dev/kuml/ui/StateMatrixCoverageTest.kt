package dev.kuml.ui

import dev.kuml.ui.dsl.PatchKind
import dev.kuml.ui.dsl.patchTargetIndex
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertTrue

class StateMatrixCoverageTest {
    @Test
    fun theTableHasExactlyOneNonEmptyRowPerBlockAndEveryRowAllowsDefault() {
        UiStateMatrix.table.keys shouldBe UiBlock.entries.toSet()
        for ((block, kinds) in UiStateMatrix.table) {
            assertTrue(kinds.isNotEmpty(), "Row of $block is empty")
            assertTrue(UiStateKind.Default in kinds, "Row of $block lacks Default")
        }
    }

    @Test
    fun theKitchenSinkReachesEveryBlockThroughThePatchTargetIndex() {
        val plainChip = allNodeSamples().filterIsInstance<UiChip>().single().copy(id = "chip-plain", selectable = false)
        val base = testScreen()
        val region = base.regions.last()
        val screen = base.copy(regions = base.regions.dropLast(1) + region.copy(children = region.children + plainChip))
        val index = patchTargetIndex(screen = screen)
        val blocks = index.values.mapNotNull { it.block }.toSet() + UiBlock.Screen
        // A new UiBlock or UiNode class that the index does not reach breaks this test.
        blocks shouldBe UiBlock.entries.toSet()
        assertTrue(index.values.any { it.kind == PatchKind.Entry })
        assertTrue(index.values.any { it.kind == PatchKind.Col })
        assertTrue(index.values.any { it.kind == PatchKind.SampleRow })
        assertTrue(index.values.any { it.kind == PatchKind.Tab })
    }

    @Test
    fun explainNamesTheAllowedStatesAndTheHint() {
        UiStateMatrix.explain(block = UiBlock.Tab, state = UiState.Selected) shouldBe
            "use selectedTab on the tabs element; allowed: Default, Disabled, Focused"
        UiStateMatrix.explain(block = UiBlock.ChipPlain, state = UiState.Selected) shouldBe
            "only selectable chips can be selected; allowed: Default"
        UiStateMatrix.explain(block = UiBlock.Notice, state = UiState.Loading) shouldBe "allowed: Default"
    }
}
