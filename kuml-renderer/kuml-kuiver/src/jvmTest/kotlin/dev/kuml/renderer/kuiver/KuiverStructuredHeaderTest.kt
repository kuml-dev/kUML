package dev.kuml.renderer.kuiver

import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.kuiver.uml.structHeaderAlignment
import dev.kuml.renderer.kuiver.uml.structHeaderTextAlign
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** UML-0094: the header position of a structured node in the Kuiver renderer. */
class KuiverStructuredHeaderTest {
    @Test
    fun `the band data is handed through unchanged and the alignments map one to one`() {
        val band =
            UmlActivityFrameGeometry.StructuredBand(
                id = "s",
                name = "Order",
                rect = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 100f)),
                headerHeight = UmlActivityFrameGeometry.STRUCT_HEAD,
                labelAlign = UmlActivityFrameGeometry.HeaderAlign.END,
                labelKnockout = true,
            )
        val plan =
            UmlActivityFrameGeometry.Plan(
                activity = dev.kuml.uml.UmlActivity(id = "A", name = "A"),
                frame = band.rect,
                extraLine = null,
                structured = listOf(band),
            )
        KuiverActivityFrames.structuredIndex(listOf(plan)).getValue("s") shouldBe band
        structHeaderAlignment(UmlActivityFrameGeometry.HeaderAlign.CENTER) shouldBe Alignment.CenterHorizontally
        structHeaderAlignment(UmlActivityFrameGeometry.HeaderAlign.START) shouldBe Alignment.Start
        structHeaderAlignment(UmlActivityFrameGeometry.HeaderAlign.END) shouldBe Alignment.End
        structHeaderTextAlign(UmlActivityFrameGeometry.HeaderAlign.END) shouldBe TextAlign.End
    }
}
