package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class DescribeToolOwnershipTest :
    FunSpec({
        fun describe(body: String): String {
            val script =
                """
                classDiagram(name = "d") {
                    val a = classOf(name = "A", id = "a")
                    val b = classOf(name = "B", id = "b")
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

        test("a classifier-owned end is described") {
            describe("{ target { ownedByClassifier = true } }") shouldContain
                "target end (typed b): owned by a (ownership dot at b)"
        }

        test("nothing is added without a flag") {
            describe("") shouldNotContain "owned by"
        }
    })
