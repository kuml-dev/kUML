package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiAction
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** Models the builder could not have produced do not print; the printer says why instead of guessing. */
class PrinterStrictnessTest {
    private fun base(): UiModel =
        ui(name = "M", lang = "de") {
            screen(title = "A") {
                form(title = "F") { field(label = "x") }
                action(label = "Los")
                text(content = "t")
            }
            screen(title = "B") { }
        }

    private fun rejects(
        part: String,
        model: UiModel,
    ) {
        shouldThrow<UiPrintException> { UiDslPrinter.print(model = model) }.message.orEmpty() shouldContain part
    }

    @Test
    fun twoScreensWithOneId() {
        val model = base()
        rejects(part = "Two screens have the id", model = model.copy(screens = listOf(model.screens[0], model.screens[0])))
    }

    @Test
    fun anIdOutsideTheIdAlphabet() {
        val model = base()
        val screen = model.screens[0]
        val region = screen.regions.single()
        val bad =
            region.children
                .filterIsInstance<UiText>()
                .single()
                .copy(id = "Bad Id")
        val children = region.children.map { if (it is UiText) bad else it }
        rejects(
            part = "neither the derived id nor a valid explicit id",
            model = model.copy(screens = listOf(screen.copy(regions = listOf(region.copy(children = children))), model.screens[1])),
        )
    }

    @Test
    fun aNonDefaultScreenState() {
        val model = base()
        val screens = listOf(model.screens[0].copy(state = UiState.Loading), model.screens[1])
        shouldThrow<UiPrintException> { UiDslPrinter.print(model = model.copy(screens = screens)) }
    }

    @Test
    fun aScreenWithoutContentRegion() {
        val model = base()
        val screens = listOf(model.screens[0].copy(regions = emptyList()), model.screens[1])
        shouldThrow<UiPrintException> { UiDslPrinter.print(model = model.copy(screens = screens)) }
    }

    @Test
    fun aSectionInsideAForm() {
        val model = base()
        val screen = model.screens[0]
        val region = screen.regions.single()
        val form = region.children.filterIsInstance<UiForm>().single()
        val inner =
            ui(name = "x", lang = "de") { screen(title = "x") { section(title = "Innen") { } } }
                .screens
                .single()
                .regions
                .single()
                .children
                .filterIsInstance<UiSection>()
                .single()
        val badForm = form.copy(children = form.children + inner)
        val children = region.children.map { if (it is UiForm) badForm else it }
        shouldThrow<UiPrintException> {
            UiDslPrinter.print(
                model = model.copy(screens = listOf(screen.copy(regions = listOf(region.copy(children = children))), model.screens[1])),
            )
        }
    }

    @Test
    fun aDanglingReference() {
        val model = base()
        val screen = model.screens[0]
        val region = screen.regions.single()
        val action =
            region.children
                .filterIsInstance<UiAction>()
                .single()
                .copy(target = "keinziel")
        val children = region.children.map { if (it is UiAction) action else it }
        shouldThrow<UiPrintException> {
            UiDslPrinter.print(
                model = model.copy(screens = listOf(screen.copy(regions = listOf(region.copy(children = children))), model.screens[1])),
            )
        }
    }
}
