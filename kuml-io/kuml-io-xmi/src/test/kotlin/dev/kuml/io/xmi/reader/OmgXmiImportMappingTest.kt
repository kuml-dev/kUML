@file:Suppress("ktlint:standard:max-line-length", "RequireNamedArguments")

package dev.kuml.io.xmi.reader

import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.xmi.OmgXmi
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlConstraintKind
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.io.ByteArrayInputStream

private fun read(body: String): OmgXmiImportResult {
    val xml =
        "<xmi:XMI xmlns:xmi=\"${OmgXmi.XMI_NS}\" xmlns:uml=\"${OmgXmi.UML_NS}\" xmlns:p=\"http://kuml.dev/profiles/p\">" +
            "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">$body</uml:Model></xmi:XMI>"
    return OmgXmiImporter().import(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
}

private fun OmgXmiImportResult.elements() = (model.root as KumlDiagram).elements

private fun clazz(
    id: String,
    inner: String = "",
    attrs: String = "",
) = "<packagedElement xmi:type=\"uml:Class\" xmi:id=\"$id\" name=\"$id\" $attrs>$inner</packagedElement>"

private fun sm(
    body: String,
    id: String = "sm",
    attrs: String = "",
) = "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"$id\" name=\"$id\" $attrs>" +
    "<region xmi:type=\"uml:Region\" xmi:id=\"$id.region\">$body</region></packagedElement>"

private fun st(
    id: String,
    inner: String = "",
    attrs: String = "",
) = "<subvertex xmi:type=\"uml:State\" xmi:id=\"$id\" name=\"$id\" $attrs>$inner</subvertex>"

private fun tx(
    id: String,
    from: String,
    to: String,
    inner: String = "",
    attrs: String = "",
) =
    "<transition xmi:type=\"uml:Transition\" xmi:id=\"$id\" $attrs><source xmi:idref=\"$from\"/><target xmi:idref=\"$to\"/>$inner</transition>"

private fun trig(
    id: String,
    event: String,
    name: String? = null,
) = "<trigger xmi:type=\"uml:Trigger\" xmi:id=\"$id\"${name?.let { " name=\"$it\"" }.orEmpty()}><event xmi:idref=\"$event\"/></trigger>"

private fun OmgXmiImportResult.machines() = elements().filterIsInstance<UmlStateMachine>()

private fun OmgXmiImportResult.summary() = warnings.singleOrNull { it.startsWith("OMG XMI import (") }.orEmpty()

private fun OmgXmiImportResult.hasWarning(text: String) = warnings.any { text in it }

class OmgXmiImportMappingTest :
    FunSpec({
        test("a comment on a tag definition is imported, not dropped silently") {
            val result =
                read(
                    "<packagedElement xmi:type=\"uml:Profile\" xmi:id=\"pr\" name=\"pr\">" +
                        "<packagedElement xmi:type=\"uml:Stereotype\" xmi:id=\"st\" name=\"St\">" +
                        "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"st.level\" name=\"level\">" +
                        "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c1\"><body>doc</body></ownedComment>" +
                        "</ownedAttribute></packagedElement></packagedElement>",
                )
            (result.elements().filterIsInstance<UmlComment>().any { it.body == "doc" } || result.warnings.any { "comment" in it }) shouldBe
                true
        }

        test("an attribute that is the end of a dropped association is named in a warning") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner = "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.b\" name=\"b\" type=\"K\" association=\"as1\"/>",
                    ) +
                        "<packagedElement xmi:type=\"uml:Component\" xmi:id=\"K\" name=\"K\"/>" +
                        "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as1\" memberEnd=\"A.b as1.e\">" +
                        "<ownedEnd xmi:type=\"uml:Property\" xmi:id=\"as1.e\" type=\"K\" association=\"as1\"/></packagedElement>",
                )
            result.warnings.any { "'A.b'" in it && "association" in it } shouldBe true
        }

        test("visibility: a parameter without it is public, everything else is unspecified") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner =
                            "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.x\" name=\"x\"/>" +
                                "<ownedOperation xmi:type=\"uml:Operation\" xmi:id=\"A.f\" name=\"f\">" +
                                "<ownedParameter xmi:type=\"uml:Parameter\" xmi:id=\"A.f.p\" name=\"p\"/></ownedOperation>",
                    ),
                )
            val a = result.elements().filterIsInstance<UmlClass>().single()
            a.visibility shouldBe Visibility.UNSPECIFIED
            a.attributes.single().visibility shouldBe Visibility.UNSPECIFIED
            a.operations.single().visibility shouldBe Visibility.UNSPECIFIED
            a.operations
                .single()
                .parameters
                .single()
                .visibility shouldBe Visibility.PUBLIC
        }

        test("multiplicity: missing is 1, a literal without value is 0, * and -1 are unlimited, a symbol stays a symbol") {
            fun attr(
                id: String,
                lower: String?,
                upper: String?,
            ) = "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"$id\" name=\"$id\">" +
                (lower?.let { "<lowerValue xmi:type=\"uml:LiteralInteger\" xmi:id=\"$id.l\" $it/>" } ?: "") +
                (upper?.let { "<upperValue xmi:type=\"uml:LiteralUnlimitedNatural\" xmi:id=\"$id.u\" $it/>" } ?: "") +
                "</ownedAttribute>"
            val result =
                read(
                    clazz(
                        id = "A",
                        inner =
                            attr("none", null, null) + attr("zero", "", "") + attr("star", "value=\"0\"", "value=\"*\"") +
                                attr("minus", "value=\"2\"", "value=\"-1\"") +
                                "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"sym\" name=\"sym\"><upperValue xmi:type=\"uml:OpaqueExpression\" xmi:id=\"sym.u\"><body>n</body></upperValue></ownedAttribute>",
                    ),
                )
            val byName =
                result
                    .elements()
                    .filterIsInstance<UmlClass>()
                    .single()
                    .attributes
                    .associateBy { it.name }
            byName.getValue("none").multiplicity.let { it.lower to it.upper } shouldBe (1 to 1)
            byName.getValue("zero").multiplicity.let { it.lower to it.upper } shouldBe (0 to 0)
            byName.getValue("star").multiplicity.let { it.lower to it.upper } shouldBe (0 to null)
            byName.getValue("minus").multiplicity.let { it.lower to it.upper } shouldBe (2 to null)
            byName.getValue("sym").multiplicity.upperSymbol shouldBe "n"
        }

        test("an unnamed return parameter is the return type, a named one stays a parameter") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner =
                            "<ownedOperation xmi:type=\"uml:Operation\" xmi:id=\"A.f\" name=\"f\">" +
                                "<ownedParameter xmi:type=\"uml:Parameter\" xmi:id=\"A.f.return\" direction=\"return\">" +
                                "<type href=\"${OmgXmi.PRIMITIVE_TYPES}Integer\"/></ownedParameter></ownedOperation>" +
                                "<ownedOperation xmi:type=\"uml:Operation\" xmi:id=\"A.g\" name=\"g\">" +
                                "<ownedParameter xmi:type=\"uml:Parameter\" xmi:id=\"A.g.r\" name=\"result\" direction=\"return\">" +
                                "<type href=\"${OmgXmi.PRIMITIVE_TYPES}String\"/></ownedParameter></ownedOperation>",
                    ),
                )
            val (f, g) =
                result
                    .elements()
                    .filterIsInstance<UmlClass>()
                    .single()
                    .operations
            f.returnType?.name shouldBe "Integer"
            f.parameters.shouldBeEmpty()
            g.returnType?.name shouldBe "String"
            g.parameters.single().direction shouldBe ParameterDirection.RETURN
        }

        test("local primitive types are not model content, an unknown primitive becomes a data type") {
            val result =
                read(
                    "<packagedElement xmi:type=\"uml:PrimitiveType\" xmi:id=\"primitive.Int\" name=\"Int\"/>" +
                        "<packagedElement xmi:type=\"uml:PrimitiveType\" xmi:id=\"Money\" name=\"Money\"/>" +
                        clazz(
                            id = "A",
                            inner =
                                "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.i\" name=\"i\"><type xmi:idref=\"primitive.Int\"/></ownedAttribute>" +
                                    "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"A.m\" name=\"m\"><type xmi:idref=\"Money\"/></ownedAttribute>",
                        ),
                )
            result
                .elements()
                .filterIsInstance<UmlDataType>()
                .single()
                .name shouldBe "Money"
            val attributes =
                result
                    .elements()
                    .filterIsInstance<UmlClass>()
                    .single()
                    .attributes
            attributes[0].type.let { it.name to it.referencedId } shouldBe ("Int" to null)
            attributes[1].type.let { it.name to it.referencedId } shouldBe ("Money" to "Money")
            result.warnings.any { it.contains("primitive type 'Money' imported as data type") } shouldBe true
        }

        test("a class owned end is not an attribute; an aggregation on the first end swaps the ends") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner =
                            "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"as.e0\" name=\"b\" aggregation=\"shared\">" +
                                "<type xmi:idref=\"B\"/><association xmi:idref=\"as\"/></ownedAttribute>",
                    ) + clazz(id = "B") +
                        "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as\"><memberEnd xmi:idref=\"as.e0\"/><memberEnd xmi:idref=\"as.e1\"/>" +
                        "<ownedEnd xmi:type=\"uml:Property\" xmi:id=\"as.e1\" name=\"a\"><type xmi:idref=\"A\"/></ownedEnd>" +
                        "<navigableOwnedEnd xmi:idref=\"as.e1\"/></packagedElement>",
                )
            result
                .elements()
                .filterIsInstance<UmlClass>()
                .first()
                .attributes
                .shouldBeEmpty()
            val association = result.elements().filterIsInstance<UmlAssociation>().single()
            association.aggregation shouldBe AggregationKind.SHARED
            association.ends.map { it.typeId } shouldBe listOf("A", "B")
            association.ends.map { it.ownedByClassifier } shouldBe listOf(false, true)
            result.warnings.any { it.contains("ends were swapped") } shouldBe true
        }

        test("a nested classifier is imported and can type an association end") {
            val result =
                read(
                    clazz(
                        id = "Outer",
                        inner = "<nestedClassifier xmi:type=\"uml:Class\" xmi:id=\"Inner\" name=\"Inner\"/>",
                    ) +
                        "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as\"><memberEnd xmi:idref=\"as.e0\"/><memberEnd xmi:idref=\"as.e1\"/>" +
                        "<ownedEnd xmi:type=\"uml:Property\" xmi:id=\"as.e0\" name=\"i\"><type xmi:idref=\"Inner\"/></ownedEnd>" +
                        "<ownedEnd xmi:type=\"uml:Property\" xmi:id=\"as.e1\" name=\"o\"><type xmi:idref=\"Outer\"/></ownedEnd></packagedElement>",
                )
            result
                .elements()
                .filterIsInstance<UmlClass>()
                .map { it.id }
                .toSet() shouldBe setOf("Outer", "Inner")
            result
                .elements()
                .filterIsInstance<UmlAssociation>()
                .single()
                .ends
                .map { it.typeId } shouldBe listOf("Inner", "Outer")
        }

        test("a memberEnd given as href fragment marks a class-owned end") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner = "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"e1\" name=\"b\"><type xmi:idref=\"B\"/></ownedAttribute>",
                    ) + clazz(id = "B") +
                        "<packagedElement xmi:type=\"uml:Association\" xmi:id=\"as\"><memberEnd href=\"#e1\"/><memberEnd href=\"#e2\"/>" +
                        "<ownedEnd xmi:type=\"uml:Property\" xmi:id=\"e2\" name=\"a\"><type xmi:idref=\"A\"/></ownedEnd></packagedElement>",
                )
            result
                .elements()
                .filterIsInstance<UmlClass>()
                .first { it.id == "A" }
                .attributes
                .shouldBeEmpty()
        }

        test("realization, usage and abstraction dependencies") {
            val result =
                read(
                    clazz(id = "A") + clazz(id = "B") +
                        "<packagedElement xmi:type=\"uml:Realization\" xmi:id=\"r\"><client xmi:idref=\"A\"/><supplier xmi:idref=\"B\"/></packagedElement>" +
                        "<packagedElement xmi:type=\"uml:Abstraction\" xmi:id=\"ab\"><client xmi:idref=\"A\"/><supplier xmi:idref=\"B\"/></packagedElement>",
                )
            result
                .elements()
                .filterIsInstance<UmlRealization>()
                .single()
                .id shouldBe "r"
            result
                .elements()
                .filterIsInstance<UmlDependency>()
                .single()
                .id shouldBe "ab"
        }

        test("comments get links to what they annotate; the writer's class marker comment is skipped") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner = "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"marker\"><body>${OmgXmi.RECONSTRUCTED_NOTE}</body></ownedComment>",
                    ) +
                        "<ownedComment xmi:type=\"uml:Comment\" xmi:id=\"c\"><body>hello</body><annotatedElement xmi:idref=\"A\"/></ownedComment>",
                )
            result
                .elements()
                .filterIsInstance<UmlComment>()
                .single()
                .body shouldBe "hello"
            result
                .elements()
                .filterIsInstance<UmlCommentLink>()
                .single()
                .annotatedElementId shouldBe "A"
            result.warnings.any { it.contains("reconstructed by the writer from instance data") } shouldBe true
        }

        test("constraints keep their kind and operation") {
            val result =
                read(
                    clazz(
                        id = "A",
                        inner =
                            "<ownedRule xmi:type=\"uml:Constraint\" xmi:id=\"k1\" name=\"inv\"><specification xmi:type=\"uml:OpaqueExpression\" xmi:id=\"k1.s\"><language>OCL</language><body>self.x &gt; 0</body></specification></ownedRule>" +
                                "<ownedOperation xmi:type=\"uml:Operation\" xmi:id=\"A.f\" name=\"f\"><precondition xmi:type=\"uml:Constraint\" xmi:id=\"k2\" name=\"pre\"><specification xmi:type=\"uml:OpaqueExpression\" xmi:id=\"k2.s\"><body>true</body></specification></precondition></ownedOperation>",
                    ),
                )
            val constraints =
                result
                    .elements()
                    .filterIsInstance<UmlClass>()
                    .single()
                    .constraints
            constraints[0].let { Triple(it.body, it.language, it.kind) } shouldBe Triple("self.x > 0", "OCL", UmlConstraintKind.Invariant)
            constraints[1].let { Triple(it.kind, it.contextOperation, it.language) } shouldBe
                Triple(UmlConstraintKind.Precondition, "f", "")
        }

        test("a stereotype definition and typed application; a reconstructed stereotype gives no definition") {
            val profile =
                "<packagedElement xmi:type=\"uml:Profile\" xmi:id=\"profile.p\" name=\"prof\">" +
                    "<packagedElement xmi:type=\"uml:Stereotype\" xmi:id=\"st\" name=\"entity\">" +
                    "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"st.base\" name=\"base_Class\"><type xmi:type=\"uml:Class\" href=\"${OmgXmi.UML_METAMODEL}#Class\"/></ownedAttribute>" +
                    "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"st.v\" name=\"version\"><type xmi:type=\"uml:PrimitiveType\" href=\"${OmgXmi.PRIMITIVE_TYPES}Integer\"/></ownedAttribute>" +
                    "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"st.a\" name=\"audited\"><type xmi:type=\"uml:PrimitiveType\" href=\"${OmgXmi.PRIMITIVE_TYPES}Boolean\"/></ownedAttribute>" +
                    "</packagedElement>" +
                    "<packagedElement xmi:type=\"uml:Stereotype\" xmi:id=\"st2\" name=\"auto\"><ownedComment xmi:type=\"uml:Comment\" xmi:id=\"st2.c\"><body>${OmgXmi.RECONSTRUCTED_STEREOTYPE_NOTE}</body></ownedComment>" +
                    "<ownedAttribute xmi:type=\"uml:Property\" xmi:id=\"st2.base\" name=\"base_Class\"><type xmi:type=\"uml:Class\" href=\"${OmgXmi.UML_METAMODEL}#Class\"/></ownedAttribute></packagedElement>" +
                    "</packagedElement>"
            val xml =
                "<xmi:XMI xmlns:xmi=\"${OmgXmi.XMI_NS}\" xmlns:uml=\"${OmgXmi.UML_NS}\" xmlns:p=\"http://kuml.dev/profiles/p\">" +
                    "<uml:Model xmi:type=\"uml:Model\" xmi:id=\"m\" name=\"m\">$profile${clazz(id = "A")}</uml:Model>" +
                    "<p:entity xmi:id=\"ap1\" base_Class=\"A\" version=\"3\" audited=\"true\"/></xmi:XMI>"
            val result = OmgXmiImporter().import(ByteArrayInputStream(xml.toByteArray()))
            val stereotype = result.elements().filterIsInstance<UmlStereotype>().single()
            stereotype.name shouldBe "entity"
            stereotype.metaclasses shouldBe listOf("Class")
            stereotype.tagDefinitions.map { it.name } shouldBe listOf("version", "audited")
            val applied =
                result
                    .elements()
                    .filterIsInstance<UmlClass>()
                    .single()
                    .appliedStereotypes
                    .single()
            applied.profileNamespace shouldBe "prof"
            applied.tags shouldBe mapOf("version" to TagValue.IntVal(3), "audited" to TagValue.BoolVal(true))
        }

        test("elements without xmi:id get generated unique ids and one summary warning") {
            val result =
                read(
                    "<packagedElement xmi:type=\"uml:Class\" name=\"A\"/><packagedElement xmi:type=\"uml:Class\" name=\"A\"/>",
                )
            val ids = result.elements().filterIsInstance<UmlClass>().map { it.id }
            ids.toSet().size shouldBe 2
            result.warnings.any { it.startsWith("2 element(s) without xmi:id") } shouldBe true
        }

        test("what is outside the covered scope is named in one summary line") {
            val result =
                read(
                    "<packagedElement xmi:type=\"uml:Activity\" xmi:id=\"a\" name=\"a\"/>" + clazz(id = "A"),
                )
            val line = result.warnings.single { it.startsWith("OMG XMI import (") }
            line shouldContain "left out 1 element(s): 1 x uml:Activity"
            line shouldContain "(${OmgXmi.IMPORT_SCOPE_TEXT})"
        }

        test("the export summary line keeps its exact words") {
            val exporter =
                dev.kuml.io.xmi
                    .OmgXmiExporter()
            val model =
                dev.kuml.core.model.KumlModel(
                    root =
                        KumlDiagram(
                            name = "d",
                            elements =
                                listOf(
                                    UmlClass(id = "A", name = "A"),
                                    dev.kuml.uml.UmlCommunicationPath(id = "cp", end1Id = "A", end2Id = "A"),
                                ),
                        ),
                    language = dev.kuml.core.model.ModelingLanguage.UML,
                    level = dev.kuml.core.model.ModelLevel.PIM,
                    name = "m",
                )
            exporter.export(model).warnings.filter { it.startsWith("OMG XMI export (") }.forEach {
                it shouldStartWith "OMG XMI export (${OmgXmi.SCOPE_TEXT}) left out"
            }
        }

        // ── state machines ────────────────────────────────────────────────────────

        test("entry points, exit points, terminate and unknown pseudostate kinds are left out and transitions to them named") {
            val kinds = listOf("entryPoint", "exitPoint", "terminate", "weird")
            val body =
                st("a") + kinds.joinToString("") { "<subvertex xmi:type=\"uml:Pseudostate\" xmi:id=\"p$it\" kind=\"$it\"/>" } +
                    kinds.joinToString("") { tx("t$it", "a", "p$it") }
            val result = read(sm(body))
            result
                .machines()
                .single()
                .vertices
                .map { it.id } shouldBe listOf("a")
            result.machines().single().transitions shouldBe emptyList()
            result.summary() shouldContain "uml:Pseudostate kind=terminate"
            result.summary() shouldContain "uml:Pseudostate kind=weird"
            result.hasWarning("is a vertex that was not imported") shouldBe true
        }

        test("a pseudostate without a kind is an initial state, history kinds are read") {
            val body =
                "<subvertex xmi:type=\"uml:Pseudostate\" xmi:id=\"i\"/>" +
                    "<subvertex xmi:type=\"uml:Pseudostate\" xmi:id=\"h\" kind=\"deepHistory\"/>"
            (
                read(sm(body))
                    .machines()
                    .single()
                    .vertices
                    .map { (it as UmlPseudostate).kind }
            ) shouldBe
                listOf(PseudostateKind.INITIAL, PseudostateKind.DEEP_HISTORY)
        }

        test("submachines, connection points and deferrable triggers are not imported, the state stays simple") {
            val body =
                st(
                    "a",
                    attrs = "submachine=\"other\"",
                    inner =
                        "<connectionPoint xmi:type=\"uml:Pseudostate\" xmi:id=\"cp\" kind=\"entryPoint\"/>" +
                            "<deferrableTrigger xmi:type=\"uml:Trigger\" xmi:id=\"d\"/>",
                )
            val result =
                read(
                    sm(
                        body,
                        id = "sm",
                    ).replace(
                        "</packagedElement>",
                        "<connectionPoint xmi:type=\"uml:Pseudostate\" xmi:id=\"mcp\" kind=\"entryPoint\"/></packagedElement>",
                    ),
                )
            (
                result
                    .machines()
                    .single()
                    .vertices
                    .single() as UmlState
            ).substates shouldBe emptyList()
            result.hasWarning("submachine reference not imported") shouldBe true
            result.summary() shouldContain "1 x uml:Trigger"
            result.summary() shouldContain "uml:Pseudostate (connection point)"
        }

        test("only the first trigger is read, further triggers are counted") {
            val body =
                st("a") + st("b") +
                    tx(
                        "t",
                        "a",
                        "b",
                        "<trigger xmi:type=\"uml:Trigger\" xmi:id=\"g1\" name=\"one\"/><trigger xmi:type=\"uml:Trigger\" xmi:id=\"g2\" name=\"two\"/><trigger xmi:type=\"uml:Trigger\" xmi:id=\"g3\" name=\"three\"/>",
                    )
            val result = read(sm(body))
            result
                .machines()
                .single()
                .transitions
                .single()
                .trigger shouldBe "one"
            result.hasWarning("2 further trigger(s) left out") shouldBe true
        }

        test("a transition kind other than external is read as external with a warning") {
            val result = read(sm(st("a") + st("b") + tx("t", "a", "b", attrs = "kind=\"internal\"")))
            result
                .machines()
                .single()
                .transitions.size shouldBe 1
            result.hasWarning("transition kind 'internal' read as external") shouldBe true
        }

        test("call, change and any-receive events become trigger text with a warning") {
            val extra =
                "<packagedElement xmi:type=\"uml:CallEvent\" xmi:id=\"ce\" name=\"ping\"/>" +
                    "<packagedElement xmi:type=\"uml:ChangeEvent\" xmi:id=\"che\" name=\"changed\"/>"
            val body =
                st("a") + st("b") + tx("t1", "a", "b", trig("g1", "ce")) + tx("t2", "a", "b", trig("g2", "che"))
            val result = read(sm(body) + extra)
            result
                .machines()
                .single()
                .transitions
                .map { it.trigger } shouldBe listOf("ping", "changed")
            result.hasWarning("event kind uml:CallEvent read as trigger text") shouldBe true
            result.summary() shouldBe ""
        }

        test("a time event is read as a timer in milliseconds, other forms become trigger text") {
            fun timeEvent(
                id: String,
                relative: Boolean,
                expr: String,
            ) = "<packagedElement xmi:type=\"uml:TimeEvent\" xmi:id=\"$id\" name=\"$id\" isRelative=\"$relative\">" +
                "<when xmi:type=\"uml:TimeExpression\" xmi:id=\"$id.w\"><expr xmi:type=\"uml:OpaqueExpression\" xmi:id=\"$id.e\"><body>$expr</body></expr></when></packagedElement>"
            val extra = timeEvent("e1", true, "5000 ms") + timeEvent("e2", false, "1700000000000") + timeEvent("e3", true, "5 min")
            val body =
                st("a") + st("b") + tx("t1", "a", "b", trig("g1", "e1")) + tx("t2", "a", "b", trig("g2", "e2")) +
                    tx("t3", "a", "b", trig("g3", "e3"))
            val result = read(sm(body) + extra)
            val transitions = result.machines().single().transitions
            transitions[0].timer shouldBe UmlTimer.After(5000)
            transitions[1].timer shouldBe UmlTimer.At(1_700_000_000_000L)
            transitions[2].timer shouldBe null
            transitions[2].trigger shouldBe "e3"
            result.hasWarning("not in milliseconds") shouldBe true
        }

        test("several regions of a machine are merged into one with a warning") {
            val xml =
                "<packagedElement xmi:type=\"uml:StateMachine\" xmi:id=\"sm\" name=\"sm\">" +
                    "<region xmi:type=\"uml:Region\" xmi:id=\"r1\">${st("a")}</region>" +
                    "<region xmi:type=\"uml:Region\" xmi:id=\"r2\">${st("b")}</region></packagedElement>"
            val result = read(xml)
            result
                .machines()
                .single()
                .vertices
                .map { it.id } shouldBe listOf("a", "b")
            result.hasWarning("orthogonal regions of a state machine") shouldBe true
        }

        test("a guard is prose only if its specification says natural language, behaviours may be read from their name") {
            fun guard(language: String?) =
                "<guard xmi:type=\"uml:Constraint\" xmi:id=\"gd${language.orEmpty().length}\"><specification xmi:type=\"uml:OpaqueExpression\" xmi:id=\"sp${language.orEmpty().length}\">" +
                    (language?.let { "<language>$it</language>" }.orEmpty()) + "<body>x &gt; 1</body></specification></guard>"
            val body =
                st("a", inner = "<entry xmi:type=\"uml:Activity\" xmi:id=\"en\" name=\"doIt()\"/>") + st("b") +
                    tx("t1", "a", "b", guard(null)) + tx("t2", "a", "b", guard("natural language")) + tx("t3", "a", "b", guard("OCL"))
            val result = read(sm(body))
            val machine = result.machines().single()
            machine.transitions.map { it.guard } shouldBe listOf("x > 1", "x > 1", "x > 1")
            machine.transitions.map { it.guardIsProse } shouldBe listOf(false, true, false)
            (machine.vertices.first() as UmlState).entry shouldBe "doIt()"
            result.hasWarning("behaviour of kind uml:Activity read as text") shouldBe true
        }

        test("a transition across machines or onto a class is left out with a named reason") {
            val body = st("a") + tx("t1", "a", "other") + tx("t2", "a", "C")
            val result = read(sm(body) + sm(st("other"), id = "sm2") + clazz(id = "C"))
            result.machines().first { it.id == "sm" }.transitions shouldBe emptyList()
            result.hasWarning("not a vertex of this state machine") shouldBe true
        }

        test("a machine in a package stays in the package") {
            val xml =
                "<packagedElement xmi:type=\"uml:Package\" xmi:id=\"pk\" name=\"pk\">${sm(st("a"))}</packagedElement>"
            val result = read(xml)
            result
                .elements()
                .filterIsInstance<dev.kuml.uml.UmlPackage>()
                .single()
                .members
                .filterIsInstance<UmlStateMachine>()
                .size shouldBe
                1
        }

        test("signals and events no trigger used stay counted as left out, used ones do not") {
            val extra =
                "<packagedElement xmi:type=\"uml:Signal\" xmi:id=\"sig\" name=\"go\"/>" +
                    "<packagedElement xmi:type=\"uml:SignalEvent\" xmi:id=\"ev\" name=\"go\"><signal xmi:idref=\"sig\"/></packagedElement>" +
                    "<packagedElement xmi:type=\"uml:Signal\" xmi:id=\"unused\" name=\"unused\"/>"
            val body = st("a") + st("b") + tx("t", "a", "b", trig("g", "ev"))
            val result = read(sm(body) + extra)
            result.summary() shouldContain "left out 1 element(s): 1 x uml:Signal"
        }

        test("a duplicate state id leaves the second state out with a warning") {
            val result = read(sm(st("a") + st("a")))
            result
                .machines()
                .single()
                .vertices.size shouldBe 1
            result.hasWarning("already used by another state") shouldBe true
        }
    })
