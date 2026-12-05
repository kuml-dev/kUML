package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DescribeToolTemplateTest :
    FunSpec(body = {
        val script =
            """
            classDiagram(name = "d") {
                val box = classOf(name = "Box", id = "Box") { templateParameter(name = "E") }
                val intBox = classOf(name = "IntBox", id = "IntBox")
                templateBinding(bound = intBox, template = box, "E" to "Int", id = "b")
            }
            """.trimIndent()

        fun describe(id: String) =
            DescribeTool
                .call(
                    buildJsonObject {
                        put("script", script)
                        put("elementId", id)
                    },
                ).single()
                .text
                .orEmpty()

        test("template classes and their bindings are described") {
            describe("Box") shouldContain "Class: Box<E> (id: Box)"
            describe("Box") shouldContain "    - IntBox -> Box «bind» <E -> Int> (id: b)"
            describe("b") shouldContain "substitution: E -> Int"
        }

        test("bindings are listed as relationships") {
            val text =
                ListElementsTool
                    .call(buildJsonObject { put("script", script) })
                    .single()
                    .text
                    .orEmpty()
            text shouldContain "[UmlTemplateBinding] id: b IntBox -> Box «bind»"
        }
    })
