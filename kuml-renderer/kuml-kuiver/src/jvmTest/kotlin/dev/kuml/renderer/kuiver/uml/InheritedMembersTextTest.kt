package dev.kuml.renderer.kuiver.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** UML-0016: the lines a Kuiver node draws for inherited members. */
class InheritedMembersTextTest {
    private val elements: List<KumlElement> =
        listOf(
            UmlClass(
                id = "A",
                name = "A",
                attributes =
                    listOf(
                        UmlProperty(id = "s", name = "size", visibility = Visibility.PROTECTED, type = UmlTypeRef(name = "Area")),
                    ),
                operations = listOf(UmlOperation(id = "o", name = "run")),
            ),
            UmlClass(id = "B", name = "B"),
            UmlGeneralization(id = "g", specificId = "B", generalId = "A"),
        )

    @Test
    fun `switch on gives caret lines`() {
        val inherited = UmlInheritedMembers.forRoots(elements)
        inheritedAttributeTexts(inherited = inherited, id = "B", showVisibility = true) shouldBe listOf("^# size: Area")
        inheritedAttributeTexts(inherited = inherited, id = "B", showVisibility = false) shouldBe listOf("^size: Area")
        inheritedOperationTexts(inherited = inherited, id = "B", showVisibility = true) shouldBe listOf("^+ run()")
        inheritedAttributeTexts(inherited = inherited, id = "A", showVisibility = true).shouldBeEmpty()
    }

    @Test
    fun `switch off gives nothing`() {
        inheritedAttributeTexts(inherited = null, id = "B", showVisibility = true).shouldBeEmpty()
        inheritedOperationTexts(inherited = null, id = "B", showVisibility = true).shouldBeEmpty()
    }
}
