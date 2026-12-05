package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DescribeToolPartsTest :
    FunSpec(body = {
        test("the parts of a class are described") {
            val script =
                """
                classDiagram(name = "d") {
                    classOf(name = "G", id = "G") { part(name = "s", type = "Sensor") }
                }
                """.trimIndent()
            val text =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "G")
                        },
                    ).single()
                    .text
                    .orEmpty()
            text shouldContain "Parts:"
            text shouldContain "    - s : Sensor (id: G::s)"
        }
    })
