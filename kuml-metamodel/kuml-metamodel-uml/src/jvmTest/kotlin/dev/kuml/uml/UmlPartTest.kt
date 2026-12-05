package dev.kuml.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0009: parts of a class. */
class UmlPartTest :
    FunSpec(body = {
        fun part(
            id: String,
            name: String = "",
            multiplicity: Multiplicity = Multiplicity(),
        ) = UmlPart(id = id, name = name, type = UmlTypeRef(name = "Pump"), multiplicity = multiplicity)

        val greenhouse = UmlClass(id = "G", name = "Greenhouse", parts = listOf(part("G::a", "a"), part("G::b", "b")))
        val other = UmlClass(id = "O", name = "Other", parts = listOf(part("O::x", "x")))

        test("partLabel") {
            partLabel(part("p", "main")) shouldBe "main : Pump"
            partLabel(part("p")) shouldBe ": Pump"
            partLabel(part("p", "main", Multiplicity(lower = 2, upper = 2))) shouldBe "main : Pump [2]"
            partLabel(part("p", "main", Multiplicity(lower = 0, upper = null))) shouldBe "main : Pump [0..*]"
            partLabel(part("p", "main", Multiplicity(lower = 1, upper = 1))) shouldBe "main : Pump"
        }

        test("partOwnersById includes classes in packages; partIdOf resolves the port form") {
            val owners =
                UmlConnectorEnds.partOwnersById(listOf(UmlPackage(id = "pkg", name = "pkg", members = listOf(greenhouse))))
            owners shouldBe mapOf("G::a" to "G", "G::b" to "G")
            UmlConnectorEnds.partIdOf(endId = "G::a", partOwners = owners) shouldBe "G::a"
            UmlConnectorEnds.partIdOf(endId = "G::a::port", partOwners = owners) shouldBe "G::a"
            UmlConnectorEnds.partIdOf(endId = "G", partOwners = owners) shouldBe null
        }

        test("JSON has no parts key without parts, round-trips with parts and decodes old documents") {
            val json = Json { encodeDefaults = true }
            val plain = json.encodeToString(UmlClass.serializer(), UmlClass(id = "C", name = "C"))
            plain shouldNotContain "\"parts\""
            json.decodeFromString(UmlClass.serializer(), plain).parts.shouldBeEmpty()
            val encoded = json.encodeToString(UmlClass.serializer(), greenhouse)
            encoded shouldContain "\"parts\""
            json.decodeFromString(UmlClass.serializer(), encoded) shouldBe greenhouse
        }

        fun check(
            end1: String,
            end2: String,
        ) = UmlReferenceChecks.undrawableConnectors(
            elements = listOf(greenhouse, other, UmlConnector(id = "c1", end1Id = end1, end2Id = end2)),
            diagramType = DiagramType.COMPOSITE_STRUCTURE,
        )

        test("a connector between two parts of one class is not reported") {
            check("G::a", "G::b").shouldBeEmpty()
        }

        test("port form, external end, other class and self connector are KUML-UML-W002") {
            listOf("G::a::p" to "G::b", "G::a" to "O", "G::a" to "O::x", "G::a" to "G::a", "G::a" to "missing").forEach { (a, b) ->
                val findings = check(a, b)
                findings shouldHaveSize 1
                findings.single().code shouldBe UmlFindingCodes.CONNECTOR_NOT_DRAWN
                findings.single().message shouldContain "c1"
            }
        }
    })
