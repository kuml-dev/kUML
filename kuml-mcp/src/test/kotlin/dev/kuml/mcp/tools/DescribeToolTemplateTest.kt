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

        test("UML-0040 and UML-0049: interface, enumeration, component and operation templates are described") {
            val wave24 =
                """
                classDiagram(name = "d") {
                    interfaceOf(name = "Repo", id = "Repo") {
                        templateParameter(name = "T")
                        operation(name = "max") { templateParameter(name = "U", type = "Comparable") }
                    }
                    enumOf(name = "Level", id = "Level") { templateParameter(name = "N") }
                }
                """.trimIndent()

            fun text(id: String) =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", wave24)
                            put("elementId", id)
                        },
                    ).single()
                    .text
                    .orEmpty()
            text("Repo") shouldContain "Interface: Repo<T> (id: Repo)"
            text("Repo") shouldContain "max<U > Comparable>()"
            text("Level") shouldContain "Enumeration: Level<N>"
            ListElementsTool
                .call(buildJsonObject { put("script", wave24) })
                .single()
                .text
                .orEmpty() shouldContain "[UmlInterface] Repo<T> (id: Repo)"
        }

        test("UML-0041: inherited template parameters are described and listed") {
            val chain =
                """
                classDiagram(name = "d") {
                    val a = classOf(name = "A", id = "A") { templateParameter(name = "T") }
                    val b = classOf(name = "B", id = "B") { templateParameter(name = "U") }
                    val c = classOf(name = "C", id = "C")
                    generalization(specific = b, general = a)
                    generalization(specific = c, general = b)
                }
                """.trimIndent()
            val described =
                DescribeTool
                    .call(
                        buildJsonObject {
                            put("script", chain)
                            put("elementId", "C")
                        },
                    ).single()
                    .text
                    .orEmpty()
            described shouldContain "inherited template parameters: T (from A), U (from B)"
            val listed =
                ListElementsTool
                    .call(buildJsonObject { put("script", chain) })
                    .single()
                    .text
                    .orEmpty()
            listed shouldContain "[UmlClass] C (id: C) inheritedParameters=[T, U]"
            listed shouldContain "[UmlClass] A<T> (id: A)\n"
        }
    })
