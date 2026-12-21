@file:Suppress("RequireNamedArguments") // geometry literals

package dev.kuml.layout.bridge.note

import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePlacement
import dev.kuml.core.model.note.pin
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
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
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun r(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

private object Fixed : NoteMeasure {
    override fun measure(
        body: String,
        maxWidth: Float,
    ): Size = Size(width = 100f, height = 40f)

    override fun measure(
        body: String,
        maxWidth: Float,
        kind: NoteKind,
    ): Size = measure(body, maxWidth)
}

private fun layoutOf(
    nodes: Map<String, Rect>,
    edges: Map<String, EdgeRoute> = emptyMap(),
    groups: Map<String, Rect> = emptyMap(),
) = LayoutResult(
    engineId = LayoutEngineId("test"),
    seed = null,
    canvas = Size(width = 900f, height = 700f),
    nodes = nodes.entries.associate { (k, v) -> NodeId(k) to NodeLayout(bounds = v) },
    edges = edges.entries.associate { (k, v) -> EdgeId(k) to v },
    groups = groups.entries.associate { (k, v) -> GroupId(k) to GroupLayout(bounds = v) },
)

private fun note(
    id: String,
    vararg anchors: String,
    pinned: dev.kuml.core.model.note.NotePin? = null,
    placement: NotePlacement? = null,
) = NotePlacementInput(
    noteId = id,
    body = "text",
    anchors = anchors.map { NoteAnchorRef(linkId = "link:$id::$it", targetId = it) },
    placement = placement,
    pin = pinned,
)

private fun run(
    layout: LayoutResult,
    vararg notes: NotePlacementInput,
    config: NotePlacementConfig = NotePlacementConfig(),
) = NotePlacer.place(
    layout = layout,
    notes = notes.toList(),
    resolver = AnchorGeometryResolver(layout),
    obstacles = Sysml2NotePlacement.obstaclesOf(layout = layout),
    measure = Fixed,
    config = config,
)

private fun NotePlacementResult.rect(id: String = "n") = layout.nodes.getValue(NodeId(id)).bounds

class NotePinPlacementTest :
    FunSpec({
        val a = r(300f, 300f, 120f, 60f)
        val base = layoutOf(mapOf("a" to a))

        test("exact position on all four sides, no snapping") {
            val expected =
                mapOf(
                    NotePlacement.BELOW to r(300f + 60f - 50f + 7f, 360f + 33f, 100f, 40f),
                    NotePlacement.ABOVE to r(317f, 300f - 33f - 40f, 100f, 40f),
                    NotePlacement.RIGHT to r(420f + 33f, 330f - 20f + 7f, 100f, 40f),
                    NotePlacement.LEFT to r(300f - 33f - 100f, 317f, 100f, 40f),
                )
            for ((side, want) in expected) {
                val result = run(base, note("n", "a", pinned = pin(side, gap = 33, shift = 7)))
                result.rect() shouldBe want
                result.pinFindings.shouldBeEmpty()
                result.hintNotHonoured.shouldBeEmpty()
            }
        }

        test("connection anchor: the reference is the middle of the route by arc length") {
            val route =
                EdgeRoute.OrthogonalRounded(
                    source = Point(x = 100f, y = 100f),
                    target = Point(x = 300f, y = 200f),
                    waypoints = listOf(Point(x = 100f, y = 200f)),
                    cornerRadiusPx = 0f,
                )
            val result = run(layoutOf(emptyMap(), mapOf("e" to route)), note("n", "e", pinned = pin(NotePlacement.BELOW)))
            // total 300, middle at 150: (150, 200)
            result.rect() shouldBe r(100f, 224f, 100f, 40f)
        }

        test("several anchors: the first is the reference and every anchor gets a line") {
            val layout = layoutOf(mapOf("a" to a, "b" to r(600f, 300f, 80f, 40f)))
            val result = run(layout, note("n", "a", "b", pinned = pin(NotePlacement.BELOW)))
            result.rect() shouldBe r(310f, 384f, 100f, 40f)
            result.layout.edges.keys
                .map { it.value }
                .toSet() shouldBe setOf("link:n::a", "link:n::b")
        }

        test("covering other elements is one W007 with at most three ids in insertion order; the note stays") {
            val layout =
                layoutOf(
                    mapOf("a" to a, "b" to r(300f, 390f, 30f, 20f), "c" to r(340f, 390f, 30f, 20f)),
                    mapOf(
                        "e1" to EdgeRoute.Direct(source = Point(x = 0f, y = 400f), target = Point(x = 900f, y = 400f)),
                        "e2" to EdgeRoute.Direct(source = Point(x = 0f, y = 410f), target = Point(x = 900f, y = 410f)),
                    ),
                )
            val result = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW)))
            result.rect() shouldBe r(310f, 384f, 100f, 40f)
            result.hintNotHonoured.shouldBeEmpty()
            val w007 = result.pinFindings.single()
            w007.code shouldBe "KUML-NOTE-W007"
            w007.message() shouldBe "pinned note position covers 4 element(s): b, c, e1, …: n"
        }

        test("crossing a frame is reported with the frame id; fully inside is not") {
            val frame = r(250f, 250f, 400f, 150f)
            val layout = layoutOf(mapOf("a" to a), groups = mapOf("frame1" to frame))
            val crossing = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW, gap = 20)))
            crossing.pinFindings.single().message() shouldContain "frame1"
            val inside = run(layout, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 20)))
            inside.pinFindings.shouldBeEmpty()
        }

        test("negative positions grow the canvas and shift the drawing") {
            val layout = layoutOf(mapOf("a" to r(10f, 10f, 40f, 20f)))
            for (p in listOf(pin(NotePlacement.ABOVE, gap = 1000), pin(NotePlacement.LEFT, shift = -2000))) {
                val result = run(layout, note("n", "a", pinned = p))
                (result.dx + result.dy) shouldBeGreaterThan 0f
                val rect = result.rect()
                rect.origin.x shouldBeGreaterThanOrEqual 0f
                rect.origin.y shouldBeGreaterThanOrEqual 0f
                result.layout.canvas.height shouldBeGreaterThanOrEqual rect.origin.y + rect.size.height
                result.layout.canvas.width shouldBeGreaterThanOrEqual rect.origin.x + rect.size.width
            }
        }

        test("a pinned note is placed first, a hinted note declared before it avoids its rectangle") {
            val result =
                run(
                    base,
                    note("h", "a", placement = NotePlacement.BELOW),
                    note("n", "a", pinned = pin(NotePlacement.BELOW)),
                )
            val p = result.rect("n")
            val h = result.rect("h")
            p shouldBe r(310f, 384f, 100f, 40f)
            p.intersects(h) shouldBe false
        }

        test("no drawable anchor: grid, unresolved, W008 and no W007") {
            val result = run(base, note("n", "missing", pinned = pin(NotePlacement.BELOW)))
            result.unresolved.single().anchorId shouldBe "missing"
            result.pinFindings.single().code shouldBe "KUML-NOTE-W008"
        }

        test("an exhausted budget does not fail and marks a W007 as truncated") {
            val layout = layoutOf(mapOf("a" to a, "b" to r(300f, 390f, 30f, 20f), "c" to r(340f, 390f, 30f, 20f)))
            val result = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW)), config = NotePlacementConfig(workBudget = 2L))
            result.pinFindings.forEach { it.message() shouldContain "check truncated" }
            result.rect() shouldBe r(310f, 384f, 100f, 40f)
        }

        test("collector keeps W008 and W004 of one note, and merges two W004") {
            val w004 = PlacementHintMiss(noteId = "n", wanted = NotePlacement.BELOW, placed = NotePlacement.NEAR)
            val w008 = PlacementHintMiss.pinUnsupported(noteId = "n", side = NotePlacement.BELOW, surface = "sequence diagram")
            val (_, misses) = NotePlacementMissCollector.collecting { NotePlacementMissCollector.report(listOf(w004, w008, w004)) }
            misses shouldBe listOf(w004, w008)
            w008.message() shouldBe "pinned note position not supported in sequence diagram, side BELOW used as hint: n"
        }

        test("anchor line of the first anchor is straight") {
            val result = run(base, note("n", "a", pinned = pin(NotePlacement.BELOW)))
            result.layout.edges
                .getValue(EdgeId("link:n::a"))
                .polylinePoints() shouldBe
                listOf(Point(x = 360f, y = 384f), Point(x = 360f, y = 360f))
        }

        test("W009: a note fully inside a frame that does not hold its anchor") {
            val layout = layoutOf(mapOf("a" to a), groups = mapOf("foreign" to r(500f, 250f, 300f, 300f)))
            val all = run(layout, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 100))).pinFindings
            val f = all.single()
            f.code shouldBe "KUML-NOTE-W009"
            f.message() shouldContain "foreign"
            f.message() shouldNotContain "text"
            // same frame as the anchor, or no frame: silent
            val both = layoutOf(mapOf("a" to a), groups = mapOf("home" to r(250f, 250f, 600f, 300f)))
            run(both, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 100))).pinFindings.shouldBeEmpty()
            run(base, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 100))).pinFindings.shouldBeEmpty()
        }

        test("W010: a note clear of the home frame; a crossing stays W007; an anchor that is a frame is silent") {
            val layout = layoutOf(mapOf("a" to a), groups = mapOf("home" to r(250f, 250f, 200f, 150f)))
            val f = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW, gap = 300))).pinFindings.single()
            f.code shouldBe "KUML-NOTE-W010"
            f.message() shouldContain "home"
            val crossing = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW, gap = 20))).pinFindings
            crossing.map { it.code } shouldBe listOf("KUML-NOTE-W007")
            // a note that just touches the frame edge (within the tolerance) is not outside
            val touching = run(layout, note("n", "a", pinned = pin(NotePlacement.BELOW, gap = 41))).pinFindings
            touching.map { it.code }.contains("KUML-NOTE-W010") shouldBe false
            val frameAnchor = layoutOf(mapOf("a" to a), groups = mapOf("home" to r(250f, 250f, 200f, 150f)))
            run(frameAnchor, note("n", "home", pinned = pin(NotePlacement.BELOW, gap = 300)))
                .pinFindings
                .map {
                    it.code
                }.contains("KUML-NOTE-W010") shouldBe
                false
        }

        test("W011: line length at the limit is fine, one more pixel is reported") {
            // RIGHT: the line runs from the note left edge to the anchor right edge, its length is the gap
            run(base, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 320))).pinFindings.shouldBeEmpty()
            val f = run(base, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 321))).pinFindings.single()
            f.code shouldBe "KUML-NOTE-W011"
            f.message() shouldContain "321 px long (limit 320)"
        }

        test("W011: a line over a foreign node or edge names at most three ids; the own anchor end does not count") {
            val over = layoutOf(mapOf("a" to a, "x" to r(430f, 310f, 40f, 40f)))
            val f = run(over, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 150))).pinFindings.single()
            f.code shouldBe "KUML-NOTE-W011"
            f.message() shouldContain "crosses 1 element(s): x"
            val many =
                layoutOf(
                    mapOf(
                        "a" to a,
                        "x1" to r(430f, 310f, 10f, 40f),
                        "x2" to r(445f, 310f, 10f, 40f),
                        "x3" to r(460f, 310f, 10f, 40f),
                        "x4" to r(475f, 310f, 10f, 40f),
                    ),
                )
            run(many, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 150))).pinFindings.single().message() shouldContain
                "x1, x2, x3, …"
            val edge =
                layoutOf(
                    mapOf("a" to a),
                    mapOf(
                        "e" to EdgeRoute.Direct(source = Point(x = 450f, y = 0f), target = Point(x = 450f, y = 600f)),
                    ),
                )
            run(edge, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 150))).pinFindings.single().message() shouldContain "e"
            // short, free line: silent (happy path)
            run(base, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 24))).pinFindings.shouldBeEmpty()
        }

        test("W007 and W009 / W011 of one note stand side by side; the collector keeps each code once") {
            val layout = layoutOf(mapOf("a" to a, "b" to r(600f, 310f, 30f, 20f)), groups = mapOf("foreign" to r(500f, 250f, 300f, 300f)))
            val findings = run(layout, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 100))).pinFindings
            findings.map { it.code }.toSet() shouldBe setOf("KUML-NOTE-W007", "KUML-NOTE-W009")
            val (_, misses) = NotePlacementMissCollector.collecting { NotePlacementMissCollector.report(findings + findings) }
            misses.size shouldBe findings.size
        }

        test("the checks only report: geometry of the note and its line is exactly the pinned position") {
            val layout = layoutOf(mapOf("a" to a, "x" to r(430f, 310f, 40f, 40f)), groups = mapOf("foreign" to r(500f, 250f, 300f, 300f)))
            val result = run(layout, note("n", "a", pinned = pin(NotePlacement.RIGHT, gap = 150)))
            result.rect() shouldBe r(570f, 310f, 100f, 40f)
            result.layout.edges
                .getValue(EdgeId("link:n::a"))
                .polylinePoints() shouldBe
                listOf(Point(x = 570f, y = 330f), Point(x = 420f, y = 330f))
            result.layout.canvas shouldBe layout.canvas
            result.pinFindings.map { it.code }.toSet() shouldBe setOf("KUML-NOTE-W009", "KUML-NOTE-W011")
        }

        test("notes without a pin never produce W009-W011") {
            val layout = layoutOf(mapOf("a" to a), groups = mapOf("foreign" to r(500f, 250f, 300f, 300f)))
            run(layout, note("n", "a", placement = NotePlacement.RIGHT)).pinFindings.shouldBeEmpty()
        }
    })
