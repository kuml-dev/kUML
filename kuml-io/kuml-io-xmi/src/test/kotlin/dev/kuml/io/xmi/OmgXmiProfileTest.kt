package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private class Applied(
    override val stereotypeName: String,
    override val profileNamespace: String = "kuml.sql",
    override val tags: Map<String, TagValue> = emptyMap(),
) : AppliedStereotype

private fun Document.topLevel(): List<Element> = documentElement.childElements()

private fun Document.applications(): List<Element> = topLevel().filter { it.tagName != "uml:Model" }

/** Part 2 elements have no xmi:type, so [assertWellFormed] does not apply to the whole document. */
private fun assertIdsAndBaseRefs(doc: Document) {
    val all = doc.allElements().filter { it !== doc.documentElement }
    val ids = all.map { it.xmiId() }.filter { it.isNotEmpty() }
    check(ids.size == ids.toSet().size) { "duplicate xmi:id" }
    all.filter { it.idref().isNotEmpty() }.forEach { check(it.idref() in ids) { "dangling idref ${it.idref()}" } }
    doc.applications().forEach { app ->
        val attrs = app.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName.startsWith("base_")) check(a.nodeValue in ids) { "dangling ${a.nodeName}" }
        }
    }
    // Part 1 never refers to part 2.
    val appIds = doc.applications().map { it.xmiId() }.toSet()
    doc.documentElement
        .childElements("uml:Model")
        .single()
        .let { model ->
            val nodes = model.getElementsByTagName("*")
            for (i in 0 until nodes.length) check((nodes.item(i) as Element).idref() !in appIds)
        }
}

class OmgXmiProfileTest :
    FunSpec({
        val entity =
            UmlStereotype(
                id = "st1",
                name = "entity",
                metaclasses = listOf("Class"),
                tagDefinitions =
                    listOf(
                        UmlProperty(id = "t1", name = "table", type = UmlTypeRef(name = "String")),
                        UmlProperty(id = "t2", name = "version", type = UmlTypeRef(name = "Integer")),
                    ),
            )

        test("a profile, its stereotype, extension and the application beside the model") {
            val result =
                export(
                    entity,
                    UmlClass(
                        id = "A",
                        name = "A",
                        appliedStereotypes =
                            listOf(
                                Applied(
                                    stereotypeName = "entity",
                                    tags = mapOf("table" to TagValue.StringVal("a_table"), "version" to TagValue.IntVal(3)),
                                ),
                            ),
                    ),
                )
            val doc = parse(result.xml)
            assertIdsAndBaseRefs(doc)
            val profile = doc.byName(xmiType = "uml:Profile", name = "kuml.sql")
            profile.child("metaclassReference").xmiType() shouldBe "uml:ElementImport"
            profile
                .child("metaclassReference")
                .child("importedElement")
                .getAttribute("href") shouldBe "${OmgXmi.UML_METAMODEL}#Class"
            val stereotype = doc.byName(xmiType = "uml:Stereotype", name = "entity")
            stereotype.childElements("ownedAttribute").map { it.getAttribute("name") } shouldBe listOf("base_Class", "table", "version")
            val base = stereotype.childElements("ownedAttribute").first()
            base.child("type").getAttribute("href") shouldBe "${OmgXmi.UML_METAMODEL}#Class"
            val extension = doc.byName(xmiType = "uml:Extension", name = "A_Class_entity")
            extension.childElements("memberEnd").size shouldBe 2
            extension.child("ownedEnd").xmiType() shouldBe "uml:ExtensionEnd"
            extension.child("ownedEnd").getAttribute("aggregation") shouldBe "composite"
            extension.child("ownedEnd").child("type").idref() shouldBe stereotype.xmiId()
            base.child("association").idref() shouldBe extension.xmiId()
            val application =
                doc.documentElement
                    .childElements("uml:Model")
                    .single()
                    .child("profileApplication")
            application.child("appliedProfile").idref() shouldBe profile.xmiId()

            doc.documentElement.getAttribute("xmlns:kuml_sql") shouldBe "http://kuml.dev/profiles/kuml_sql"
            val app = doc.applications().single()
            app.tagName shouldBe "kuml_sql:entity"
            app.hasAttributeNS(OmgXmi.XMI_NS, "type") shouldBe false
            app.getAttribute("base_Class") shouldBe doc.byName(xmiType = "uml:Class", name = "A").xmiId()
            app.getAttribute("table") shouldBe "a_table"
            app.getAttribute("version") shouldBe "3"
            doc.topLevel().last() shouldBe app
        }

        test("applications on every supported kind of element write the matching base property") {
            val st = { name: String, mc: String -> UmlStereotype(id = "s.$name", name = name, metaclasses = listOf(mc)) }
            val apply = { name: String -> listOf<AppliedStereotype>(Applied(stereotypeName = name)) }
            val result =
                export(
                    st("sPackage", "Package"),
                    st("sInterface", "Interface"),
                    st("sProperty", "Property"),
                    st("sOperation", "Operation"),
                    st("sParameter", "Parameter"),
                    st("sAssociation", "Association"),
                    st("sGeneralization", "Generalization"),
                    st("sRealization", "InterfaceRealization"),
                    st("sDependency", "Dependency"),
                    st("sInstance", "InstanceSpecification"),
                    UmlPackage(id = "p", name = "p", appliedStereotypes = apply("sPackage")),
                    UmlInterface(id = "I", name = "I", appliedStereotypes = apply("sInterface")),
                    UmlClass(
                        id = "A",
                        name = "A",
                        attributes =
                            listOf(
                                UmlProperty(
                                    id = "A.x",
                                    name = "x",
                                    type = UmlTypeRef(name = "String"),
                                    appliedStereotypes = apply("sProperty"),
                                ),
                            ),
                        operations =
                            listOf(
                                UmlOperation(
                                    id = "A.op",
                                    name = "op",
                                    appliedStereotypes = apply("sOperation"),
                                    parameters =
                                        listOf(
                                            UmlParameter(
                                                id = "A.op.p",
                                                name = "p",
                                                type = UmlTypeRef(name = "String"),
                                                appliedStereotypes = apply("sParameter"),
                                            ),
                                        ),
                                ),
                            ),
                    ),
                    UmlClass(id = "B", name = "B"),
                    UmlAssociation(
                        id = "as",
                        ends = listOf(UmlAssociationEnd(typeId = "A"), UmlAssociationEnd(typeId = "B")),
                        appliedStereotypes = apply("sAssociation"),
                    ),
                    UmlGeneralization(id = "g", specificId = "A", generalId = "B", appliedStereotypes = apply("sGeneralization")),
                    UmlInterfaceRealization(id = "r", implementingId = "A", interfaceId = "I", appliedStereotypes = apply("sRealization")),
                    UmlDependency(id = "d", clientId = "A", supplierId = "B", appliedStereotypes = apply("sDependency")),
                    UmlInstanceSpecification(id = "i", name = "i", classifierIds = listOf("A"), appliedStereotypes = apply("sInstance")),
                )
            val doc = parse(result.xml)
            assertIdsAndBaseRefs(doc)
            val bases =
                doc.applications().map { app ->
                    val attrs = app.attributes
                    (0 until attrs.length).map { attrs.item(it).nodeName }.single { it.startsWith("base_") }
                }
            bases.toSet() shouldBe
                setOf(
                    "base_Package",
                    "base_Interface",
                    "base_Property",
                    "base_Operation",
                    "base_Parameter",
                    "base_Association",
                    "base_Generalization",
                    "base_InterfaceRealization",
                    "base_Dependency",
                    "base_InstanceSpecification",
                )
        }

        test("an application without a definition reconstructs the stereotype with a comment and typed tags") {
            val result =
                export(
                    UmlClass(
                        id = "A",
                        name = "A",
                        appliedStereotypes =
                            listOf(
                                Applied(
                                    stereotypeName = "audited",
                                    tags =
                                        mapOf(
                                            "by" to TagValue.StringVal("me"),
                                            "n" to TagValue.LongVal(7),
                                            "ratio" to TagValue.DoubleVal(1.5),
                                            "on" to TagValue.BoolVal(true),
                                            "kind" to TagValue.EnumVal(typeName = "K", valueName = "FAST"),
                                            "labels" to TagValue.ListVal(listOf(TagValue.StringVal("a"), TagValue.StringVal("b"))),
                                        ),
                                ),
                            ),
                    ),
                )
            result.warnings.any { it.contains("stereotype 'audited' is not defined in the diagram") } shouldBe true
            val doc = parse(result.xml)
            assertIdsAndBaseRefs(doc)
            val stereotype = doc.byName(xmiType = "uml:Stereotype", name = "audited")
            stereotype.child("ownedComment").child("body").textContent shouldContain "Reconstructed by kUML"
            val types =
                stereotype
                    .childElements(
                        "ownedAttribute",
                    ).filter { it.hasAttribute("name") && !it.getAttribute("name").startsWith("base_") }
                    .associate { it.getAttribute("name") to it.child("type").getAttribute("href").substringAfterLast('#') }
            types shouldBe
                mapOf("by" to "String", "n" to "Integer", "ratio" to "Real", "on" to "Boolean", "kind" to "String", "labels" to "String")
            val app = doc.applications().single()
            app.getAttribute("n") shouldBe "7"
            app.getAttribute("ratio") shouldBe "1.5"
            app.getAttribute("on") shouldBe "true"
            app.getAttribute("kind") shouldBe "FAST"
            app.childElements("labels").map { it.textContent } shouldBe listOf("a", "b")
        }

        test("an application on a metaclass the stereotype does not extend is not written") {
            val result =
                export(
                    entity,
                    UmlInterface(id = "I", name = "I", appliedStereotypes = listOf(Applied(stereotypeName = "entity"))),
                )
            val doc = parse(result.xml)
            doc.applications().size shouldBe 0
            result.warnings.any { it.contains("is not written: it extends Class, not Interface") } shouldBe true
        }

        test("the same stereotype twice on one element is written once") {
            val result =
                export(
                    entity,
                    UmlClass(
                        id = "A",
                        name = "A",
                        appliedStereotypes = listOf(Applied(stereotypeName = "entity"), Applied(stereotypeName = "entity")),
                    ),
                )
            parse(result.xml).applications().size shouldBe 1
            result.warnings.any { it.contains("applied more than once") } shouldBe true
        }

        test("legacy stereotype names stay a warning unless an application of the same name exists") {
            val legacy = export(UmlClass(id = "A", name = "A", stereotypes = listOf("entity")))
            legacy.warnings shouldContain "class 'A': stereotypes not written"
            val matched =
                export(
                    entity,
                    UmlClass(
                        id = "A",
                        name = "A",
                        stereotypes = listOf("entity"),
                        appliedStereotypes = listOf(Applied(stereotypeName = "entity")),
                    ),
                )
            matched.warnings.none { it.contains("stereotypes not written") } shouldBe true
        }

        test("hostile names stay well-formed and never reach element or attribute names raw") {
            val hostile =
                UmlStereotype(
                    id = "h",
                    name = "a<b>&\"' c:d\u0001",
                    metaclasses = listOf("Class", "Class\"/><x/>"),
                    tagDefinitions =
                        listOf(
                            UmlProperty(id = "h1", name = "base_Class", type = UmlTypeRef(name = "String")),
                            UmlProperty(id = "h2", name = "a b", type = UmlTypeRef(name = "String")),
                            UmlProperty(id = "h3", name = "a_b", type = UmlTypeRef(name = "String")),
                            UmlProperty(id = "h4", name = "x\" onload=\"1", type = UmlTypeRef(name = "String")),
                        ),
                )
            val result =
                export(
                    hostile,
                    UmlClass(
                        id = "A",
                        name = "A",
                        appliedStereotypes =
                            listOf(
                                Applied(
                                    stereotypeName = hostile.name,
                                    profileNamespace = "xmi",
                                    tags =
                                        mapOf(
                                            "base_Class" to TagValue.StringVal("v<&\"'>"),
                                            "a b" to TagValue.StringVal("1"),
                                            "a_b" to TagValue.StringVal("2"),
                                        ),
                                ),
                                Applied(stereotypeName = "other", profileNamespace = "uml", tags = mapOf("q" to TagValue.StringVal("x"))),
                                Applied(stereotypeName = "third", profileNamespace = "xmlns"),
                                Applied(stereotypeName = "fourth", profileNamespace = "xml:foo"),
                            ),
                    ),
                )
            val doc = parse(result.xml)
            assertIdsAndBaseRefs(doc)
            val prefixes =
                (0 until doc.documentElement.attributes.length)
                    .map {
                        doc.documentElement.attributes
                            .item(it)
                            .nodeName
                    }.filter { it.startsWith("xmlns:") }
            prefixes.size shouldBe prefixes.toSet().size
            prefixes shouldContain "xmlns:p_xmi"
            prefixes shouldContain "xmlns:p_uml"
            val app = doc.applications().first()
            app.tagName shouldBe "p_xmi:a_b_____c_d_"
            app.getAttribute("t_base_Class") shouldBe "v<&\"'>"
            app.getAttribute("a_b") shouldBe "1"
            app.getAttribute("a_b_2") shouldBe "2"
            result.xml shouldNotContain "onload=\"1\""
            result.warnings.any { it.contains("is not a valid name") } shouldBe true
        }

        test("a very long name is cut to a bounded NCName") {
            val name = "n".repeat(5000)
            val result =
                export(
                    UmlStereotype(id = "l", name = name, metaclasses = listOf("Class")),
                    UmlClass(id = "A", name = "A", appliedStereotypes = listOf(Applied(stereotypeName = name, profileNamespace = name))),
                )
            val doc = parse(result.xml)
            doc
                .applications()
                .single()
                .tagName.length shouldBe 64 + 1 + 64
            result.warnings.all { it.length < 600 } shouldBe true
        }

        test("two profiles with a stereotype of the same name keep their ids unique") {
            val a = UmlStereotype(id = "s1", name = "x", metaclasses = listOf("Class"))
            val b = UmlStereotype(id = "s2", name = "x", metaclasses = listOf("Class"))
            val result =
                export(
                    a,
                    b,
                    UmlClass(id = "A", name = "A", appliedStereotypes = listOf(Applied(stereotypeName = "x", profileNamespace = "p1"))),
                )
            assertIdsAndBaseRefs(parse(result.xml))
            result.warnings.any { it.contains("defined more than once") } shouldBe true
        }

        test("the export is deterministic") {
            val build = {
                export(
                    entity,
                    UmlClass(
                        id = "A",
                        name = "A",
                        appliedStereotypes =
                            listOf(
                                Applied(
                                    stereotypeName = "entity",
                                    tags =
                                        mapOf(
                                            "version" to TagValue.IntVal(1),
                                            "table" to TagValue.StringVal("t"),
                                        ),
                                ),
                            ),
                    ),
                    UmlClass(
                        id = "B",
                        name = "B",
                        appliedStereotypes =
                            listOf(
                                Applied(stereotypeName = "z", profileNamespace = "other"),
                                Applied(stereotypeName = "y"),
                            ),
                    ),
                )
            }
            build().xml shouldBe build().xml
        }

        test("a diagram with only stereotype definitions is a profile, not an error") {
            val result = export(entity)
            val doc = parse(result.xml)
            doc.byName(xmiType = "uml:Profile", name = "m")
            result.warnings.any { it.contains("is not applied anywhere") } shouldBe true
            doc.applications().size shouldBe 0
        }

        test("a model without stereotypes has no extra namespaces or part 2") {
            val result = export(UmlClass(id = "A", name = "A"))
            result.xml shouldContain "<xmi:XMI xmlns:xmi=\"${OmgXmi.XMI_NS}\" xmlns:uml=\"${OmgXmi.UML_NS}\">"
            parse(result.xml).applications().size shouldBe 0
        }
    })
