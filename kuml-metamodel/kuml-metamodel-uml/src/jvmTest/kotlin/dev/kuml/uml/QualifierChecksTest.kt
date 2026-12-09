package dev.kuml.uml

import dev.kuml.uml.constraint.QualifierChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0051: JSON compatibility of the qualifier list and the checks `KUML-UML-E015` to `E017`. */
class QualifierChecksTest :
    FunSpec(body = {
        fun q(
            name: String,
            type: UmlTypeRef = UmlTypeRef(name = "Int"),
        ) = UmlProperty(id = "q-$name", name = name, type = type)

        fun assoc(
            id: String = "e",
            vararg qualifiers: UmlProperty,
            ends: Int = 2,
        ) = UmlAssociation(
            id = id,
            ends =
                List(ends) { i ->
                    UmlAssociationEnd(typeId = if (i == 0) "A" else "B", qualifiers = if (i == 1) qualifiers.toList() else emptyList())
                },
        )

        val a = UmlClass(id = "A", name = "A")
        val b = UmlClass(id = "B", name = "B")

        test("JSON without the field loads, an empty list is omitted, two qualifiers keep their order") {
            Json.decodeFromString<UmlAssociationEnd>("""{"typeId":"A"}""").qualifiers shouldBe emptyList()
            Json.encodeToString(UmlAssociationEnd.serializer(), UmlAssociationEnd(typeId = "A")) shouldNotContain "qualifiers"
            val end = UmlAssociationEnd(typeId = "A", qualifiers = listOf(q("k"), q("m", UmlTypeRef(name = "String"))))
            val back = Json.decodeFromString<UmlAssociationEnd>(Json.encodeToString(UmlAssociationEnd.serializer(), end))
            back shouldBe end
            back.qualifiers.map { it.name } shouldBe listOf("k", "m")
        }

        test("valid qualifiers give no finding") {
            QualifierChecks.check(listOf(a, b, assoc("e", q("k")))).shouldBeEmpty()
        }

        test("E015 empty and repeated names") {
            val findings = QualifierChecks.check(listOf(a, b, assoc("e", q("k"), q("k"), q(" "))))
            findings.map { it.code } shouldBe listOf(QualifierChecks.NAME_INVALID, QualifierChecks.NAME_INVALID)
            findings.all { it.isError } shouldBe true
        }

        test("E016 unresolved type, resolved type passes, also in a nested package") {
            val bad = assoc("e", q("k", UmlTypeRef(name = "X", referencedId = "missing")))
            val good = assoc("f", q("k", UmlTypeRef(name = "A", referencedId = "A")))
            QualifierChecks.check(listOf(a, b, bad)).map { it.code } shouldBe listOf(QualifierChecks.TYPE_UNRESOLVED)
            QualifierChecks.check(listOf(a, b, good)).shouldBeEmpty()
            val badClass =
                UmlAssociationClass(
                    id = "ac",
                    name = "AC",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "A"),
                            UmlAssociationEnd(typeId = "B", qualifiers = listOf(q("k", UmlTypeRef(name = "X", referencedId = "missing")))),
                        ),
                )
            val nested = UmlPackage(id = "p", name = "p", members = listOf(a, b, badClass))
            QualifierChecks.check(listOf(nested)).map { it.code } shouldBe listOf(QualifierChecks.TYPE_UNRESOLVED)
            QualifierChecks.check(listOf(nested)).single().message shouldContain "missing"
        }

        test("E017 qualifiers on an n-ary association, also on an association class") {
            QualifierChecks.check(listOf(a, b, assoc("e", q("k"), ends = 3))).map { it.code } shouldBe listOf(QualifierChecks.NOT_BINARY)
            val ac =
                UmlAssociationClass(
                    id = "ac",
                    name = "AC",
                    ends = listOf(UmlAssociationEnd(typeId = "A"), UmlAssociationEnd(typeId = "B", qualifiers = listOf(q("k")))),
                )
            QualifierChecks.check(listOf(a, b, ac)).shouldBeEmpty()
        }
    })
