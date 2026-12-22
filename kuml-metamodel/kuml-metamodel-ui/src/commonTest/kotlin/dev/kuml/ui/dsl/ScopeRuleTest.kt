package dev.kuml.ui.dsl

import dev.kuml.ui.UiForm
import dev.kuml.ui.UiRow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ScopeRuleTest {
    @Test
    fun formInsideRowInsideFormIsRejected() {
        val e =
            expectRule(ruleId = "UI-STR-005") {
                contentModel {
                    form {
                        row { form { } }
                    }
                }
            }
        e.message!!.startsWith("UI-STR-005: ") shouldBe true
    }

    @Test
    fun excludedBlocksInsideRowInsideFormAreRejected() {
        expectRule(ruleId = "UI-STR-005") { contentModel { form { row { section { } } } } }
        expectRule(ruleId = "UI-STR-005") { contentModel { form { row { card { } } } } }
        expectRule(ruleId = "UI-STR-005") { contentModel { form { column { collection { } } } } }
        expectRule(ruleId = "UI-STR-005") { contentModel { form { box { tabs { } } } } }
        expectRule(ruleId = "UI-STR-005") { contentModel { form { column { row { box { form { } } } } } } }
    }

    @Test
    fun allowedBlocksInsideAForm() {
        val form =
            nodeOf<UiForm> {
                form {
                    row {
                        field(label = "a")
                        action(label = "b")
                    }
                    detail { entry(label = "k", value = "v") }
                    text(content = "t")
                    notice(message = "n")
                }
            }
        form.children.size shouldBe 4
        (form.children[0] as UiRow).children.size shouldBe 2
    }

    @Test
    fun formDepthIsResetAfterAForm() {
        contentModel {
            form { field(label = "a") }
            section { text(content = "after the form") }
            card { }
        }
    }

    @Test
    fun formDepthIsResetAfterAFailedForm() {
        // A caught failure inside the block must not leave the context in "inside a form".
        contentModel {
            form {
                try {
                    row { form { } }
                } catch (_: UiBuildException) {
                    // expected
                }
            }
            section { }
        }
    }

    @Test
    fun variantsDoNotCountAsContentSoTheShortFormStaysValid() {
        // `variant` is a member of ScreenScope only (and `patch` of VariantScope); the @UiDsl marker makes a
        // call inside region/dialog/form a compile error, which cannot be tested at run time.
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    text(content = "direct content")
                    variant(name = "v") { }
                }
            }
        model.screens
            .single()
            .variants.size shouldBe 1
    }
}
