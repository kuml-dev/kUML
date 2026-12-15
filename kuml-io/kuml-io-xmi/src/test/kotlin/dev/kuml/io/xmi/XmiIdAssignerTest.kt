package dev.kuml.io.xmi

import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class XmiIdAssignerTest :
    FunSpec({
        test("ids are turned into NCNames") {
            XmiIdAssigner.toNcName("Car::engine") shouldBe "Car.engine"
            XmiIdAssigner.toNcName("1abc") shouldBe "_1abc"
            XmiIdAssigner.toNcName("a b<c") shouldBe "a_b_c"
            XmiIdAssigner.toNcName("-x") shouldBe "_-x"
            XmiIdAssigner.toNcName("") shouldBe "_"
        }

        test("colliding ids get a suffix, in document order") {
            val result =
                export(UmlClass(id = "a::b", name = "One"), UmlClass(id = "a.b", name = "Two"), UmlClass(id = "a.b-2", name = "Three"))
            parse(result.xml).ofType("uml:Class").map { it.xmiId() } shouldContainExactly listOf("a.b", "a.b-2", "a.b-2-2")
        }

        test("a duplicate kUML id is written twice with distinct ids and a warning") {
            val result = export(UmlClass(id = "A", name = "One"), UmlClass(id = "A", name = "Two"))
            parse(result.xml).ofType("uml:Class").map { it.xmiId() } shouldContainExactly listOf("A", "A-2")
            result.warnings shouldContainExactly listOf("duplicate id 'A': references go to the first element with it")
        }

        test("the model keeps the id 'model' even if an element asks for it") {
            val result = export(UmlClass(id = "model", name = "model"))
            parse(result.xml).ofType("uml:Class").single().xmiId() shouldBe "model-2"
        }
    })
