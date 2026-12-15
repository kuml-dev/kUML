package dev.kuml.io.xmi

import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.w3c.dom.Element

private fun prop(
    name: String,
    type: String,
    multiplicity: Multiplicity = Multiplicity(),
) = UmlProperty(id = "A::$name", name = name, type = UmlTypeRef(name = type), multiplicity = multiplicity)

private fun Element.typeChild(): Element = child("type")

class OmgXmiContentTest :
    FunSpec({
        test("attribute types: classifier, standard primitive, local primitive, unresolved") {
            val a =
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            prop(name = "b", type = "B"),
                            prop(name = "s", type = "String"),
                            prop(name = "l", type = "Long"),
                            prop(name = "l2", type = "Long"),
                            prop(name = "x", type = "Foo<Bar>"),
                        ),
                )
            val result = export(a, UmlClass(id = "B", name = "B"))
            val doc = parse(result.xml)
            doc.byName(xmiType = "uml:Property", name = "b").typeChild().idref() shouldBe "B"
            doc.byName(xmiType = "uml:Property", name = "s").typeChild().getAttribute("href") shouldBe
                "http://www.omg.org/spec/UML/20161101/PrimitiveTypes.xmi#String"
            val long = doc.byName(xmiType = "uml:PrimitiveType", name = "Long")
            doc.byName(xmiType = "uml:Property", name = "l").typeChild().idref() shouldBe long.xmiId()
            doc.byName(xmiType = "uml:Property", name = "l2").typeChild().idref() shouldBe long.xmiId()
            doc.byName(xmiType = "uml:Property", name = "x").childElements("type").shouldBeEmpty()
            result.warnings shouldContainExactly
                listOf("type 'Foo<Bar>' of attribute 'x' of class 'A' resolves to no exported classifier; written without a type")
        }

        test("multiplicities, default value and flags") {
            val a =
                UmlClass(
                    id = "A",
                    name = "A",
                    attributes =
                        listOf(
                            prop(name = "many", type = "String", multiplicity = Multiplicity(lower = 0, upper = null)),
                            prop(name = "one", type = "String"),
                            prop(name = "sym", type = "String", multiplicity = Multiplicity(lowerSymbol = "n", upperSymbol = "m")),
                            UmlProperty(
                                id = "A::d",
                                name = "d",
                                type = UmlTypeRef(name = "String"),
                                defaultValue = "a\nb",
                                visibility = Visibility.UNSPECIFIED,
                                isStatic = true,
                                isUnique = false,
                                isID = true,
                            ),
                        ),
                )
            val doc = parse(export(a).xml)
            val many = doc.byName(xmiType = "uml:Property", name = "many")
            many.child("lowerValue").getAttribute("value") shouldBe "0"
            many.child("upperValue").getAttribute("value") shouldBe "*"
            many.child("upperValue").xmiType() shouldBe "uml:LiteralUnlimitedNatural"
            doc.byName(xmiType = "uml:Property", name = "one").childElements().map { it.tagName } shouldContainExactly listOf("type")
            doc
                .byName(xmiType = "uml:Property", name = "sym")
                .child("lowerValue")
                .child("body")
                .textContent shouldBe "n"
            val d = doc.byName(xmiType = "uml:Property", name = "d")
            d.child("defaultValue").xmiType() shouldBe "uml:OpaqueExpression"
            d.child("defaultValue").child("body").textContent shouldBe "a\nb"
            d.hasAttribute("visibility") shouldBe false
            d.getAttribute("isStatic") shouldBe "true"
            d.getAttribute("isUnique") shouldBe "false"
            d.getAttribute("isID") shouldBe "true"
            d.hasAttribute("isReadOnly") shouldBe false
        }

        test("operation parameters and exactly one return parameter") {
            fun p(
                name: String,
                direction: ParameterDirection,
            ) = UmlParameter(id = "A::op::$name", name = name, type = UmlTypeRef(name = "String"), direction = direction)
            val plain =
                UmlOperation(
                    id = "A::op",
                    name = "op",
                    parameters = listOf(p("o", ParameterDirection.OUT), p("io", ParameterDirection.INOUT), p("i", ParameterDirection.IN)),
                    returnType = UmlTypeRef(name = "Boolean"),
                )
            val declared =
                UmlOperation(
                    id = "A::op2",
                    name = "op2",
                    parameters = listOf(p("r", ParameterDirection.RETURN)),
                    returnType = UmlTypeRef(name = "String"),
                )
            val result = export(UmlClass(id = "A", name = "A", operations = listOf(plain, declared)))
            val doc = parse(result.xml)
            val params = doc.byName(xmiType = "uml:Operation", name = "op").childElements("ownedParameter")
            params.map { it.getAttribute("direction") } shouldContainExactly listOf("out", "inout", "", "return")
            params.last().typeChild().getAttribute("href") shouldContain "#Boolean"
            doc.byName(xmiType = "uml:Operation", name = "op2").childElements("ownedParameter").map {
                it.getAttribute("direction")
            } shouldContainExactly
                listOf("return")
            result.warnings.shouldBeEmpty()
        }

        test("interface, enumeration and data type") {
            val doc =
                parse(
                    export(
                        UmlInterface(id = "I", name = "I", operations = listOf(UmlOperation(id = "I::f", name = "f"))),
                        UmlEnumeration(id = "E", name = "E", literals = listOf(UmlEnumerationLiteral(id = "E::X", name = "X"))),
                        UmlDataType(id = "D", name = "D", attributes = listOf(prop(name = "v", type = "Integer"))),
                    ).xml,
                )
            doc.byName(xmiType = "uml:Interface", name = "I").child("ownedOperation").getAttribute("name") shouldBe "f"
            doc.byName(xmiType = "uml:Enumeration", name = "E").child("ownedLiteral").xmiType() shouldBe "uml:EnumerationLiteral"
            doc.byName(xmiType = "uml:DataType", name = "D").child("ownedAttribute").getAttribute("name") shouldBe "v"
        }

        test("nested packages; a generalization lives in the specific classifier") {
            val inner = UmlPackage(id = "p::q", name = "q", members = listOf(UmlClass(id = "p::q::S", name = "S")))
            val doc =
                parse(
                    export(
                        UmlPackage(id = "p", name = "p", members = listOf(inner)),
                        UmlClass(id = "G", name = "G"),
                        UmlGeneralization(id = "g", specificId = "p::q::S", generalId = "G"),
                    ).xml,
                )
            val s = doc.byName(xmiType = "uml:Class", name = "S")
            (s.parentNode as Element).getAttribute("name") shouldBe "q"
            s.child("generalization").child("general").idref() shouldBe "G"
        }

        test("interface realization of a class; an interface as implementer is left out") {
            val result =
                export(
                    UmlClass(id = "C", name = "C"),
                    UmlInterface(id = "I", name = "I"),
                    UmlInterface(id = "J", name = "J"),
                    UmlInterfaceRealization(id = "r1", implementingId = "C", interfaceId = "I"),
                    UmlInterfaceRealization(id = "r2", implementingId = "J", interfaceId = "I"),
                )
            val doc = parse(result.xml)
            val realization = doc.ofType("uml:InterfaceRealization").single()
            (realization.parentNode as Element).getAttribute("name") shouldBe "C"
            realization.child("client").idref() shouldBe "C"
            realization.child("supplier").idref() shouldBe "I"
            realization.child("contract").idref() shouldBe "I"
            result.warnings.single() shouldContain "interface realization 'r2' was left out"
        }

        test("composite association: aggregation on the end typed by the part, ownership and navigability") {
            val result =
                export(
                    UmlClass(id = "Order", name = "Order"),
                    UmlClass(id = "Item", name = "Item"),
                    UmlAssociation(
                        id = "a",
                        aggregation = AggregationKind.COMPOSITE,
                        ends =
                            listOf(
                                UmlAssociationEnd(typeId = "Order"),
                                UmlAssociationEnd(
                                    typeId = "Item",
                                    role = "items",
                                    multiplicity = Multiplicity(lower = 1, upper = null),
                                    ownedByClassifier = true,
                                ),
                            ),
                    ),
                )
            val doc = parse(result.xml)
            val association = doc.ofType("uml:Association").single()
            val owned = doc.byName(xmiType = "uml:Class", name = "Order").child("ownedAttribute")
            owned.getAttribute("name") shouldBe "items"
            owned.getAttribute("aggregation") shouldBe "composite"
            owned.typeChild().idref() shouldBe "Item"
            owned.child("association").idref() shouldBe "a"
            val whole = association.child("ownedEnd")
            whole.typeChild().idref() shouldBe "Order"
            whole.hasAttribute("aggregation") shouldBe false
            association.childElements("memberEnd").map { it.idref() } shouldContainExactly listOf(whole.xmiId(), owned.xmiId())
            association.child("navigableOwnedEnd").idref() shouldBe whole.xmiId()
            result.warnings.shouldBeEmpty()
        }

        test("an n-ary association keeps its ends but not an aggregation") {
            val result =
                export(
                    UmlClass(id = "A", name = "A"),
                    UmlAssociation(
                        id = "n",
                        aggregation = AggregationKind.SHARED,
                        ends = List(3) { UmlAssociationEnd(typeId = "A", navigable = false) },
                    ),
                )
            val association = parse(result.xml).ofType("uml:Association").single()
            association.childElements("ownedEnd").size shouldBe 3
            association.childElements("ownedEnd").count { it.hasAttribute("aggregation") } shouldBe 0
            association.childElements("navigableOwnedEnd").shouldBeEmpty()
            result.warnings.single() shouldContain "aggregation of an n-ary association"
        }

        test("an association with an unresolvable end is left out") {
            val result =
                export(
                    UmlClass(id = "A", name = "A"),
                    UmlAssociation(id = "x", ends = listOf(UmlAssociationEnd(typeId = "A"), UmlAssociationEnd(typeId = "Nope"))),
                )
            parse(result.xml).ofType("uml:Association").shouldBeEmpty()
            result.warnings.single() shouldContain "was left out"
        }

        test("dependencies and comments") {
            val result =
                export(
                    UmlClass(id = "A", name = "A"),
                    UmlClass(id = "B", name = "B"),
                    UmlDependency(id = "d", clientId = "A", supplierId = "B", name = "uses"),
                    UmlDependency(id = "d2", clientId = "A", supplierId = "gone"),
                    UmlComment(id = "c", body = "note"),
                    UmlCommentLink(id = "l1", commentId = "c", annotatedElementId = "A"),
                    UmlCommentLink(id = "l2", commentId = "c", annotatedElementId = "B"),
                    UmlCommentLink(id = "l3", commentId = "c", annotatedElementId = "gone"),
                )
            val doc = parse(result.xml)
            val dependency = doc.ofType("uml:Dependency").single()
            dependency.getAttribute("name") shouldBe "uses"
            dependency.child("client").idref() shouldBe "A"
            dependency.child("supplier").idref() shouldBe "B"
            val comment = doc.ofType("uml:Comment").single()
            comment.child("body").textContent shouldBe "note"
            comment.childElements("annotatedElement").map { it.idref() } shouldContainExactly listOf("A", "B")
            result.warnings.size shouldBe 2
        }
    })
