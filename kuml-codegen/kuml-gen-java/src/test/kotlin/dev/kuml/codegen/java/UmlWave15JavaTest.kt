package dev.kuml.codegen.java

import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UNTYPED_TYPE_REF
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0038 in the Java type mapper: untyped attributes become Object. */
class UmlWave15JavaTest :
    FunSpec(body = {
        test("untyped maps to Object, collection to List<Object>") {
            JavaTypeMapper.toJavaType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 1, upper = 1)) shouldBe "Object"
            JavaTypeMapper.toJavaType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 0, upper = 1)) shouldBe "Object"
            JavaTypeMapper.toJavaType(typeRef = UNTYPED_TYPE_REF, multiplicity = Multiplicity(lower = 0, upper = null)) shouldBe
                "java.util.List<Object>"
        }
    })
