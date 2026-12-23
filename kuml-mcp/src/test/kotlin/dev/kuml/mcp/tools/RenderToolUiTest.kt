package dev.kuml.mcp.tools

import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-3a: `kuml.render` renders UI wireframes; screen, variant and textScale select the image. */
class RenderToolUiTest :
    FunSpec({
        val script =
            """
            ui(name = "Shop", lang = "en") {
                lateinit var card: ElementRef
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
                }
                screen(title = "Cart", id = "cart") {
                    region(kind = RegionKind.Content) {
                        form(title = "Pay") {
                            card = field(label = "Card", id = "card")
                            action(label = "Pay", intent = ActionIntent.Primary)
                        }
                    }
                    variant(name = "Error") { patch(target = card) { state = UiState.Error(message = "Payment failed") } }
                }
            }
            """.trimIndent()

        fun args(vararg pairs: Pair<String, Any>): JsonObject =
            buildJsonObject {
                put("script", JsonPrimitive(script))
                pairs.forEach { (k, v) -> put(k, if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString())) }
            }

        test("without a selection the first screen is rendered and the remarks come as a second item").config(timeout = 60.seconds) {
            val out = RenderTool.call(args())
            out shouldHaveSize 2
            out[0].text!! shouldContain "<svg"
            out[1].text!! shouldContain "Not shown"
        }

        test("screen, variant and textScale select the image").config(timeout = 60.seconds) {
            val out = RenderTool.call(args("screen" to "cart", "variant" to "Error", "textScale" to 150))
            out[0].text!! shouldContain "Payment failed"
        }

        test("png comes back as an image item").config(timeout = 90.seconds) {
            val out = RenderTool.call(args("format" to "png", "width" to 300))
            out[0].type shouldBe "image"
            out[0].mimeType shouldBe "image/png"
        }

        test("unknown screen and bad textScale are errors") {
            shouldThrow<ScriptEvaluationException> { RenderTool.call(args("screen" to "crt")) }.message!! shouldContain
                "did you mean 'cart'"
            shouldThrow<ScriptEvaluationException> { RenderTool.call(args("textScale" to 900)) }.message!! shouldContain
                "between 50 and 400"
        }

        test("a validation error is a tool error, not a picture") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            shouldThrow<ScriptEvaluationException> {
                RenderTool.call(buildJsonObject { put("script", JsonPrimitive(broken)) })
            }.message!! shouldContain "UI-VOC-001"
        }

        test("the ui arguments are refused for a UML script") {
            val uml = "classDiagram(name = \"D\") { classOf(\"Foo\") }"
            shouldThrow<ScriptEvaluationException> {
                RenderTool.call(
                    buildJsonObject {
                        put("script", JsonPrimitive(uml))
                        put("screen", JsonPrimitive("x"))
                    },
                )
            }.message!! shouldContain "UI wireframe scripts only"
        }
    })
