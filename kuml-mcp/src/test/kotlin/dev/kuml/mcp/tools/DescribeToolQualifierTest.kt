package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** UML-0051: qualifiers written in the interpreter dialect (string and handle type) show up in the description. */
class DescribeToolQualifierTest :
    FunSpec({
        fun describe(body: String): String {
            val script =
                """
                classDiagram(name = "d") {
                    val a = classOf(name = "Bank", id = "a")
                    val b = classOf(name = "Person", id = "b")
                    association(source = a, target = b, id = "ab") $body
                }
                """.trimIndent()
            return DescribeTool
                .call(
                    buildJsonObject {
                        put("script", script)
                        put("elementId", "ab")
                    },
                ).single()
                .text
                .orEmpty()
        }

        test("qualifiers are listed with their box side") {
            describe("""{ target { qualifier("accountNumber", "Int"); qualifier("owner", a) } }""") shouldContain
                "target end (typed b): qualifiers accountNumber : Int, owner : Bank (box at a)"
        }

        test("nothing is added without qualifiers") {
            describe("") shouldNotContain "qualifiers"
        }
    })
