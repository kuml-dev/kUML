package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** UML-0047: a data type is listed and described. */
class DescribeToolDataTypeTest :
    FunSpec(body = {
        val script =
            """
            classDiagram(name = "d") {
                dataType(name = "Money", id = "Money") {
                    attribute(name = "amount", type = "Int")
                    operation(name = "plus")
                }
            }
            """.trimIndent()

        test("DescribeTool describes the attributes and operations of a data type") {
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "Money")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "DataType: Money (id: Money)"
            text shouldContain "- amount: Int"
            text shouldContain "- plus()"
        }

        test("ListElementsTool lists a data type among the classifiers") {
            val text =
                ListElementsTool
                    .call(buildJsonObject { put("script", script) })
                    .single()
                    .text
                    .orEmpty()
            text shouldContain "[UmlDataType] Money (id: Money)"
        }
    })
