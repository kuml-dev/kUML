package dev.kuml.ui.validate

import dev.kuml.ui.UiSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class ScopeVocabularyRulesTest {
    // UI-VOC-011

    @Test
    fun aFieldOutsideAFormIsAWarningAndInsideAFormIsFine() {
        content(hField(id = "f")).findings(prefix = "UI-VOC-011").single().elementId shouldBe "f"
        content(hForm(id = "fo", hField(id = "f"), handAction(id = "ok"))).shouldNotFire("UI-VOC-011")
        content(hForm(id = "fo", hRow(id = "r", hField(id = "f"), hField(id = "g")), handAction(id = "ok"))).shouldNotFire("UI-VOC-011")
    }

    @Test
    fun aFieldInADialogBodyIsOutsideAFormUnlessAFormWrapsIt() {
        val bare = validModel().mapDialog { it.copy(children = it.children + hField(id = "df")) }
        bare.findings(prefix = "UI-VOC-011").single().elementId shouldBe "df"
        val wrapped =
            validModel().mapDialog {
                it.copy(
                    children =
                        it.children + hForm(id = "dform", hField(id = "df"), handAction(id = "dok")),
                )
            }
        wrapped.shouldNotFire("UI-VOC-011")
    }

    // UI-VOC-012

    @Test
    fun aFormNeedsAnActionAnywhereBelowIt() {
        content(hForm(id = "fo", hField(id = "f"))).findings(prefix = "UI-VOC-012").single().elementId shouldBe "fo"
        content(hForm(id = "fo", hField(id = "f"), handAction(id = "ok"))).shouldNotFire("UI-VOC-012")
        content(hForm(id = "fo", hColumn(id = "c", hRow(id = "r", handAction(id = "ok"))))).shouldNotFire("UI-VOC-012")
    }

    @Test
    fun anActionOfAnInnerFormCountsForTheOuterFormToo() {
        val model = content(hForm(id = "outer", hForm(id = "inner", handAction(id = "ok"))))
        model.findings(prefix = "UI-VOC-012").map { it.elementId } shouldBe emptyList()
        val noAction = content(hForm(id = "outer", hForm(id = "inner")))
        noAction.findings(prefix = "UI-VOC-012").map { it.elementId }.toSet() shouldBe setOf("outer", "inner")
    }

    @Test
    fun aDetailNeedsEntries() {
        content(hDetail("d")).findings(prefix = "UI-VOC-012").single().elementId shouldBe "d"
        val entry = dev.kuml.ui.DetailEntry(id = "e1", label = "L", value = "V")
        content(hDetail("d").copy(entries = listOf(entry))).shouldNotFire("UI-VOC-012")
    }

    // UI-VOC-013

    @Test
    fun twoPrimaryActionsInTheContentRegionAreOneFindingOnTheSecond() {
        val model = content(primary("p1"), primary("p2"), primary("p3"))
        val finding = model.findings(prefix = "UI-VOC-013").single()
        finding.elementId shouldBe "p2"
        finding.message shouldContain "3 primary"
        content(primary("p1"), handAction(id = "s")).shouldNotFire("UI-VOC-013")
    }

    @Test
    fun aPrimaryActionInAFormCountsForTheFormOnly() {
        content(primary("p1"), hForm(id = "fo", primary("p2"))).shouldNotFire("UI-VOC-013")
        content(hForm(id = "fo", primary("p1"), primary("p2"))).findings(prefix = "UI-VOC-013").single().elementId shouldBe "p2"
    }

    @Test
    fun theCountReachesThroughContainersAndEachNodeCountsOnce() {
        content(primary("p1"), hColumn(id = "c", hRow(id = "r", primary("p2")))).findings(prefix = "UI-VOC-013").single().elementId shouldBe
            "p2"
        content(hBox(id = "b", primary("p1"))).shouldNotFire("UI-VOC-013")
    }

    @Test
    fun regionsAndDialogsAreScopesOfTheirOwn() {
        val header = handRegion(id = "hdr", kind = dev.kuml.ui.RegionKind.Header, children = listOf(primary("h1")))
        val model = content(primary("p1")).mapRegions { listOf(header) + it }
        model.shouldNotFire("UI-VOC-013")
        val dialog = validModel().mapDialog { it.copy(footer = it.footer + primary("d1") + primary("d2")) }
        dialog.findings(prefix = "UI-VOC-013").single().elementId shouldBe "d2"
        content(primary("p1")).mapDialog { it.copy(footer = it.footer + primary("d1")) }.shouldNotFire("UI-VOC-013")
    }

    // UI-VOC-015

    @Test
    fun aRowOfFieldsOutsideAFormIsReported() {
        content(hRow(id = "r", hField(id = "a"), hField(id = "b"))).findings(prefix = "UI-VOC-015").single().elementId shouldBe "r"
        content(hForm(id = "fo", hRow(id = "r", hField(id = "a"), hField(id = "b")), handAction(id = "ok"))).shouldNotFire("UI-VOC-015")
        content(hRow(id = "r", hField(id = "a"), handText(id = "t"))).shouldNotFire("UI-VOC-015")
        content(hColumn(id = "c", hField(id = "a"))).shouldFire("UI-VOC-015")
        content(hBox(id = "b", hField(id = "a"))).shouldFire("UI-VOC-015")
    }

    @Test
    fun aRowOfActionsInTheDialogBodyIsReportedButNotInTheFooterOrContent() {
        val body = validModel().mapDialog { it.copy(children = it.children + hRow(id = "r", handAction(id = "a"), handAction(id = "b"))) }
        body.findings(prefix = "UI-VOC-015").single().elementId shouldBe "r"
        val footer = validModel().mapDialog { it.copy(footer = it.footer + hRow(id = "r", handAction(id = "a"), handAction(id = "b"))) }
        footer.shouldNotFire("UI-VOC-015")
        content(hRow(id = "r", handAction(id = "a"), handAction(id = "b"))).shouldNotFire("UI-VOC-015")
        val nested = validModel().mapDialog { it.copy(children = it.children + hColumn(id = "c", hRow(id = "r", handAction(id = "a")))) }
        nested.shouldNotFire("UI-VOC-015")
    }

    @Test
    fun aRowOfFillingChildrenIsAHandMadeSetOfColumns() {
        val fill = UiSize.Fill(weight = 1)
        content(hRow(id = "r", handText(id = "a").copy(width = fill), handText(id = "b").copy(width = fill)))
            .findings(prefix = "UI-VOC-015")
            .single()
            .elementId shouldBe "r"
        content(hRow(id = "r", handText(id = "a").copy(width = fill))).shouldNotFire("UI-VOC-015")
        content(hRow(id = "r", handText(id = "a").copy(width = fill), handText(id = "b"))).shouldNotFire("UI-VOC-015")
        content(hRow(id = "r", handText(id = "a"), handText(id = "b"))).shouldNotFire("UI-VOC-015")
        content(hColumn(id = "c", handText(id = "a").copy(width = fill), handText(id = "b").copy(width = fill))).shouldNotFire("UI-VOC-015")
    }

    @Test
    fun emptyContainersAndTextRowsNeverTrigger() {
        content(hRow(id = "r"), hColumn(id = "c"), hBox(id = "b")).shouldNotFire("UI-VOC-015")
        content(hRow(id = "r", handText(id = "a"), handText(id = "b"))).shouldNotFire("UI-VOC-015")
    }
}
