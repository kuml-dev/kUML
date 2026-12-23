package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-3a: the vault-example renderer renders UI wireframes, one image per screen, variant and dialog. */
class VaultExampleRendererUiTest :
    FunSpec({
        val multi =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
                }
                screen(title = "Cart", id = "cart") {
                    region(kind = RegionKind.Content) { action(label = "Pay", intent = ActionIntent.Primary) }
                }
            }
            """.trimIndent()

        test("a multi-screen model yields every image, named like kuml render").config(timeout = 90.seconds) {
            val r = VaultExampleRenderer.render(script = multi)
            r.error shouldBe null
            r.svg!! shouldContain "<svg"
            r.images.map { it.first }.shouldContainExactly("home", "cart")
        }

        test("a model with a validation error is reported as an error") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            val r = VaultExampleRenderer.render(script = broken)
            r.svg shouldBe null
            r.error!! shouldContain "UI-VOC-001"
        }
    })
