package dev.kuml.io.xmi

import dev.kuml.uml.AggregationKind
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlConstraintKind
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Element

private fun cls(
    id: String,
    vararg members: UmlProperty,
    templates: List<UmlTemplateParameter> = emptyList(),
    operations: List<UmlOperation> = emptyList(),
    constraints: List<UmlConstraint> = emptyList(),
) = UmlClass(
    id = id,
    name = id,
    attributes = members.toList(),
    templateParameters = templates,
    operations = operations,
    constraints = constraints,
)

private fun Element.resolve(doc: org.w3c.dom.Document): Element = doc.allElements().first { it.xmiId() == idref() }

class OmgXmiStructureRestTest :
    FunSpec({
        test("template signature, parameters and typed attribute") {
            val item = cls(id = "Item")
            val store =
                cls(
                    id = "Store",
                    UmlProperty(id = "Store.item", name = "item", type = UmlTypeRef(name = "T")),
                    templates =
                        listOf(
                            UmlTemplateParameter(name = "T", allowSubstitutable = false, constrainingClassifierIds = listOf("Item")),
                            UmlTemplateParameter(name = "U", default = "Item"),
                        ),
                )
            val result = export(item, store)
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val sig = doc.ofType("uml:RedefinableTemplateSignature").single()
            val params = sig.childElements("ownedParameter")
            params.size shouldBe 2
            params[0].xmiType() shouldBe "uml:ClassifierTemplateParameter"
            params[0].getAttribute("allowSubstitutable") shouldBe "false"
            params[0].child("ownedParameteredElement").getAttribute("name") shouldBe "T"
            params[0].child("constrainingClassifier").resolve(doc).getAttribute("name") shouldBe "Item"
            params[1].child("default").resolve(doc).getAttribute("name") shouldBe "Item"
            val attr = doc.byName(xmiType = "uml:Property", name = "item")
            attr.child("type").idref() shouldBe params[0].child("ownedParameteredElement").xmiId()
            result.warnings.shouldBeNoneContaining("not written")
        }

        test("operation templates use TemplateSignature and OperationTemplateParameter") {
            val op =
                UmlOperation(
                    id = "S.op",
                    name = "op",
                    templateParameters =
                        listOf(
                            UmlTemplateParameter(name = "X"),
                            UmlTemplateParameter(name = "O", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "S.op"),
                            UmlTemplateParameter(name = "Bad", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "nope"),
                        ),
                )
            val result = export(cls(id = "S", operations = listOf(op)))
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val sig = doc.ofType("uml:TemplateSignature").single()
            sig.childElements("ownedParameter").map { it.xmiType() } shouldBe
                listOf("uml:ClassifierTemplateParameter", "uml:OperationTemplateParameter", "uml:OperationTemplateParameter")
            sig
                .childElements("ownedParameter")[1]
                .child("parameteredElement")
                .resolve(doc)
                .xmiType() shouldBe "uml:Operation"
            result.warnings.any { it.contains("names no exported operation") } shouldBe true
        }

        test("interface, data type, enumeration and association class carry signatures") {
            val p = listOf(UmlTemplateParameter(name = "T"))
            val result =
                export(
                    UmlInterface(id = "I", name = "I", templateParameters = p),
                    UmlDataType(id = "D", name = "D", templateParameters = p),
                    UmlEnumeration(id = "E", name = "E", templateParameters = p),
                    cls(id = "X"),
                    UmlAssociationClass(
                        id = "AC",
                        name = "AC",
                        ends = listOf(UmlAssociationEnd(typeId = "X"), UmlAssociationEnd(typeId = "X")),
                        templateParameters = p,
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:RedefinableTemplateSignature").size shouldBe 4
        }

        test("template bindings with class, primitive and unresolved actuals") {
            val result =
                export(
                    cls(id = "Item"),
                    cls(id = "Store", templates = listOf(UmlTemplateParameter(name = "T"), UmlTemplateParameter(name = "U"))),
                    cls(id = "Bound"),
                    cls(id = "Plain"),
                    UmlTemplateBinding(
                        id = "b1",
                        boundId = "Bound",
                        templateId = "Store",
                        substitutions =
                            listOf(
                                UmlTemplateSubstitution(formal = "T", actual = "Integer"),
                                UmlTemplateSubstitution(formal = "U", actual = "Item"),
                                UmlTemplateSubstitution(formal = "Q", actual = "Item"),
                                UmlTemplateSubstitution(formal = "T", actual = "Mystery"),
                            ),
                    ),
                    UmlTemplateBinding(id = "b2", boundId = "Bound", templateId = "Plain"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val binding = doc.ofType("uml:TemplateBinding").single()
            binding.child("signature").resolve(doc).xmiType() shouldBe "uml:RedefinableTemplateSignature"
            val subs = binding.childElements("parameterSubstitution")
            subs.size shouldBe 2
            subs[0].child("actual").getAttribute("href") shouldContain "Integer"
            subs[1].child("actual").resolve(doc).getAttribute("name") shouldBe "Item"
            result.warnings.any { it.contains("is no parameter of the template") } shouldBe true
            result.warnings.any { it.contains("resolves to no exported classifier; substitution left out") } shouldBe true
            result.warnings.any { it.contains("template binding 'b2' was left out") } shouldBe true
            result.warnings.none { it.contains("UmlTemplateBinding") } shouldBe true
        }

        test("generalization sets reference generalizations and the powertype") {
            val general = cls(id = "Animal")
            val result =
                export(
                    general,
                    cls(id = "Cat"),
                    cls(id = "Dog"),
                    cls(id = "AnimalKind"),
                    UmlGeneralization(id = "g1", specificId = "Cat", generalId = "Animal"),
                    UmlGeneralization(id = "g2", specificId = "Dog", generalId = "Animal"),
                    UmlGeneralizationSet(
                        id = "gs",
                        name = "Kind",
                        isCovering = true,
                        isDisjoint = true,
                        powertypeId = "AnimalKind",
                        generalizationIds = listOf("g1", "g2", "ghost"),
                    ),
                    UmlGeneralizationSet(id = "gs2", name = "Plain", generalizationIds = listOf("g1")),
                    UmlPackage(id = "pkg", name = "pkg", members = listOf(UmlGeneralizationSet(id = "gs3", name = "InPkg"))),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val sets = doc.ofType("uml:GeneralizationSet")
            sets.size shouldBe 3
            val set = doc.byName(xmiType = "uml:GeneralizationSet", name = "Kind")
            set.getAttribute("isCovering") shouldBe "true"
            set.getAttribute("isDisjoint") shouldBe "true"
            set.childElements("generalization").map { it.resolve(doc).xmiType() } shouldBe
                listOf("uml:Generalization", "uml:Generalization")
            set.child("powertype").resolve(doc).getAttribute("name") shouldBe "AnimalKind"
            val plain = doc.byName(xmiType = "uml:GeneralizationSet", name = "Plain")
            plain.hasAttribute("isCovering") shouldBe false
            plain.hasAttribute("isDisjoint") shouldBe false
            result.warnings.any { it.contains("generalization 'ghost' is not exported") } shouldBe true
            result.warnings.none { it.contains("UmlGeneralizationSet") } shouldBe true
        }

        test("association class has attributes and ends, and can be a target") {
            val result =
                export(
                    cls(id = "Person"),
                    cls(id = "Company"),
                    UmlAssociationClass(
                        id = "Job",
                        name = "Job",
                        ends = listOf(UmlAssociationEnd(typeId = "Person", role = "employee"), UmlAssociationEnd(typeId = "Company")),
                        aggregation = AggregationKind.NONE,
                        attributes = listOf(UmlProperty(id = "Job.salary", name = "salary", type = UmlTypeRef(name = "Int"))),
                    ),
                    cls(id = "Special"),
                    UmlGeneralization(id = "g", specificId = "Special", generalId = "Job"),
                    UmlDependency(id = "dep", clientId = "Person", supplierId = "Job"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val ac = doc.ofType("uml:AssociationClass").single()
            ac.childElements("ownedAttribute").single().getAttribute("name") shouldBe "salary"
            ac.childElements("memberEnd").size shouldBe 2
            ac.childElements("ownedEnd").size shouldBe 2
            ac.childElements("navigableOwnedEnd").size shouldBe 2
            doc
                .ofType("uml:Generalization")
                .single()
                .child("general")
                .resolve(doc) shouldBe ac
            result.warnings shouldNotContain "association class 'Job' was written as a class: an end type is no exported classifier"
        }

        test("association class with an unresolved end falls back to a class") {
            val result =
                export(
                    cls(id = "Person"),
                    UmlAssociationClass(
                        id = "Job",
                        name = "Job",
                        ends = listOf(UmlAssociationEnd(typeId = "Person"), UmlAssociationEnd(typeId = "Gone")),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:Class", name = "Job").childElements("memberEnd").size shouldBe 0
            doc.ofType("uml:AssociationClass").size shouldBe 0
            result.warnings shouldContain "association class 'Job' was written as a class: an end type is no exported classifier"
        }

        test("constraints land on the owner or on the operation") {
            val op = UmlOperation(id = "A.f", name = "f")
            val result =
                export(
                    cls(
                        id = "A",
                        operations = listOf(op),
                        constraints =
                            listOf(
                                UmlConstraint(id = "k1", name = "inv", body = "self.x > 0"),
                                UmlConstraint(
                                    id = "k2",
                                    name = "pre",
                                    body = "x > 0",
                                    kind = UmlConstraintKind.Precondition,
                                    contextOperation = "f",
                                ),
                                UmlConstraint(
                                    id = "k3",
                                    name = "post",
                                    body = "r > 0",
                                    kind = UmlConstraintKind.Postcondition,
                                    contextOperation = "f",
                                ),
                                UmlConstraint(id = "k4", name = "body", body = "1", kind = UmlConstraintKind.Body, contextOperation = "f"),
                                UmlConstraint(id = "k5", name = "body2", body = "2", kind = UmlConstraintKind.Body, contextOperation = "f"),
                                UmlConstraint(
                                    id = "k6",
                                    name = "lost",
                                    body = "3",
                                    kind = UmlConstraintKind.Precondition,
                                    contextOperation = "g",
                                ),
                                UmlConstraint(id = "k7", name = "def", body = "4", kind = UmlConstraintKind.Definition),
                            ),
                    ),
                    UmlComment(id = "c", body = "note"),
                    UmlCommentLink(id = "l", commentId = "c", annotatedElementId = "k1"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val cl = doc.byName(xmiType = "uml:Class", name = "A")
            cl.childElements("ownedRule").map { it.getAttribute("name") } shouldBe listOf("inv", "body2", "lost", "def")
            val oper = cl.child("ownedOperation")
            oper.child("precondition").getAttribute("name") shouldBe "pre"
            oper.child("postcondition").getAttribute("name") shouldBe "post"
            oper.child("bodyCondition").getAttribute("name") shouldBe "body"
            oper.child("precondition").child("constrainedElement").idref() shouldBe oper.xmiId()
            val spec = cl.childElements("ownedRule")[0].child("specification")
            spec.xmiType() shouldBe "uml:OpaqueExpression"
            spec.childElements().map { it.tagName } shouldBe listOf("language", "body")
            spec.child("language").textContent shouldBe "OCL"
            doc
                .ofType("uml:Comment")
                .single()
                .child("annotatedElement")
                .resolve(doc)
                .getAttribute("name") shouldBe "inv"
            result.warnings.any { it.contains("kind 'Definition' not written") } shouldBe true
            result.warnings.any { it.contains("already has a body condition") } shouldBe true
            result.warnings.any { it.contains("operation is not found") } shouldBe true
        }

        test("comments can annotate generalization sets and association classes") {
            val result =
                export(
                    cls(id = "A"),
                    cls(id = "B"),
                    UmlGeneralization(id = "g", specificId = "B", generalId = "A"),
                    UmlGeneralizationSet(id = "gs", name = "S", generalizationIds = listOf("g")),
                    UmlAssociationClass(
                        id = "AC",
                        name = "AC",
                        ends = listOf(UmlAssociationEnd(typeId = "A"), UmlAssociationEnd(typeId = "B")),
                    ),
                    UmlComment(id = "c1", body = "x"),
                    UmlCommentLink(id = "l1", commentId = "c1", annotatedElementId = "gs"),
                    UmlCommentLink(id = "l2", commentId = "c1", annotatedElementId = "AC"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc
                .ofType("uml:Comment")
                .single()
                .childElements("annotatedElement")
                .size shouldBe 2
        }

        test("hostile text is escaped and unique ids hold") {
            val nasty = "a<b>&\"]]>\u0000\u001B'"
            val result =
                export(
                    cls(
                        id = "A",
                        templates = listOf(UmlTemplateParameter(name = "T$nasty")),
                        constraints = listOf(UmlConstraint(id = "dup", name = nasty, body = nasty, language = nasty)),
                    ),
                    cls(
                        id = "B",
                        templates = listOf(UmlTemplateParameter(name = "T$nasty")),
                        constraints = listOf(UmlConstraint(id = "dup", name = "again", body = "x")),
                    ),
                    UmlGeneralizationSet(id = "set", name = nasty),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            result.xml shouldNotContain "\u0000"
            result.xml shouldNotContain "\u001B"
            doc
                .byName(xmiType = "uml:Class", name = "A")
                .child("ownedRule")
                .child("specification")
                .child("body")
                .textContent shouldContain "a<b>&\"]]>"
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
            result.warnings.any { it.contains("duplicate id 'dup'") } shouldBe true
        }

        test("what stays out is still named") {
            val result =
                export(
                    cls(id = "A"),
                    UmlStateMachine(id = "s", name = "s"),
                    UmlLink(id = "lk", associationId = "x", sourceInstanceId = "i1", targetInstanceId = "i2"),
                )
            result.warnings.single { it.startsWith("OMG XMI export") } shouldContain "UmlLink"
            result.warnings.single { it.startsWith("OMG XMI export") } shouldContain "UmlStateMachine"
        }
    })

private fun List<String>.shouldBeNoneContaining(text: String) {
    filter { it.contains(text) } shouldBe emptyList()
}
