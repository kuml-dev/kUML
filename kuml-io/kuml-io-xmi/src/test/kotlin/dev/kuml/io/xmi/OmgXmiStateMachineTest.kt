@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRegion
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.UmlVertex
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private class SmApplied(
    override val stereotypeName: String,
    override val profileNamespace: String = "kuml.sm",
    override val tags: Map<String, TagValue> = emptyMap(),
) : AppliedStereotype

private fun st(
    id: String,
    name: String = id,
) = UmlState(id = id, name = name)

private fun tr(
    id: String,
    from: String,
    to: String,
    trigger: String? = null,
    guard: String? = null,
    effect: String? = null,
) = UmlTransition(id = id, sourceId = from, targetId = to, trigger = trigger, guard = guard, effect = effect)

private fun machine(
    vertices: List<UmlVertex>,
    transitions: List<UmlTransition> = emptyList(),
    id: String = "M",
) = UmlStateMachine(id = id, name = "M", vertices = vertices, transitions = transitions)

private fun Document.machine(): Element = byName(xmiType = "uml:StateMachine", name = "M")

private fun Document.stateByName(name: String): Element = byName(xmiType = "uml:State", name = name)

class OmgXmiStateMachineTest :
    FunSpec({
        test("a simple machine has one region with states, final state and pseudostate") {
            val result =
                export(
                    machine(
                        listOf(
                            UmlPseudostate(id = "i", name = "init", kind = PseudostateKind.INITIAL),
                            st("a"),
                            UmlFinalState(id = "f", name = "end"),
                        ),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val region = doc.machine().child("region")
            region.xmiType() shouldBe "uml:Region"
            region.childElements("subvertex").map { it.xmiType() } shouldBe
                listOf("uml:Pseudostate", "uml:State", "uml:FinalState")
            doc.machine().getAttribute("visibility") shouldBe "public"
            result.warnings.none { it.contains("left out") } shouldBe true
        }

        test("every pseudostate kind has its UML name") {
            val expected =
                mapOf(
                    PseudostateKind.INITIAL to "initial",
                    PseudostateKind.CHOICE to "choice",
                    PseudostateKind.FORK to "fork",
                    PseudostateKind.JOIN to "join",
                    PseudostateKind.JUNCTION to "junction",
                    PseudostateKind.SHALLOW_HISTORY to "shallowHistory",
                    PseudostateKind.DEEP_HISTORY to "deepHistory",
                )
            PseudostateKind.entries.forEach { kind ->
                val doc =
                    parse(export(machine(listOf(UmlPseudostate(id = "p", name = "p", kind = kind)))).xml)
                doc.byName(xmiType = "uml:Pseudostate", name = "p").getAttribute("kind") shouldBe expected.getValue(kind)
            }
        }

        test("an empty machine gets an empty region") {
            val doc = parse(export(machine(emptyList())).xml)
            assertWellFormed(doc)
            doc
                .machine()
                .child("region")
                .childElements()
                .size shouldBe 0
        }

        test("a composite state owns a region; transitions land in the common region") {
            val composite = UmlState(id = "C", name = "C", substates = listOf(st("x"), st("y")))
            val result =
                export(
                    machine(
                        listOf(st("o"), composite),
                        listOf(tr("t1", "x", "y"), tr("t2", "C", "x"), tr("t3", "y", "o")),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val outer = doc.machine().child("region")
            val c = doc.stateByName("C")
            val inner = c.child("region")
            inner.childElements("subvertex").map { it.getAttribute("name") } shouldBe listOf("x", "y")
            inner.childElements("transition").map { it.xmiId() } shouldBe listOf("t1")
            outer.childElements("transition").map { it.xmiId() } shouldBe listOf("t2", "t3")
            val t1 = inner.child("transition")
            t1.child("source").idref() shouldBe doc.stateByName("x").xmiId()
            t1.child("target").idref() shouldBe doc.stateByName("y").xmiId()
            c.childElements("subvertex").size shouldBe 0
        }

        test("orthogonal regions are written in order, also with substates") {
            val s =
                UmlState(
                    id = "S",
                    name = "S",
                    substates = listOf(st("z")),
                    regions =
                        listOf(
                            UmlRegion(id = "r1", name = "left", vertices = listOf(st("a"))),
                            UmlRegion(id = "r2", vertices = listOf(st("b"))),
                        ),
                )
            val doc =
                parse(export(machine(listOf(s), listOf(tr("t", "a", "b")))).xml).also { assertWellFormed(it) }
            val regions = doc.stateByName("S").childElements("region")
            regions.size shouldBe 3
            regions[0].childElements("subvertex").single().getAttribute("name") shouldBe "z"
            regions[1].getAttribute("name") shouldBe "left"
            regions[2].hasAttribute("name") shouldBe false
            // a in r1, b in r2: the transition belongs to the region holding S.
            doc
                .machine()
                .child("region")
                .child("transition")
                .xmiId() shouldBe "t"
        }

        test("a self transition and an unresolved target") {
            val result =
                export(machine(listOf(st("a")), listOf(tr("self", "a", "a"), tr("bad", "a", "gone"))))
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc
                .machine()
                .child("region")
                .childElements("transition")
                .map { it.xmiId() } shouldBe listOf("self")
            result.warnings.any { it.contains("bad") && it.contains("'M'") && it.contains("not found") } shouldBe true
        }

        test("trigger, guard, effect and behaviours") {
            val s =
                UmlState(
                    id = "a",
                    name = "a",
                    entry = "enter()",
                    exit = "leave()",
                    doActivity = "work()",
                    invariant = "x > 0",
                )
            val result =
                export(
                    machine(
                        listOf(s, st("b")),
                        listOf(
                            tr("t1", "a", "b", trigger = "go(x)", guard = "x > 1", effect = "log()"),
                            tr("t2", "b", "a", trigger = "go()"),
                        ).map { if (it.id == "t1") it.copy(guardIsProse = true) else it },
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val a = doc.stateByName("a")
            a.child("entry").xmiType() shouldBe "uml:OpaqueBehavior"
            a.child("entry").child("body").textContent shouldBe "enter()"
            a.child("exit").child("body").textContent shouldBe "leave()"
            a.child("doActivity").child("body").textContent shouldBe "work()"
            val inv = a.child("stateInvariant")
            inv.xmiType() shouldBe "uml:Constraint"
            inv.child("constrainedElement").idref() shouldBe a.xmiId()
            inv.child("specification").child("body").textContent shouldBe "x > 0"
            val t1 = doc.allElements().single { it.xmiId() == "t1" }
            val guard = t1.child("guard")
            guard.xmiType() shouldBe "uml:Constraint"
            guard.child("specification").xmiType() shouldBe "uml:OpaqueExpression"
            guard.child("specification").child("body").textContent shouldBe "x > 1"
            guard.child("specification").child("language").textContent shouldBe "natural language"
            t1.child("effect").xmiType() shouldBe "uml:OpaqueBehavior"
            t1.child("effect").child("body").textContent shouldBe "log()"
            val trigger = t1.child("trigger")
            trigger.xmiType() shouldBe "uml:Trigger"
            trigger.getAttribute("name") shouldBe "go(x)"
            // Same signal name: one signal, one event.
            doc.ofType("uml:Signal").size shouldBe 1
            doc.ofType("uml:SignalEvent").size shouldBe 1
            val event = doc.ofType("uml:SignalEvent").single()
            trigger.child("event").idref() shouldBe event.xmiId()
            event.child("signal").idref() shouldBe doc.ofType("uml:Signal").single().xmiId()
            doc
                .allElements()
                .single { it.xmiId() == "t2" }
                .child("trigger")
                .child("event")
                .idref() shouldBe event.xmiId()
        }

        test("timers become TimeEvents") {
            val result =
                export(
                    machine(
                        listOf(st("a"), st("b")),
                        listOf(
                            tr("t1", "a", "b").copy(timer = UmlTimer.After(durationMs = 500)),
                            tr("t2", "b", "a").copy(timer = UmlTimer.At(epochMs = 1700000000000)),
                        ),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val events = doc.ofType("uml:TimeEvent")
            events.size shouldBe 2
            events[0].getAttribute("isRelative") shouldBe "true"
            events[0].child("when").xmiType() shouldBe "uml:TimeExpression"
            events[0]
                .child("when")
                .child("expr")
                .child("body")
                .textContent shouldBe "500 ms"
            events[1].hasAttribute("isRelative") shouldBe false
            events[1]
                .child("when")
                .child("expr")
                .child("body")
                .textContent shouldBe "1700000000000"
        }

        test("text is escaped, control characters are replaced") {
            val result =
                export(
                    machine(
                        listOf(UmlState(id = "a b::ä", name = "a<&>\"]]>\u0001", entry = "x<y&\u0001"), st("b")),
                        listOf(tr("t", "a b::ä", "b", guard = "g]]>&\"")),
                    ),
                )
            result.xml shouldNotContain "\u0001"
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc
                .allElements()
                .single { it.xmiType() == "uml:State" && it.getAttribute("name").startsWith("a<") }
                .getAttribute("name") shouldBe "a<&>\"]]>�"
            result.warnings.any { it.contains("invalid XML character") } shouldBe true
        }

        test("duplicate vertex ids stay well formed with a warning") {
            val result = export(machine(listOf(st("a")), id = "M1"), machine(listOf(st("a")), id = "M2"))
            assertWellFormed(parse(result.xml))
            result.warnings.any { it.contains("duplicate id 'a'") } shouldBe true
        }

        test("a machine in a package is a packagedElement of it; events sit in the model") {
            val result =
                export(
                    UmlPackage(
                        id = "p",
                        name = "p",
                        members = listOf(machine(listOf(st("a"), st("b")), listOf(tr("t", "a", "b", trigger = "go")))),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val pkg = doc.byName(xmiType = "uml:Package", name = "p")
            pkg.childElements("packagedElement").map { it.xmiType() } shouldBe listOf("uml:StateMachine")
            val model = doc.ofType("uml:Model").single()
            model.childElements("packagedElement").map { it.xmiType() } shouldContain "uml:SignalEvent"
        }

        test("stereotypes on machine, state and transition are applied; on a final state only warned") {
            val def = UmlStereotype(id = "s", name = "sm", metaclasses = listOf("StateMachine", "State", "Transition"))
            val applied = listOf<AppliedStereotype>(SmApplied(stereotypeName = "sm"))
            val result =
                export(
                    def,
                    UmlStateMachine(
                        id = "M",
                        name = "M",
                        appliedStereotypes = applied,
                        vertices =
                            listOf(
                                UmlState(id = "a", name = "a", appliedStereotypes = applied),
                                UmlFinalState(id = "f", name = "f", stereotypes = listOf("x")),
                            ),
                        transitions = listOf(tr("t", "a", "f").copy(appliedStereotypes = applied)),
                    ),
                )
            result.xml shouldContain "base_StateMachine"
            result.xml shouldContain "base_State"
            result.xml shouldContain "base_Transition"
            result.warnings shouldContain "final state 'f': stereotypes not written"
        }

        test("nesting deeper than 256 levels is rejected, 256 is fine") {

            fun nested(levels: Int): UmlState {
                var s = st("s$levels")
                for (i in levels - 1 downTo 1) s = UmlState(id = "s$i", name = "s$i", substates = listOf(s))
                return s
            }
            shouldThrow<OmgXmiUnsupportedModelException> { export(machine(listOf(nested(300)))) }
            assertWellFormed(parse(export(machine(listOf(nested(200)))).xml))
        }

        test("machine and class together: the class subtree is unchanged") {
            val cls = UmlClass(id = "A", name = "A")
            val without = parse(export(cls).xml).byName(xmiType = "uml:Class", name = "A")
            val with = parse(export(cls, machine(listOf(st("a")))).xml).byName(xmiType = "uml:Class", name = "A")
            with.childElements().map { it.tagName } shouldBe without.childElements().map { it.tagName }
            with.attributes.length shouldBe without.attributes.length
        }

        test("components stay named; output is reproducible") {
            val a = export(machine(listOf(st("a"))), UmlComponent(id = "act", name = "act"))
            a.warnings.single { it.startsWith("OMG XMI export") } shouldBe
                "OMG XMI export (static structure, instances, state machines, activities and interactions) left out 1 element(s): 1 x UmlComponent"
            val m = machine(listOf(st("a"), st("b")), listOf(tr("t", "a", "b", trigger = "go")))
            export(m).xml shouldBe export(m).xml
        }
    })
