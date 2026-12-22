package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiJson
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * The real round trip: model, printed text, Kotlin script evaluation, model. Every fixture of the
 * printer tests runs through it, so the text is proven to compile and to rebuild the model
 * including every resolved id (compared as JSON, which carries all defaults and nulls).
 */
class UiDslPrinterEvalRoundTripTest {
    @Test
    fun everyFixtureRebuildsItsModel() {
        for ((name, fixture) in allPrintFixtures()) {
            val original = fixture()
            val printed = UiDslPrinter.print(model = original)
            val rebuilt = ScriptEvaluator.evaluate(source = printed)
            check(UiJson.encode(model = rebuilt) == UiJson.encode(model = original)) {
                "Fixture '$name' did not round-trip.\n--- printed ---\n$printed"
            }
            UiDslPrinter.print(model = rebuilt) shouldBe printed
        }
    }
}
