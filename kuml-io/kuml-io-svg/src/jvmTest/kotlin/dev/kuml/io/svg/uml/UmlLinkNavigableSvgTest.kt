package dev.kuml.io.svg.uml

import dev.kuml.io.svg.arrowDirection
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.box
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.instance
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.link
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.render
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

/** UML-0006: an open arrowhead at the navigable end of an object diagram link. */
class UmlLinkNavigableSvgTest :
    FunSpec({

        val arrow = Regex("""<path d="M ([\d.-]+),([\d.-]+) L ([\d.-]+),([\d.-]+) L ([\d.-]+),([\d.-]+)" style="[^"]*"/>""")

        fun arrows(svg: String): List<List<Float>> = arrow.findAll(svg).map { m -> m.groupValues.drop(1).map { it.toFloat() } }.toList()

        /** Bounding box of an arrow triangle. */
        fun bounds(a: List<Float>): Rect {
            val xs = listOf(a[0], a[2], a[4])
            val ys = listOf(a[1], a[3], a[5])
            return Rect(origin = Point(x = xs.min(), y = ys.min()), size = Size(width = xs.max() - xs.min(), height = ys.max() - ys.min()))
        }

        fun overlap(
            a: Rect,
            b: Rect,
        ): Boolean =
            a.origin.x < b.origin.x + b.size.width &&
                b.origin.x < a.origin.x + a.size.width &&
                a.origin.y < b.origin.y + b.size.height &&
                b.origin.y < a.origin.y + a.size.height

        val routes =
            mapOf(
                "right" to EdgeRoute.Direct(source = Point(x = 100f, y = 200f), target = Point(x = 300f, y = 200f)),
                "left" to EdgeRoute.Direct(source = Point(x = 300f, y = 200f), target = Point(x = 100f, y = 200f)),
                "down" to EdgeRoute.Direct(source = Point(x = 200f, y = 100f), target = Point(x = 200f, y = 300f)),
                "up" to EdgeRoute.Direct(source = Point(x = 200f, y = 300f), target = Point(x = 200f, y = 100f)),
                "orthogonal" to
                    EdgeRoute.OrthogonalRounded(
                        source = Point(x = 100f, y = 100f),
                        target = Point(x = 300f, y = 200f),
                        waypoints = listOf(Point(x = 300f, y = 100f)),
                        cornerRadiusPx = 6f,
                    ),
            )

        fun labels(
            route: EdgeRoute,
            navigable: Boolean,
            role: String,
            targetStack: Int = 0,
        ) = umlLinkRoleLabels(
            rel = link(navigable = navigable, sourceRole = "src", targetRole = role),
            route = route,
            sourceStackIndex = 0,
            targetStackIndex = targetStack,
        )

        fun svg(
            route: EdgeRoute,
            navigable: Boolean,
        ): String =
            render(
                elements = listOf(instance(id = "a"), instance(id = "b"), link(navigable = navigable)),
                nodes =
                    mapOf(
                        "a" to box(x = 0f, y = 0f, width = 20f, height = 20f),
                        "b" to box(x = 400f, y = 400f, width = 20f, height = 20f),
                    ),
                edges = mapOf("l" to route),
                canvas = Size(width = 500f, height = 500f),
            )

        test("only a navigable link has an arrowhead, with its tip at the route target") {
            routes.forEach { (name, route) ->
                withClue(name) {
                    arrows(svg(route, navigable = false)) shouldHaveSize 0
                    val a = arrows(svg(route, navigable = true)).single()
                    // Drawn coordinates are shifted by the canvas padding of 16.
                    a[2] shouldBe route.target.x + 16f
                    a[3] shouldBe route.target.y + 16f
                }
            }
        }

        test("an orthogonal route points along its last segment") {
            val a = arrows(svg(routes.getValue("orthogonal"), navigable = true)).single()
            a[1] shouldBe a[3] - 12f
            a[5] shouldBe a[3] - 12f
        }

        test("a link without navigability is drawn exactly as before the wave") {
            val expected =
                checkNotNull(javaClass.getResourceAsStream("/object-wave4/baseline-before.svgfragment"))
                    .bufferedReader()
                    .use { it.readText() }
            val actual = ObjectWave4Fixtures.renderBaseline()
            actual.substring(actual.indexOf("<g id=\"a\"")) shouldBe expected
            actual shouldNotContain "<path d=\"M"
        }

        test("the target label never covers its arrowhead") {
            routes.forEach { (name, route) ->
                for (role in listOf("a", "next", "abcdefghij0123456789")) {
                    withClue("$name $role") {
                        val (from, tip) = route.arrowDirection()
                        val dx = tip.x - from.x
                        val dy = tip.y - from.y
                        val len = kotlin.math.sqrt(dx * dx + dy * dy)
                        val nx = dx / len
                        val ny = dy / len
                        val head =
                            bounds(
                                listOf(
                                    tip.x - nx * 12f - ny * 5f,
                                    tip.y - ny * 12f + nx * 5f,
                                    tip.x,
                                    tip.y,
                                    tip.x - nx * 12f + ny * 5f,
                                    tip.y - ny * 12f - nx * 5f,
                                ),
                            )
                        overlap(labels(route, navigable = true, role = role)[1].estimatedRect(), head) shouldBe false
                    }
                }
            }
        }

        test("the source label is unchanged, and a short role moves to 28 px") {
            val route = routes.getValue("right")
            val plain = labels(route, navigable = false, role = "next")
            val directed = labels(route, navigable = true, role = "next")
            directed[0].x shouldBe plain[0].x
            directed[0].y shouldBe plain[0].y
            directed[1].x shouldBe route.target.x - 28f
            plain[1].x shouldBe route.target.x - 16f
        }

        test("converging links keep their stack step") {
            val route = routes.getValue("right")
            labels(route, navigable = true, role = "next", targetStack = 1)[1].x shouldBe route.target.x - 42f
        }

        test("two opposite links give two arrowheads") {
            val out =
                render(
                    elements =
                        listOf(
                            instance(id = "a"),
                            instance(id = "b"),
                            link(id = "ab", navigable = true),
                            link(id = "ba", from = "b", to = "a", navigable = true),
                        ),
                    nodes = mapOf("a" to box(x = 0f, y = 0f), "b" to box(x = 300f, y = 0f)),
                    edges =
                        mapOf(
                            "ab" to EdgeRoute.Direct(source = Point(x = 160f, y = 20f), target = Point(x = 300f, y = 20f)),
                            "ba" to EdgeRoute.Direct(source = Point(x = 300f, y = 60f), target = Point(x = 160f, y = 60f)),
                        ),
                )
            arrows(out).map { it[2] to it[3] } shouldBe listOf(316f to 36f, 176f to 76f)
        }

        test("a self link has one arrowhead on its box border") {
            val out =
                render(
                    elements = listOf(instance(id = "a"), link(from = "a", to = "a", navigable = true, targetRole = "self")),
                    nodes = mapOf("a" to box(x = 0f, y = 0f)),
                    edges = mapOf("l" to EdgeRoute.Direct(source = Point(x = 160f, y = 30f), target = Point(x = 160f, y = 50f))),
                    canvas = Size(width = 160f, height = 80f),
                )
            arrows(out) shouldHaveSize 1
        }

        test("the canvas encloses the moved label") {
            val role = "abcdefghij0123456789"
            val out =
                render(
                    elements = listOf(instance(id = "a"), instance(id = "b"), link(navigable = true, targetRole = role)),
                    nodes =
                        mapOf(
                            "a" to box(x = 0f, y = 0f, width = 20f, height = 20f),
                            "b" to box(x = 40f, y = 0f, width = 20f, height = 20f),
                        ),
                    edges = mapOf("l" to EdgeRoute.Direct(source = Point(x = 20f, y = 10f), target = Point(x = 40f, y = 10f))),
                    canvas = Size(width = 60f, height = 20f),
                )
            val x =
                Regex("""<text class="kuml-small" x="([\d.-]+)"[^>]*>\s*$role""")
                    .find(out)!!
                    .groupValues[1]
                    .toFloat()
            val width = Regex("""<svg[^>]*\swidth="([\d.]+)""").find(out)!!.groupValues[1].toFloat()
            (x - 63f) shouldBeGreaterThanOrEqual 0f
            (x + 63f) shouldBeLessThanOrEqual width
        }
    })
