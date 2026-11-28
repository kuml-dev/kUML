@file:Suppress("RequireNamedArguments") // geometry literals

package dev.kuml.layout.bridge.note

import dev.kuml.c4.model.C4Model
import dev.kuml.c4.model.C4Person
import dev.kuml.c4.model.C4SoftwareSystem
import dev.kuml.c4.model.SystemContextDiagram
import dev.kuml.core.model.note.KumlNote
import dev.kuml.core.model.note.KumlNoteLink
import dev.kuml.core.model.note.NoteKind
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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.math.ceil

private fun r(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

/**
 * PAL Welle Y7: a system boundary frame whose only member covers the whole inside (no slot for a note, whatever the clearance
 * rule says) grows by one note strip on the side nearest to the anchor. The frame is x 400..1000, y 100..734; the member is
 * x 412..988, y 146..722, so its centre is 300 px from the right line, from the left line and from the bottom line (a tie, the
 * order RIGHT, BOTTOM, LEFT decides). Blockers sit 10..20 px outside a frame line, inside every possible strip.
 */
class C4FrameGrowthTest :
    FunSpec({
        val frame = r(x = 400f, y = 100f, w = 600f, h = 634f)
        val member = r(x = 412f, y = 146f, w = 576f, h = 576f)
        val blockRight = r(x = 1020f, y = 300f, w = 40f, h = 40f)
        val blockBottom = r(x = 600f, y = 754f, w = 40f, h = 40f)
        val blockLeft = r(x = 340f, y = 300f, w = 40f, h = 40f)
        val gridStep = 4f

        fun layoutOf(
            nodes: Map<String, Rect>,
            frameRect: Rect = frame,
        ) = LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = null,
            canvas = Size(width = 1600f, height = 1100f),
            nodes = nodes.entries.associate { (k, v) -> NodeId(k) to NodeLayout(bounds = v) },
            edges = emptyMap(),
            groups = mapOf(GroupId("frame") to GroupLayout(bounds = frameRect)),
        )

        fun modelOf(vararg notes: Triple<String, String, NotePlacement?>): C4Model {
            val targets = notes.map { it.second }
            return C4Model(
                id = "m",
                name = "Model",
                elements =
                    listOf(
                        C4Person(id = "a", name = "Member"),
                        C4SoftwareSystem(id = "ext", name = "External"),
                    ),
                notes =
                    notes.map { (id, _, placement) ->
                        KumlNote(id = id, body = "Note $id text", sourceLine = 1, placement = placement)
                    },
                noteLinks = notes.mapIndexed { i, n -> KumlNoteLink(id = "l-${n.first}", noteId = n.first, targetId = targets[i]) },
            )
        }

        val diagram = SystemContextDiagram(id = "d", name = "Context", elements = listOf("a", "ext"))

        fun shiftFor(
            id: String,
            vertical: Boolean,
        ): Float {
            val size =
                DefaultNoteMeasure.measure(
                    body = "Note $id text",
                    maxWidth = NotePlacementConfig().maxNoteWidth,
                    kind = NoteKind.NOTE,
                )
            val dim = if (vertical) size.height else size.width
            return ceil((dim + 12f + 12f) / gridStep) * gridStep
        }

        fun run(
            layout: LayoutResult,
            vararg notes: Triple<String, String, NotePlacement?>,
        ): NotePlacementResult = C4NotePlacement.place(model = modelOf(*notes), diagram = diagram, layout = layout)

        fun rounded(v: Float) = Math.round(v * 100f) / 100f

        // The placer translates the whole layout when a note lands at negative coordinates; all asserts are in input coordinates.
        fun NotePlacementResult.untranslated(b: Rect): Rect =
            r(x = rounded(b.left - dx), y = rounded(b.top - dy), w = rounded(b.size.width), h = rounded(b.size.height))

        fun NotePlacementResult.frameBounds(): Rect = untranslated(layout.groups.getValue(GroupId("frame")).bounds)

        fun NotePlacementResult.noteRect(id: String): Rect = untranslated(layout.nodes.getValue(NodeId(id)).bounds)

        fun NotePlacementResult.nodeRect(id: String): Rect = untranslated(layout.nodes.getValue(NodeId(id)).bounds)

        fun inside(
            note: Rect,
            f: Rect,
        ) = note.left >= f.left + 12f - 0.01f &&
            note.right <= f.right - 12f + 0.01f &&
            note.top >= f.top + 12f - 0.01f &&
            note.bottom <= f.bottom - 12f + 0.01f

        val base = mapOf("a" to member, "ext" to r(x = 40f, y = 900f, w = 120f, h = 60f))

        test("a tie between the sides goes to the right; the other three lines stay, the note lies in the strip") {
            val res = run(layoutOf(base), Triple("n1", "a", null))
            val shift = shiftFor(id = "n1", vertical = false)
            val f = res.frameBounds()
            f shouldBe r(x = frame.left, y = frame.top, w = frame.size.width + shift, h = frame.size.height)
            (shift % gridStep) shouldBe 0f
            inside(res.noteRect("n1"), f) shouldBe true
            (res.noteRect("n1").left >= frame.right - 0.01f) shouldBe true
        }

        test("the nearest side wins: a member nearer the bottom line grows the frame downwards") {
            val tall = r(x = 400f, y = 100f, w = 600f, h = 500f) // bottom line at 600, member centre y = 434 -> 166 px, right 300
            val inner = r(x = 412f, y = 146f, w = 576f, h = 442f)
            val res = run(layoutOf(mapOf("a" to inner, "ext" to base.getValue("ext")), frameRect = tall), Triple("n1", "a", null))
            val shift = shiftFor(id = "n1", vertical = true)
            res.frameBounds() shouldBe r(x = 400f, y = 100f, w = 600f, h = 500f + shift)
            (res.noteRect("n1").top >= 600f - 0.01f) shouldBe true
        }

        test("a blocked side falls to the next one; the top is never used") {
            val rightBlocked = run(layoutOf(base + ("br" to blockRight)), Triple("n1", "a", null))
            rightBlocked.frameBounds().let {
                it.left shouldBe frame.left
                it.top shouldBe frame.top
                it.right shouldBe frame.right
                it.bottom shouldBe frame.bottom + shiftFor(id = "n1", vertical = true)
            }
            val twoBlocked = run(layoutOf(base + ("br" to blockRight) + ("bb" to blockBottom)), Triple("n1", "a", null))
            twoBlocked.frameBounds().let {
                it.left shouldBe frame.left - shiftFor(id = "n1", vertical = false)
                it.right shouldBe frame.right
                it.top shouldBe frame.top
                it.bottom shouldBe frame.bottom
            }
        }

        test("all sides blocked: the frame stays as it was, the note stays outside, nothing else moves") {
            val blocked = base + ("br" to blockRight) + ("bb" to blockBottom) + ("bl" to blockLeft)
            val res = run(layoutOf(blocked), Triple("n1", "a", null))
            res.frameBounds() shouldBe frame
            res.noteRect("n1").intersects(frame) shouldBe false
            for ((k, v) in blocked) res.nodeRect(k) shouldBe v
        }

        test("two notes on one side share one strip of the larger shift") {
            val wide = Triple("a-considerably-longer-note-identifier-for-a-wider-box", "a", null as NotePlacement?)
            val short = Triple("s", "a", null as NotePlacement?)
            val res = run(layoutOf(base), short, wide)
            val shift =
                maxOf(
                    shiftFor(id = "a-considerably-longer-note-identifier-for-a-wider-box", vertical = false),
                    shiftFor(id = "s", vertical = false),
                )
            res.frameBounds() shouldBe r(x = frame.left, y = frame.top, w = frame.size.width + shift, h = frame.size.height)
            for (id in listOf("s", "a-considerably-longer-note-identifier-for-a-wider-box")) {
                inside(res.noteRect(id), res.frameBounds()) shouldBe
                    true
            }
        }

        test("a note with a placement hint triggers no growth") {
            val res = run(layoutOf(base), Triple("n1", "a", NotePlacement.RIGHT))
            res.frameBounds() shouldBe frame
        }

        test("a note whose anchor is not a member triggers no growth") {
            val res = run(layoutOf(base), Triple("n1", "ext", null))
            res.frameBounds() shouldBe frame
            res.noteRect("n1").intersects(frame) shouldBe false
        }

        test("without a trigger nothing is touched: a note with a free slot stays inside, the frame keeps its bounds") {
            val small = r(x = 420f, y = 200f, w = 100f, h = 60f)
            val res = run(layoutOf(mapOf("a" to small, "ext" to base.getValue("ext"))), Triple("n1", "a", null))
            res.frameBounds() shouldBe frame
            inside(res.noteRect("n1"), frame) shouldBe true
        }

        test("the members and the blockers keep their rectangles when the frame grows") {
            val with = base + ("br" to r(x = 1500f, y = 300f, w = 40f, h = 40f))
            val res = run(layoutOf(with), Triple("n1", "a", null))
            for ((k, v) in with) res.nodeRect(k) shouldBe v
        }
    })
