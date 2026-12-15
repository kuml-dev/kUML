package dev.kuml.io.xmi

import dev.kuml.core.dsl.classDiagram
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.comment
import dev.kuml.uml.dsl.enumOf
import dev.kuml.uml.dsl.extends
import dev.kuml.uml.dsl.implements
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.operation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith

internal fun sample() =
    classDiagram(name = "Order Domain") {
        val status = enumOf(name = "Status") { literal(name = "DRAFT") }
        val payable = interfaceOf(name = "Payable") { operation(name = "pay(): Boolean") }
        val order =
            classOf(name = "Order") {
                attribute(name = "id", type = "UUID")
                attribute(name = "status", type = status)
                implements(iface = payable)
            }
        val item = classOf(name = "Item") { attribute(name = "quantity", type = "Int") }
        classOf(name = "Subscription") { extends(general = order) }
        association(source = order, target = item) {
            aggregation = AggregationKind.COMPOSITE
            target {
                multiplicity(spec = "1..*")
                role = "items"
            }
        }
        comment(text = "aggregate root", firstAnchor = order)
    }

class OmgXmiStructureTest :
    FunSpec({
        val result = OmgXmiExporter().export(umlModel(diagram = sample(), name = "orders"))
        val xml = result.xml
        val doc = parse(xml)

        test("a DSL diagram is exported without warnings") {
            result.warnings.shouldBeEmpty()
        }

        test("declaration and namespaces") {
            xml shouldStartWith "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            xml shouldContain "xmlns:xmi=\"http://www.omg.org/spec/XMI/20131001\""
            xml shouldContain "xmlns:uml=\"http://www.omg.org/spec/UML/20161101\""
            xml shouldNotContain "xsi:"
            xml shouldNotContain "eclipse.org"
            xml shouldNotContain "xmi:version"
            xml shouldNotContain "<!DOCTYPE"
            xml shouldNotContain "<!ENTITY"
            doc.documentElement.tagName shouldBe "xmi:XMI"
        }

        test("every element has a type and a unique NCName id") {
            val elements =
                doc.allElements().filter {
                    it !== doc.documentElement && it.idref() == "" && !it.hasAttribute("href") && it.tagName != "body"
                }
            elements.filter { !it.xmiType().startsWith("uml:") || it.xmiId() == "" }.shouldBeEmpty()
            val ids = elements.map { it.xmiId() }
            ids.size shouldBe ids.toSet().size
            ids.filterNot { Regex("^[A-Za-z_][A-Za-z0-9._-]*$").matches(it) }.shouldBeEmpty()
        }

        test("references resolve and are never attributes") {
            val ids = doc.allElements().map { it.xmiId() }.toSet()
            doc
                .allElements()
                .map { it.idref() }
                .filter { it != "" && it !in ids }
                .shouldBeEmpty()
            val hrefs = doc.allElements().filter { it.hasAttribute("href") }.map { it.getAttribute("href") }
            val standard = OmgXmi.STANDARD_PRIMITIVES.map { OmgXmi.PRIMITIVE_TYPES + it }.toSet()
            hrefs.filterNot { it in standard }.shouldBeEmpty()
            val referenceNames = listOf("type", "memberEnd", "general", "client", "supplier", "association")
            doc.allElements().filter { e -> referenceNames.any(e::hasAttribute) }.shouldBeEmpty()
        }

        test("the output is deterministic") {
            OmgXmiExporter().export(umlModel(diagram = sample(), name = "orders")).xml shouldBe xml
        }
    })
