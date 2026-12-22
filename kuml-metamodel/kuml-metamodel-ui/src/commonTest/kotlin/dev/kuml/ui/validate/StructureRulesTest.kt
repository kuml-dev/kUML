package dev.kuml.ui.validate

import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.nodeOf
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class StructureRulesTest {
    private fun form(
        id: String,
        children: List<UiNode> = emptyList(),
    ): UiForm = nodeOf<UiForm> { form { } }.copy(id = id, children = children)

    private fun row(
        id: String,
        children: List<UiNode> = emptyList(),
    ): UiRow = nodeOf<UiRow> { row { } }.copy(id = id, children = children)

    private fun box(
        id: String,
        children: List<UiNode> = emptyList(),
    ): UiBox = nodeOf<UiBox> { box { } }.copy(id = id, children = children)

    private fun column(
        id: String,
        children: List<UiNode> = emptyList(),
    ): UiColumn = nodeOf<UiColumn> { column { } }.copy(id = id, children = children)

    private fun card(id: String): UiCard = nodeOf<UiCard> { card { } }.copy(id = id)

    private fun section(id: String): UiSection = nodeOf<UiSection> { section { } }.copy(id = id)

    private fun tabs(id: String): UiTabs = nodeOf<UiTabs> { tabs { } }.copy(id = id)

    private fun collection(id: String): UiCollection = nodeOf<UiCollection> { collection { } }.copy(id = id)

    private fun field(id: String): UiField = nodeOf<UiField> { field(label = "L") }.copy(id = id)

    private fun withContent(vararg nodes: UiNode) = validModel().mapContent { it + nodes.toList() }

    // UI-STR-001

    @Test
    fun blankTitleIsAnError() {
        validModel().mapScreen { it.copy(title = "  ") }.shouldFireExactlyIn(prefix = "UI-STR", "UI-STR-001")
        validModel().mapScreen { it.copy(title = "Home") }.shouldNotFire("UI-STR-001")
    }

    @Test
    fun duplicateScreenIdIsReportedFromTheSecondScreenOn() {
        val model = validModel().let { it.copy(screens = it.screens + it.firstScreen().copy(title = "Other")) }
        val findings = diagnose(model = model)
        findings.map { it.ruleId } shouldBe listOf("UI-STR-001")
        findings.single().elementId shouldBe "home"
        findings.single().message shouldContain "#1"
    }

    // UI-STR-003

    private fun withNavigations(vararg labels: String?) =
        validModel().mapRegions { regions ->
            labels.mapIndexed { i, label -> handRegion(id = "nav$i", kind = RegionKind.Navigation, label = label) } + regions
        }

    @Test
    fun severalNavigationsNeedDistinctLabels() {
        withNavigations(null, null).shouldFireExactly("UI-STR-003", "UI-STR-003")
        withNavigations("Main", "Main").shouldFireExactly("UI-STR-003")
        withNavigations("Main", " Main ").shouldFireExactly("UI-STR-003")
        withNavigations("Main", "Footer links").shouldNotFire("UI-STR-003")
        withNavigations(null).shouldNotFire("UI-STR-003")
        diagnose(model = withNavigations("Main", "Main")).single().elementId shouldBe "nav1"
    }

    // UI-STR-004

    @Test
    fun duplicateTitleIsAWarningFromTheSecondScreenOn() {
        val model = validModel().let { it.copy(screens = it.screens + it.firstScreen().copy(id = "home2")) }
        model.shouldFireExactly("UI-STR-004")
        diagnose(model = model).single().screenId shouldBe "home2"
        val distinct = validModel().let { it.copy(screens = it.screens + it.firstScreen().copy(id = "home2", title = "Other")) }
        distinct.shouldNotFire("UI-STR-004")
    }

    @Test
    fun blankTitlesAreNotReportedAsDuplicates() {
        val model =
            validModel()
                .let {
                    it.copy(
                        screens = it.screens + it.firstScreen().copy(id = "home2"),
                    )
                }.mapScreen { it.copy(title = "") }
        model.shouldNotFire("UI-STR-004")
        model.shouldFire("UI-STR-001")
    }

    // UI-STR-005

    @Test
    fun formInsideFormIsAnError() {
        val model = withContent(form(id = "f1", children = listOf(form(id = "f2"))))
        model.shouldFireExactlyIn(prefix = "UI-STR", "UI-STR-005")
        diagnose(model = model).single { it.ruleId == "UI-STR-005" }.elementId shouldBe "f2"
    }

    @Test
    fun formScopeReachesThroughRowColumnAndBox() {
        withContent(
            form(id = "f1", children = listOf(row(id = "r1", children = listOf(form(id = "f2"))))),
        ).shouldFireExactlyIn(prefix = "UI-STR", "UI-STR-005")
        withContent(
            form(id = "f1", children = listOf(box(id = "b1", children = listOf(column(id = "c1", children = listOf(card("k1"))))))),
        ).shouldFireExactlyIn(prefix = "UI-STR", "UI-STR-005")
    }

    @Test
    fun cardTabsSectionAndCollectionAreForbiddenInAForm() {
        val forbidden = listOf(card("x1"), tabs("x1"), section("x1"), collection("x1"))
        for (node in forbidden) {
            val model = withContent(form(id = "f1", children = listOf(node)))
            val findings = diagnose(model = model).filter { it.ruleId.startsWith("UI-STR") }
            findings.map { it.ruleId } shouldBe listOf("UI-STR-005")
            findings.single().elementId shouldBe "x1"
        }
    }

    @Test
    fun theTraversalContinuesAfterAForbiddenNode() {
        val model = withContent(form(id = "f1", children = listOf(card("k1"), section("s1"))))
        diagnose(model = model).filter { it.ruleId == "UI-STR-005" }.map { it.elementId } shouldBe listOf("k1", "s1")
    }

    @Test
    fun legalContentInAFormIsNotReported() {
        withContent(
            form(id = "f1", children = listOf(field("a"), row(id = "r1", children = listOf(field("b"))))),
        ).shouldNotFire("UI-STR-005")
        withContent(row(id = "r1", children = listOf(form(id = "f1", children = listOf(field("a")))))).shouldNotFire("UI-STR-005")
        withContent(card("k1"), section("s1")).shouldNotFire("UI-STR-005")
    }

    @Test
    fun footerMayOnlyHoldActionsAndText() {
        val model = validModel().mapDialog { it.copy(footer = it.footer + field("ff")) }
        diagnose(model = model).filter { it.ruleId == "UI-STR-005" }.map { it.elementId } shouldBe listOf("ff")
        validModel().mapDialog { it.copy(footer = it.footer + handText(id = "ft")) }.shouldNotFire("UI-STR-005")
    }

    @Test
    fun collectionSlotsAllowOnlyTheSixBlocks() {
        val slots = CollectionSlots(empty = listOf(form(id = "sf")), loading = listOf(handText(id = "st")), error = null)
        val model = withContent(collection("c1").copy(slots = slots))
        diagnose(model = model).filter { it.ruleId == "UI-STR-005" }.map { it.elementId } shouldBe listOf("sf")
        val legal = CollectionSlots(empty = listOf(handText(id = "e1"), handAction(id = "e2")), loading = null, error = null)
        withContent(collection("c1").copy(slots = legal)).shouldNotFire("UI-STR-005")
    }

    // UI-STR-006

    @Test
    fun validLanguageTags() {
        for (tag in listOf(
            "de",
            "en-US",
            "zh-Hant-TW",
            "de-CH-1996",
            "es-419",
            "sl-rozaj-biske",
            "x-private",
            "zh-cmn-Hans",
            "en-a-bbb-x-priv",
            "EN-us",
        )) {
            validModel().copy(lang = tag).shouldNotFire("UI-STR-006")
        }
    }

    @Test
    fun invalidLanguageTags() {
        for (tag in listOf(
            "",
            " ",
            "e",
            "english",
            "de_DE",
            "en-",
            "123",
            "en-US-US",
            "-en",
            "en--US",
            "x-",
            "en-a",
            "i-klingon",
            "de DE",
        )) {
            validModel().copy(lang = tag).shouldFire("UI-STR-006")
        }
    }

    @Test
    fun overlongTagIsRejectedAndIsNotShownInFull() {
        val tag = "en-" + "a".repeat(300)
        val finding = diagnose(model = validModel().copy(lang = tag)).single()
        finding.ruleId shouldBe "UI-STR-006"
        finding.screenId shouldBe null
        (finding.message.length < 200) shouldBe true
    }

    // UI-STR-008

    @Test
    fun secondHeaderContentOrFooterIsAnError() {
        val header =
            validModel().mapRegions {
                listOf(handRegion(id = "h1", kind = RegionKind.Header), handRegion(id = "h2", kind = RegionKind.Header)) +
                    it
            }
        header.shouldFireExactly("UI-STR-008")
        diagnose(model = header).single().elementId shouldBe "h2"
        val content = validModel().mapRegions { it + handRegion(id = "c2", kind = RegionKind.Content) }
        content.shouldFireExactly("UI-STR-008")
        val footer =
            validModel().mapRegions {
                it + handRegion(id = "f1", kind = RegionKind.Footer) +
                    handRegion(id = "f2", kind = RegionKind.Footer)
            }
        footer.shouldFireExactly("UI-STR-008")
        validModel().mapRegions { it + handRegion(id = "f1", kind = RegionKind.Footer) }.shouldNotFire("UI-STR-008")
    }

    @Test
    fun missingContentRegionIsAnError() {
        val model = validModel().mapRegions { emptyList() }
        val findings = diagnose(model = model).filter { it.ruleId == "UI-STR-008" }
        findings.single().elementId shouldBe null
        findings.single().message shouldContain "no Content"
    }

    // UI-STR-009

    @Test
    fun regionsOutOfCanonicalOrderAreReportedOncePerScreen() {
        val model =
            validModel().mapRegions {
                listOf(handRegion(id = "foot", kind = RegionKind.Footer)) + it +
                    handRegion(id = "head", kind = RegionKind.Header)
            }
        val findings = diagnose(model = model).filter { it.ruleId == "UI-STR-009" }
        findings.map { it.elementId } shouldBe listOf("home.content")
        findings.single().message shouldContain "Header, Navigation, Content, Footer"
    }

    @Test
    fun navigationsMayStandInAnyOrderAmongThemselves() {
        val model =
            validModel().mapRegions {
                listOf(
                    handRegion(id = "n1", kind = RegionKind.Navigation, label = "A"),
                    handRegion(id = "n2", kind = RegionKind.Navigation, label = "B"),
                ) +
                    it
            }
        model.shouldNotFire("UI-STR-009")
        validModel()
            .mapRegions {
                listOf(handRegion(id = "h", kind = RegionKind.Header)) + it +
                    handRegion(id = "f", kind = RegionKind.Footer)
            }.shouldNotFire("UI-STR-009")
    }

    @Test
    fun theBuilderModelHasNoFindings() {
        diagnose(model = validModel()) shouldBe emptyList()
        ruleIds(model = validModel().copy(lang = "")) shouldContain "UI-STR-006"
    }
}
