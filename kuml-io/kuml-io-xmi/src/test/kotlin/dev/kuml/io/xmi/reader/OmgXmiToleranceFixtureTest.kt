package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.xmi.OmgXmiExporter
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlStateMachine
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** A document in the style another tool could write (see the comment in the resource). Not output of a real tool. */
class OmgXmiToleranceFixtureTest :
    FunSpec({
        val result =
            checkNotNull(javaClass.getResourceAsStream("/omg-foreign-tolerant.xmi")).use { OmgXmiImporter().import(it) }
        val elements = (result.model.root as KumlDiagram).elements

        test("other prefixes, attribute form references and href fragments are read") {
            result.model.name shouldBe "shop"
            val order = elements.filterIsInstance<UmlClass>().single { it.name == "Order" }
            val customer = elements.filterIsInstance<UmlClass>().single { it.name == "Customer" }
            val general = elements.filterIsInstance<UmlGeneralization>().single()
            general.specificId shouldBe "B"
            general.generalId shouldBe "A"
            order.attributes
                .single()
                .type.name shouldBe "Real"
            customer.attributes
                .single()
                .multiplicity
                .let { it.lower to it.upper } shouldBe (0 to null)
        }

        test("a class end of an association is not read as an attribute") {
            val order = elements.filterIsInstance<UmlClass>().single { it.name == "Order" }
            order.attributes.map { it.name } shouldBe listOf("total")
        }

        test("an association written before its classes, with a literal without value and -1 as unlimited") {
            val association = elements.filterIsInstance<UmlAssociation>().single()
            association.aggregation shouldBe AggregationKind.COMPOSITE
            association.ends.map { it.typeId } shouldBe listOf("A", "B")
            association.ends[1].multiplicity.let { it.lower to it.upper } shouldBe (0 to null)
            association.ends[0].navigable shouldBe false
            association.ends[1].navigable shouldBe true
        }

        test("dependencies in a package move to the diagram, a usage becomes a plain dependency with a warning") {
            elements.filterIsInstance<UmlDependency>().map { it.id } shouldBe listOf("D", "U")
            elements
                .filterIsInstance<UmlPackage>()
                .single()
                .members.size shouldBe 0
            result.warnings.any { it.contains("imported as plain dependency") } shouldBe true
        }

        test("a stereotype application resolves through the profile URI and types its tag from the definition") {
            val order = elements.filterIsInstance<UmlClass>().single { it.name == "Order" }
            val applied = order.appliedStereotypes.single()
            applied.stereotypeName shouldBe "table"
            applied.profileNamespace shouldBe "sql"
            applied.tags["rows"] shouldBe TagValue.IntVal(42)
        }

        test("foreign content is counted, not echoed, and a state machine is imported") {
            val summary = result.warnings.joinToString("\n")
            summary shouldNotContain "uml:StateMachine"
            elements.filterIsInstance<UmlStateMachine>().single().name shouldBe "life"
            summary shouldContain "ignored"
            summary shouldContain "Extension"
            summary shouldContain "attribute isActive"
        }

        test("the imported model can be written again") {
            val xml = OmgXmiExporter().export(result.model).xml
            xml shouldContain "name=\"Customer\""
            xml shouldContain "<sql:table".replace("sql", "sql")
        }
    })
