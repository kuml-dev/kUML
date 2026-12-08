package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.objectDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.ObjectDiagramConfig
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

class ObjectDiagramBuilderTest :
    FunSpec(body = {

        // A tiny class diagram used as the classifier source for the tests.
        // We build it once and reach into its `elements` for the UmlClass refs.
        fun buildClasses(): Pair<UmlClass, UmlClass> {
            val classes =
                classDiagram(name = "fixture") {
                    classOf(name = "Customer") {
                        attribute(name = "id", type = "UUID")
                        attribute(name = "name", type = "String")
                    }
                    classOf(name = "Order") {
                        attribute(name = "id", type = "UUID")
                        attribute(name = "amount", type = "BigDecimal")
                    }
                }
            val customer = classes.elements.first { it is UmlClass && it.name == "Customer" } as UmlClass
            val order = classes.elements.first { it is UmlClass && it.name == "Order" } as UmlClass
            return customer to order
        }

        test("objectDiagram builds a diagram of type OBJECT with default config") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "Empty snapshot") {
                    instanceOf(classifier = customer, name = "alice")
                }
            diagram.type shouldBe DiagramType.OBJECT
            diagram.name shouldBe "Empty snapshot"
            diagram.config.shouldBeInstanceOf<ObjectDiagramConfig>()
        }

        test("instanceOf records classifier id, name, and slots") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = customer, name = "alice") {
                        slot(feature = "id", value = literal("c0ffee"))
                        slot(feature = "name", value = literal("\"Alice\""))
                    }
                }
            val alice = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            alice.name shouldBe "alice"
            alice.classifierIds shouldBe listOf(customer.id)
            alice.slots shouldHaveSize 2
            alice.slots[0].featureName shouldBe "id"
            val v0 = alice.slots[0].values.single()
            v0.shouldBeInstanceOf<UmlInstanceValue.Literal>()
            v0.text shouldBe "c0ffee"
        }

        test("slot defining-feature id is resolved against the classifier") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = customer, name = "alice") {
                        slot(feature = "name", value = literal("Alice"))
                    }
                }
            val alice = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            val nameAttr = customer.attributes.first { it.name == "name" }
            alice.slots[0].definingFeatureId shouldBe nameAttr.id
        }

        test("unknown slot feature name falls back to empty defining-feature id") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = customer) {
                        slot(feature = "ghostField", value = literal("?"))
                    }
                }
            val instance = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            instance.slots[0].definingFeatureId shouldBe ""
            instance.slots[0].featureName shouldBe "ghostField"
        }

        test("link captures source, target and roles") {
            val (customer, order) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    val alice = instanceOf(classifier = customer, name = "alice")
                    val ord = instanceOf(classifier = order, name = "order42")
                    link(from = alice, to = ord, sourceRole = "buyer", targetRole = "purchase")
                }
            val link = diagram.elements.filterIsInstance<UmlLink>().single()
            val instances = diagram.elements.filterIsInstance<UmlInstanceSpecification>()
            link.sourceInstanceId shouldBe instances[0].id
            link.targetInstanceId shouldBe instances[1].id
            link.sourceRoleName shouldBe "buyer"
            link.targetRoleName shouldBe "purchase"
        }

        test("ref helper produces an instance-reference slot value") {
            val (customer, order) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    val alice = instanceOf(classifier = customer, name = "alice")
                    instanceOf(classifier = order, name = "order42") {
                        slot(feature = "customer", value = ref(alice))
                    }
                }
            val ord =
                diagram.elements
                    .filterIsInstance<UmlInstanceSpecification>()
                    .first { it.name == "order42" }
            val refValue = ord.slots[0].values.single()
            refValue.shouldBeInstanceOf<UmlInstanceValue.InstanceRef>()
            refValue.instanceId shouldBe
                diagram.elements
                    .filterIsInstance<UmlInstanceSpecification>()
                    .first { it.name == "alice" }
                    .id
        }

        test("rejects UmlClass at the object-diagram top level") {
            val (customer, _) = buildClasses()
            shouldThrow<IllegalArgumentException> {
                objectDiagram(name = "snap") {
                    addNamedElement(customer)
                }
            }
        }

        test("anonymous instances get a generated id and an empty name") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = customer)
                    instanceOf(classifier = customer)
                }
            val instances = diagram.elements.filterIsInstance<UmlInstanceSpecification>()
            instances shouldHaveSize 2
            instances[0].name shouldBe ""
            instances[1].name shouldBe ""
            (instances[0].id == instances[1].id) shouldBe false
        }

        test("display options propagate to ObjectDiagramConfig") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    showClassifierType = false
                    showSlotCompartment = true
                    showNullSlots = false
                    instanceOf(classifier = customer, name = "x")
                }
            val cfg = diagram.config as ObjectDiagramConfig
            cfg.showClassifierType shouldBe false
            cfg.showSlotCompartment shouldBe true
            cfg.showNullSlots shouldBe false
        }

        test("value records a literal, a reference or an explicit null; without value the field is null") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    val a = instanceOf(classifier = customer, name = "a") { value(literal("42")) }
                    instanceOf(classifier = customer, name = "b") { value(ref(a)) }
                    instanceOf(classifier = customer, name = "c") { value(nullValue) }
                    instanceOf(classifier = customer, name = "d")
                }
            val instances = diagram.elements.filterIsInstance<UmlInstanceSpecification>()
            instances.map { it.specification } shouldBe
                listOf(UmlInstanceValue.Literal("42"), UmlInstanceValue.InstanceRef(instances[0].id), UmlInstanceValue.Null, null)
        }

        test("a second value is rejected, also for an anonymous instance") {
            val (customer, _) = buildClasses()
            for (instanceName in listOf("a", "")) {
                val error =
                    shouldThrow<IllegalStateException> {
                        objectDiagram(name = "snap") {
                            instanceOf(classifier = customer, name = instanceName) {
                                value(literal("1"))
                                value(literal("2"))
                            }
                        }
                    }
                error.message shouldBe "value(...) already set for instance '$instanceName'"
            }
        }

        test("value and slots can be combined") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = customer, name = "a") {
                        value(literal("v"))
                        slot(feature = "name", value = literal("n"))
                    }
                }
            val a = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            a.specification shouldBe UmlInstanceValue.Literal("v")
            a.slots shouldHaveSize 1
        }

        test("link navigability defaults to false; opposite and self links have their own ids") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "snap") {
                    val a = instanceOf(classifier = customer, name = "a")
                    val b = instanceOf(classifier = customer, name = "b")
                    link(from = a, to = b)
                    link(from = b, to = a, navigable = true)
                    link(from = a, to = a, navigable = true)
                }
            val links = diagram.elements.filterIsInstance<UmlLink>()
            links.map { it.navigable } shouldBe listOf(false, true, true)
            links.map { it.id }.toSet() shouldHaveSize 3
            links[2].sourceInstanceId shouldBe links[2].targetInstanceId
        }

        test("classifier declares a class that is not part of the diagram") {
            var declared: UmlClass? = null
            val withDeclaration =
                objectDiagram(name = "snap") {
                    val item = classifier(name = "Item") { attribute(name = "price", type = "String") }
                    declared = item
                    instanceOf(classifier = item, name = "a") { slot(feature = "price", value = literal("1")) }
                }
            val item = declared!!
            withDeclaration.elements.filterIsInstance<UmlClass>().shouldBeEmpty()
            val instance = withDeclaration.elements.filterIsInstance<UmlInstanceSpecification>().single()
            instance.slots.single().definingFeatureId shouldBe item.attributes.single().id

            val plain = UmlClass(id = item.id, name = item.name, attributes = item.attributes)
            val withValue =
                objectDiagram(name = "snap") {
                    instanceOf(classifier = plain, name = "a") { slot(feature = "price", value = literal("1")) }
                }
            withDeclaration shouldBe withValue
        }

        test("classifier rejects extends") {
            shouldThrow<IllegalArgumentException> {
                objectDiagram(name = "snap") {
                    val base = classifier(name = "Base")
                    classifier(name = "Sub") { extends(general = base) }
                }
            }.message!! shouldContain "extends"
        }

        // UML-0033: slot types derived from the defining attribute.
        fun slotsOf(block: ObjectDiagramBuilder.() -> UmlClass): List<dev.kuml.uml.UmlSlot> {
            val diagram = objectDiagram(name = "t") { block() }
            return diagram.elements
                .filterIsInstance<UmlInstanceSpecification>()
                .single()
                .slots
        }

        test("UML-0033: slot type comes from the matching attribute") {
            val slots =
                slotsOf {
                    val c = classifier(name = "C") { attribute(name = "n", type = "Integer") }
                    instanceOf(classifier = c, name = "o") { slot(feature = "n", value = literal(1)) }
                    c
                }
            slots.single().featureType shouldBe "Integer"
        }

        test("UML-0033: no matching attribute gives no type") {
            val slots =
                slotsOf {
                    val c = classifier(name = "C")
                    instanceOf(classifier = c, name = "o") { slot(feature = "n", value = literal(1)) }
                    c
                }
            slots.single().featureType shouldBe null
        }

        test("UML-0033: the name-with-type workaround is not typed twice") {
            val slots =
                slotsOf {
                    val c = classifier(name = "C") { attribute(name = "n", type = "Integer") }
                    instanceOf(classifier = c, name = "o") { slot(feature = "n: Integer", value = literal(1)) }
                    c
                }
            slots.single().featureType shouldBe null
        }

        test("UML-0033: a blank type name gives no type") {
            val slots =
                slotsOf {
                    val c = classifier(name = "C") { attribute(name = "n", type = " ") }
                    instanceOf(classifier = c, name = "o") { slot(feature = "n", value = literal(1)) }
                    c
                }
            slots.single().featureType shouldBe null
        }

        test("UML-0033: a qualified type name is kept verbatim") {
            val slots =
                slotsOf {
                    val c = classifier(name = "C") { attribute(name = "n", type = "domain::Order") }
                    instanceOf(classifier = c, name = "o") { slot(feature = "n", value = literal(1)) }
                    c
                }
            slots.single().featureType shouldBe "domain::Order"
        }

        test("UML-0033: inherited attributes are not resolved") {
            val slots =
                slotsOf {
                    val base = classifier(name = "Base") { attribute(name = "n", type = "Integer") }
                    val c = classifier(name = "Sub")
                    instanceOf(classifier = c, name = "o") { slot(feature = "n", value = literal(1)) }
                    base
                }
            slots.single().featureType shouldBe null
        }

        test("UML-0033: the UmlProperty overload takes the type from the property") {
            val diagram =
                objectDiagram(name = "t") {
                    val c = classifier(name = "C") { attribute(name = "n", type = "Integer") }
                    instanceOf(classifier = c, name = "o") { slot(feature = c.attributes.single(), value = literal(1)) }
                }
            diagram.elements
                .filterIsInstance<UmlInstanceSpecification>()
                .single()
                .slots
                .single()
                .featureType shouldBe "Integer"
        }

        test("UML-0033: showSlotTypes reaches the config") {
            (objectDiagram(name = "t") { showSlotTypes = false }.config as ObjectDiagramConfig).showSlotTypes shouldBe false
            (objectDiagram(name = "t") {}.config as ObjectDiagramConfig).showSlotTypes shouldBe true
        }

        test("UML-0054 an instance of two classifiers lists both and slots look up all classifiers") {
            val (customer, order) = buildClasses()
            val diagram =
                objectDiagram(name = "multi") {
                    instanceOf(classifiers = listOf(customer, order), name = "bob") {
                        slot(feature = "name", value = literal("Bob"))
                        slot(feature = "amount", value = literal("1"))
                    }
                }
            val bob = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            bob.classifierIds shouldBe listOf(customer.id, order.id)
            bob.classifierNames shouldBe listOf("Customer", "Order")
            bob.slots.map { it.featureType } shouldBe listOf("String", "BigDecimal")
        }

        test("UML-0054 repeated slot calls for one feature are merged into one slot in call order") {
            val (customer, _) = buildClasses()
            val diagram =
                objectDiagram(name = "merge") {
                    instanceOf(classifier = customer, name = "bob") {
                        slot(feature = "name", value = literal("a"))
                        slot(feature = "name", values = listOf(literal("b"), literal("c")))
                    }
                }
            val slot =
                diagram.elements
                    .filterIsInstance<UmlInstanceSpecification>()
                    .single()
                    .slots
                    .single()
            slot.values shouldBe listOf(literal("a"), literal("b"), literal("c"))
        }

        test("UML-0054 an instance without classifier is allowed") {
            val diagram = objectDiagram(name = "none") { instanceOf(classifiers = emptyList(), name = "x") }
            val x = diagram.elements.filterIsInstance<UmlInstanceSpecification>().single()
            x.classifierIds shouldBe emptyList()
        }
    })
