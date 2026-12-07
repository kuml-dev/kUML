package dev.kuml.transform.umlerm

import dev.kuml.codegen.m2m.TransformContext
import dev.kuml.codegen.m2m.TransformResult
import dev.kuml.core.dsl.classDiagram
import dev.kuml.erm.model.ErmDataType
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038: an untyped attribute becomes VARCHAR(255), never Custom(""). */
class UmlToErmUntypedTest :
    FunSpec({
        test("untyped attribute maps to Varchar(255)") {
            val diagram =
                classDiagram(name = "D") {
                    classOf(name = "Note") {
                        attribute(name = "id", type = "UUID")
                        attribute(name = "payload")
                    }
                }
            val result = UmlToErmTransformer().transform(source = diagram, ctx = TransformContext())
            val entity = (result as TransformResult.Success).output.entities.first()
            entity.attributeByName("payload")!!.type shouldBe ErmDataType.Varchar(255)
        }

        test("mapper maps an empty name to Varchar(255)") {
            UmlErmTypeMapper.map("") shouldBe ErmDataType.Varchar(255)
        }
    })
