package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityLinkActionChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** Wave D6: the four association actions, their JSON and `KUML-UML-E081` to `E083`, `W040` to `W042`. */
class ActivityLinkActionTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val natural = "UnlimitedNatural"
        val order = UmlClass(id = "Order", name = "Order")
        val customer = UmlClass(id = "Customer", name = "Customer")
        val places =
            UmlAssociation(
                id = "Places",
                name = "Places",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "Order", role = "order"),
                        UmlAssociationEnd(typeId = "Customer", role = "customer"),
                    ),
            )
        val activity = UmlActivity(id = "A", name = "A")

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
            type: String? = null,
            multiplicity: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type, multiplicity = multiplicity)

        fun link(
            id: String,
            kind: UmlActivityNodeKind,
            ends: List<UmlLinkEndData>,
            pins: List<UmlPin>,
            association: String? = "Places",
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            pins = pins,
            ownerActivityId = "A",
            associationName = association,
            linkEnds = ends,
        )

        fun create(
            id: String = "c",
            replaceAll: Boolean = false,
            insert: Boolean = false,
            orderType: String? = "Order",
        ) = link(
            id,
            UmlActivityNodeKind.CREATE_LINK,
            listOf(
                UmlLinkEndData(endName = "order", valuePinId = "$id.order", positionPinId = if (insert) "$id.order.insertAt" else null),
                UmlLinkEndData(endName = "customer", valuePinId = "$id.customer", isReplaceAll = replaceAll),
            ),
            listOfNotNull(
                pin(id, "order", UmlPinDirection.IN, orderType),
                if (insert) pin(id, "order.insertAt", UmlPinDirection.IN, natural) else null,
                pin(id, "customer", UmlPinDirection.IN, "Customer"),
            ),
        )

        fun read(id: String = "r") =
            link(
                id,
                UmlActivityNodeKind.READ_LINK,
                listOf(UmlLinkEndData(endName = "order", valuePinId = "$id.order"), UmlLinkEndData(endName = "customer")),
                listOf(pin(id, "order", UmlPinDirection.IN, "Order"), pin(id, "result", UmlPinDirection.OUT, "Customer")),
            )

        fun clear(
            id: String = "x",
            type: String? = "Customer",
        ) = link(id, UmlActivityNodeKind.CLEAR_ASSOCIATION, emptyList(), listOf(pin(id, "object", UmlPinDirection.IN, type)))

        fun codes(
            code: String,
            vararg elements: KumlElement,
            model: List<KumlElement> = listOf(order, customer, places),
        ) = ActivityParameterChecks.check(listOf(activity) + model + elements.toList()).filter { it.code == code }

        test("the ordinals of the existing kinds stay; the four new kinds are appended") {
            val entries = UmlActivityNodeKind.entries
            entries.indexOf(UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE) shouldBe entries.size - 8
            entries.dropLast(3).takeLast(4) shouldBe
                listOf(
                    UmlActivityNodeKind.READ_LINK,
                    UmlActivityNodeKind.CREATE_LINK,
                    UmlActivityNodeKind.DESTROY_LINK,
                    UmlActivityNodeKind.CLEAR_ASSOCIATION,
                )
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE.ordinal shouldBe UmlActivityNodeKind.CLEAR_VARIABLE.ordinal + 1
        }

        test("the predicates group the kinds; clear association is no link action") {
            UmlActivityNodeKind.entries.filter { it.isLinkAction } shouldBe
                listOf(UmlActivityNodeKind.READ_LINK, UmlActivityNodeKind.CREATE_LINK, UmlActivityNodeKind.DESTROY_LINK)
            UmlActivityNodeKind.entries.filter { it.isWriteLinkAction } shouldBe
                listOf(UmlActivityNodeKind.CREATE_LINK, UmlActivityNodeKind.DESTROY_LINK)
            UmlActivityNodeKind.entries.filter { it.isAssociationAction }.size shouldBe 4
            UmlActivityNodeKind.CLEAR_ASSOCIATION.isLinkAction shouldBe false
            UmlActivityNodeKind.ACTION.isAssociationAction shouldBe false
        }

        test("JSON round trip keeps the new fields; an old document without them loads") {
            val n = create(insert = true, replaceAll = true)
            val text = json.encodeToString(UmlActivityNode.serializer(), n)
            json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe n
            val plain =
                json.encodeToString(
                    UmlActivityNode.serializer(),
                    UmlActivityNode(id = "p", name = "p", kind = UmlActivityNodeKind.ACTION),
                )
            (plain.contains("associationName") || plain.contains("linkEnds")) shouldBe false
            val old = """{"id":"o","name":"o","kind":"ACTION"}"""
            json.decodeFromString(UmlActivityNode.serializer(), old).linkEnds shouldBe emptyList()
        }

        test("a well-formed action of each kind has no finding") {
            val n = listOf(create(), create(id = "d", insert = true, replaceAll = false), read(), clear())
            val findings = ActivityParameterChecks.check(listOf(activity, order, customer, places) + n)
            findings.filter { it.code.startsWith("KUML-UML-E08") || it.code.startsWith("KUML-UML-W04") } shouldBe emptyList()
        }

        test("associationLinkLabel is the single text source, shortened and never empty") {
            read().associationLinkLabel() shouldBe "Places::customer"
            clear().associationLinkLabel() shouldBe "Places"
            create(replaceAll = true).associationLinkLabel() shouldBe "Places {customer: replaceAll}"
            create().copy(associationName = null).associationLinkLabel() shouldBe "?"
            create().copy(associationName = "x".repeat(10_000)).associationLinkLabel().length shouldBe 120
            read().copy(linkEnds = emptyList()).associationLinkLabel() shouldBe "Places::?"
            UmlActivityNodeKind.entries.filter { it.isAssociationAction }.forEach {
                UmlActivityNode(id = "n", name = "", kind = it, associationName = "A").displayName(emptyMap()) shouldBe ""
            }
        }

        test("E081: association name, link data on other kinds, ends") {
            codes("KUML-UML-E081", create().copy(associationName = " ")).size shouldBe 1
            codes("KUML-UML-E081", create().copy(associationName = "y".repeat(201))).size shouldBe 1
            codes(
                "KUML-UML-E081",
                UmlActivityNode(id = "z", name = "z", kind = UmlActivityNodeKind.ACTION, associationName = "Places"),
            ).size shouldBe
                1
            codes(
                "KUML-UML-E081",
                UmlActivityNode(id = "z", name = "z", kind = UmlActivityNodeKind.ACTION, linkEnds = listOf(UmlLinkEndData(endName = "e"))),
            ).size shouldBe
                1
            codes("KUML-UML-E081", clear().copy(linkEnds = listOf(UmlLinkEndData(endName = "order")))).size shouldBe 1
            val nine = (1..9).map { UmlLinkEndData(endName = "e$it", valuePinId = "n.e$it") }
            codes("KUML-UML-E081", create().copy(linkEnds = nine), model = emptyList()).size shouldBe 1
            val dup =
                create().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "a", valuePinId = "c.order"),
                            UmlLinkEndData(endName = "a", valuePinId = "c.customer"),
                        ),
                )
            codes("KUML-UML-E081", dup, model = emptyList()).size shouldBe 1
            val blank =
                create().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = " ", valuePinId = "c.order"),
                            UmlLinkEndData(endName = "b", valuePinId = "c.customer"),
                        ),
                )
            codes("KUML-UML-E081", blank, model = emptyList()).size shouldBe 1
            val result =
                read().copy(
                    linkEnds = listOf(UmlLinkEndData(endName = "result", valuePinId = "r.order"), UmlLinkEndData(endName = "customer")),
                )
            codes("KUML-UML-E081", result, model = emptyList()).size shouldBe 1
            val position =
                read().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "r.order", positionPinId = "r.order"),
                            UmlLinkEndData(endName = "customer"),
                        ),
                )
            codes("KUML-UML-E081", position, model = emptyList()).size shouldBe 1
            val wrongFlag =
                read().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "r.order", isReplaceAll = true),
                            UmlLinkEndData(endName = "customer"),
                        ),
                )
            codes("KUML-UML-E081", wrongFlag, model = emptyList()).size shouldBe 1
            val destroyFlag = create().copy(linkEnds = create().linkEnds.map { it.copy(isDestroyDuplicates = true) })
            codes("KUML-UML-E081", destroyFlag, model = emptyList()).size shouldBe 2
        }

        test("E081 with a resolved association: unknown end, same end twice, wrong count") {
            codes(
                "KUML-UML-E081",
                create().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "c.order"),
                            UmlLinkEndData(endName = "nobody", valuePinId = "c.customer"),
                        ),
                ),
            ).size shouldBe
                1
            codes(
                "KUML-UML-E081",
                create().copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "order", valuePinId = "c.order"),
                            UmlLinkEndData(endName = "order", valuePinId = "c.customer"),
                        ),
                ),
            ).size shouldBe
                2
            codes(
                "KUML-UML-E081",
                create().copy(linkEnds = listOf(UmlLinkEndData(endName = "order", valuePinId = "c.order"))),
            ).size shouldBe
                1
        }

        test("an end without role is found by the name of its classifier; a self association is not found by name") {
            val noRoles =
                UmlAssociation(
                    id = "Owns",
                    name = "Owns",
                    ends = listOf(UmlAssociationEnd(typeId = "Order"), UmlAssociationEnd(typeId = "Customer")),
                )
            val n =
                link(
                    "o",
                    UmlActivityNodeKind.DESTROY_LINK,
                    listOf(
                        UmlLinkEndData(endName = "Order", valuePinId = "o.Order"),
                        UmlLinkEndData(endName = "Customer", valuePinId = "o.Customer"),
                    ),
                    listOf(pin("o", "Order", UmlPinDirection.IN, "Order"), pin("o", "Customer", UmlPinDirection.IN, "Customer")),
                    association = "Owns",
                )
            ActivityParameterChecks
                .check(
                    listOf(activity, order, customer, noRoles, n),
                ).filter { it.code.startsWith("KUML-UML-E08") } shouldBe
                emptyList()
            val self =
                UmlAssociation(
                    id = "Self",
                    name = "Self",
                    ends = listOf(UmlAssociationEnd(typeId = "Order"), UmlAssociationEnd(typeId = "Order")),
                )
            codes(
                "KUML-UML-E081",
                n.copy(
                    associationName = "Self",
                    linkEnds =
                        listOf(
                            UmlLinkEndData(endName = "Order", valuePinId = "o.Order"),
                            UmlLinkEndData(endName = "Customer", valuePinId = "o.Customer"),
                        ),
                ),
                model = listOf(order, customer, self),
            ).size shouldBe
                2
        }

        test("E082: pins") {
            codes("KUML-UML-E082", create().copy(pins = create().pins.take(1))).size shouldBe 1
            codes("KUML-UML-E082", create().copy(pins = create().pins + pin("c", "stray", UmlPinDirection.IN))).size shouldBe 1
            codes("KUML-UML-E082", create().copy(pins = create().pins + pin("c", "result", UmlPinDirection.OUT))).size shouldBe 1
            codes("KUML-UML-E082", create(orderType = "Customer")).size shouldBe 1
            codes("KUML-UML-E082", create().copy(pins = create().pins.map { it.copy(multiplicity = "0..*") })).size shouldBe 2
            codes("KUML-UML-E082", read().copy(pins = read().pins.dropLast(1))).size shouldBe 1
            codes("KUML-UML-E082", read().copy(linkEnds = read().linkEnds.take(1))).size shouldBe 1
            codes(
                "KUML-UML-E082",
                read().copy(pins = read().pins.dropLast(1) + pin("r", "result", UmlPinDirection.OUT, "Order")),
            ).size shouldBe
                1
            codes("KUML-UML-E082", clear(type = "Order")).size shouldBe 0
            codes("KUML-UML-E082", clear(type = "Item")).size shouldBe 1
            codes("KUML-UML-E082", clear().copy(pins = emptyList())).size shouldBe 1
            codes("KUML-UML-E082", clear().copy(pins = clear().pins + pin("x", "result", UmlPinDirection.OUT))).size shouldBe 1
            val many = create().copy(pins = (1..33).map { pin("c", "p$it", UmlPinDirection.IN) })
            codes("KUML-UML-E082", many).size shouldBe 1
        }

        test("E083: position pins") {
            codes("KUML-UML-E083", create(insert = true)).size shouldBe 0
            val wrongType =
                create(insert = true).copy(
                    pins =
                        create(insert = true).pins.map {
                            if (it.name.endsWith("insertAt")) it.copy(type = "Integer") else it
                        },
                )
            codes("KUML-UML-E083", wrongType).size shouldBe 1
            val missing = create(insert = true).copy(pins = create(insert = true).pins.filterNot { it.name.endsWith("insertAt") })
            codes("KUML-UML-E083", missing).size shouldBe 1
        }

        test("W040 to W042") {
            codes("KUML-UML-W040", create(), model = emptyList()).size shouldBe 1
            codes("KUML-UML-W040", create(), model = listOf(order, customer, places, places.copy(id = "Places2"))).size shouldBe 1
            codes("KUML-UML-W040", create()).size shouldBe 0
            val qualified =
                places.copy(
                    ends =
                        listOf(
                            places.ends[0].copy(qualifiers = listOf(UmlProperty(id = "q", name = "q", type = UmlTypeRef(name = "String")))),
                            places.ends[1],
                        ),
                )
            codes("KUML-UML-W041", create(), model = listOf(order, customer, qualified)).size shouldBe 1
            val both =
                create(
                    insert = true,
                    replaceAll = false,
                ).copy(
                    linkEnds =
                        listOf(
                            UmlLinkEndData(
                                endName = "order",
                                valuePinId = "c.order",
                                positionPinId = "c.order.insertAt",
                                isReplaceAll = true,
                            ),
                            UmlLinkEndData(endName = "customer", valuePinId = "c.customer"),
                        ),
                )
            codes("KUML-UML-W042", both).size shouldBe 1
        }

        test("a hostile name is shortened in the message; the number of findings is capped") {
            val hostile = create().copy(associationName = "z".repeat(10_000), id = "i".repeat(10_000))
            val messages = ActivityLinkActionChecks.check(listOf(hostile)).map { it.message }
            messages.isNotEmpty() shouldBe true
            messages.all { it.length < 400 } shouldBe true
            val many = (1..500).map { create(id = "n$it").copy(associationName = " ") }
            ActivityLinkActionChecks.check(many).size shouldBe 201
        }

        test("F2: a 1..1 multiplicity counts as exactly one on the link pins") {
            codes("KUML-UML-E082", create().copy(pins = create().pins.map { it.copy(multiplicity = "1..1") })) shouldBe emptyList()
            codes("KUML-UML-E082", create().copy(pins = create().pins.map { it.copy(multiplicity = " 1 .. 1 ") })) shouldBe emptyList()
            codes("KUML-UML-E082", create().copy(pins = create().pins.map { it.copy(multiplicity = "0..1") })).size shouldBe 2
        }
    })
