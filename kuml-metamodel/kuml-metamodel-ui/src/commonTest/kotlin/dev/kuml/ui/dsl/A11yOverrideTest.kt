package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiAction
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class A11yOverrideTest {
    @Test
    fun focusableFalseOnAnActionStaysFalse() {
        val a = nodeOf<UiAction> { action(label = "Go", a11y = a11y(focusable = false)) }
        a.a11y.focusable shouldBe false
        a.a11y.role shouldBe A11yRole.Button
        a.a11y.label shouldBe "Go"
    }

    @Test
    fun everyOverridableFieldReplacesTheStandard() {
        val a =
            nodeOf<UiAction> {
                action(
                    label = "Go",
                    a11y =
                        a11y(
                            role = A11yRole.Link,
                            label = "Custom",
                            description = "Desc",
                            focusable = false,
                            tabIndex = 3,
                            readingOrder = 7,
                            hidden = true,
                            liveRegion = LiveRegion.Assertive,
                        ),
                )
            }
        a.a11y.role shouldBe A11yRole.Link
        a.a11y.label shouldBe "Custom"
        a.a11y.description shouldBe "Desc"
        a.a11y.focusable shouldBe false
        a.a11y.tabIndex shouldBe 3
        a.a11y.readingOrder shouldBe 7
        a.a11y.hidden shouldBe true
        a.a11y.liveRegion shouldBe LiveRegion.Assertive
    }

    @Test
    fun decorativeAndHeadingLevelCannotBeOverridden() {
        val icon = nodeOf<dev.kuml.ui.UiIcon> { icon(name = "i", a11y = a11y(role = A11yRole.Img, label = "x")) }
        icon.a11y.decorative shouldBe true
        icon.a11y.role shouldBe A11yRole.Img
        val section = nodeOf<dev.kuml.ui.UiSection> { section(title = "T", a11y = a11y(role = A11yRole.Group)) { } }
        section.a11y.headingLevel shouldBe 2
    }

    @Test
    fun overridesOnScreenRegionDialogSlotFooterAndTabContent() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S", a11y = a11y(label = "Screen")) {
                    region(kind = RegionKind.Content, a11y = a11y(role = A11yRole.Region)) {
                        collection {
                            whenEmpty { text(content = "e", a11y = a11y(label = "slot")) }
                        }
                        tabs { tab(label = "T") { text(content = "t", a11y = a11y(label = "tab")) } }
                    }
                    dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, a11y = a11y(role = A11yRole.AlertDialog)) {
                        footer { action(label = "x", a11y = a11y(label = "foot")) }
                    }
                }
            }
        val s = m.screens.single()
        s.a11y.label shouldBe "Screen"
        s.a11y.headingLevel shouldBe 1
        s.regions
            .single()
            .a11y.role shouldBe A11yRole.Region
        s.dialogs
            .single()
            .a11y.role shouldBe A11yRole.AlertDialog
        s.dialogs
            .single()
            .footer
            .single()
            .a11y.label shouldBe "foot"
        allNodes(m).first { it.a11y.label == "slot" }.a11y.role shouldBe A11yRole.Paragraph
        allNodes(m).first { it.a11y.label == "tab" }.a11y.role shouldBe A11yRole.Paragraph
    }

    @Test
    fun twoEqualExplicitIdsKeepTheirOwnOverrides() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    action(label = "One", id = "dup", a11y = a11y(label = "first"))
                    action(label = "Two", id = "dup", a11y = a11y(label = "second"))
                    action(label = "Three", id = "dup")
                }
            }
        m.screens
            .single()
            .content()
            .map { it.a11y.label } shouldBe listOf("first", "second", "Three")
    }
}
