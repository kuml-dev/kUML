package dev.kuml.asciidoc

import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-3a: the `[kuml]` macro renders a UI wireframe; screen, variant and text-scale pick what is shown. */
class AsciidocProcessorUiTest :
    FunSpec({
        fun block(
            header: String,
            body: String = SHOP,
        ): String = "$header\n----\n$body\n----"

        test("a ui block renders inline svg").config(timeout = 60.seconds) {
            val r = AsciidocProcessor().process(input = block("[source,kuml]"), mode = AsciidocOutputMode.InlineSvg)
            r.output shouldContain "<svg"
        }

        test("screen, variant and text-scale attributes select the image").config(timeout = 60.seconds) {
            val r =
                AsciidocProcessor().process(
                    input = block("[source,kuml,screen=\"cart\",variant=\"Error\",text-scale=150]"),
                    mode = AsciidocOutputMode.InlineSvg,
                )
            r.output shouldContain "Pay"
            r.output shouldContain "Payment failed"
        }

        test("png is written with the requested width").config(timeout = 120.seconds) {
            val dir = Files.createTempDirectory("kuml-adoc-ui").toFile()
            val r =
                AsciidocProcessor().process(
                    input = block("[source,kuml,name=shop,width=320]"),
                    mode = AsciidocOutputMode.LinkedPng(assetsDir = dir, widthPx = 800),
                )
            val png = r.assets.single()
            png.length().toInt() shouldBeGreaterThan 100
            javax.imageio.ImageIO
                .read(png)
                .width shouldBe 320
        }

        test("an unknown screen and a bad text-scale are errors with a hint") {
            shouldThrow<ScriptEvaluationException> {
                AsciidocProcessor().process(input = block("[source,kuml,screen=\"crt\"]"), mode = AsciidocOutputMode.InlineSvg)
            }.message shouldContain "did you mean 'cart'"
            shouldThrow<ScriptEvaluationException> {
                AsciidocProcessor().process(input = block("[source,kuml,text-scale=big]"), mode = AsciidocOutputMode.InlineSvg)
            }.message shouldContain "text-scale"
            shouldThrow<ScriptEvaluationException> {
                AsciidocProcessor().process(input = block("[source,kuml,text-scale=900]"), mode = AsciidocOutputMode.InlineSvg)
            }.message shouldContain "between 50 and 400"
        }

        test("a validation error stops the block") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            shouldThrow<ScriptEvaluationException> {
                AsciidocProcessor().process(input = block("[source,kuml]", broken), mode = AsciidocOutputMode.InlineSvg)
            }.message shouldContain "UI-VOC-001"
        }

        test("the ui attributes are refused for other diagram types") {
            val uml = "classDiagram(name = \"D\") { classOf(\"Foo\") }"
            shouldThrow<ScriptEvaluationException> {
                AsciidocProcessor().process(input = block("[source,kuml,screen=\"x\"]", uml), mode = AsciidocOutputMode.InlineSvg)
            }.message shouldContain "UI diagrams only"
        }
    }) {
    private companion object {
        val SHOP =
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
    }
}
