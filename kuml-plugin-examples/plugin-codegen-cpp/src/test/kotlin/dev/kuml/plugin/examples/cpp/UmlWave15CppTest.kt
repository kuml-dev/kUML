package dev.kuml.plugin.examples.cpp

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe

/** UML-0038: untyped attribute maps to std::any with the <any> include. */
class UmlWave15CppTest :
    FunSpec({
        test("empty type maps to std::any and requests <any>") {
            val mapper = CppTypeMapper()
            mapper.mapType("") shouldBe "std::any"
            mapper.headerIncludesFor(typeNames = listOf("std::any")) shouldContain "<any>"
        }
    })
