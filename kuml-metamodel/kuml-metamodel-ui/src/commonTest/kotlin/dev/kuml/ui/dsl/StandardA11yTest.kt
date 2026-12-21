package dev.kuml.ui.dsl

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.CollectionView
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.RegionKind
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.Severity
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiState
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class StandardA11yTest {
    private fun a11yOf(block: ContentScope.() -> Unit): A11y = contentOf(block = block).single().a11y

    @Test
    fun screenAndRegions() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "Home") {
                    region(kind = RegionKind.Header, label = "Top") { }
                    region(kind = RegionKind.Navigation) { }
                    region(kind = RegionKind.Content) { }
                    region(kind = RegionKind.Footer) { }
                }
            }
        val screen = m.screens.single()
        screen.a11y.role shouldBe A11yRole.Generic
        screen.a11y.label shouldBe "Home"
        screen.a11y.headingLevel shouldBe 1
        screen.regions.map { it.a11y.role } shouldBe
            listOf(A11yRole.Banner, A11yRole.Navigation, A11yRole.Main, A11yRole.ContentInfo)
        screen.regions[0].a11y.label shouldBe "Top"
        screen.regions.all { !it.a11y.focusable && it.a11y.headingLevel == null } shouldBe true
    }

    @Test
    fun containersAndStructure() {
        a11yOf { section(title = "T") { } }.role shouldBe A11yRole.Region
        a11yOf { section(title = "T") { } }.label shouldBe "T"
        a11yOf { section { } }.role shouldBe A11yRole.Group
        a11yOf { divider() }.role shouldBe A11yRole.Separator
        a11yOf { card(title = "C") { } }.role shouldBe A11yRole.Group
        a11yOf { card(title = "C") { } }.label shouldBe "C"
        a11yOf { column { } }.role shouldBe A11yRole.Generic
        a11yOf { row { } }.role shouldBe A11yRole.Generic
        a11yOf { box { } }.role shouldBe A11yRole.Generic
        a11yOf { spacer() }.role shouldBe A11yRole.Presentational
        a11yOf { spacer() }.hidden shouldBe true
    }

    @Test
    fun textIconImagePlaceholderStat() {
        a11yOf { text(content = "x") }.role shouldBe A11yRole.Paragraph
        a11yOf { text(content = "x", style = TypeStyle.Caption) }.role shouldBe A11yRole.Text
        a11yOf { icon(name = "i", label = "Info") }.let {
            it.role shouldBe A11yRole.Img
            it.label shouldBe "Info"
            it.decorative shouldBe false
        }
        a11yOf { icon(name = "i") }.let {
            it.role shouldBe A11yRole.Presentational
            it.decorative shouldBe true
        }
        a11yOf { image(alt = "Cat") }.let {
            it.role shouldBe A11yRole.Img
            it.label shouldBe "Cat"
        }
        a11yOf { image(alt = null) }.let {
            it.role shouldBe A11yRole.Presentational
            it.decorative shouldBe true
        }
        a11yOf { placeholder(label = "Chart") }.let {
            it.role shouldBe A11yRole.Img
            it.label shouldBe "Chart"
        }
        a11yOf { stat(label = "Users", value = "1.2k", delta = "+3%") }.let {
            it.role shouldBe A11yRole.Group
            it.label shouldBe "Users"
            it.description shouldBe "1.2k +3%"
        }
        a11yOf { stat(label = "Users", value = "1.2k") }.description shouldBe "1.2k"
    }

    @Test
    fun noticeBySeverity() {
        fun notice(severity: Severity) = a11yOf { notice(message = "m", severity = severity, title = "T") }
        notice(Severity.Error).let {
            it.role shouldBe A11yRole.Alert
            it.liveRegion shouldBe LiveRegion.Assertive
            it.label shouldBe "T"
        }
        notice(Severity.Warning).let {
            it.role shouldBe A11yRole.Status
            it.liveRegion shouldBe LiveRegion.Polite
        }
        notice(Severity.Success).role shouldBe A11yRole.Status
        notice(Severity.Info).let {
            it.role shouldBe A11yRole.Note
            it.liveRegion shouldBe null
        }
    }

    @Test
    fun detailAndForm() {
        a11yOf { detail(title = "D") { } }.role shouldBe A11yRole.DescriptionList
        a11yOf { form(title = "F") { } }.role shouldBe A11yRole.Form
        a11yOf { form { } }.role shouldBe A11yRole.Group
        a11yOf { form(a11y = a11y(label = "Named")) { } }.let {
            it.role shouldBe A11yRole.Form
            it.label shouldBe "Named"
        }
    }

    @Test
    fun fieldsByKind() {
        fun field(kind: FieldKind) = a11yOf { field(label = "L", kind = kind, hint = "H") }
        listOf(FieldKind.Text, FieldKind.Email, FieldKind.Date, FieldKind.Multiline, FieldKind.Secret).forEach {
            field(it).role shouldBe A11yRole.TextBox
        }
        field(FieldKind.Search).role shouldBe A11yRole.SearchBox
        field(FieldKind.Number).role shouldBe A11yRole.SpinButton
        field(FieldKind.Choice(options = listOf("a", "b"))).role shouldBe A11yRole.ComboBox
        field(FieldKind.Choice(options = listOf("a", "b"), selection = SelectionMode.Multi)).role shouldBe A11yRole.ListBox
        field(FieldKind.Toggle()).role shouldBe A11yRole.Switch
        field(FieldKind.Text).let {
            it.focusable shouldBe true
            it.label shouldBe "L"
            it.description shouldBe "H"
        }
    }

    @Test
    fun actionsAndChips() {
        a11yOf { action(label = "Go") }.let {
            it.role shouldBe A11yRole.Button
            it.focusable shouldBe true
            it.label shouldBe "Go"
        }
        val m =
            ui(name = "m", lang = "en") {
                val other = screen(title = "O") { }
                screen(title = "S") {
                    action(label = "Link", emphasis = ActionEmphasis.Link, target = other)
                }
            }
        m.screens[1]
            .content()
            .single()
            .a11y.role shouldBe A11yRole.Link
        a11yOf { chip(label = "c", selectable = true) }.let {
            it.role shouldBe A11yRole.Button
            it.focusable shouldBe true
        }
        a11yOf { chip(label = "c", selectable = false) }.let {
            it.role shouldBe A11yRole.Text
            it.focusable shouldBe false
        }
    }

    @Test
    fun collectionAndTabsRoles() {
        a11yOf { collection(presentation = CollectionView.Table) { } }.role shouldBe A11yRole.Table
        a11yOf { collection(presentation = CollectionView.List) { } }.role shouldBe A11yRole.List
        a11yOf { collection(presentation = CollectionView.Cards) { } }.role shouldBe A11yRole.List
        a11yOf { tabs { } }.role shouldBe A11yRole.TabList
        a11yOf { collection(title = "Own") { } }.label shouldBe "Own"
        a11yOf { tabs(label = "Own") { } }.label shouldBe "Own"
    }

    @Test
    fun collectionAndTabsInheritTheNameOfTheTitledAncestorIfUnique() {
        val one =
            contentOf {
                section(title = "Users") {
                    column { collection { } }
                    tabs { }
                }
            }.single() as dev.kuml.ui.UiSection
        val column = one.children[0] as dev.kuml.ui.UiColumn
        column.children
            .single()
            .a11y.label shouldBe "Users"
        one.children[1].a11y.label shouldBe "Users"
        val two =
            contentOf {
                section(title = "Users") {
                    collection { }
                    collection { }
                    tabs { }
                    tabs { }
                }
            }.single() as dev.kuml.ui.UiSection
        two.children.all { it.a11y.label == null } shouldBe true
        val untitled = contentOf { collection { } }.single()
        untitled.a11y.label shouldBe null
    }

    @Test
    fun dialogDescriptionIsTheFirstDirectText() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart) {
                        action(label = "x")
                        text(content = "First")
                        text(content = "Second")
                    }
                    dialog(title = "E", returnFocusTo = FocusTarget.ScreenStart) { }
                }
            }
        val d = m.screens.single().dialogs
        d[0].a11y.role shouldBe A11yRole.Dialog
        d[0].a11y.label shouldBe "D"
        d[0].a11y.description shouldBe "First"
        d[1].a11y.description shouldBe null
    }

    @Test
    fun loadingOutsideACollectionIsAPoliteLiveRegion() {
        a11yOf { section(state = UiState.Loading) { } }.liveRegion shouldBe LiveRegion.Polite
        a11yOf { section { } }.liveRegion shouldBe null
        a11yOf { collection(state = UiState.Loading) { } }.liveRegion shouldBe null
    }
}
