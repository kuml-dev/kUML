package dev.kuml.io.svg.ui

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.CollectionView
import dev.kuml.ui.Device
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.Severity
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.layout.UiLayoutCodes
import dev.kuml.ui.layout.UiLayoutTokens
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class UiSvgRendererTest {
    private val fixtures: List<Pair<String, UiModel>> =
        listOf(
            "login" to loginModel(),
            "login-phone" to loginModel(device = Device.Phone, emailError = "Ungültig"),
            "login-open" to loginModel(openDialog = true),
            "list" to listModel(),
            "list-phone" to listModel(Device.Phone),
            "detail" to detailModel(),
            "detail-phone" to detailModel(Device.Phone),
            "form" to formModel(),
            "form-phone" to formModel(Device.Phone),
            "dashboard" to dashboardModel(),
            "dashboard-phone" to dashboardModel(Device.Phone),
            "states" to statesModel(),
            "sink" to kitchenSink(),
            "sink-phone" to kitchenSink(Device.Phone),
            "evil" to evilModel(),
        )

    @Test
    fun everyFixtureRendersDeterministically() {
        for ((name, model) in fixtures) {
            val a = render(model = model).second
            val b = render(model = model).second
            a shouldBe b
            (name to a.screens.isNotEmpty()) shouldBe (name to true)
        }
    }

    @Test
    fun everySvgIsWellFormedXml() {
        for ((name, model) in fixtures) {
            for (svg in render(model = model).second.allSvgs()) {
                val root = MiniXml.parse(svg)
                (name to root.name) shouldBe (name to "svg")
                root.attr("role") shouldBe "document"
                root.attr("aria-labelledby") shouldBe null
                val title = root.children.first()
                title.name shouldBe "title"
                title.attr("id") shouldBe null
                title.text.isNotBlank() shouldBe true
            }
        }
    }

    @Test
    fun noActiveContentAndNoExternalReferences() {
        for ((_, model) in fixtures) {
            for (svg in render(model = model).second.allSvgs()) {
                svg shouldNotContain "<script"
                svg shouldNotContain "foreignObject"
                svg shouldNotContain "@font-face"
                svg shouldNotContain "url("
                svg shouldNotContain "\u0000"
                for (e in MiniXml.parse(svg).flatten()) {
                    e.attrs.none { it.first.startsWith("on") } shouldBe true
                    e.attrs.none { it.first == "href" || it.first == "xlink:href" } shouldBe true
                }
            }
        }
    }

    @Test
    fun hostileTextIsEscapedNeverInterpreted() {
        val svg =
            render(model = evilModel())
                .second.screens
                .single()
                .svg
        val root = MiniXml.parse(svg)
        val all = root.flatten()
        all.none { it.name == "script" } shouldBe true
        svg shouldContain "&lt;script&gt;"
        svg shouldContain "]]&gt;"
        svg shouldContain "&amp;amp;"
        svg shouldContain "javascript:alert(1)"
        all.any { e -> e.attrs.any { it.second.contains("onload=") } } shouldBe true
        all.none { e -> e.attrs.any { it.first == "onload" } } shouldBe true
        svg shouldContain "\uFFFD"
    }

    @Test
    fun rootCarriesTitleDescAndLang() {
        val svg =
            render(model = loginModel())
                .second.screens
                .first { it.screenId != "reset" }
                .svg
        val root = MiniXml.parse(svg)
        root.attr("lang") shouldBe "de"
        root.children[0].name shouldBe "title"
        root.children[0].text.toString() shouldBe "Anmelden"
        root.children[1].name shouldBe "desc"
        root.children[1].text.toString() shouldContain "Desktop"
    }

    @Test
    fun domOrderFollowsReadingOrderAndIdsAreIndexed() {
        val (layout, res) = render(model = loginModel())
        val sl = layout.screens.first { it.screenId != "reset" }
        val svg = res.screens.first { it.screenId == sl.screenId }.svg
        val ids =
            MiniXml.parse(svg).flatten().filter { it.name == "g" }.mapNotNull { e ->
                e.attr("data-kuml-id")?.let { it to e.attr("id") }
            }
        // the first element is the screen, then its title with u0
        ids.first { it.first == sl.readingOrder.first() }.second shouldBe "u0"
        val order = ids.map { it.first }.filter { it in sl.readingOrder }
        order shouldBe sl.readingOrder.filter { it in order }
    }

    @Test
    fun hiddenTitleIsAHeadingWithoutDrawing() {
        val model = contentModel { text(content = "x") }
        val screen = model.screens.single()
        val hidden = model.copy(screens = listOf(screen.copy(showTitle = false)))
        val svg =
            render(model = hidden)
                .second.screens
                .single()
                .svg
        val title = MiniXml.parse(svg).flatten().first { it.attr("data-kuml-id") == "s/title" }
        title.attr("role") shouldBe "heading"
        title.attr("aria-level") shouldBe "1"
        title.attr("aria-label") shouldBe "S"
        title.children.size shouldBe 0
    }

    @Test
    fun layoutWarningsArePassedThroughAndMarked() {
        val (layout, res) = render(model = overflowModel())
        layout.warnings.shouldNotBeEmpty()
        res.warnings.containsAll(layout.warnings) shouldBe true
        res.warnings.any { it.code == UiLayoutCodes.TEXT_OVERFLOW && it.elementId == "long" } shouldBe true
        val node = MiniXml.parse(res.screens.single().svg).flatten().first { it.attr("data-kuml-id") == "long" }
        node.attr("data-kuml-warning") shouldContain UiLayoutCodes.TEXT_OVERFLOW
    }

    @Test
    fun unknownSourceIsReportedNotIgnored() {
        val layout =
            dev.kuml.ui.layout.UiLayout
                .layout(model = loginModel())
        val res = UiSvgRenderer.render(model = formModel(), layout = layout)
        res.warnings.any { it.code == UiSvgCodes.UNKNOWN_SOURCE } shouldBe true
    }

    @Test
    fun targetSizesHoldOnBothDevices() {
        for ((name, model) in fixtures) {
            val layout = render(model = model).first
            for (s in layout.screens) {
                val min = UiLayoutTokens.profile(s.device).targetMin
                for (b in s.interactive) {
                    ((name to b.id) to (b.rect.width >= min && b.rect.height >= min)) shouldBe ((name to b.id) to true)
                }
            }
        }
    }

    @Test
    fun contrastPairsReachTheirMinimum() {
        for (p in UiTheme.Wireframe.contrastPairs()) {
            val ratio = contrast(a = p.foreground, b = p.background)
            ((p.name to (ratio >= p.minRatio)) to round3(ratio)).first shouldBe (p.name to true)
        }
    }

    @Test
    fun scrimOverWhiteIsGreyAndStillSeparatesTheDialog() {
        UiTheme.Wireframe.scrimOver("#FFFFFF") shouldBe "#808080"
        (contrast(a = "#FFFFFF", b = "#808080") >= 3.0) shouldBe true
    }

    @Test
    fun stateSamplesFollowTheStateMatrix() {
        val svg =
            render(model = statesModel())
                .second.screens
                .single()
                .svg
        val all = MiniXml.parse(svg).flatten()

        fun g(id: String) = all.first { it.attr("data-kuml-id") == id }
        g("a-dis").attr("aria-disabled") shouldBe "true"
        g("a-dis").children.first { it.name == "rect" }.attr("stroke-dasharray") shouldBe "4 3"
        g("f-dis/input").attr("aria-disabled") shouldBe "true"
        g("f-err/input").attr("aria-invalid") shouldBe "true"
        g("chip-sel").attr("aria-pressed") shouldBe "true"
        g("c-load").attr("aria-busy") shouldBe "true"
        all.none { it.attr("data-kuml-id") == "c-load/title" } shouldBe true
        g("col-load").attr("aria-busy") shouldBe "true"
        g("c-err/error").children.any { it.name == "svg" } shouldBe true
        g("c-empty/empty").children.any { it.name == "svg" } shouldBe true
        g("a-foc").children.count { it.name == "rect" } shouldBe 3
        g("a-foc").children.any { it.name == "rect" && it.attr("stroke") == "#000000" } shouldBe true
        g("col-empty/empty").text.toString() shouldBe ""
        svg shouldContain "Error: Card failed"
        svg shouldContain "No data"
        svg shouldContain "No entries"
    }

    @Test
    fun openDialogGetsScrimAndInertsTheRestOfTheScreen() {
        val res = render(model = loginModel(openDialog = true)).second
        val sc = res.screens.first { it.screenId != "reset" }
        val root = MiniXml.parse(sc.svg)
        root.children[2].name shouldBe "g"
        root.children[2].attr("aria-hidden") shouldBe "true"
        root.children.any { it.name == "rect" && it.attr("fill-opacity") == "0.5" } shouldBe true
        val dlg = root.flatten().first { it.attr("role") == "dialog" }
        dlg.attr("aria-modal") shouldBe "true"
        dlg.attr("aria-labelledby") shouldBe null
        dlg.attr("aria-label") shouldBe "Hilfe zur Anmeldung"
    }

    @Test
    fun inlinedScreensAndDialogsShareNoTitleOrDialogIds() {
        val combined =
            listOf(loginModel(openDialog = true), loginModel())
                .flatMap { render(model = it).second.allSvgs() }
                .joinToString(separator = "")
        combined shouldNotContain "id=\"t\""
        combined shouldNotContain "dlgt"
    }

    @Test
    fun closedDialogOnlyAppearsAsStandaloneSvg() {
        val res = render(model = loginModel()).second
        val sc = res.screens.first { it.screenId != "reset" }
        sc.svg shouldNotContain "fill-opacity"
        sc.dialogs.single().svg shouldContain "role=\"dialog\""
        val dialogRoot = MiniXml.parse(sc.dialogs.single().svg)
        dialogRoot.attr("width") shouldBe "528"
    }

    @Test
    fun phoneRendersAtTheDeviceWidth() {
        val svg =
            render(model = loginModel(device = Device.Phone))
                .second.screens
                .first { it.screenId != "reset" }
                .svg
        MiniXml.parse(svg).attr("width") shouldBe "390"
    }

    // ── one sample per building block (23 blocks) ───────────────────────

    private fun roleOfFirst(
        model: UiModel,
        id: String,
    ): String? =
        MiniXml
            .parse(
                render(model = model)
                    .second.screens
                    .single()
                    .svg,
            ).flatten()
            .first { it.attr("data-kuml-id") == id }
            .attr("role")

    private fun has(
        model: UiModel,
        predicate: (XElem) -> Boolean,
    ): Boolean =
        MiniXml
            .parse(
                render(model = model)
                    .second.screens
                    .single()
                    .svg,
            ).flatten()
            .any(predicate)

    @Test
    fun blockScreen() {
        val svg =
            render(model = contentModel { text(content = "x") })
                .second.screens
                .single()
                .svg
        MiniXml.parse(svg).attr("viewBox") shouldBe "0 0 1280 800"
    }

    @Test
    fun blockRegion() {
        val m = contentModel { text(content = "x") }
        has(model = m) { it.attr("role") == "main" } shouldBe true
    }

    @Test
    fun blockSection() {
        roleOfFirst(model = contentModel { section(title = "T", id = "b") { text(content = "x") } }, id = "b/title") shouldBe "heading"
    }

    @Test
    fun blockDivider() {
        roleOfFirst(model = contentModel { divider(id = "b") }, id = "b") shouldBe "separator"
    }

    @Test
    fun blockCard() {
        val m = contentModel { card(title = "C", id = "b", elevation = dev.kuml.ui.Elevation.Raised) { text(content = "x") } }
        has(model = m) { it.attr("data-kuml-id") == "b" && it.children.count { c -> c.name == "rect" } == 2 } shouldBe true
    }

    @Test
    fun blockDialog() {
        val m =
            contentModel { text(content = "x") }.let {
                dev.kuml.ui.dsl.ui(name = "d", lang = "en") {
                    screen(title = "S", id = "s") {
                        text(content = "x")
                        dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, id = "dlg") { text(content = "hi") }
                    }
                }
            }
        MiniXml
            .parse(
                render(model = m)
                    .second.screens
                    .single()
                    .dialogs
                    .single()
                    .svg,
            ).flatten()
            .any { it.attr("role") == "dialog" } shouldBe true
    }

    @Test
    fun blockText() {
        has(model = contentModel { text(content = "Hello", id = "b") }) { it.name == "text" && it.text.toString() == "Hello" } shouldBe true
    }

    @Test
    fun blockIcon() {
        roleOfFirst(model = contentModel { icon(name = "star", label = "Star", id = "b") }, id = "b") shouldBe "img"
        has(
            model = contentModel { icon(name = "star", id = "b") },
        ) { it.attr("data-kuml-id") == "b" && it.attr("aria-hidden") == "true" } shouldBe
            true
    }

    @Test
    fun blockSpacer() {
        has(model = contentModel { spacer(id = "b") }) { it.attr("data-kuml-id") == "b" } shouldBe true
    }

    @Test
    fun blockColumnRowBox() {
        val m =
            contentModel {
                column(id = "c") { row(id = "r") { box(id = "x") { text(content = "t") } } }
            }
        has(model = m) { it.attr("data-kuml-id") == "c" } shouldBe true
        has(model = m) { it.attr("data-kuml-id") == "r" } shouldBe true
        has(model = m) { it.attr("data-kuml-id") == "x" } shouldBe true
    }

    @Test
    fun blockImage() {
        roleOfFirst(model = contentModel { image(alt = "Pic", id = "b", ratio = AspectRatio.R4x3) }, id = "b") shouldBe "img"
    }

    @Test
    fun blockPlaceholder() {
        roleOfFirst(model = contentModel { placeholder(label = "Chart", id = "b") }, id = "b") shouldBe "img"
    }

    @Test
    fun blockStat() {
        has(model = contentModel { stat(label = "L", value = "42", id = "b") }) { it.name == "text" && it.text.toString() == "42" } shouldBe
            true
    }

    @Test
    fun blockNotice() {
        for (sev in Severity.entries) {
            val svg =
                render(model = contentModel { notice(message = "m", severity = sev, id = "b") })
                    .second.screens
                    .single()
                    .svg
            svg shouldContain "<path"
        }
        val icons =
            Severity.entries.map { sev ->
                render(model = contentModel { notice(message = "m", severity = sev, id = "b") })
                    .second.screens
                    .single()
                    .svg
                    .substringAfter("<path d=\"")
                    .substringBefore("\"")
            }
        icons.toSet().size shouldBe 4
    }

    @Test
    fun blockDetail() {
        has(model = contentModel { detail(title = "D", id = "b") { entry(label = "k", value = "v", id = "e") } }) {
            it.attr("data-kuml-id") == "e/value"
        } shouldBe true
    }

    @Test
    fun blockFormAndField() {
        val m =
            contentModel {
                form(title = "F", id = "b") { field(label = "Name", required = true, id = "n") }
            }
        roleOfFirst(model = m, id = "n/input") shouldBe "textbox"
        has(model = m) { it.attr("data-kuml-id") == "n/input" && it.attr("aria-required") == "true" } shouldBe true
        has(model = m) { it.name == "text" && it.text.toString() == "(Required)" } shouldBe true
    }

    @Test
    fun blockFieldKinds() {
        val m =
            contentModel {
                field(label = "A", kind = FieldKind.Search, id = "a")
                field(label = "B", kind = FieldKind.Number, id = "b")
                field(label = "C", kind = FieldKind.Choice(options = listOf("x")), id = "c")
                field(label = "D", kind = FieldKind.Toggle(on = true), id = "d")
            }
        roleOfFirst(model = m, id = "a/input") shouldBe "searchbox"
        roleOfFirst(model = m, id = "b/input") shouldBe "spinbutton"
        roleOfFirst(model = m, id = "c/input") shouldBe "combobox"
        roleOfFirst(model = m, id = "d/input") shouldBe "switch"
        has(model = m) { it.attr("data-kuml-id") == "d/input" && it.attr("aria-checked") == "true" } shouldBe true
    }

    @Test
    fun blockAction() {
        val m =
            contentModel {
                action(label = "Go", id = "b")
                action(label = "See", emphasis = ActionEmphasis.Link, id = "l")
            }
        roleOfFirst(model = m, id = "b") shouldBe "button"
        roleOfFirst(model = m, id = "l") shouldBe "link"
        has(model = m) { it.name == "text" && it.attr("text-decoration") == "underline" } shouldBe true
    }

    @Test
    fun blockActionIntentsDiffer() {
        val intents =
            ActionIntent.entries.map { i ->
                render(model = contentModel { action(label = "Go", intent = i, id = "b") })
                    .second.screens
                    .single()
                    .svg
                    .substringAfter("data-kuml-id=\"b\"")
                    .substringBefore("</g>")
            }
        intents.toSet().size shouldBe 3
    }

    @Test
    fun blockCollectionPresentations() {
        for (v in CollectionView.entries) {
            val m =
                contentModel {
                    collection(title = "C", presentation = v, id = "b") {
                        col(header = "A")
                        sampleRow("x", id = "r1")
                        sampleRow("y", id = "r2", state = UiState.Selected)
                    }
                }
            val rowRole =
                when (v) {
                    CollectionView.Table -> "row"
                    else -> "listitem"
                }
            roleOfFirst(model = m, id = "r1") shouldBe rowRole
            has(model = m) { it.attr("data-kuml-id") == "r2" && it.attr("aria-current") == "true" } shouldBe true
        }
    }

    @Test
    fun blockTabs() {
        val m =
            contentModel {
                tabs(label = "T", id = "b") {
                    tab(label = "One", selected = true, id = "t1") { text(content = "p1") }
                    tab(label = "Two", id = "t2") { text(content = "p2") }
                }
            }
        roleOfFirst(model = m, id = "b/list") shouldBe "tablist"
        has(model = m) { it.attr("data-kuml-id") == "t1" && it.attr("aria-selected") == "true" } shouldBe true
        has(model = m) { it.attr("data-kuml-id") == "t2" && it.attr("aria-selected") == "false" } shouldBe true
        roleOfFirst(model = m, id = "t1/panel") shouldBe "tabpanel"
    }

    @Test
    fun blockChip() {
        val m =
            contentModel {
                chip(label = "A", selectable = true, id = "a", state = UiState.Selected)
                chip(label = "B", id = "b")
            }
        has(model = m) { it.attr("data-kuml-id") == "a" && it.attr("aria-pressed") == "true" } shouldBe true
        roleOfFirst(model = m, id = "b") shouldBe null
    }
}
