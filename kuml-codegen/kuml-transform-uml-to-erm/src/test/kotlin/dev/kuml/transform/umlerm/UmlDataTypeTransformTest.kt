package dev.kuml.transform.umlerm

import dev.kuml.codegen.m2m.TransformContext
import dev.kuml.codegen.m2m.TransformResult
import dev.kuml.core.dsl.classDiagram
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.dataType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** UML-0047: a data type is no entity; it neither breaks the transformation nor disappears from a merge. */
class UmlDataTypeTransformTest :
    FunSpec({
        val diagram =
            classDiagram(name = "Orders") {
                dataType(name = "Money") { attribute(name = "amount", type = "Int") }
                classOf(name = "Order") { attribute(name = "id", type = "UUID") }
            }

        test("the transformation succeeds and creates one entity for the class only") {
            val result = UmlToErmTransformer().transform(source = diagram, ctx = TransformContext())
            result.shouldBeInstanceOf<TransformResult.Success<*>>()
            val model = (result as TransformResult.Success).output
            model.toString().contains("Money") shouldBe false
        }

        test("a merge keeps the data types of its sources") {
            val merged = UmlModelMerger.merge(sources = listOf(UmlModelSource(origin = "a", diagram = diagram)))
            merged.elements.filterIsInstance<UmlDataType>().map { it.name } shouldBe listOf("Money")
        }
    })
