@file:Suppress("RequireNamedArguments") // geometry literals

package dev.kuml.layout.bridge.note

import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

/** PAL Welle Y5: the projection rectangles of stage D (see `improveByCrossings` in [NotePlacer]). */
class NotePlacerProjectionTest :
    FunSpec({
        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        val base = rect(0f, 0f, 400f, 300f)
        val note = Size(width = 100f, height = 40f)
        val anchor = Point(x = 150f, y = 120f)

        test("four rectangles per anchor, 24 px outside each side of the content, centred on the anchor") {
            val grown = rect(-200f, -200f, 800f, 700f)
            val r = NotePlacer.projectionRects(points = listOf(anchor), baseExtent = base, extent = grown, size = note)
            r.size shouldBe 4
            r[0] shouldBe rect(100f, -64f, 100f, 40f) // above: bottom edge 24 px above the content
            r[1] shouldBe rect(100f, 324f, 100f, 40f) // below
            r[2] shouldBe rect(-124f, 100f, 100f, 40f) // left, centred on the anchor's y
            r[3] shouldBe rect(424f, 100f, 100f, 40f) // right
        }

        test("a rectangle that would grow the drawing beyond the current extent is dropped") {
            // An extent that hugs the content leaves no room for any projection; a roomy one keeps all four.
            val ext = rect(-200f, -200f, 800f, 700f)
            val tight = rect(-10f, -10f, 420f, 320f)
            val r = NotePlacer.projectionRects(points = listOf(anchor), baseExtent = base, extent = tight, size = note)
            r.shouldBeEmpty()
            val loose = NotePlacer.projectionRects(points = listOf(anchor), baseExtent = base, extent = ext, size = note)
            loose.size shouldBe 4
        }

        test("at most 16 rectangles per note, distinct, in a deterministic order") {
            val grown = rect(-500f, -500f, 1500f, 1500f)
            val pts = (0 until 8).map { Point(x = 20f + it * 40f, y = 20f + it * 30f) }
            val a = NotePlacer.projectionRects(points = pts, baseExtent = base, extent = grown, size = note)
            val b = NotePlacer.projectionRects(points = pts, baseExtent = base, extent = grown, size = note)
            (a.size <= 16) shouldBe true
            a shouldBe b
            a.distinctBy { it.origin to it.size }.size shouldBe a.size
        }

        test("a placement without lanes or crossings is unchanged by stage D and deterministic").config(timeout = 30.seconds) {
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 400f, height = 300f),
                    nodes = mapOf(NodeId("T") to NodeLayout(bounds = rect(150f, 100f, 100f, 60f))),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )

            fun run() =
                NotePlacer
                    .place(
                        layout = layout,
                        notes =
                            listOf(
                                NotePlacementInput(
                                    noteId = "n",
                                    body = "A note",
                                    anchors = listOf(NoteAnchorRef(linkId = "link:n::T", targetId = "T")),
                                ),
                            ),
                        resolver = AnchorGeometryResolver(layout),
                        obstacles = Sysml2NotePlacement.obstaclesOf(layout),
                        config = StrictNotePolicy().toConfig(NotePlacementConfig()),
                    ).layout.nodes
                    .getValue(NodeId("n"))
                    .bounds
            run() shouldBe run()
        }
    })
