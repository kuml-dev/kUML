@file:Suppress("RequireNamedArguments") // geometry literals

package dev.kuml.layout.bridge.note

import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** PAL Welle Y5: [laneBorderCrossings] mirrors the K2 swimlane check of the measuring detector. */
class ObstacleIndexLaneBorderTest :
    FunSpec({
        fun p(
            x: Float,
            y: Float,
        ) = Point(x = x, y = y)

        fun lane(
            id: String,
            x: Float,
            w: Float,
        ) = LaneRect(id = id, rect = Rect(origin = Point(x = x, y = 0f), size = Size(width = w, height = 400f)))

        val lanes = listOf(lane("a", 0f, 100f), lane("b", 100f, 100f), lane("c", 200f, 100f))

        test("a line from outside the lanes straight to its anchor in a lane crosses no foreign lane") {
            val pts = listOf(p(150f, 450f), p(150f, 200f))
            laneBorderCrossings(pts = pts, anchorRep = pts.last(), lanes = lanes) shouldBe 0
        }

        test("a line that crosses a foreign lane border counts that lane once") {
            // From lane c into lane a: crosses the borders of b (twice) and of c (the own lane of the note), anchor lies in a.
            val pts = listOf(p(250f, 100f), p(50f, 100f))
            laneBorderCrossings(pts = pts, anchorRep = pts.last(), lanes = lanes) shouldBe 2
        }

        test("crossing the same foreign lane twice still counts once") {
            val pts = listOf(p(50f, 100f), p(150f, 100f), p(150f, 200f), p(50f, 200f), p(50f, 300f))
            // anchor in lane a; the line enters and leaves lane b: its border is crossed several times, counted once
            laneBorderCrossings(pts = pts, anchorRep = p(50f, 300f), lanes = lanes) shouldBe 1
        }

        test("a line outside every lane crosses nothing") {
            val pts = listOf(p(-50f, 500f), p(350f, 500f))
            laneBorderCrossings(pts = pts, anchorRep = p(350f, 500f), lanes = lanes) shouldBe 0
        }

        test("the owner tolerance: an anchor 1 px outside its lane still counts as inside, 2 px does not") {
            val pts = listOf(p(300f, 450f), p(100.5f, 100f))
            // anchor 0.5 px outside lane b on its left border: within the margin, b is skipped
            laneBorderCrossings(pts = pts, anchorRep = pts.last(), lanes = lanes, margin = 1.5f) shouldBe
                laneBorderCrossings(pts = pts, anchorRep = p(101f, 100f), lanes = lanes, margin = 1.5f)
            val far = listOf(p(300f, 450f), p(98f, 100f))
            // 2 px left of lane b: b is no owner (margin 1.5) and the line crosses its border
            laneBorderCrossings(pts = far, anchorRep = far.last(), lanes = lanes, margin = 1.5f) shouldBe 2
        }
    })
