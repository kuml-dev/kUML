package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPinDirection
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D6: the link builders in both scopes, the pins and end data they create, and the `require` cases. */
class ActivityLinkActionDslTest :
    FunSpec({
        fun nodes(block: ActivityDiagramBuilder.() -> Unit) =
            activityDiagram(name = "S", block = block).elements.filterIsInstance<UmlActivityNode>()

        test("create link: one pin per end, position pin on request, flags on the end data, IDs refer to the pins") {
            val n =
                nodes {
                    createLink(association = "Places") {
                        end(endName = "order", type = "Order", insertAt = true)
                        end(endName = "customer", type = "Customer", replaceAll = true)
                    }
                }.single()
            n.kind shouldBe UmlActivityNodeKind.CREATE_LINK
            n.associationName shouldBe "Places"
            n.pins.map { it.name to it.direction } shouldBe
                listOf("order" to UmlPinDirection.IN, "order.insertAt" to UmlPinDirection.IN, "customer" to UmlPinDirection.IN)
            n.pins[1].type shouldBe "UnlimitedNatural"
            n.linkEnds shouldBe
                listOf(
                    UmlLinkEndData(endName = "order", valuePinId = "${n.id}.order", positionPinId = "${n.id}.order.insertAt"),
                    UmlLinkEndData(endName = "customer", valuePinId = "${n.id}.customer", isReplaceAll = true),
                )
            n.linkEnds.mapNotNull { it.valuePinId }.all { id -> n.pins.any { it.id == id } } shouldBe true
        }

        test("destroy link: destroyAt pin and destroyDuplicates flag") {
            val n =
                nodes {
                    destroyLink(association = "Places", name = "Cancel") {
                        end(endName = "order", destroyAt = true, destroyDuplicates = true)
                        end(endName = "customer")
                    }
                }.single()
            n.kind shouldBe UmlActivityNodeKind.DESTROY_LINK
            n.pins.map { it.name } shouldBe listOf("order", "order.destroyAt", "customer")
            n.linkEnds[0].isDestroyDuplicates shouldBe true
            n.linkEnds[0].positionPinId shouldBe "${n.id}.order.destroyAt"
        }

        test("read link: open end without input pin, output pin result typed with openType") {
            val n =
                nodes {
                    readLink(association = "Places", open = "customer", openType = "Customer") { end(endName = "order", type = "Order") }
                }.single()
            n.pins.map { it.name to it.direction } shouldBe listOf("order" to UmlPinDirection.IN, "result" to UmlPinDirection.OUT)
            n.pins[1].type shouldBe "Customer"
            n.linkEnds.map { it.endName to (it.valuePinId != null) } shouldBe listOf("order" to true, "customer" to false)
        }

        test("clear association: input pin object and no end data") {
            val n = nodes { clearAssociation(association = "Places", objectType = "Customer") }.single()
            n.kind shouldBe UmlActivityNodeKind.CLEAR_ASSOCIATION
            n.pins.map { it.name } shouldBe listOf("object")
            n.pins[0].type shouldBe "Customer"
            n.linkEnds shouldBe emptyList()
        }

        test("the builders work in an activity frame and keep their IDs") {
            val d =
                activityDiagram(name = "S") {
                    activity(name = "Frame") {
                        createLink(association = "Places") {
                            end(endName = "a")
                            end(endName = "b")
                        }
                        clearAssociation(association = "Places")
                    }
                }
            val ns = d.elements.filterIsInstance<UmlActivityNode>()
            ns.map { it.kind } shouldBe listOf(UmlActivityNodeKind.CREATE_LINK, UmlActivityNodeKind.CLEAR_ASSOCIATION)
            ns[0].ownerActivityId shouldBe ns[1].ownerActivityId
            ns[0].linkEnds[0].valuePinId shouldBe "${ns[0].id}.a"
        }

        test("require: names, duplicates, limits and pin collisions") {
            shouldThrow<IllegalArgumentException> { nodes { clearAssociation(association = " ") } }
            shouldThrow<IllegalArgumentException> { nodes { clearAssociation(association = "x".repeat(201)) } }
            shouldThrow<IllegalArgumentException> {
                nodes {
                    createLink(association = "A") {
                        end(endName = "a")
                        end(endName = "a")
                    }
                }
            }
            shouldThrow<IllegalArgumentException> { nodes { createLink(association = "A") { end(endName = " ") } } }
            shouldThrow<IllegalArgumentException> {
                nodes { createLink(association = "A") { (1..9).forEach { end(endName = "e$it") } } }
            }
            shouldThrow<IllegalArgumentException> {
                nodes { readLink(association = "A", open = "x") { end(endName = "result") } }
            }
            shouldThrow<IllegalArgumentException> { nodes { readLink(association = "A", open = "x") { end(endName = "x") } } }
            shouldThrow<IllegalArgumentException> { nodes { readLink(association = "A", open = " ") } }
            shouldThrow<IllegalArgumentException> {
                nodes {
                    readLink(
                        association = "A",
                        open = "x",
                    ) { end(endName = "y", insertAt = true) }
                }
            }
            shouldThrow<IllegalArgumentException> {
                nodes {
                    createLink(
                        association = "A",
                    ) { end(endName = "a", destroyDuplicates = true) }
                }
            }
            shouldThrow<IllegalArgumentException> { nodes { destroyLink(association = "A") { end(endName = "a", replaceAll = true) } } }
            shouldThrow<IllegalArgumentException> {
                nodes {
                    createLink(association = "A") {
                        end(endName = "a", insertAt = true)
                        end(endName = "a.insertAt")
                    }
                }
            }
        }

        test("eight ends are the upper bound and are accepted") {
            val n = nodes { createLink(association = "N") { (1..8).forEach { end(endName = "e$it", insertAt = it <= 4) } } }.single()
            n.linkEnds.size shouldBe 8
            n.pins.size shouldBe 12
        }
    })
