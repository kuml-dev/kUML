package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** UML-0050/0048: the description of an operation lists its parameter sets and methods. */
class DescribeToolParameterSetTest :
    FunSpec(body = {
        test("DescribeTool lists parameter sets and methods of an operation") {
            val script =
                """
                classDiagram(name = "d") {
                    classOf(name = "Mover", id = "Mover") {
                        operation(name = "move") {
                            parameter("x", "Int")
                            parameter("y", "Int")
                            parameterSet("xy", "x", "y", conditions = listOf("x > 0"))
                            methodIds = listOf("moveBehavior")
                        }
                    }
                }
                """.trimIndent()
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "Mover")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "parameter set xy: x, y [conditions 1]"
            text shouldContain "method: moveBehavior"
        }
    })
