package dev.kuml.plugin.examples.csharp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038: untyped attribute maps to object (a reference type, so the nullable suffix applies). */
class UmlWave15CsharpTest :
    FunSpec({
        test("empty type maps to object, not a value type") {
            val mapper = CsharpTypeMapper()
            mapper.mapType("") shouldBe "object"
            mapper.isValueType("object") shouldBe false
        }
    })
