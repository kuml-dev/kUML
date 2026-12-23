package dev.kuml.mcp.tools

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * ADR-0019 wave 1d-2 — `kuml.validate` for UI wireframe models: the model, layout and theme rules of
 * `UiRenderValidator`; an invalid model must never be reported as valid.
 */
class ValidateToolUiTest :
    FunSpec({
        val json = Json { ignoreUnknownKeys = true }

        fun call(script: String): JsonObject {
            val args =
                buildJsonObject {
                    put("script", script)
                    put("checkStyle", false)
                }
            return json.parseToJsonElement(ValidateTool.call(args)[0].text!!).jsonObject
        }

        val validUi =
            """
            ui(name = "Support", lang = "en") {
                screen(title = "Sign in") {
                    region(kind = RegionKind.Content) {
                        form(title = "Welcome back") {
                            field(label = "Email", kind = FieldKind.Email, required = true, autocomplete = "username")
                            action(label = "Sign in", intent = ActionIntent.Primary)
                        }
                    }
                }
            }
            """.trimIndent()

        val invalidUi =
            """
            ui(name = "Broken", lang = "en") {
                screen(title = "Tickets") {
                    region(kind = RegionKind.Content) {
                        collection(title = "Tickets", presentation = CollectionView.Table) { }
                    }
                }
            }
            """.trimIndent()

        val warningUi =
            """
            ui(name = "Warn", lang = "en") {
                screen(title = "Sign in") {
                    region(kind = RegionKind.Content) {
                        section(title = "Welcome back") {
                            field(label = "Email", kind = FieldKind.Email, required = true, autocomplete = "username")
                        }
                    }
                }
            }
            """.trimIndent()

        test("a clean UI model is valid") {
            val response = call(validUi)
            response["valid"]!!.jsonPrimitive.content shouldBe "true"
            response["violations"]!!.jsonArray.shouldBeEmpty()
        }

        test("a UI model with an error rule is NOT reported as valid") {
            val response = call(invalidUi)
            response["valid"]!!.jsonPrimitive.content shouldBe "false"
            val violations = response["violations"]!!.jsonArray
            violations shouldHaveSize 1
            val v = violations[0].jsonObject
            v["constraintId"]!!.jsonPrimitive.content shouldBe "UI-VOC-001"
            v["constraintName"]!!.jsonPrimitive.content shouldBe "ui-error"
            v["message"]!!.jsonPrimitive.content shouldContain "no columns"
        }

        test("warnings are reported but keep the model valid") {
            val response = call(warningUi)
            response["valid"]!!.jsonPrimitive.content shouldBe "true"
            val violations = response["violations"]!!.jsonArray
            violations.isEmpty() shouldBe false
            violations.forEach { it.jsonObject["constraintName"]!!.jsonPrimitive.content shouldBe "ui-warning" }
        }
    })
