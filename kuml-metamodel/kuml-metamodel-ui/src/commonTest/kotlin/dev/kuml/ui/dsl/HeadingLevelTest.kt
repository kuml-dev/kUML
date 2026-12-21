package dev.kuml.ui.dsl

import dev.kuml.ui.FocusTarget
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiSection
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class HeadingLevelTest {
    private fun level(
        id: String,
        m: dev.kuml.ui.UiModel,
    ) = m.nodeById(id = id).a11y.headingLevel

    @Test
    fun nestedTitledContainersCountUpAndCapAtThree() {
        val m =
            contentModel {
                section(title = "A") { section(title = "B") { section(title = "C") { section(title = "D") { } } } }
            }
        level(id = "s.a", m = m) shouldBe 2
        level(id = "s.a.b", m = m) shouldBe 3
        level(id = "s.a.b.c", m = m) shouldBe 3
        level(id = "s.a.b.c.d", m = m) shouldBe 3
    }

    @Test
    fun untitledAncestorDoesNotCountAndNoTitleMeansNull() {
        val m =
            contentModel {
                section {
                    section(title = "X") { }
                    section { }
                }
            }
        level(id = "s.section.x", m = m) shouldBe 2
        level(id = "s.section", m = m) shouldBe null
        level(id = "s.section.section", m = m) shouldBe null
    }

    @Test
    fun dialogLevels() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart) {
                        section(title = "A") { section(title = "B") { } }
                    }
                }
            }
        m.screens
            .single()
            .dialogs
            .single()
            .a11y.headingLevel shouldBe 2
        level(id = "s.d.a", m = m) shouldBe 3
        level(id = "s.d.a.b", m = m) shouldBe 3
    }

    @Test
    fun titledCollectionAndDetail() {
        val m =
            contentModel {
                collection(title = "Top") { }
                section(title = "Sec") {
                    collection(title = "Inner") { }
                    detail(title = "Facts") { }
                }
            }
        (m.nodeById(id = "s.top") as UiCollection).a11y.headingLevel shouldBe 2
        (m.nodeById(id = "s.sec.inner") as UiCollection).a11y.headingLevel shouldBe 3
        (m.nodeById(id = "s.sec.facts") as UiDetail).a11y.headingLevel shouldBe 3
        (m.nodeById(id = "s.sec") as UiSection).a11y.headingLevel shouldBe 2
    }

    @Test
    fun cardAndFormInsideACard() {
        val m = contentModel { card(title = "C") { form(title = "F") { } } }
        (m.nodeById(id = "s.c") as UiCard).a11y.headingLevel shouldBe 2
        m.nodeById(id = "s.c.f").a11y.headingLevel shouldBe 3
    }
}
