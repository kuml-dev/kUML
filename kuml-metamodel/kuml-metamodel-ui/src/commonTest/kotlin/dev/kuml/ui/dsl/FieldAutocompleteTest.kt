package dev.kuml.ui.dsl

import dev.kuml.ui.FieldKind
import dev.kuml.ui.UiField
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class FieldAutocompleteTest {
    private fun autocomplete(
        kind: FieldKind,
        token: String? = null,
    ): String? = nodeOf<UiField> { field(label = "L", kind = kind, autocomplete = token) }.autocomplete

    @Test
    fun noKindDerivesNothingForText() {
        nodeOf<UiField> { field(label = "L") }.autocomplete shouldBe null
        autocomplete(kind = FieldKind.Text) shouldBe null
        autocomplete(kind = FieldKind.Number) shouldBe null
        autocomplete(kind = FieldKind.Search) shouldBe null
    }

    @Test
    fun emailAndSecretAreDerived() {
        autocomplete(kind = FieldKind.Email) shouldBe "email"
        autocomplete(kind = FieldKind.Secret) shouldBe "current-password"
    }

    @Test
    fun emptyStringStaysEmpty() {
        autocomplete(kind = FieldKind.Text, token = "") shouldBe ""
        autocomplete(kind = FieldKind.Email, token = "") shouldBe ""
        autocomplete(kind = FieldKind.Secret, token = "") shouldBe ""
    }

    @Test
    fun explicitTokenIsStoredUnchanged() {
        autocomplete(kind = FieldKind.Email, token = "username") shouldBe "username"
        autocomplete(kind = FieldKind.Secret, token = "new-password") shouldBe "new-password"
        autocomplete(kind = FieldKind.Text, token = "off") shouldBe "off"
        autocomplete(kind = FieldKind.Text, token = "Given-Name") shouldBe "Given-Name"
    }

    @Test
    fun explicitNullEqualsOmitting() {
        val omitted = nodeOf<UiField> { field(label = "L", kind = FieldKind.Email, id = "f") }
        val nulled = nodeOf<UiField> { field(label = "L", kind = FieldKind.Email, autocomplete = null, id = "f") }
        nulled shouldBe omitted
    }

    @Test
    fun valueOnChoiceAndToggleIsNotCheckedByTheBuilder() {
        nodeOf<UiField> { field(label = "L", kind = FieldKind.Toggle(on = false), value = "x") }.value shouldBe "x"
        nodeOf<UiField> { field(label = "L", kind = FieldKind.Choice(options = listOf("a")), value = "x") }.value shouldBe "x"
    }
}
