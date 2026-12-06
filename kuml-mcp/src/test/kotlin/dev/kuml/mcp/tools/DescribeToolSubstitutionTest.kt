package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DescribeToolSubstitutionTest :
    FunSpec(body = {
        val script =
            """
            classDiagram(name = "d") {
                val a = classOf(name = "A", id = "A")
                val b = classOf(name = "B", id = "B")
                substitution(client = a, supplier = b, id = "s")
            }
            """.trimIndent()

        test("a substitution is described and listed") {
            val described =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", script)
                            put("elementId", "s")
                        },
                    ).single()
                    .text
                    .orEmpty()
            described shouldContain "Substitution: s"
            described shouldContain "client: A"
            val listed =
                ListElementsTool
                    .call(buildJsonObject { put("script", script) })
                    .single()
                    .text
                    .orEmpty()
            listed shouldContain "[UmlSubstitution] id: s A -> B «substitute»"
        }
    })
