package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.xmi.OmgXmiExporter
import dev.kuml.io.xmi.RtApplied
import dev.kuml.io.xmi.roundTrip
import dev.kuml.io.xmi.sample
import dev.kuml.io.xmi.umlModel
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlConstraintKind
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
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

private fun rich(): KumlDiagram {
    val applied = {
        name: String,
        tags: Map<String, TagValue>,
        ->
        listOf<dev.kuml.uml.AppliedStereotype>(RtApplied(stereotypeName = name, tags = tags))
    }
    return KumlDiagram(
        name = "rich",
        elements =
            listOf(
                UmlStereotype(
                    id = "st1",
                    name = "entity",
                    metaclasses = listOf("Class", "Interface"),
                    tagDefinitions =
                        listOf(
                            UmlProperty(id = "t1", name = "table", type = UmlTypeRef(name = "String")),
                            UmlProperty(id = "t2", name = "version", type = UmlTypeRef(name = "Integer")),
                            UmlProperty(id = "t3", name = "audited", type = UmlTypeRef(name = "Boolean")),
                            UmlProperty(id = "t4", name = "aliases", type = UmlTypeRef(name = "String")),
                        ),
                ),
                UmlPackage(
                    id = "p",
                    name = "domain",
                    members =
                        listOf(
                            UmlPackage(
                                id = "p::q",
                                name = "inner",
                                members = listOf(UmlDataType(id = "p::q::Money", name = "Money")),
                            ),
                            UmlClass(
                                id = "p::Customer",
                                name = "Customer",
                                isAbstract = true,
                                visibility = Visibility.PACKAGE,
                                appliedStereotypes =
                                    applied(
                                        "entity",
                                        mapOf(
                                            "table" to TagValue.StringVal("customers"),
                                            "version" to TagValue.IntVal(3),
                                            "audited" to TagValue.BoolVal(true),
                                            "aliases" to TagValue.ListVal(listOf(TagValue.StringVal("a"), TagValue.StringVal("b"))),
                                        ),
                                    ),
                                attributes =
                                    listOf(
                                        UmlProperty(
                                            id = "p::Customer.name",
                                            name = "name",
                                            type = UmlTypeRef(name = "String"),
                                            visibility = Visibility.PRIVATE,
                                            multiplicity = Multiplicity(lower = 0, upper = null),
                                            defaultValue = "\"x\"",
                                            isReadOnly = true,
                                            isID = true,
                                        ),
                                        UmlProperty(
                                            id = "p::Customer.tags",
                                            name = "tags",
                                            type = UmlTypeRef(name = "String"),
                                            multiplicity = Multiplicity(lower = 2, upper = 5),
                                            isOrdered = true,
                                            isUnique = false,
                                            isStatic = true,
                                            visibility = Visibility.UNSPECIFIED,
                                        ),
                                        UmlProperty(
                                            id = "p::Customer.slots",
                                            name = "slots",
                                            type = UmlTypeRef(name = "Int"),
                                            multiplicity = Multiplicity(lower = 0, upper = null, upperSymbol = "n"),
                                            visibility = Visibility.PROTECTED,
                                            isDerived = true,
                                        ),
                                    ),
                                operations =
                                    listOf(
                                        UmlOperation(
                                            id = "p::Customer.pay",
                                            name = "pay",
                                            returnType = UmlTypeRef(name = "Boolean"),
                                            isQuery = true,
                                            isAbstract = true,
                                            concurrency = CallConcurrencyKind.GUARDED,
                                            parameters =
                                                listOf(
                                                    UmlParameter(
                                                        id = "p::Customer.pay.amount",
                                                        name = "amount",
                                                        type = UmlTypeRef(name = "Money", referencedId = "p::q::Money"),
                                                        multiplicity = Multiplicity(lower = 1, upper = 3),
                                                        defaultValue = "0",
                                                    ),
                                                    UmlParameter(
                                                        id = "p::Customer.pay.receipt",
                                                        name = "receipt",
                                                        type = UmlTypeRef(name = "String"),
                                                        direction = ParameterDirection.OUT,
                                                        visibility = Visibility.PRIVATE,
                                                    ),
                                                ),
                                        ),
                                        UmlOperation(id = "p::Customer.noop", name = "noop", visibility = Visibility.UNSPECIFIED),
                                    ),
                                constraints =
                                    listOf(
                                        UmlConstraint(id = "k1", name = "inv", body = "self.name <> ''"),
                                        UmlConstraint(
                                            id = "k2",
                                            name = "pre",
                                            body = "amount > 0",
                                            kind = UmlConstraintKind.Precondition,
                                            contextOperation = "pay",
                                        ),
                                    ),
                            ),
                        ),
                ),
                UmlEnumeration(
                    id = "Level",
                    name = "Level",
                    literals =
                        listOf(
                            UmlEnumerationLiteral(id = "Level.LOW", name = "LOW"),
                            UmlEnumerationLiteral(id = "Level.HIGH", name = "HIGH"),
                        ),
                ),
                UmlInterface(id = "Payable", name = "Payable", operations = listOf(UmlOperation(id = "Payable.pay", name = "pay"))),
                UmlClass(id = "Vip", name = "Vip"),
                UmlClass(id = "Order", name = "Order", appliedStereotypes = applied("entity", emptyMap())),
                UmlGeneralization(id = "g1", specificId = "Vip", generalId = "p::Customer", isSubstitutable = false),
                UmlInterfaceRealization(id = "r1", implementingId = "Vip", interfaceId = "Payable"),
                UmlAssociation(
                    id = "a1",
                    name = "places",
                    aggregation = AggregationKind.SHARED,
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "p::Customer", role = "owner", multiplicity = Multiplicity(lower = 1, upper = 1)),
                            UmlAssociationEnd(
                                typeId = "Order",
                                role = "orders",
                                multiplicity = Multiplicity(lower = 0, upper = null),
                                navigable = false,
                            ),
                        ),
                ),
                UmlAssociation(
                    id = "a2",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "Order", role = "lead", ownedByClassifier = true),
                            UmlAssociationEnd(typeId = "Vip", multiplicity = Multiplicity(lower = 0, upper = 1)),
                        ),
                ),
                UmlAssociation(
                    id = "a3",
                    ends =
                        listOf(
                            UmlAssociationEnd(typeId = "Order"),
                            UmlAssociationEnd(typeId = "Vip"),
                            UmlAssociationEnd(typeId = "Payable", role = "p"),
                        ),
                ),
                UmlDependency(id = "d1", clientId = "Order", supplierId = "Vip", name = "uses"),
                UmlComment(id = "c1", body = "a < b & \"c\""),
                UmlCommentLink(id = "c1::l", commentId = "c1", annotatedElementId = "Order"),
                UmlCommentLink(id = "c1::l2", commentId = "c1", annotatedElementId = "Level.LOW"),
            ),
    )
}

class OmgXmiRoundTripTest :
    FunSpec({
        test("the order domain sample: export, import, export gives the same bytes") {
            val trip = roundTrip(umlModel(diagram = sample(), name = "orders"))
            trip.second.xml shouldBe trip.first.xml
            trip.imported.warnings.shouldBeEmpty()
        }

        test("a model with packages, features, constraints, profiles and every association form: same bytes") {
            val trip = roundTrip(umlModel(diagram = rich(), name = "rich"))
            trip.second.xml shouldBe trip.first.xml
        }

        test("the ids of the first export are the ids of the second") {
            val trip = roundTrip(umlModel(diagram = rich(), name = "rich"))
            val ids = { xml: String -> Regex("xmi:id=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.toSet() }
            ids(trip.second.xml) shouldBe ids(trip.first.xml)
        }

        test("an imported model can be exported again by a fresh exporter") {
            val trip = roundTrip(umlModel(diagram = rich(), name = "rich"))
            OmgXmiExporter().export(trip.imported.model).xml shouldBe trip.first.xml
        }

        test("comments without, with one and with several anchors round-trip with the anchor order") {
            val diagram =
                KumlDiagram(
                    name = "notes",
                    elements =
                        listOf(
                            UmlClass(id = "A", name = "A"),
                            UmlClass(id = "B", name = "B"),
                            UmlComment(id = "n0", body = "free"),
                            UmlComment(id = "n1", body = "one"),
                            UmlCommentLink(id = "n1::link0", commentId = "n1", annotatedElementId = "A"),
                            UmlComment(id = "n2", body = "two"),
                            UmlCommentLink(id = "n2::link0", commentId = "n2", annotatedElementId = "B"),
                            UmlCommentLink(id = "n2::link1", commentId = "n2", annotatedElementId = "A"),
                        ),
                )
            val trip = roundTrip(umlModel(diagram = diagram, name = "notes"))
            trip.second.xml shouldBe trip.first.xml
            val links = (trip.imported.model.root as KumlDiagram).elements.filterIsInstance<UmlCommentLink>()
            links.filter { it.commentId == "n2" }.map { it.annotatedElementId } shouldBe listOf("B", "A")
            links.filter { it.commentId == "n1" }.map { it.annotatedElementId } shouldBe listOf("A")
            links.none { it.commentId == "n0" } shouldBe true
        }
    })
