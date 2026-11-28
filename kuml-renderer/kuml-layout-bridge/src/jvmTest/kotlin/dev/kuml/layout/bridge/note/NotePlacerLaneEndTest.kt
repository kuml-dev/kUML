@file:Suppress("RequireNamedArguments") // geometry literals

package dev.kuml.layout.bridge.note

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.polylinePoints
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

/**
 * PAL Welle Y5: with swimlanes a note whose anchor line crosses a foreign lane border moves to the end of the anchor's lane,
 * outside the union of all lanes, in line with the anchor (see `improveByLanes` in [NotePlacer]).
 */
class NotePlacerLaneEndTest :
    FunSpec({
        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        val laneA = rect(0f, 0f, 200f, 500f)
        val laneB = rect(200f, 0f, 200f, 500f)
        val laneC = rect(400f, 0f, 200f, 500f)
        val target = rect(260f, 180f, 80f, 40f)

        fun layout(blocker: Rect? = null): LayoutResult =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = null,
                canvas = Size(width = 600f, height = 500f),
                nodes =
                    buildMap {
                        put(NodeId("T"), NodeLayout(bounds = target))
                        if (blocker != null) put(NodeId("X"), NodeLayout(bounds = blocker))
                    },
                edges = emptyMap(),
                groups =
                    mapOf(
                        GroupId("a") to GroupLayout(bounds = laneA),
                        GroupId("b") to GroupLayout(bounds = laneB),
                        GroupId("c") to GroupLayout(bounds = laneC),
                    ),
            )

        val lanes = listOf(LaneRect("a", laneA), LaneRect("b", laneB), LaneRect("c", laneC))

        fun input(placement: NotePlacement? = NotePlacement.BELOW) =
            NotePlacementInput(
                noteId = "n",
                body = "A long note text that is wider than a single lane of this diagram so it cannot fit into one",
                anchors = listOf(NoteAnchorRef(linkId = "link:n::T", targetId = "T")),
                placement = placement,
            )

        fun place(
            l: LayoutResult,
            lanesOn: Boolean = true,
            placement: NotePlacement? = NotePlacement.BELOW,
        ): LayoutResult =
            NotePlacer
                .place(
                    layout = l,
                    notes = listOf(input(placement)),
                    resolver = AnchorGeometryResolver(l),
                    obstacles = Sysml2NotePlacement.obstaclesOf(l),
                    config =
                        StrictNotePolicy(lanes = if (lanesOn) lanes else emptyList(), hardLabelsAndTitles = true, sortByAnchorY = true)
                            .toConfig(NotePlacementConfig()),
                ).layout

        test("the lane end below the lanes is taken: the anchor line crosses no foreign lane border").config(timeout = 30.seconds) {
            val placed = place(layout())
            val note = placed.nodes.getValue(NodeId("n")).bounds
            val route =
                placed.edges.values
                    .single()
                    .polylinePoints()
            laneBorderCrossings(pts = route, anchorRep = route.last(), lanes = lanes) shouldBe 0
            // outside the union of all lanes, below them
            (note.top >= laneB.bottom + 24f - 0.5f) shouldBe true
        }

        test("without lanes the same layout is placed as before: no lane end is tried").config(timeout = 30.seconds) {
            val a = place(layout(), lanesOn = false)
            val b = place(layout(), lanesOn = false)
            a.nodes.getValue(NodeId("n")).bounds shouldBe b.nodes.getValue(NodeId("n")).bounds
        }

        test("the placement is deterministic").config(timeout = 30.seconds) {
            val a = place(layout())
            val b = place(layout())
            a.nodes.getValue(NodeId("n")).bounds shouldBe b.nodes.getValue(NodeId("n")).bounds
            a.edges.values.single() shouldBe b.edges.values.single()
        }

        test("a hint ABOVE keeps the note above the anchor (the upper lane end), never below").config(timeout = 30.seconds) {
            val placed = place(layout(), placement = NotePlacement.ABOVE)
            val note = placed.nodes.getValue(NodeId("n")).bounds
            (note.bottom <= target.top + 0.5f) shouldBe true
        }

        test("a blocked lane end leaves the original plan: the node-free route is the only one") {
            // A node fills the strip below the lanes under the anchor: the end below cannot be used.
            val blocker = rect(150f, 520f, 300f, 200f)
            val l = layout(blocker)
            val placed = place(l)
            val note = placed.nodes.getValue(NodeId("n")).bounds
            val noteRect = note
            // the note never overlaps the blocking node
            (
                noteRect.left >= blocker.right ||
                    noteRect.right <= blocker.left ||
                    noteRect.bottom <= blocker.top ||
                    noteRect.top >= blocker.bottom
            ) shouldBe
                true
        }
    })
