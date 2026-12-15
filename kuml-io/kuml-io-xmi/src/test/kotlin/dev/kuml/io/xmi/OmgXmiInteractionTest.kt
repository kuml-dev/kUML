@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.InteractionOperator
import dev.kuml.uml.MessageSort
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCombinedFragment
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlInteractionOperand
import dev.kuml.uml.UmlLifeline
import dev.kuml.uml.UmlMessage
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlTypeRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private fun ll(
    id: String,
    name: String = id,
    represents: UmlTypeRef? = null,
    isActor: Boolean = false,
) = UmlLifeline(id = id, name = name, represents = represents, isActor = isActor)

private fun msg(
    id: String,
    from: String,
    to: String,
    seq: Int,
    sort: MessageSort = MessageSort.SYNC_CALL,
    label: String = id,
) = UmlMessage(id = id, label = label, fromLifelineId = from, toLifelineId = to, sort = sort, sequence = seq)

private fun frag(
    id: String,
    operator: InteractionOperator,
    vararg operands: UmlInteractionOperand,
) = UmlCombinedFragment(id = id, operator = operator, operands = operands.toList())

private fun op(
    guard: String? = null,
    messages: List<String> = emptyList(),
    fragments: List<String> = emptyList(),
) = UmlInteractionOperand(guard = guard, messageIds = messages, fragmentIds = fragments)

private fun inter(
    lifelines: List<UmlLifeline> = listOf(ll("a"), ll("b")),
    messages: List<UmlMessage> = emptyList(),
    fragments: List<UmlCombinedFragment> = emptyList(),
    id: String = "I",
) = UmlInteraction(id = id, name = id, lifelines = lifelines, messages = messages, fragments = fragments)

private fun Document.interaction(name: String = "I"): Element = byName(xmiType = "uml:Interaction", name = name)

private fun Document.element(id: String): Element = allElements().first { it.xmiId() == id }

private fun Element.fragments(): List<Element> = childElements("fragment")

/** Parses, checks the global invariants (unique ids, resolving idrefs, well-formedness) and returns the document. */
private fun checked(result: OmgXmiResult): Document {
    val doc = parse(result.xml)
    assertWellFormed(doc)
    result.xml.none { it.code < 0x20 && it != '\n' && it != '\t' && it != '\r' } shouldBe true
    return doc
}

class OmgXmiInteractionTest :
    FunSpec({
        test("lifelines, messages, sorts and occurrences are written; coveredBy is the inverse of covered") {
            val doc =
                checked(
                    export(
                        inter(
                            lifelines = listOf(ll("a"), ll("b"), ll("c")),
                            messages =
                                listOf(
                                    msg("m1", "a", "b", 1, MessageSort.SYNC_CALL),
                                    msg("m2", "b", "a", 2, MessageSort.REPLY),
                                    msg("m3", "a", "c", 3, MessageSort.ASYNC_CALL),
                                    msg("m4", "a", "c", 4, MessageSort.CREATE),
                                    msg("m5", "a", "c", 5, MessageSort.DELETE),
                                ),
                        ),
                    ),
                )
            val interaction = doc.interaction()
            interaction.childElements("lifeline").map { it.getAttribute("name") } shouldBe listOf("a", "b", "c")
            val sorts = interaction.childElements("message").associate { it.getAttribute("name") to it.getAttribute("messageSort") }
            sorts shouldBe
                mapOf("m1" to "synchCall", "m2" to "reply", "m3" to "asynchCall", "m4" to "createMessage", "m5" to "deleteMessage")
            for (m in interaction.childElements("message")) {
                val send = doc.element(m.child("sendEvent").idref())
                val receive = doc.element(m.child("receiveEvent").idref())
                send.xmiType() shouldBe "uml:MessageOccurrenceSpecification"
                receive.xmiType() shouldBe
                    if (m.getAttribute("name") == "m5") "uml:DestructionOccurrenceSpecification" else "uml:MessageOccurrenceSpecification"
            }
            val m1 = interaction.childElements("message").first { it.getAttribute("name") == "m1" }
            val a = interaction.childElements("lifeline").first { it.getAttribute("name") == "a" }
            val b = interaction.childElements("lifeline").first { it.getAttribute("name") == "b" }
            doc.element(m1.child("sendEvent").idref()).child("covered").idref() shouldBe a.xmiId()
            doc.element(m1.child("receiveEvent").idref()).child("covered").idref() shouldBe b.xmiId()
            for (lifeline in interaction.childElements("lifeline")) {
                val inverse =
                    interaction
                        .fragments()
                        .filter { f -> f.childElements("covered").any { it.idref() == lifeline.xmiId() } }
                        .map { it.xmiId() }
                        .toSet()
                lifeline.childElements("coveredBy").map { it.idref() }.toSet() shouldBe inverse
            }
        }

        test("an alt fragment owns its operands' occurrences, writes guards and is placed by sequence") {
            val doc =
                checked(
                    export(
                        inter(
                            messages = (1..4).map { msg("m$it", "a", "b", it) },
                            fragments =
                                listOf(
                                    frag(
                                        "f1",
                                        InteractionOperator.ALT,
                                        op("[x > 1]", messages = listOf("m2")),
                                        op("else", messages = listOf("m3")),
                                    ),
                                ),
                        ),
                    ),
                )
            val interaction = doc.interaction()
            interaction.fragments().map { it.xmiType().substringAfter("uml:") + ":" + it.xmiId() } shouldBe
                listOf(
                    "MessageOccurrenceSpecification:m1.send",
                    "MessageOccurrenceSpecification:m1.receive",
                    "CombinedFragment:f1",
                    "MessageOccurrenceSpecification:m4.send",
                    "MessageOccurrenceSpecification:m4.receive",
                )
            val f1 = interaction.fragments().first { it.xmiType() == "uml:CombinedFragment" }
            f1.getAttribute("interactionOperator") shouldBe "alt"
            val operands = f1.childElements("operand")
            operands.size shouldBe 2
            operands[0].fragments().map { it.xmiId() } shouldBe listOf("m2.send", "m2.receive")
            val guard = operands[0].child("guard")
            guard.xmiType() shouldBe "uml:InteractionConstraint"
            guard.child("specification").xmiType() shouldBe "uml:OpaqueExpression"
            guard.child("specification").child("body").textContent shouldBe "x > 1"
            operands[1]
                .child("guard")
                .child("specification")
                .child("body")
                .textContent shouldBe "else"
            f1.childElements("covered").map { it.idref() }.toSet() shouldBe setOf("a", "b")
        }

        test("nested fragments are owned by the operand and cover the lifelines of their messages") {
            val doc =
                checked(
                    export(
                        inter(
                            lifelines = listOf(ll("a"), ll("b"), ll("c")),
                            messages = listOf(msg("m1", "a", "b", 1), msg("m2", "a", "c", 2)),
                            fragments =
                                listOf(
                                    frag("opt", InteractionOperator.OPT, op("ok", messages = listOf("m2"))),
                                    frag("loop", InteractionOperator.LOOP, op("n", messages = listOf("m1"), fragments = listOf("opt"))),
                                ),
                        ),
                    ),
                )
            val interaction = doc.interaction()
            interaction.fragments().map { it.xmiId() } shouldBe listOf("loop")
            val loop = interaction.fragments().single()
            val inner = loop.child("operand").fragments()
            inner.map { it.xmiId() } shouldBe listOf("m1.send", "m1.receive", "opt")
            loop.childElements("covered").map { it.idref() }.toSet() shouldBe setOf("a", "b", "c")
            doc
                .element("opt")
                .child("operand")
                .fragments()
                .map { it.xmiId() } shouldBe listOf("m2.send", "m2.receive")
        }

        test("par and break are written with their operator") {
            val doc =
                checked(
                    export(
                        inter(
                            messages = listOf(msg("m1", "a", "b", 1), msg("m2", "b", "a", 2)),
                            fragments =
                                listOf(
                                    frag("p", InteractionOperator.PAR, op(messages = listOf("m1")), op(messages = listOf("m2"))),
                                    frag("br", InteractionOperator.BREAK, op("stop")),
                                ),
                        ),
                    ),
                )
            doc.element("p").getAttribute("interactionOperator") shouldBe "par"
            doc.element("br").getAttribute("interactionOperator") shouldBe "break"
        }

        test("multiplicity violations and empty fragments are written and named") {
            val result =
                export(
                    inter(
                        messages = listOf(msg("m1", "a", "b", 1)),
                        fragments =
                            listOf(
                                frag("o", InteractionOperator.OPT, op(messages = listOf("m1")), op()),
                                frag("e", InteractionOperator.ALT),
                                frag("one", InteractionOperator.ALT, op()),
                            ),
                    ),
                )
            checked(result)
            result.warnings.any { it.contains("combined fragment 'o'") && it.contains("2 operands") } shouldBe true
            result.warnings.any { it.contains("combined fragment 'e'") && it.contains("no operand") } shouldBe true
            result.warnings.any { it.contains("combined fragment 'one'") && it.contains("fewer than two") } shouldBe true
        }

        test("an interaction in a package is written under that package") {
            val doc =
                checked(export(UmlPackage(id = "pk", name = "pk", members = listOf(inter(messages = listOf(msg("m1", "a", "b", 1)))))))
            doc
                .byName(xmiType = "uml:Package", name = "pk")
                .childElements("packagedElement")
                .single()
                .xmiType() shouldBe "uml:Interaction"
        }

        test("represents becomes a property typed by the classifier; unresolved types and actors are named") {
            val result =
                export(
                    UmlClass(id = "C", name = "Order"),
                    inter(
                        lifelines =
                            listOf(
                                ll("l1", represents = UmlTypeRef(name = "Order", referencedId = "C")),
                                ll("l2", represents = UmlTypeRef(name = "Order")),
                                ll("l3", represents = UmlTypeRef(name = "Ghost"), isActor = true),
                            ),
                    ),
                )
            val doc = checked(result)
            val interaction = doc.interaction()
            val properties = interaction.childElements("ownedAttribute")
            properties.size shouldBe 2
            for (p in properties) doc.element(p.child("type").idref()).getAttribute("name") shouldBe "Order"
            val l1 = interaction.childElements("lifeline").first { it.getAttribute("name") == "l1" }
            doc.element(l1.child("represents").idref()).tagName shouldBe "ownedAttribute"
            val l3 = interaction.childElements("lifeline").first { it.getAttribute("name") == "l3" }
            l3.childElements("represents").size shouldBe 0
            result.warnings.any { it.contains("represents 'Ghost', which is not an exported classifier") } shouldBe true
            result.warnings.any { it.contains("actor flag of 1 lifeline") } shouldBe true
            // A type without a matching classifier must not create a local primitive as a side effect.
            result.xml shouldNotContain "Ghost\""
        }

        test("comments and dependencies can anchor on lifelines and messages") {
            val doc =
                checked(
                    export(
                        inter(messages = listOf(msg("m1", "a", "b", 1))),
                        UmlComment(id = "c1", body = "x"),
                        UmlCommentLink(id = "cl1", commentId = "c1", annotatedElementId = "m1"),
                        UmlComment(id = "c2", body = "y"),
                        UmlCommentLink(id = "cl2", commentId = "c2", annotatedElementId = "a"),
                        UmlDependency(id = "d", clientId = "a", supplierId = "b"),
                    ),
                )
            doc.ofType("uml:Comment").size shouldBe 2
            doc.ofType("uml:Dependency").size shouldBe 1
        }

        test("hostile text is escaped and replaced; guards and warnings are shortened") {
            val hostile = "a & <b> \"q\" ]]> \u0001\u0007 end"
            val long = "g".repeat(10_000)
            val result =
                export(
                    UmlClass(id = "C", name = "C"),
                    UmlInteraction(
                        id = "I",
                        name = hostile,
                        lifelines = listOf(ll("a", name = hostile), ll("b")),
                        messages = listOf(msg("m1", "a", "b", 1, label = hostile), msg("m2", "a", "ghost$long", 2)),
                        fragments = listOf(frag("f", InteractionOperator.OPT, op(hostile + long, messages = listOf("m1", "nope$long")))),
                    ),
                )
            val doc = checked(result)
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
            result.warnings.all { it.length < 600 } shouldBe true
            doc.element("a").getAttribute("name") shouldContain "a & <b>"
            result.xml shouldNotContain "]]> "
        }

        test("odd ids become NCNames and stay unique, including a collision with a synthetic id") {
            val result =
                export(
                    inter(
                        lifelines = listOf(ll("1 a/b"), ll("b:c")),
                        messages = listOf(msg("m1", "1 a/b", "b:c", 1), msg("m1.send", "b:c", "1 a/b", 2)),
                    ),
                )
            checked(result)
        }

        test("duplicate, unknown and cyclic references are named and everything is placed once") {
            val result =
                export(
                    inter(
                        lifelines = listOf(ll("a"), ll("b"), ll("a")),
                        messages =
                            listOf(
                                msg("m1", "a", "b", 1),
                                msg("m1", "a", "b", 2),
                                msg("m2", "a", "unknown", 3),
                                msg("m3", "b", "a", -5),
                                msg("m4", "b", "a", -5),
                            ),
                        fragments =
                            listOf(
                                frag(
                                    "x",
                                    InteractionOperator.OPT,
                                    op(messages = listOf("m1", "m1", "m2", "zz"), fragments = listOf("y", "x", "nope")),
                                ),
                                frag("y", InteractionOperator.OPT, op(messages = listOf("m3"), fragments = listOf("x"))),
                                frag("x", InteractionOperator.OPT, op()),
                            ),
                    ),
                )
            val doc = checked(result)
            doc.interaction().childElements("lifeline").size shouldBe 2
            doc.interaction().childElements("message").size shouldBe 3
            doc.ofType("uml:CombinedFragment").size shouldBe 2
            result.warnings.any { it.contains("second lifeline 'a'") } shouldBe true
            result.warnings.any { it.contains("second message 'm1'") } shouldBe true
            result.warnings.any { it.contains("Message 'm2' was left out") } shouldBe true
            result.warnings.any { it.contains("second combined fragment 'x'") } shouldBe true
            result.warnings.any { it.contains("names message 'zz'") || it.contains("message 'm1', which is unknown") } shouldBe true
            result.warnings.any { it.contains("names fragment 'nope'") } shouldBe true
            // Each message occurrence pair exists exactly once.
            doc.allElements().count { it.xmiId() == "m1.send" } shouldBe 1
        }

        test("a cycle without a top-level fragment is broken and written at the top level") {
            val result =
                export(
                    inter(
                        messages = listOf(msg("m1", "a", "b", 1)),
                        fragments =
                            listOf(
                                frag("p", InteractionOperator.OPT, op(fragments = listOf("q"))),
                                frag("q", InteractionOperator.OPT, op(messages = listOf("m1"), fragments = listOf("p"))),
                            ),
                    ),
                )
            val doc = checked(result)
            doc.ofType("uml:CombinedFragment").size shouldBe 2
            result.warnings.any { it.contains("reference cycle") } shouldBe true
        }

        test("nesting deeper than the limit is rejected") {
            val depth = OmgXmi.MAX_PACKAGE_DEPTH + 5
            val fragments =
                (0 until depth).map { i ->
                    frag("f$i", InteractionOperator.OPT, if (i + 1 < depth) op(fragments = listOf("f${i + 1}")) else op())
                }
            shouldThrow<OmgXmiUnsupportedModelException> { export(inter(fragments = fragments)) }.message!! shouldContain "nested deeper"
            val shallow =
                (0 until 50).map { i ->
                    frag(
                        "f$i",
                        InteractionOperator.OPT,
                        if (i + 1 <
                            50
                        ) {
                            op(fragments = listOf("f${i + 1}"))
                        } else {
                            op()
                        },
                    )
                }
            checked(export(inter(fragments = shallow)))
        }

        test("caps: lifelines, messages and fragments are limited, named and fast") {
            val lifelines = (0 until 600).map { ll("l$it") }
            val messages = (0 until 10_500).map { msg("m$it", "l${it % 500}", "l${(it + 1) % 500}", it) }
            val fragments = (0 until 2_100).map { frag("f$it", InteractionOperator.OPT, op(messages = listOf("m$it"))) }
            val started = System.nanoTime()
            val result = export(inter(lifelines = lifelines, messages = messages, fragments = fragments))
            val doc = checked(result)
            val seconds = (System.nanoTime() - started) / 1e9
            (seconds < 60) shouldBe true
            doc.interaction().childElements("lifeline").size shouldBe 500
            doc.interaction().childElements("message").size shouldBe 10_000
            doc.ofType("uml:CombinedFragment").size shouldBe 2_000
            result.warnings shouldContain "interaction 'I' has 100 lifeline(s) beyond the limit of 500; left out"
            result.warnings shouldContain "interaction 'I' has 500 message(s) beyond the limit of 10000; left out"
            result.warnings shouldContain "interaction 'I' has 100 combined fragment(s) beyond the limit of 2000; left out"
            (result.warnings.size < 200) shouldBe true
        }

        test("operands beyond the limit are left out") {
            val operands = (0 until 70).map { op("g$it") }
            val result =
                export(inter(fragments = listOf(UmlCombinedFragment(id = "f", operator = InteractionOperator.ALT, operands = operands))))
            checked(result).element("f").childElements("operand").size shouldBe 64
            result.warnings.any { it.contains("6 operand(s) beyond the limit of 64") } shouldBe true
        }

        test("summary line, interaction-only diagrams and the fall-through") {
            checked(export(inter()))
            val result = export(inter(), UmlComponent(id = "k", name = "k"))
            result.warnings.single { it.startsWith("OMG XMI export") } shouldBe
                "OMG XMI export (static structure, instances, state machines, activities and interactions) left out 1 element(s): 1 x UmlComponent"
            val top = export(UmlClass(id = "C", name = "C"), ll("x"), msg("m", "x", "x", 1))
            top.warnings.single { it.startsWith("OMG XMI export") } shouldContain "1 x UmlLifeline"
            top.warnings.single { it.startsWith("OMG XMI export") } shouldContain "1 x UmlMessage"
        }

        test("the output is reproducible") {
            val model =
                inter(
                    messages = listOf(msg("m1", "a", "b", 1)),
                    fragments = listOf(frag("f", InteractionOperator.OPT, op("g", listOf("m1")))),
                )
            export(model).xml shouldBe export(model).xml
        }
    })
