package dev.kuml.codegen.kotlin

import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UNTYPED_TYPE_REF
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038 in the Kotlin type mapper: untyped attributes become Any?. */
class UmlWave15KotlinTest :
    FunSpec(body = {
        test("untyped maps to Any? for every multiplicity, List<Any?> for a collection, never Any??") {
            KotlinTypeMapper.toKotlinType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 1, upper = 1)) shouldBe "Any?"
            KotlinTypeMapper.toKotlinType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 0, upper = 1)) shouldBe "Any?"
            KotlinTypeMapper.toKotlinType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 0, upper = null)) shouldBe
                "List<Any?>"
            KotlinTypeMapper.toKotlinReturnType(typeRef = UNTYPED_TYPE_REF) shouldBe "Any?"
        }

        test("typed attributes are unchanged") {
            KotlinTypeMapper.toKotlinType(typeRef = UmlTypeRef(name = "String"), multiplicity = Multiplicity(lower = 0, upper = 1)) shouldBe
                "String?"
        }
    })
