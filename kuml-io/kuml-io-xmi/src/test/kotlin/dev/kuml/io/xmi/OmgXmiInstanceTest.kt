package dev.kuml.io.xmi

import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTypeRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.w3c.dom.Element

private fun person() =
    UmlClass(
        id = "Person",
        name = "Person",
        attributes =
            listOf(
                UmlProperty(id = "Person::name", name = "name", type = UmlTypeRef(name = "String")),
                UmlProperty(id = "Person::age", name = "age", type = UmlTypeRef(name = "Integer")),
                UmlProperty(id = "Person::ok", name = "ok", type = UmlTypeRef(name = "Boolean")),
            ),
    )

private fun inst(
    id: String,
    slots: List<UmlSlot> = emptyList(),
    classifier: String? = "Person",
    spec: UmlInstanceValue? = null,
    name: String = id,
) = UmlInstanceSpecification(
    id = id,
    name = name,
    classifierIds = listOfNotNull(classifier),
    classifierNames = listOfNotNull(classifier),
    slots = slots,
    specification = spec,
)

private fun lit(text: String) = UmlInstanceValue.Literal(text)

private fun knows() =
    UmlAssociation(
        id = "knows",
        name = "knows",
        ends = listOf(UmlAssociationEnd(typeId = "Person", role = "a"), UmlAssociationEnd(typeId = "Person", role = "b")),
    )

private fun Element.slots() = childElements("slot")

class OmgXmiInstanceTest :
    FunSpec({
        test("instance with classifier, typed slots, null and multi-valued slot") {
            val result =
                export(
                    person(),
                    inst(
                        id = "p1",
                        slots =
                            listOf(
                                UmlSlot(
                                    definingFeatureId = "Person::name",
                                    featureName = "name",
                                    values = listOf(lit("\"Ann\"")),
                                    featureType = "String",
                                ),
                                UmlSlot(
                                    definingFeatureId = "Person::age",
                                    featureName = "age",
                                    values = listOf(lit("42")),
                                    featureType = "Integer",
                                ),
                                UmlSlot(
                                    definingFeatureId = "Person::ok",
                                    featureName = "ok",
                                    values = listOf(lit("true")),
                                    featureType = "Boolean",
                                ),
                                UmlSlot(
                                    definingFeatureId = "",
                                    featureName = "name",
                                    values = listOf(UmlInstanceValue.Null, lit("x")),
                                    featureType = "String",
                                ),
                            ),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val p1 = doc.byName(xmiType = "uml:InstanceSpecification", name = "p1")
            p1.child("classifier").idref() shouldBe doc.byName(xmiType = "uml:Class", name = "Person").xmiId()
            val slots = p1.slots()
            slots.size shouldBe 4
            slots[0].child("definingFeature").idref() shouldBe doc.byName(xmiType = "uml:Property", name = "name").xmiId()
            slots[0].child("value").xmiType() shouldBe "uml:LiteralString"
            slots[1].child("value").xmiType() shouldBe "uml:LiteralInteger"
            slots[1].child("value").getAttribute("value") shouldBe "42"
            slots[2].child("value").xmiType() shouldBe "uml:LiteralBoolean"
            // Found by feature name in the classifier.
            slots[3].child("definingFeature").idref() shouldBe doc.byName(xmiType = "uml:Property", name = "name").xmiId()
            slots[3].childElements("value").map { it.xmiType() } shouldBe listOf("uml:LiteralNull", "uml:LiteralString")
        }

        test("instance ref, also forward, and specification in metamodel order") {
            val result =
                export(
                    person(),
                    inst(
                        id = "a",
                        slots =
                            listOf(
                                UmlSlot(
                                    definingFeatureId = "Person::name",
                                    featureName = "name",
                                    values = listOf(UmlInstanceValue.InstanceRef("b")),
                                    featureType = "String",
                                ),
                            ),
                        spec = lit("\"s\""),
                    ),
                    inst(id = "b"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val a = doc.byName(xmiType = "uml:InstanceSpecification", name = "a")
            val value = a.slots().single().child("value")
            value.xmiType() shouldBe "uml:InstanceValue"
            value.child("instance").idref() shouldBe doc.byName(xmiType = "uml:InstanceSpecification", name = "b").xmiId()
            a.childElements().map { it.tagName } shouldBe listOf("classifier", "slot", "specification")
            a.child("specification").xmiType() shouldBe "uml:LiteralString"
        }

        test("several classifiers, none without warning") {
            val other = UmlClass(id = "Other", name = "Other")
            val multi =
                UmlInstanceSpecification(
                    id = "m",
                    name = "m",
                    classifierIds = listOf("Person", "Other"),
                    classifierNames = listOf("Person", "Other"),
                )
            val result = export(person(), other, multi, inst(id = "none", classifier = null))
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:InstanceSpecification", name = "m").childElements("classifier").size shouldBe 2
            doc.byName(xmiType = "uml:InstanceSpecification", name = "none").childElements("classifier").size shouldBe 0
            result.warnings.filter { it.contains("none") }.size shouldBe 0
        }

        test("link becomes an instance of the association with one slot per end") {
            val result =
                export(
                    person(),
                    knows(),
                    inst(id = "x"),
                    inst(id = "y"),
                    UmlLink(id = "l", associationId = "knows", sourceInstanceId = "x", targetInstanceId = "y"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val link = doc.ofType("uml:InstanceSpecification").single { it.getAttribute("name").isEmpty() }
            link.child("classifier").idref() shouldBe doc.ofType("uml:Association").single().xmiId()
            val slots = link.slots()
            slots.size shouldBe 2
            val ends = slots.map { it.child("definingFeature").idref() }
            (ends[0] != ends[1]) shouldBe true
            slots.map { it.child("value").child("instance").idref() } shouldBe
                listOf("x", "y").map { doc.byName(xmiType = "uml:InstanceSpecification", name = it).xmiId() }
        }

        test("link of an association class") {
            val ac =
                UmlAssociationClass(
                    id = "AC",
                    name = "AC",
                    ends = listOf(UmlAssociationEnd(typeId = "Person"), UmlAssociationEnd(typeId = "Person")),
                )
            val result =
                export(
                    person(),
                    ac,
                    inst(id = "x"),
                    inst(id = "y"),
                    UmlLink(id = "l", associationId = "AC", sourceInstanceId = "x", targetInstanceId = "y"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val link = doc.ofType("uml:InstanceSpecification").single { it.getAttribute("name").isEmpty() }
            link.child("classifier").idref() shouldBe doc.byName(xmiType = "uml:AssociationClass", name = "AC").xmiId()
        }

        test("link role names and navigability are named in a warning") {
            val result =
                export(
                    person(),
                    knows(),
                    inst(id = "x"),
                    inst(id = "y"),
                    UmlLink(
                        id = "l",
                        associationId = "knows",
                        sourceInstanceId = "x",
                        targetInstanceId = "y",
                        sourceRoleName = "r",
                        navigable = true,
                    ),
                )
            result.warnings.any { it.contains("role names and navigability") } shouldBe true
        }

        test("classifier not exported: it is reconstructed from the instances, with a note and a warning") {
            val result =
                export(
                    inst(
                        id = "x",
                        slots =
                            listOf(
                                UmlSlot(
                                    definingFeatureId = "Person::name",
                                    featureName = "name",
                                    values = listOf(lit("1")),
                                    featureType = "String",
                                ),
                            ),
                    ),
                    inst(id = "y"),
                    UmlLink(id = "l", associationId = "knows", sourceInstanceId = "x", targetInstanceId = "y"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:InstanceSpecification").size shouldBe 3
            doc.ofType("uml:Class").size shouldBe 1
            doc.ofType("uml:Slot").size shouldBe 3
            result.warnings.any { it.contains("classifier 'Person' is not declared in the diagram; reconstructed") } shouldBe true
            result.warnings.any { it.contains("is not exported; written without it") } shouldBe false
            result.warnings.any { it.contains("association of link 'l' is not declared; reconstructed") } shouldBe true
        }

        test("an instance without any classifier keeps the old warnings for its link") {
            val result =
                export(
                    inst(id = "x", classifier = null),
                    inst(id = "y", classifier = null),
                    UmlLink(id = "l", associationId = "knows", sourceInstanceId = "x", targetInstanceId = "y"),
                )
            assertWellFormed(parse(result.xml))
            result.warnings.any { it.contains("link 'l' was left out: its association is not exported") } shouldBe true
            result.warnings.none { it.contains("reconstructed") } shouldBe true
        }

        test("slot without defining attribute and unknown instance reference") {
            val result =
                export(
                    person(),
                    inst(
                        id = "x",
                        slots =
                            listOf(
                                UmlSlot(definingFeatureId = "", featureName = "ghost", values = listOf(lit("1"))),
                                UmlSlot(
                                    definingFeatureId = "Person::name",
                                    featureName = "name",
                                    values = listOf(UmlInstanceValue.InstanceRef("nope")),
                                    featureType = "String",
                                ),
                            ),
                    ),
                    UmlLink(id = "l", associationId = "knows", sourceInstanceId = "x", targetInstanceId = "nope"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:Slot").size shouldBe 0
            result.warnings.any { it.contains("unknown instance 'nope'") } shouldBe true
            result.warnings.any { it.contains("an end is not an exported instance") } shouldBe true
        }

        test("escaping, sanitizing and duplicate ids") {
            val result =
                export(
                    person(),
                    inst(
                        id = "a<&>",
                        slots =
                            listOf(
                                UmlSlot(
                                    definingFeatureId = "Person::name",
                                    featureName = "name",
                                    values = listOf(lit("<>&\"]]> \u0000\u001B")),
                                    featureType = "String",
                                ),
                            ),
                        name = "n<&>\"",
                    ),
                    inst(id = "dup", name = "one"),
                    inst(id = "dup", name = "two"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            result.xml shouldNotContainChars listOf("\u0000", "\u001B")
            doc
                .byName(xmiType = "uml:InstanceSpecification", name = "n<&>\"")
                .slots()
                .single()
                .child("value")
                .getAttribute("value") shouldContain "<>&\"]]>"
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
            result.warnings.any { it.contains("duplicate id 'dup'") } shouldBe true
        }

        test("deployment kind and stereotypes are named, the instance is written") {
            val node =
                inst(id = "srv", classifier = null).copy(
                    deploymentKind = UmlDeploymentInstanceKind.NODE,
                    stereotypes = listOf("device"),
                )
            val result = export(node)
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:InstanceSpecification").size shouldBe 1
            result.warnings.any { it.contains("deployment kind and deployed instances not written") } shouldBe true
            result.warnings.any { it.contains("stereotypes not written") } shouldBe true
        }

        test("instance in a package is a packaged element of it") {
            val result =
                export(
                    UmlPackage(id = "pk", name = "pk", members = listOf(person(), inst(id = "p"))),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val pkg = doc.byName(xmiType = "uml:Package", name = "pk")
            pkg.childElements("packagedElement").map { it.xmiType() } shouldContain "uml:InstanceSpecification"
        }

        test("object diagram without classifier classes is exported; links alone are not") {
            val result = export(inst(id = "x"), inst(id = "y"))
            assertWellFormed(parse(result.xml))
            val failure =
                shouldThrow<OmgXmiUnsupportedModelException> {
                    export(UmlLink(id = "l", associationId = "a", sourceInstanceId = "x", targetInstanceId = "y"))
                }
            failure.message shouldContain "UmlLink"
            result.warnings.none { it.contains("UmlStateMachine") } shouldBe true
            export(UmlStateMachine(id = "s", name = "s"), inst(id = "x")).warnings.any { it.contains("UmlStateMachine") } shouldBe true
        }
    })

private infix fun String.shouldNotContainChars(chars: List<String>) {
    chars.forEach { (it in this) shouldBe false }
}
