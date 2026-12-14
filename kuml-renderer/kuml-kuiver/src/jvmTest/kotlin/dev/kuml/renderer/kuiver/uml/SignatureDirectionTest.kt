package dev.kuml.renderer.kuiver.uml

import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** UML conformance wave 58: the Kuiver class, interface and data type nodes show `out`/`inout`. */
class SignatureDirectionTest {
    @Test
    fun `the operation line shows the parameter directions`() {
        val operation =
            UmlOperation(
                id = "o",
                name = "f",
                parameters =
                    listOf(
                        UmlParameter(id = "p", name = "a", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.OUT),
                        UmlParameter(id = "q", name = "b", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.INOUT),
                    ),
            )
        operation.format(showVisibility = false) shouldBe "f(out a: Int, inout b: Int)"
    }
}
