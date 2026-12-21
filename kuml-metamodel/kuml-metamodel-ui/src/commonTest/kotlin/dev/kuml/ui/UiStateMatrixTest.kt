package dev.kuml.ui

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiStateMatrixTest {
    private fun s(vararg c: String): Set<UiStateKind> =
        c
            .map {
                when (it) {
                    "D" -> UiStateKind.Default
                    "Dis" -> UiStateKind.Disabled
                    "L" -> UiStateKind.Loading
                    "E" -> UiStateKind.Error
                    "F" -> UiStateKind.Focused
                    "S" -> UiStateKind.Selected
                    "Em" -> UiStateKind.Empty
                    else -> throw IllegalArgumentException(it)
                }
            }.toSet()

    // Literal copy of ADR-0019 draft section 3 (independent of the production table).
    private val expected: Map<UiBlock, Set<UiStateKind>> =
        mapOf(
            UiBlock.Screen to s("D", "L", "E", "Em"),
            UiBlock.Region to s("D", "L"),
            UiBlock.Section to s("D", "L", "E", "Em"),
            UiBlock.Divider to s("D"),
            UiBlock.Card to s("D", "L", "E", "Em"),
            UiBlock.Dialog to s("D", "L", "E"),
            UiBlock.Text to s("D"),
            UiBlock.Icon to s("D"),
            UiBlock.Spacer to s("D"),
            UiBlock.Column to s("D"),
            UiBlock.Row to s("D"),
            UiBlock.Box to s("D"),
            UiBlock.Image to s("D", "L", "E"),
            UiBlock.Placeholder to s("D", "L", "E"),
            UiBlock.Stat to s("D", "L", "E", "Em"),
            UiBlock.Notice to s("D"),
            UiBlock.Detail to s("D", "L", "Em"),
            UiBlock.Form to s("D", "Dis", "L", "E"),
            UiBlock.Field to s("D", "Dis", "E", "F"),
            UiBlock.Action to s("D", "Dis", "L", "F"),
            UiBlock.Collection to s("D", "Dis", "L", "E", "Em"),
            UiBlock.SampleRow to s("D", "S"),
            UiBlock.Col to s("D"),
            UiBlock.Tabs to s("D", "Dis"),
            UiBlock.Tab to s("D", "Dis", "F"),
            UiBlock.ChipSelectable to s("D", "Dis", "F", "S"),
            UiBlock.ChipPlain to s("D"),
        )

    private fun sample(kind: UiStateKind): UiState =
        when (kind) {
            UiStateKind.Default -> UiState.Default
            UiStateKind.Disabled -> UiState.Disabled
            UiStateKind.Loading -> UiState.Loading
            UiStateKind.Error -> UiState.Error(message = "e")
            UiStateKind.Focused -> UiState.Focused
            UiStateKind.Selected -> UiState.Selected
            UiStateKind.Empty -> UiState.Empty
        }

    @Test
    fun everyCellMatchesTheAdr() {
        UiBlock.entries.size shouldBe 27
        for (block in UiBlock.entries) {
            for (kind in UiStateKind.entries) {
                val want = kind in expected.getValue(block)
                val got = UiStateMatrix.isAllowed(block = block, state = sample(kind))
                assertEquals(want, got, "Cell ${block.name} x ${kind.name}")
            }
        }
    }

    @Test
    fun stateKindOrderFollowsTheAdr() {
        UiStateKind.entries.map { it.name } shouldBe
            listOf("Default", "Disabled", "Loading", "Error", "Focused", "Selected", "Empty")
    }

    @Test
    fun targetedCells() {
        assertTrue(UiStateKind.Selected !in UiStateMatrix.allowed(block = UiBlock.Tab))
        assertTrue(UiStateKind.Selected in UiStateMatrix.allowed(block = UiBlock.ChipSelectable))
        assertTrue(UiStateKind.Selected !in UiStateMatrix.allowed(block = UiBlock.ChipPlain))
        assertTrue(UiStateKind.Selected in UiStateMatrix.allowed(block = UiBlock.SampleRow))
        UiStateMatrix.allowed(block = UiBlock.Notice) shouldBe setOf(UiStateKind.Default)
        assertTrue(UiStateKind.Loading !in UiStateMatrix.allowed(block = UiBlock.Field))
        assertTrue(UiStateKind.Disabled in UiStateMatrix.allowed(block = UiBlock.Form))
    }

    @Test
    fun emptyErrorMessageIsConstructibleAndKindIsError() {
        val state = UiState.Error(message = "")
        state.kind() shouldBe UiStateKind.Error
        UiStateMatrix.isAllowed(block = UiBlock.Field, state = state) shouldBe true
    }

    @Test
    fun toBlockCoversEveryNodeClass() {
        val blocks = allNodeSamples().map { it.toBlock() }
        blocks.size shouldBe 20
        blocks.toSet().size shouldBe 20
        val chip = allNodeSamples().filterIsInstance<UiChip>().single()
        chip.toBlock() shouldBe UiBlock.ChipSelectable
        chip.copy(selectable = false).toBlock() shouldBe UiBlock.ChipPlain
    }
}
