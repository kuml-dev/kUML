package dev.kuml.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.constraint.UmlReferenceChecks
import dev.kuml.uml.constraint.Wave23Checks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML conformance wave 23: metamodel fields, JSON form and migration of the small findings. */
class UmlWave23Test :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun diagram(vararg elements: dev.kuml.core.model.KumlElement) =
            KumlDiagram(name = "D", type = DiagramType.CLASS, elements = elements.toList())

        test(name = "UML-0056: a generalization set inside a package round-trips and is found by setsOf") {
            val set = UmlGeneralizationSet(id = "s", name = "kind", isCovering = true, generalizationIds = listOf("g"))
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(UmlClass(id = "A", name = "A"), set))
            val before = diagram(pkg)
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
            GeneralizationSets.setsOf(before.elements) shouldBe listOf(set)
        }

        test(name = "UML-0056: new set fields are not written at their defaults, old JSON is byte-identical") {
            val text = json.encodeToString(diagram(UmlGeneralizationSet(id = "s", name = "n")))
            text shouldNotContain "visibility"
            text shouldNotContain "stereotypes"
            json.encodeToString(json.decodeFromString<KumlDiagram>(text)) shouldBe text
        }

        test(name = "UML-0056: visibility and stereotypes of a set round-trip") {
            val set = UmlGeneralizationSet(id = "s", visibility = Visibility.PRIVATE, stereotypes = listOf("x"))
            val before = diagram(set)
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
        }

        test(name = "UML-0054: JSON in the old single-classifier format loads as lists, the new format round-trips byte-identically") {
            val oldFormat =
                """{"name":"D","type":"OBJECT","elements":[{"@type":"dev.kuml.uml.UmlInstanceSpecification","id":"bob","name":"bob",""" +
                    """"classifierId":"Person","classifierName":"Person","slots":[{"definingFeatureId":"","featureName":"age",""" +
                    """"value":{"@type":"dev.kuml.uml.UmlInstanceValue.Literal","text":"3"}}]}]}"""
            val loaded = json.decodeFromString<KumlDiagram>(oldFormat)
            val expected =
                UmlInstanceSpecification(
                    id = "bob",
                    name = "bob",
                    classifierIds = listOf("Person"),
                    classifierNames = listOf("Person"),
                    slots = listOf(UmlSlot(definingFeatureId = "", featureName = "age", values = listOf(UmlInstanceValue.Literal("3")))),
                )
            loaded.elements shouldBe listOf(expected)
            val written = json.encodeToString(loaded)
            written shouldNotContain "classifierId\""
            json.encodeToString(json.decodeFromString<KumlDiagram>(written)) shouldBe written
        }

        test(name = "UML-0054: an instance with two classifiers and a multi-valued slot round-trips") {
            val instance =
                UmlInstanceSpecification(
                    id = "bob",
                    name = "bob",
                    classifierIds = listOf("Person", "Employee"),
                    classifierNames = listOf("Person", "Employee"),
                    slots =
                        listOf(
                            UmlSlot(
                                definingFeatureId = "",
                                featureName = "phone",
                                values = listOf(UmlInstanceValue.Literal("1"), UmlInstanceValue.Literal("2")),
                            ),
                        ),
                )
            val before = KumlDiagram(name = "D", type = DiagramType.OBJECT, elements = listOf(instance))
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
            instance.headerText shouldBe "bob : Person, Employee"
            UmlInstanceValueFormat.slotText(slot = instance.slots.single(), instancesById = mapOf("bob" to instance)) shouldBe
                "phone = 1, 2"
        }

        test(name = "UML-0054: header text without classifier is the bare name, anonymous keeps the colon") {
            UmlInstanceSpecification(id = "a", name = "bob").headerText shouldBe "bob"
            UmlInstanceSpecification(id = "a", name = "", classifierIds = listOf("U"), classifierNames = listOf("User")).headerText shouldBe
                ": User"
        }

        test(name = "UML-0054: two slots for one feature give KUML-UML-W008") {
            val instance =
                UmlInstanceSpecification(
                    id = "bob",
                    name = "bob",
                    slots =
                        listOf(
                            UmlSlot(definingFeatureId = "", featureName = "phone", values = listOf(UmlInstanceValue.Literal("1"))),
                            UmlSlot(definingFeatureId = "", featureName = "phone", values = listOf(UmlInstanceValue.Literal("2"))),
                        ),
                )
            UmlReferenceChecks.repeatedSlots(listOf(instance)).single().code shouldBe "KUML-UML-W008"
        }

        test(name = "UML-0053: association checks - too few ends E008, owned end on n-ary E009, n-ary not drawn W009") {
            val a = UmlAssociationEnd(typeId = "A")
            val b = UmlAssociationEnd(typeId = "B")
            val c = UmlAssociationEnd(typeId = "C")
            Wave23Checks.check(listOf(UmlAssociation(id = "x", ends = listOf(a)))).map { it.code } shouldBe listOf("KUML-UML-E008")
            Wave23Checks.check(listOf(UmlAssociation(id = "x", ends = listOf(a, b)))) shouldBe emptyList()
            Wave23Checks.check(listOf(UmlAssociation(id = "x", ends = listOf(a, b, c)))).map { it.code } shouldBe listOf("KUML-UML-W009")
            Wave23Checks
                .check(listOf(UmlAssociation(id = "x", ends = listOf(a.copy(ownedByClassifier = true), b, c))))
                .map { it.code } shouldBe listOf("KUML-UML-E009", "KUML-UML-W009")
        }

        test(name = "UML-0042: template parameter constraints - E010 for a missing classifier, JSON stays byte-identical by default") {
            val shape = UmlClass(id = "Shape", name = "Shape")
            val box =
                UmlClass(
                    id = "Box",
                    name = "Box",
                    templateParameters =
                        listOf(
                            UmlTemplateParameter(
                                name = "T",
                                constrainingClassifierIds = listOf("Shape", "Ghost"),
                                allowSubstitutable = false,
                            ),
                        ),
                )
            val findings = Wave23Checks.check(listOf(shape, box))
            findings.map { it.code } shouldBe listOf("KUML-UML-E010")
            findings.single().message shouldContain "Ghost"
            val before = diagram(box)
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
            json.encodeToString(UmlTemplateParameter(name = "T")) shouldNotContain "allowSubstitutable"
        }

        test(name = "UML-0053: a ternary association round-trips through JSON") {
            val ternary = UmlAssociation(id = "t", name = "Enrolment", ends = listOf("S", "C", "T").map { UmlAssociationEnd(typeId = it) })
            val before = diagram(ternary)
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
        }

        test(name = "UML-0044: redefinition checks - unresolved E011, self E012, not inherited W010, valid chain clean") {
            fun op(
                id: String,
                redefines: List<String> = emptyList(),
            ) = UmlOperation(id = id, name = id.substringAfter('.'), redefinedOperationIds = redefines)
            val base = UmlClass(id = "Base", name = "Base", operations = listOf(op("Base.run")))
            val sub = UmlClass(id = "Sub", name = "Sub", operations = listOf(op("Sub.run", listOf("Base.run"))))
            val gen = UmlGeneralization(id = "g", specificId = "Sub", generalId = "Base")
            Wave23Checks.redefinitionFindings(listOf(base, sub, gen)) shouldBe emptyList()
            Wave23Checks.redefinitionFindings(listOf(base, sub)).map { it.code } shouldBe listOf("KUML-UML-W010")
            val ghost = sub.copy(operations = listOf(op("Sub.run", listOf("Ghost.run"))), redefinedClassifierIds = listOf("Sub", "Nope"))
            Wave23Checks.redefinitionFindings(listOf(base, ghost, gen)).map { it.code } shouldBe
                listOf("KUML-UML-E012", "KUML-UML-E011", "KUML-UML-E011")
            val property = UmlProperty(id = "Sub.x", name = "x", type = UmlTypeRef(name = "Int"), redefinedPropertyId = "Base.x")
            Wave23Checks.redefinitionFindings(listOf(base, sub.copy(attributes = listOf(property)), gen)).map { it.code } shouldBe
                listOf("KUML-UML-E011")
        }

        test(name = "UML-0044: redefinition fields stay out of the JSON by default") {
            val plain = json.encodeToString(UmlClass(id = "A", name = "A"))
            plain shouldNotContain "redefined"
            json.encodeToString(UmlOperation(id = "A.f", name = "f")) shouldNotContain "redefined"
            val withRef = UmlClass(id = "A", name = "A", redefinedClassifierIds = listOf("B"))
            json.decodeFromString<UmlClass>(json.encodeToString(withRef)) shouldBe withRef
        }
    })
