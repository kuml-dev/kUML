package dev.kuml.plugin.examples.typescript

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038: untyped attribute maps to unknown. */
class UmlWave15TypeScriptTest :
    FunSpec({
        test("empty type maps to unknown") {
            TypeScriptCodeGenerator().mapType("") shouldBe "unknown"
        }
    })
