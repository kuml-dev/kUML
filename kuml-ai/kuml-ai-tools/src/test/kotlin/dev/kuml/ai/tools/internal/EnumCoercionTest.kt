package dev.kuml.ai.tools.internal

import dev.kuml.uml.Visibility
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class EnumCoercionTest :
    FunSpec({
        test("UNSPECIFIED is accepted, case-insensitively; the other values are unchanged") {
            EnumCoercion.toVisibility("UNSPECIFIED") shouldBe Visibility.UNSPECIFIED
            EnumCoercion.toVisibility(" unspecified ") shouldBe Visibility.UNSPECIFIED
            EnumCoercion.toVisibility("+") shouldBe Visibility.PUBLIC
            EnumCoercion.toVisibility("~") shouldBe Visibility.PACKAGE
            EnumCoercion.toVisibility(null) shouldBe null
        }

        test("an unknown value is rejected and the message lists UNSPECIFIED") {
            shouldThrow<IllegalArgumentException> { EnumCoercion.toVisibility("SECRET") }.message shouldContain "UNSPECIFIED"
        }
    })
