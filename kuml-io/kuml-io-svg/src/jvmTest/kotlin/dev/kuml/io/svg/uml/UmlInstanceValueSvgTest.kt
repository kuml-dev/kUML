package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.box
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.instance
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.render
import dev.kuml.io.svg.uml.ObjectWave4Fixtures.slot
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0005: the value of an instance as a whole. */
class UmlInstanceValueSvgTest :
    FunSpec({

        fun svg(vararg elements: UmlInstanceSpecification): String =
            render(
                elements = elements.toList(),
                nodes = elements.withIndex().associate { (i, e) -> e.id to box(x = i * 200f, y = 0f, height = 102f) },
            )

        fun group(
            svg: String,
            id: String,
        ): String = svg.substring(svg.indexOf("<g id=\"$id\"")).substringBefore("</g>")

        fun size(
            vararg elements: UmlInstanceSpecification,
            of: String = "a",
        ) = UmlContentSizeProvider(diagram = KumlDiagram(name = "m", type = DiagramType.OBJECT, elements = elements.toList()))
            .sizeOf(elementId = of, elementKind = "")

        val valueLine = Regex("""<text class="kuml-body" x="80" y="38" text-anchor="middle">\s*([^<]*?)\s*</text>""")

        test("a value is centred below the header without a divider") {
            val a = group(svg(instance(id = "a", specification = UmlInstanceValue.Literal("42"))), "a")
            valueLine.find(a)?.groupValues?.get(1) shouldBe "42"
            a shouldNotContain "kuml-divider"
            a shouldNotContain "= 42"
        }

        test("with slots the divider moves to 46 and the baselines to 60 and 73") {
            val slots =
                listOf(
                    slot(feature = "x", value = UmlInstanceValue.Literal("1")),
                    slot(feature = "y", value = UmlInstanceValue.Literal("2")),
                )
            val a = group(svg(instance(id = "a", slots = slots, specification = UmlInstanceValue.Literal("v"))), "a")
            a shouldContain """<line x1="0" y1="46" x2="160" y2="46" class="kuml-divider"/>"""
            a shouldContain """x="5" y="60""""
            a shouldContain """x="5" y="73""""
        }

        test("an explicit null is drawn as null") {
            valueLine.find(group(svg(instance(id = "a", specification = UmlInstanceValue.Null)), "a"))?.groupValues?.get(1) shouldBe "null"
        }

        test("a reference shows the name, an anonymous one the classifier") {
            val named = svg(instance(id = "a", specification = UmlInstanceValue.InstanceRef("b")), instance(id = "b", name = "first"))
            valueLine.find(group(named, "a"))?.groupValues?.get(1) shouldBe "first"
            val anonymous = svg(instance(id = "a", specification = UmlInstanceValue.InstanceRef("b")), instance(id = "b", name = ""))
            valueLine.find(group(anonymous, "a"))?.groupValues?.get(1) shouldBe ":Item"
        }

        test("markup characters are escaped exactly once") {
            val a = group(svg(instance(id = "a", specification = UmlInstanceValue.Literal("a<&>b"))), "a")
            a shouldContain "a&lt;&amp;&gt;b"
            a shouldNotContain "&amp;lt;"
        }

        test("a diagram without a value is drawn exactly as before the wave") {
            val expected =
                checkNotNull(javaClass.getResourceAsStream("/object-wave4/baseline-before.svgfragment"))
                    .bufferedReader()
                    .use { it.readText() }
            val actual = ObjectWave4Fixtures.renderBaseline()
            actual.substring(actual.indexOf("<g id=\"a\"")) shouldBe expected
        }

        test("a long value widens the box, also through a reference") {
            val long = "x".repeat(60)
            size(instance(id = "a", specification = UmlInstanceValue.Literal(long))).width shouldBeGreaterThan
                size(instance(id = "a")).width
            val target = instance(id = "b", name = long)
            size(instance(id = "a", specification = UmlInstanceValue.InstanceRef("b")), target).width shouldBeGreaterThan 300f
        }

        test("the value line adds its height, and a box without slots keeps 80") {
            val slots = List(5) { slot(feature = "s$it", value = UmlInstanceValue.Literal("$it")) }
            val without = size(instance(id = "a", slots = slots)).height
            val with = size(instance(id = "a", slots = slots, specification = UmlInstanceValue.Null)).height
            with - without shouldBe UmlContentSizeProvider.INSTANCE_SPEC_LINE_H
            size(instance(id = "a", specification = UmlInstanceValue.Null)).height shouldBe 80f
            // Last slot baseline: 60 + 4 * 13.
            112f shouldBeLessThan with
        }
    })
