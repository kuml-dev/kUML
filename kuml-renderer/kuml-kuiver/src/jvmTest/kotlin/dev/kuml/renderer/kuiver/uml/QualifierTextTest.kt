package dev.kuml.renderer.kuiver.uml

import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class QualifierTextTest {
    private fun q(
        name: String,
        type: String,
    ) = UmlProperty(id = name, name = name, type = UmlTypeRef(name = type))

    @Test
    fun `no qualifiers means no text`() {
        qualifierText(UmlAssociation(id = "e", ends = listOf(UmlAssociationEnd(typeId = "a"), UmlAssociationEnd(typeId = "b")))) shouldBe
            null
    }

    @Test
    fun `qualifiers of both ends are listed in order`() {
        val assoc =
            UmlAssociation(
                id = "e",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "a", qualifiers = listOf(q(name = "x", type = "Int"))),
                        UmlAssociationEnd(
                            typeId = "b",
                            qualifiers = listOf(q(name = "k", type = "String"), q(name = "m", type = "")),
                        ),
                    ),
            )
        qualifierText(assoc) shouldBe "[x : Int, k : String, m]"
    }
}
