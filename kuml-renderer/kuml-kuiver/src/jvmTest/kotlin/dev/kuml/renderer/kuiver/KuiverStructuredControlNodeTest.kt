package dev.kuml.renderer.kuiver

import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D7: the structured control nodes in the Kuiver renderer (shape, accessibility text, frame data). */
class KuiverStructuredControlNodeTest {
    private fun node(
        kind: UmlActivityNodeKind,
        tweak: (UmlActivityNode) -> UmlActivityNode = { it },
    ) = tweak(UmlActivityNode(id = "n", name = "Pick", kind = kind, isStructured = true))

    @Test
    fun `the three kinds are drawn as an action when they have no frame`() {
        for (kind in listOf(UmlActivityNodeKind.CONDITIONAL_NODE, UmlActivityNodeKind.LOOP_NODE, UmlActivityNodeKind.SEQUENCE_NODE)) {
            KuiverActivityNodes.shapeOf(kind) shouldBe KuiverActivityNodes.Shape.ACTION
        }
    }

    @Test
    fun `the accessibility text names the kind and the flags`() {
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.SEQUENCE_NODE)) shouldBe "sequence node Pick"
        KuiverActivityNodes.description(
            node = node(kind = UmlActivityNodeKind.CONDITIONAL_NODE) { it.copy(isAssured = true, isDeterminate = true) },
        ) shouldBe
            "conditional node Pick, assured, determinate"
        KuiverActivityNodes.description(node = node(kind = UmlActivityNodeKind.LOOP_NODE) { it.copy(isTestedFirst = true) }) shouldBe
            "loop node Pick, tested first"
    }

    @Test
    fun `the control details of a band are handed through unchanged`() {
        val control =
            UmlActivityFrameGeometry.ControlDetails(
                kind = UmlActivityNodeKind.LOOP_NODE,
                varsLine = "vars: n",
                lines =
                    listOf(
                        UmlActivityFrameGeometry.ControlLine(
                            from = Point(x = 0f, y = 50f),
                            to = Point(x = 200f, y = 50f),
                            strokeWidth = 1f,
                        ),
                    ),
                labels = emptyList(),
                badges = emptyList(),
                pins = emptyList(),
            )
        val band =
            UmlActivityFrameGeometry.StructuredBand(
                id = "L",
                name = "Loop",
                rect = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 200f, height = 100f)),
                headerHeight = UmlActivityFrameGeometry.STRUCT_HEAD,
                keyword = "«loop»",
                control = control,
            )
        val plan =
            UmlActivityFrameGeometry.Plan(
                activity = UmlActivity(id = "A", name = "A"),
                frame = band.rect,
                extraLine = null,
                structured = listOf(band),
            )
        KuiverActivityFrames.structuredIndex(listOf(plan)).getValue("L").control shouldBe control
    }
}
