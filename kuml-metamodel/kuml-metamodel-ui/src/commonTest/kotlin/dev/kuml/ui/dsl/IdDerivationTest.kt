package dev.kuml.ui.dsl

import dev.kuml.ui.FocusTarget
import dev.kuml.ui.RegionKind
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class IdDerivationTest {
    @Test
    fun explicitElementIdEqualToDerivedScreenIdIsRejected() {
        val e =
            shouldThrow<UiBuildException> {
                ui(name = "m", lang = "en") {
                    screen(title = "Home") { text(content = "x", id = "home") }
                }
            }
        e.ruleId shouldBe "UI-ID-005"
    }

    @Test
    fun explicitElementIdEqualToExplicitScreenIdIsRejected() {
        val e =
            shouldThrow<UiBuildException> {
                ui(name = "m", lang = "en") {
                    screen(title = "Home", id = "start") { text(content = "x", id = "start") }
                }
            }
        e.ruleId shouldBe "UI-ID-005"
    }

    @Test
    fun shortFormAndExplicitContentRegionGiveIdenticalIds() {
        val short =
            ui(name = "m", lang = "en") {
                screen(title = "Home") { section(title = "Intro") { text(content = "x") } }
            }
        val explicit =
            ui(name = "m", lang = "en") {
                screen(title = "Home") {
                    region(kind = RegionKind.Content) { section(title = "Intro") { text(content = "x") } }
                }
            }
        allIds(short) shouldBe listOf("home", "home.content", "home.intro", "home.intro.text")
        allIds(explicit) shouldBe allIds(short)
    }

    @Test
    fun regionsAreSegmentsExceptContent() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = RegionKind.Footer) { text(content = "f") }
                    region(kind = RegionKind.Content) { text(content = "c") }
                    region(kind = RegionKind.Navigation) { action(label = "Home") }
                    region(kind = RegionKind.Header) { text(content = "h") }
                    region(kind = RegionKind.Navigation) { action(label = "Home") }
                }
            }
        allIds(model) shouldBe
            listOf(
                "s",
                "s.header",
                "s.header.text",
                "s.navigation",
                "s.navigation.home",
                "s.navigation-2",
                "s.navigation-2.home",
                "s.content",
                "s.text",
                "s.footer",
                "s.footer.text",
            )
    }

    @Test
    fun explicitContentRegionIdStillSkipsThePath() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") { region(kind = RegionKind.Content, id = "main") { text(content = "t") } }
            }
        allIds(model) shouldBe listOf("s", "main", "s.text")
    }

    @Test
    fun reservedSegmentsGetTheKindPrefix() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    section(title = "Footer") { }
                    section(title = "Content") { }
                    section(title = "Header") { }
                    card(title = "Navigation") { }
                }
            }
        allIds(model).drop(2) shouldBe listOf("s.section-footer", "s.section-content", "s.section-header", "s.card-navigation")
    }

    @Test
    fun dialogChildrenAndFooter() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    dialog(title = "Help", returnFocusTo = FocusTarget.ScreenStart) {
                        text(content = "body")
                        section(title = "Footer") { }
                        footer { action(label = "X") }
                    }
                }
            }
        allIds(model).drop(2) shouldBe listOf("s.help", "s.help.text", "s.help.section-footer", "s.help.footer.x")
    }

    @Test
    fun partsOfCollectionDetailAndTabs() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    collection(title = "Users") {
                        col(header = "Name")
                        col(header = "Age")
                        sampleRow("a", "1")
                        sampleRow("b", "2", id = "second")
                        whenEmpty { text(content = "none") }
                        whenLoading { notice(message = "wait", title = "Hold on") }
                        whenError { text(content = "e") }
                    }
                    detail(title = "Facts") {
                        entry(label = "A", value = "1")
                        entry(label = "B", value = "2", id = "bee")
                    }
                    tabs(label = "Main") {
                        tab(label = "One") { text(content = "x") }
                        tab(label = "Two", id = "t2") { text(content = "y") }
                    }
                    tabs { }
                }
            }
        allIds(model).drop(2) shouldBe
            listOf(
                "s.users",
                "s.users.col.name",
                "s.users.col.age",
                "s.users.row.1",
                "second",
                "s.users.empty.text",
                "s.users.loading.hold-on",
                "s.users.error.text",
                "s.facts",
                "s.facts.a",
                "bee",
                "s.main",
                "s.main.one",
                "s.main.one.text",
                "t2",
                "t2.text",
                "s.tabs",
            )
    }

    @Test
    fun explicitParentIdIsThePathOfItsChildren() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "Login", id = "reset") {
                    section(title = "Outer", id = "out") { text(content = "x") }
                }
            }
        allIds(model) shouldBe listOf("reset", "reset.content", "out", "out.text")
    }

    @Test
    fun kindFallbacksCollideSilently() {
        val r =
            resolved {
                screen(title = "S") {
                    text(content = "a")
                    text(content = "b")
                    action(label = "日本")
                    action(label = "\uD83D\uDE00")
                }
            }
        allIds(r.model).drop(2) shouldBe listOf("s.text", "s.text-2", "s.action", "s.action-2")
        r.warnings shouldBe emptyList()
    }

    @Test
    fun suffixesFollowModelOrderNotSourceOrder() {
        val r =
            resolved {
                screen(title = "S") {
                    dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart) { }
                    section(title = "Hilfe") { }
                }
            }
        val screen = r.model.screens.single()
        screen.regions
            .single()
            .children
            .single()
            .id shouldBe "s.hilfe"
        screen.dialogs.single().id shouldBe "s.hilfe-2"
        r.warnings.map { it.ruleId to it.elementId } shouldBe listOf("UI-ID-002" to "s.hilfe-2")
    }

    @Test
    fun labelledCollisionsWarn() {
        val r =
            resolved {
                screen(title = "S") {
                    section(title = "Same") { }
                    section(title = "Same") { }
                    section(title = "Footer") { }
                    section(title = "Footer") { }
                }
            }
        allIds(r.model).drop(2) shouldBe listOf("s.same", "s.same-2", "s.section-footer", "s.section-footer-2")
        r.warnings.map { it.elementId } shouldBe listOf("s.same-2", "s.section-footer-2")
        r.warnings.all { it.ruleId == "UI-ID-002" && it.screenId == "s" } shouldBe true
    }

    @Test
    fun duplicateColumnHeadersWarnButRowsDoNot() {
        val r =
            resolved {
                screen(title = "S") {
                    collection {
                        col(header = "Name")
                        col(header = "Name")
                        sampleRow("a")
                        sampleRow("a")
                    }
                }
            }
        r.warnings.map { it.elementId } shouldBe listOf("s.collection.col.name-2")
    }

    @Test
    fun screenCollisions() {
        val r =
            resolved {
                screen(title = "A") { }
                screen(title = "A") { }
                screen(title = "B", id = "a-3") { }
                screen(title = "A") { }
                screen(title = "日本") { }
            }
        r.model.screens.map { it.id } shouldBe listOf("a", "a-2", "a-3", "a-4", "screen")
        r.warnings.map { it.elementId } shouldBe listOf("a-2", "a-4")
    }

    @Test
    fun explicitScreenIdIsReservedBeforeDerivation() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "A") { }
                screen(title = "B", id = "a") { }
            }
        m.screens.map { it.id } shouldBe listOf("a-2", "a")
    }

    @Test
    fun explicitIdOnAChildStaysUnchanged() {
        val m = ui(name = "m", lang = "en") { screen(title = "S") { text(content = "t", id = "hello") } }
        allIds(m) shouldBe listOf("s", "s.content", "hello")
    }

    @Test
    fun buildingTwiceGivesEqualModelsWithUniqueIdsWithoutBuildKeys() {
        fun build() =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    text(content = "a")
                    text(content = "b", id = "x")
                    section(title = "S") { text(content = "a") }
                }
                screen(title = "S") { text(content = "a") }
            }
        build() shouldBe build()
        val ids = allIds(build())
        ids.size shouldBe ids.toSet().size
        ids.none { it.contains("~") } shouldBe true
    }
}
