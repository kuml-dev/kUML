package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.ClassDiagramBuilder
import dev.kuml.uml.dsl.GeneralizationSetStyle
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.generalizationSet
import dev.kuml.uml.dsl.layout
import dev.kuml.uml.dsl.`package`
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0001 / UML-0002: generalization sets through DSL, layout bridge, ELK and the SVG renderer. */
class GeneralizationSetSvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val setup = DiagramLayoutSetup.derive(diagram = diagram)
            val layout = setup.layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "generalization-sets/$sample.svg", content = svg)
            return svg
        }

        data class Box(
            val x: Float,
            val y: Float,
            val w: Float,
            val h: Float,
        )

        fun boxes(
            svg: String,
            cssClass: String,
        ): List<Box> =
            Regex("<rect[^>]*class=\"$cssClass\"[^>]*>")
                .findAll(svg)
                .map { match ->
                    fun attr(name: String) = Regex(" $name=\"([^\"]+)\"").find(match.value)!!.groupValues[1].toFloat()
                    Box(x = attr("x"), y = attr("y"), w = attr("width"), h = attr("height"))
                }.toList()

        /** Node rectangles in canvas coordinates: the translate of the node group plus the size of its first rect. */
        fun nodeBoxes(svg: String): List<Box> =
            Regex("<g id=\"[^\"]+\" transform=\"translate\\(([-\\d.]+),([-\\d.]+)\\)\">\\s*<rect([^>]*)>")
                .findAll(svg)
                .map { m ->
                    fun attr(name: String) = Regex(" $name=\"([^\"]+)\"").find(m.groupValues[3])!!.groupValues[1].toFloat()
                    Box(x = m.groupValues[1].toFloat(), y = m.groupValues[2].toFloat(), w = attr("width"), h = attr("height"))
                }.toList()

        fun assertLabelsClear(svg: String) {
            val labels = boxes(svg = svg, cssClass = "kuml-generalization-set-label")
            val nodes = nodeBoxes(svg = svg)
            check(nodes.isNotEmpty())

            fun hit(
                a: Box,
                b: Box,
            ) = a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h
            for ((i, label) in labels.withIndex()) {
                check(nodes.none { hit(a = label, b = it) }) { "label $label on a node: $nodes" }
                check(labels.drop(i + 1).none { hit(a = label, b = it) }) { "labels overlap: $labels" }
            }
        }

        fun crossLines(svg: String): Int = Regex("<polyline[^>]*stroke-dasharray").findAll(svg).count()

        fun triangles(svg: String): Int = Regex("<polygon").findAll(svg).count()

        fun ClassDiagramBuilder.devices(
            shared: Boolean?,
            name: String = "category",
            powertype: Boolean = true,
        ) {
            val device = classOf(name = "Device")
            val phone = classOf(name = "Phone")
            val tablet = classOf(name = "Tablet")
            val laptop = classOf(name = "Laptop")
            val category = if (powertype) classOf(name = "DeviceCategory") else null
            generalizationSet(
                name = name,
                isCovering = true,
                isDisjoint = true,
                powertype = category,
                sharedTarget = shared,
            ) {
                generalization(specific = phone, general = device)
                generalization(specific = tablet, general = device)
                generalization(specific = laptop, general = device)
            }
        }

        test(name = "V1 shared arrowhead: one triangle, both label lines") {
            val svg = render(diagram = classDiagram(name = "V1") { devices(shared = true) }, sample = "v1-shared")
            svg shouldContain "{complete, disjoint}"
            svg shouldContain "category : DeviceCategory"
            svg shouldNotContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "V2 separate arrowheads: dashed line and three triangles") {
            val svg = render(diagram = classDiagram(name = "V2") { devices(shared = false) }, sample = "v2-separate")
            svg shouldContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 3
            assertLabelsClear(svg = svg)
            val lineY = Regex("<polyline points=\"[-\\d.]+,([-\\d.]+)[^\"]*\" class=\"kuml-edge\" stroke-dasharray").find(svg)!!
            val tipY =
                Regex("<polygon points=\"([^\"]+)\"")
                    .findAll(svg)
                    .minOf { m -> m.groupValues[1].split(" ").minOf { it.substringAfter(",").toFloat() } }
            check(lineY.groupValues[1].toFloat() - tipY >= 16f) { "cross line too close to the triangles" }
        }

        fun ClassDiagramBuilder.twoSets() {
            val device = classOf(name = "Device")
            val phone = classOf(name = "Phone")
            val tablet = classOf(name = "Tablet")
            val battery = classOf(name = "BatteryDevice")
            val mains = classOf(name = "MainsDevice")
            generalizationSet(name = "category", sharedTarget = true) {
                generalization(specific = phone, general = device)
                generalization(specific = tablet, general = device)
            }
            generalizationSet(name = "power", isDisjoint = true, sharedTarget = false) {
                generalization(specific = battery, general = device)
                generalization(specific = mains, general = device)
            }
        }

        test(name = "V3 two sets at one general classifier: one shared head and one cross line") {
            val svg = render(diagram = classDiagram(name = "V3") { twoSets() }, sample = "v3-two-sets")
            svg shouldContain "stroke-dasharray=\"6 4\""
            triangles(svg = svg) shouldBe 3
            assertLabelsClear(svg = svg)
        }

        test(name = "V4 associations to the general classifier stay separate from the sets") {
            val diagram =
                classDiagram(name = "V4") {
                    mergeEdges = true
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val owner = classOf(name = "Owner")
                    val shop = classOf(name = "Shop")
                    generalizationSet(name = "category", sharedTarget = false) {
                        generalization(specific = phone, general = device)
                        generalization(specific = tablet, general = device)
                    }
                    association(source = owner, target = device)
                    association(source = shop, target = device)
                }
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val ends =
                layout.edges.values.map { route ->
                    when (route) {
                        is dev.kuml.layout.EdgeRoute.OrthogonalRounded -> route.target
                        is dev.kuml.layout.EdgeRoute.Direct -> route.target
                        else -> error("unexpected route")
                    }
                }
            ends.distinct().size shouldBe 4
            val svg = render(diagram = diagram, sample = "v4-associations")
            triangles(svg = svg) shouldBe 2
            assertLabelsClear(svg = svg)
        }

        test(name = "V5 a set without name and power type shows only the constraints") {
            val svg =
                render(
                    diagram = classDiagram(name = "V5") { devices(shared = true, name = "", powertype = false) },
                    sample = "v5-constraints-only",
                )
            boxes(svg = svg, cssClass = "kuml-generalization-set-label").single().h shouldBe 19f
            svg shouldContain "{complete, disjoint}"
            assertLabelsClear(svg = svg)
        }

        test(name = "V6 a separate set with one member draws no loose dashed line but still shows its label (UML-0028)") {
            val diagram =
                classDiagram(name = "V6") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalizationSet(name = "category", sharedTarget = false) { generalization(specific = phone, general = device) }
                }
            val svg = render(diagram = diagram, sample = "v6-single")
            crossLines(svg = svg) shouldBe 0
            svg shouldContain "category"
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "V7 horizontal flow") {
            val diagram =
                classDiagram(name = "V7") {
                    layout { direction = LayoutFlow.Right }
                    devices(shared = true)
                }
            val svg = render(diagram = diagram, sample = "v7-horizontal")
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "V8 horizontal flow with a shared and a separate set keeps labels off the boxes") {
            val diagram =
                classDiagram(name = "V8") {
                    layout { direction = LayoutFlow.Right }
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val owned = classOf(name = "Owned")
                    val leased = classOf(name = "Leased")
                    generalizationSet(name = "category", isCovering = true, isDisjoint = true, sharedTarget = true) {
                        generalization(specific = phone, general = device)
                        generalization(specific = tablet, general = device)
                    }
                    generalizationSet(name = "ownership", isDisjoint = true, sharedTarget = false) {
                        generalization(specific = owned, general = device)
                        generalization(specific = leased, general = device)
                    }
                }
            assertLabelsClear(svg = render(diagram = diagram, sample = "v8-horizontal-two-sets"))
        }

        test(name = "without sets nothing of the set rendering appears") {
            val diagram =
                classDiagram(name = "Plain") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalization(specific = phone, general = device)
                }
            render(diagram = diagram, sample = "plain") shouldNotContain "kuml-generalization-set"
        }

        test(name = "the grid engine keeps the set visible") {
            val diagram =
                classDiagram(name = "Grid") {
                    layoutEngine = "grid"
                    devices(shared = true)
                }
            val setup = DiagramLayoutSetup.derive(diagram = diagram)
            val layout =
                setup
                    .layout(
                        diagram = diagram,
                        engine =
                            dev.kuml.layout.grid
                                .GridLayoutEngine(),
                    ).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "generalization-sets/grid.svg", content = svg)
            svg shouldContain "category : DeviceCategory"
        }

        test(name = "names are escaped exactly once") {
            val diagram =
                classDiagram(name = "Escape") {
                    devices(shared = true, name = "<script>&", powertype = false)
                }
            val svg = render(diagram = diagram, sample = "escape")
            svg shouldNotContain "<script>"
            svg shouldContain "&lt;script&gt;&amp;"
            svg shouldNotContain "&amp;amp;"
        }

        // ── UML-0028 … UML-0031 ──────────────────────────────────────────────────────

        /** The member generalizations A→S, B→S (set "one") and C→S (set "two"), as in the finding. */
        fun ClassDiagramBuilder.findingSets(
            twoStyle: GeneralizationSetStyle? = null,
            oneStyle: GeneralizationSetStyle? = null,
        ) {
            val s = classOf(name = "S")
            val a = classOf(name = "A")
            val b = classOf(name = "B")
            val c = classOf(name = "C")
            generalizationSet(name = "one", style = oneStyle) {
                generalization(specific = a, general = s)
                generalization(specific = b, general = s)
            }
            generalizationSet(name = "two", style = twoStyle) { generalization(specific = c, general = s) }
        }

        /** The drawn path of the edge whose ID starts with [idPrefix], as points. */
        fun edgePath(
            svg: String,
            idPrefix: String,
        ): List<Pair<Float, Float>> {
            val group =
                Regex("<g id=\"${Regex.escape(idPrefix)}[^\"]*\">(.*?)</g>", RegexOption.DOT_MATCHES_ALL).find(svg)!!.groupValues[1]
            val path =
                Regex(" d=\"([^\"]+)\"")
                    .find(group)
                    ?.groupValues
                    ?.get(1)
                    ?.replace(Regex("[ML]"), "")
            val line = Regex("x1=\"([-\\d.]+)\" y1=\"([-\\d.]+)\" x2=\"([-\\d.]+)\" y2=\"([-\\d.]+)\"").find(group)
            val numbers = (path ?: line!!.groupValues.drop(1).joinToString(" ")).trim().split(Regex("\\s+")).map { it.toFloat() }
            return numbers.chunked(2).map { it[0] to it[1] }
        }

        /** How often [text] is drawn as a whole text element. */
        fun count(
            svg: String,
            text: String,
        ): Int = Regex(">\\s*${Regex.escape(text)}\\s*<").findAll(svg).count()

        fun gapToPath(
            box: Box,
            path: List<Pair<Float, Float>>,
        ): Float {
            val cx = box.x + box.w / 2f
            val cy = box.y + box.h / 2f
            return path.zipWithNext().minOf { (p, q) ->
                val dx = q.first - p.first
                val dy = q.second - p.second
                val len = dx * dx + dy * dy
                val t = if (len == 0f) 0f else (((cx - p.first) * dx + (cy - p.second) * dy) / len).coerceIn(0f, 1f)
                val ex = p.first + dx * t - cx
                val ey = p.second + dy * t - cy
                kotlin.math.sqrt(ex * ex + ey * ey)
            }
        }

        fun perArrowDevices(
            covering: Boolean,
            disjoint: Boolean,
            tabletLabel: String?,
        ) = classDiagram(name = "PerArrow") {
            val device = classOf(name = "Device")
            val phone = classOf(name = "Phone")
            val tablet = classOf(name = "Tablet")
            generalizationSet(name = "kind", isCovering = covering, isDisjoint = disjoint, style = GeneralizationSetStyle.PER_ARROW) {
                generalization(specific = phone, general = device)
                generalization(specific = tablet, general = device, label = tabletLabel)
            }
        }

        test(name = "UML-0028 members under different general classifiers get no line across and still a label") {
            val diagram =
                classDiagram(name = "Apart") {
                    val s1 = classOf(name = "S1")
                    val s2 = classOf(name = "S2")
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    generalizationSet(name = "one", sharedTarget = false) {
                        generalization(specific = a, general = s1)
                        generalization(specific = b, general = s2)
                    }
                }
            val svg = render(diagram = diagram, sample = "g28-apart")
            crossLines(svg = svg) shouldBe 0
            count(svg = svg, text = "one") shouldBe 2
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 the label of a one-member set sits nearer to its own path than to the other set") {
            val svg = render(diagram = classDiagram(name = "Own") { findingSets() }, sample = "g29-own")
            val two =
                Regex("<g id=\"gset::S::two\" class=\"kuml-generalization-set\">(.*?)</g>", RegexOption.DOT_MATCHES_ALL).find(svg)!!
            val label = boxes(svg = two.groupValues[1], cssClass = "kuml-generalization-set-label").single()
            val own = gapToPath(box = label, path = edgePath(svg = svg, idPrefix = "gen::C-|"))
            val others = listOf("gen::A-|", "gen::B-|").map { gapToPath(box = label, path = edgePath(svg = svg, idPrefix = it)) }
            check(own <= others.min()) { "label of 'two' is nearer to another path: own=$own others=$others" }
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0030 style PER_ARROW draws every arrow, the own label replaces the name, no cross line") {
            val svg = render(diagram = perArrowDevices(covering = true, disjoint = false, tabletLabel = "mobile"), sample = "g30-per-arrow")
            crossLines(svg = svg) shouldBe 0
            triangles(svg = svg) shouldBe 2
            count(svg = svg, text = "kind") shouldBe 1
            count(svg = svg, text = "mobile") shouldBe 1
            count(svg = svg, text = "{complete, overlapping}") shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0030 PER_ARROW shows the constraints once and the set name at each arrow") {
            val svg = render(diagram = perArrowDevices(covering = true, disjoint = true, tabletLabel = null), sample = "g30-per-arrow-2")
            count(svg = svg, text = "kind") shouldBe 2
            count(svg = svg, text = "{complete, disjoint}") shouldBe 1
            triangles(svg = svg) shouldBe 2
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0030 a generalization label outside any set is drawn at its arrow") {
            val diagram =
                classDiagram(name = "Free") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalization(specific = phone, general = device, label = "is a kind of")
                }
            val svg = render(diagram = diagram, sample = "g30-free-label")
            count(svg = svg, text = "is a kind of") shouldBe 1
            triangles(svg = svg) shouldBe 1
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0031 constraints text and power type text are shown as written, an empty text hides the line") {
            val diagram =
                classDiagram(name = "Text") {
                    val tree = classOf(name = "Tree")
                    val oak = classOf(name = "Oak")
                    val pine = classOf(name = "Pine")
                    generalizationSet(name = "tree", constraints = "incomplete", powertypeText = "TreeSpecies", sharedTarget = true) {
                        generalization(specific = oak, general = tree)
                        generalization(specific = pine, general = tree)
                    }
                }
            val svg = render(diagram = diagram, sample = "g31-text")
            count(svg = svg, text = "tree:TreeSpecies") shouldBe 1
            count(svg = svg, text = "{incomplete}") shouldBe 1
            val hidden =
                classDiagram(name = "Hidden") {
                    val tree = classOf(name = "Tree")
                    val oak = classOf(name = "Oak")
                    generalizationSet(name = "tree", isCovering = true, constraints = "") { generalization(specific = oak, general = tree) }
                }
            render(diagram = hidden, sample = "g31-hidden") shouldNotContain "{complete"
        }

        test(name = "hostile label text cannot break the drawing") {
            val diagram =
                classDiagram(name = "Hostile") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    generalization(specific = phone, general = device, label = "<script>\u0000" + "x".repeat(500))
                }
            render(diagram = diagram, sample = "g30-hostile") shouldNotContain "<script>"
        }

        /** Distance from the rectangle [box] to the nearest point of [path]; 0 when they touch. */
        fun rectGap(
            box: Box,
            path: List<Pair<Float, Float>>,
        ): Float =
            path.zipWithNext().minOf { (p, q) ->
                var best = Float.MAX_VALUE
                for (i in 0..100) {
                    val x = p.first + (q.first - p.first) * i / 100f
                    val y = p.second + (q.second - p.second) * i / 100f
                    val dx = maxOf(box.x - x, 0f, x - (box.x + box.w))
                    val dy = maxOf(box.y - y, 0f, y - (box.y + box.h))
                    best = minOf(best, kotlin.math.sqrt(dx * dx + dy * dy))
                }
                best
            }

        fun setBlock(
            svg: String,
            id: String,
        ): String =
            Regex("<g id=\"${Regex.escape(id)}\" class=\"kuml-generalization-set\">(.*?)</g>", RegexOption.DOT_MATCHES_ALL)
                .find(svg)!!
                .groupValues[1]

        test(name = "UML-0029 coordinates: the label of a one-member set hugs its own leg and is far from the others") {
            val svg = render(diagram = classDiagram(name = "Leg") { findingSets() }, sample = "g29-leg")
            val label = boxes(svg = setBlock(svg = svg, id = "gset::S::two"), cssClass = "kuml-generalization-set-label").single()
            val own = rectGap(box = label, path = edgePath(svg = svg, idPrefix = "gen::C-|"))
            val foreign = listOf("gen::A-|", "gen::B-|").minOf { rectGap(box = label, path = edgePath(svg = svg, idPrefix = it)) }
            check(own <= 8f) { "own gap $own" }
            check(foreign >= 12f && foreign >= 2 * own) { "foreign gap $foreign, own $own" }
            setBlock(svg = svg, id = "gset::S::two") shouldContain "text-anchor=\"start\""
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 three sets at one arrowhead: every one-member label stays at its own leg") {
            val diagram =
                classDiagram(name = "Three") {
                    val s = classOf(name = "S")
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    val c = classOf(name = "C")
                    val d = classOf(name = "D")
                    generalizationSet(name = "one") { generalization(specific = a, general = s) }
                    generalizationSet(name = "two") { generalization(specific = b, general = s) }
                    generalizationSet(name = "three") {
                        generalization(specific = c, general = s)
                        generalization(specific = d, general = s)
                    }
                }
            val svg = render(diagram = diagram, sample = "g29-three")
            for ((set, member) in listOf("one" to "A", "two" to "B")) {
                val label = boxes(svg = setBlock(svg = svg, id = "gset::S::$set"), cssClass = "kuml-generalization-set-label").single()
                val own = rectGap(box = label, path = edgePath(svg = svg, idPrefix = "gen::$member-|"))
                check(own <= 8f) { "label of $set: own gap $own" }
            }
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 sets with several members keep the cross line label") {
            val svg = render(diagram = classDiagram(name = "Cross") { findingSets() }, sample = "g29-cross")
            setBlock(svg = svg, id = "gset::S::one") shouldContain "stroke-dasharray"
            setBlock(svg = svg, id = "gset::S::one") shouldContain "text-anchor=\"middle\""
        }

        // ── UML-0029, shared arrowheads: two sets on one target ──────────────────────

        /** Two sets on one general classifier, drawn with shared arrowheads: [firstMembers] members and one for the second. */
        fun ClassDiagramBuilder.sharedPair(
            firstMembers: List<String>,
            secondMembers: List<String>,
            constraints: Boolean = false,
            general: String = "T",
        ) {
            val top = classOf(name = general)
            val first = firstMembers.map { classOf(name = it) }
            val second = secondMembers.map { classOf(name = it) }
            generalizationSet(name = "one", constraints = if (constraints) "c-one" else null, sharedTarget = true) {
                first.forEach { generalization(specific = it, general = top) }
            }
            generalizationSet(name = "two", constraints = if (constraints) "c-two" else null, sharedTarget = true) {
                second.forEach { generalization(specific = it, general = top) }
            }
        }

        /** Gaps from the label of [set] to its own member paths and to the member paths of the other set. */
        fun gaps(
            svg: String,
            set: String,
            own: List<String>,
            foreign: List<String>,
            general: String = "T",
        ): Pair<Float, Float> {
            val label = boxes(svg = setBlock(svg = svg, id = "gset::$general::$set"), cssClass = "kuml-generalization-set-label").first()
            val ownGap = own.minOf { rectGap(box = label, path = edgePath(svg = svg, idPrefix = "gen::$it-|")) }
            val foreignGap = foreign.minOf { rectGap(box = label, path = edgePath(svg = svg, idPrefix = "gen::$it-|")) }
            return ownGap to foreignGap
        }

        fun assertLegLabel(
            svg: String,
            set: String,
            member: String,
            others: List<String>,
            general: String = "T",
        ) {
            val (own, foreign) = gaps(svg = svg, set = set, own = listOf(member), foreign = others, general = general)
            check(own <= 12f) { "label of $set: own gap $own" }
            check(foreign > 12f && foreign >= own + 4f) { "label of $set: foreign gap $foreign, own $own" }
            val block = setBlock(svg = svg, id = "gset::$general::$set")
            val textX = Regex("<text[^>]* x=\"([-\\d.]+)\"").find(block)!!.groupValues[1].toFloat()
            val leg = edgePath(svg = svg, idPrefix = "gen::$member-|").take(2)
            if (leg[0].first == leg[1].first) {
                val gap = kotlin.math.abs(textX - leg[0].first)
                check(gap in 5f..7f) { "label of $set: gap to the leg $gap" }
            }
        }

        test(name = "UML-0029 shared target, one set with two members and one with one: the one-member label stands at its leg") {
            val svg =
                render(
                    diagram =
                        classDiagram(
                            name = "SharedTwoSets",
                        ) { sharedPair(firstMembers = listOf("A", "B"), secondMembers = listOf("C")) },
                    sample = "g29-shared-two-sets",
                )
            assertLegLabel(svg = svg, set = "two", member = "C", others = listOf("A", "B"))
            val (own, foreign) = gaps(svg = svg, set = "one", own = listOf("A", "B"), foreign = listOf("C"))
            check(own <= foreign) { "label of one: own gap $own, foreign $foreign" }
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 shared target with constraint labels: the one-member label stands at its leg") {
            val svg =
                render(
                    diagram =
                        classDiagram(name = "SharedConstraints") {
                            sharedPair(firstMembers = listOf("A", "B"), secondMembers = listOf("C"), constraints = true)
                        },
                    sample = "g29-shared-constraints",
                )
            svg shouldContain "c-two"
            assertLegLabel(svg = svg, set = "two", member = "C", others = listOf("A", "B"))
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 shared target, gender and employment status") {
            val diagram =
                classDiagram(name = "Variant2") {
                    val person = classOf(name = "Person") { isAbstract = true }
                    val woman = classOf(name = "Woman")
                    val man = classOf(name = "Man")
                    val employee = classOf(name = "Employee")
                    generalizationSet(name = "gender", sharedTarget = true) {
                        generalization(specific = woman, general = person)
                        generalization(specific = man, general = person)
                    }
                    generalizationSet(name = "employment status", sharedTarget = true) {
                        generalization(specific = employee, general = person)
                    }
                }
            val svg = render(diagram = diagram, sample = "g29-shared-person")
            assertLegLabel(svg = svg, set = "employment status", member = "Employee", others = listOf("Woman", "Man"), general = "Person")
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 shared target, two sets with two members each stay readable") {
            val svg =
                render(
                    diagram =
                        classDiagram(
                            name = "SharedFour",
                        ) { sharedPair(firstMembers = listOf("A", "B"), secondMembers = listOf("C", "D")) },
                    sample = "g29-shared-four",
                )
            for ((set, own, foreign) in listOf(
                Triple("one", listOf("A", "B"), listOf("C", "D")),
                Triple("two", listOf("C", "D"), listOf("A", "B")),
            )) {
                val (ownGap, foreignGap) = gaps(svg = svg, set = set, own = own, foreign = foreign)
                check(ownGap <= foreignGap) { "label of $set: own gap $ownGap, foreign $foreignGap" }
            }
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0029 shared target, a set with a single member keeps its label at its own leg") {
            val svg =
                render(
                    diagram =
                        classDiagram(name = "SharedSingle") {
                            val top = classOf(name = "T")
                            val a = classOf(name = "A")
                            generalizationSet(name = "only", sharedTarget = true) { generalization(specific = a, general = top) }
                        },
                    sample = "g29-shared-single",
                )
            val label = boxes(svg = setBlock(svg = svg, id = "gset::T::only"), cssClass = "kuml-generalization-set-label").single()
            check(rectGap(box = label, path = edgePath(svg = svg, idPrefix = "gen::A-|")) <= 12f) { "label away from its leg" }
            triangles(svg = svg) shouldBe 1
        }

        test(name = "UML-0039 an untyped derived attribute is drawn with a slash") {
            val svg =
                render(
                    diagram = classDiagram(name = "Derived") { classOf(name = "Rect") { attribute(name = "width", isDerived = true) } },
                    sample = "g39-derived",
                )
            svg shouldContain "/width"
        }

        test(name = "UML-0035 the constraint line stands above the name line") {
            val svg = render(diagram = classDiagram(name = "Order") { devices(shared = true) }, sample = "g35-order")
            check(svg.indexOf("{complete, disjoint}") < svg.indexOf("category : DeviceCategory")) { "constraints must come first" }
        }

        test(name = "UML-0036 FIRST_ARROW puts name and constraints at the first arrow only, own labels stay") {
            val diagram =
                classDiagram(name = "First") {
                    val device = classOf(name = "Device")
                    val phone = classOf(name = "Phone")
                    val tablet = classOf(name = "Tablet")
                    val laptop = classOf(name = "Laptop")
                    generalizationSet(name = "kind", isCovering = true, isDisjoint = true, style = GeneralizationSetStyle.FIRST_ARROW) {
                        generalization(specific = phone, general = device)
                        generalization(specific = tablet, general = device, label = "mobile")
                        generalization(specific = laptop, general = device)
                    }
                }
            val svg = render(diagram = diagram, sample = "g36-first-arrow")
            count(svg = svg, text = "kind") shouldBe 1
            count(svg = svg, text = "{complete, disjoint}") shouldBe 1
            count(svg = svg, text = "mobile") shouldBe 1
            crossLines(svg = svg) shouldBe 0
            triangles(svg = svg) shouldBe 3
            assertLabelsClear(svg = svg)
        }

        test(name = "UML-0056 a set that is a package member is never drawn as a box and still steers its arrows") {
            fun build(setInPackage: Boolean): KumlDiagram =
                classDiagram(name = "Devices") {
                    `package`(name = "kinds") {
                        val device = classOf(name = "Device")
                        val phone = classOf(name = "Phone")
                        val tablet = classOf(name = "Tablet")
                        if (setInPackage) {
                            generalizationSet(name = "category", isCovering = true, isDisjoint = true) {
                                generalization(specific = phone, general = device)
                                generalization(specific = tablet, general = device)
                            }
                        }
                    }
                    if (!setInPackage) {
                        generalizationSet(name = "category", isCovering = true, isDisjoint = true) {
                            generalization(specificId = "kinds::Phone", generalId = "kinds::Device")
                            generalization(specificId = "kinds::Tablet", generalId = "kinds::Device")
                        }
                    }
                }
            val inPackage = render(diagram = build(setInPackage = true), sample = "set-in-package")
            val atRoot = render(diagram = build(setInPackage = false), sample = "set-at-root")
            // Three class boxes in both; the empty package group adds no node box for the set.
            nodeBoxes(inPackage).size shouldBe nodeBoxes(atRoot).size
            inPackage shouldContain "{complete, disjoint}"
        }
    })
