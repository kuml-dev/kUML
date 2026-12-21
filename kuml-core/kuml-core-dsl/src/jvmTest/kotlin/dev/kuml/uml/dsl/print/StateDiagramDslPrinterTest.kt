@file:Suppress("ktlint:standard:max-line-length", "RequireNamedArguments")

package dev.kuml.uml.dsl.print

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.TransitionMetadataKeys
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRegion
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun diagramOf(vararg elements: dev.kuml.core.model.KumlElement) =
    KumlDiagram(id = "D", name = "D", type = DiagramType.STATE, elements = elements.toList())

class StateDiagramDslPrinterTest :
    FunSpec({
        test("a small machine is printed as a golden script") {
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = "M",
                    vertices =
                        listOf(
                            UmlPseudostate(id = "i", name = "start", kind = PseudostateKind.INITIAL),
                            UmlState(
                                id = "a",
                                name = "A",
                                entry = "enter()",
                                exit = "leave()",
                                doActivity = "run()",
                                invariant = "x > 0",
                                stereotypes = listOf("s"),
                            ),
                            UmlState(id = "b", name = "B"),
                            UmlFinalState(id = "f", name = "End"),
                        ),
                    transitions =
                        listOf(
                            UmlTransition(id = "t1", sourceId = "i", targetId = "a"),
                            UmlTransition(id = "t2", sourceId = "a", targetId = "b", trigger = "go()", guard = "[ok]", effect = "log()"),
                            UmlTransition(id = "t3", sourceId = "b", targetId = "f", trigger = "done()"),
                        ),
                )
            UmlModelDslPrinter.print(diagramOf(machine)) shouldBe
                """
                stateDiagram(name = "M") {
                    initialState(name = "start", id = "i")
                    state(name = "A", id = "a") {
                        entry = "enter()"
                        exit = "leave()"
                        doActivity = "run()"
                        invariant = "x > 0"
                        stereotypes += "s"
                    }
                    state(name = "B", id = "b")
                    finalState(name = "End", id = "f")
                    transitionByIds(sourceId = "i", targetId = "a", explicitId = "t1")
                    transitionByIds(sourceId = "a", targetId = "b", explicitId = "t2") {
                        trigger = "go()"
                        guard = "[ok]"
                        effect = "log()"
                    }
                    transitionByIds(sourceId = "b", targetId = "f", explicitId = "t3") {
                        trigger = "done()"
                    }
                }

                """.trimIndent()
        }

        test("every pseudostate kind has its function") {
            val kinds = PseudostateKind.entries
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = "M",
                    vertices = kinds.map { UmlPseudostate(id = "p${it.name}", name = it.name, kind = it) },
                )
            val out = UmlModelDslPrinter.print(diagramOf(machine))
            for (call in listOf("initialState", "choice", "fork", "join", "junction", "shallowHistory", "deepHistory")) {
                out shouldContain "    $call(name = "
            }
        }

        test("a composite state prints its substates nested, an empty composite becomes a simple state") {
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = "M",
                    vertices =
                        listOf(
                            UmlState(
                                id = "c",
                                name = "C",
                                entry = "e()",
                                substates =
                                    listOf(
                                        UmlState(id = "c1", name = "C1", substates = listOf(UmlState(id = "c11", name = "C11"))),
                                        UmlPseudostate(id = "h", name = "H", kind = PseudostateKind.SHALLOW_HISTORY),
                                    ),
                            ),
                            UmlState(id = "e", name = "Empty"),
                        ),
                    transitions = listOf(UmlTransition(id = "t", sourceId = "c11", targetId = "e")),
                )
            val out = UmlModelDslPrinter.print(diagramOf(machine))
            out shouldContain
                "    compositeState(name = \"C\", id = \"c\") {\n        entry = \"e()\"\n        compositeState(name = \"C1\", id = \"c1\") {\n            state(name = \"C11\", id = \"c11\")\n        }\n        shallowHistory(name = \"H\", id = \"h\")\n    }\n"
            out shouldContain "    state(name = \"Empty\", id = \"e\")\n"
            out shouldContain "transitionByIds(sourceId = \"c11\", targetId = \"e\", explicitId = \"t\")"
        }

        test("regions, timers, prose guards and edges to unprinted vertices are reported as TODO lines") {
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = "M",
                    vertices =
                        listOf(
                            UmlState(
                                id = "p",
                                name = "P",
                                regions = listOf(UmlRegion(id = "r1", name = "Left", vertices = listOf(UmlState(id = "l", name = "L")))),
                            ),
                            UmlState(id = "q", name = "Q"),
                        ),
                    transitions =
                        listOf(
                            UmlTransition(id = "inner", sourceId = "l", targetId = "q"),
                            UmlTransition(id = "timed", sourceId = "p", targetId = "q", timer = UmlTimer.After(5000)),
                            UmlTransition(id = "at", sourceId = "q", targetId = "p", timer = UmlTimer.At(42)),
                            UmlTransition(id = "prose", sourceId = "q", targetId = "q", guard = "free text", guardIsProse = true),
                        ),
                )
            val out = UmlModelDslPrinter.print(diagramOf(machine))
            out shouldContain "// TODO: region \"Left\" (id = \"r1\", 1 vertices) of state \"P\" is not represented"
            out shouldContain "// TODO: transition \"inner\" (\"l\" -> \"q\") of \"M\" is not printed"
            out shouldContain "// TODO: timer after 5000 ms of transition \"timed\" is not represented"
            out shouldContain "// TODO: timer at epoch 42 ms of transition \"at\" is not represented"
            out shouldContain "// TODO: the guard of transition \"prose\" is free text"
            out shouldContain "transitionByIds(sourceId = \"p\", targetId = \"q\", explicitId = \"timed\")"
            out shouldNotContain "state(name = \"L\""
        }

        test("a name with quotes, dollar signs and line breaks is escaped, never executable") {
            val evil = "a\"b\$c\nd\u2028e}"
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = evil,
                    vertices = listOf(UmlState(id = "x", name = evil, entry = evil, regions = listOf(UmlRegion(id = evil, name = evil)))),
                    transitions =
                        listOf(
                            UmlTransition(
                                id = "t",
                                sourceId = "x",
                                targetId = "missing\nrm -rf",
                                trigger = evil,
                                timer = UmlTimer.After(1),
                            ),
                        ),
                )
            val out = UmlModelDslPrinter.print(diagramOf(machine))
            out shouldContain "name = \"a\\\"b\\\$c\\nd\u2028e}\""
            for (line in out.lines()) {
                val trimmed = line.trim()
                val isComment = trimmed.startsWith("//")
                if (isComment) {
                    (trimmed.contains('\u2028') || trimmed.contains('\u0085') || trimmed.contains('\u2029')) shouldBe false
                }
            }
            // every line is a declaration, a closing brace, a property or a one-line comment
            out.lines().filter { it.isNotBlank() }.forEach { line ->
                val t = line.trim()
                (
                    t.startsWith("//") ||
                        t == "}" ||
                        t.startsWith("stateDiagram(") ||
                        t.startsWith("state(") ||
                        t.startsWith("entry = ") ||
                        t.startsWith("trigger = ") ||
                        t.startsWith("transitionByIds(")
                ) shouldBe
                    true
            }
        }

        test("states nested deeper than the print depth are cut with a TODO") {
            var state: UmlState = UmlState(id = "leaf", name = "leaf")
            for (i in 1..300) state = UmlState(id = "s$i", name = "s$i", substates = listOf(state))
            val out = UmlModelDslPrinter.print(diagramOf(UmlStateMachine(id = "M", name = "M", vertices = listOf(state))))
            out shouldContain "nested deeper than 256 levels and not printed"
            out.lines().count { it.contains("compositeState(") } shouldBe 255
        }

        test("a diagram without a machine, a second machine and foreign elements are reported") {
            UmlModelDslPrinter.print(diagramOf()) shouldContain "// TODO: the diagram contains no state machine"
            val out =
                UmlModelDslPrinter.print(
                    diagramOf(UmlStateMachine(id = "A", name = "A"), UmlStateMachine(id = "B", name = "B"), UmlClass(id = "C", name = "C")),
                )
            out shouldContain "// TODO: state machine \"B\" (id = \"B\") is not printed"
            out shouldContain "1 element(s) of the diagram that are not state machines are not printed"
        }

        test("machine id, visibility and metadata that the DSL cannot say are reported") {
            val out =
                UmlModelDslPrinter.print(
                    diagramOf(
                        UmlStateMachine(
                            id = "_abc123",
                            name = "Door",
                            visibility = Visibility.PRIVATE,
                            vertices =
                                listOf(
                                    UmlState(
                                        id = "a",
                                        name = "A",
                                        visibility = Visibility.PROTECTED,
                                        metadata =
                                            mapOf(
                                                "x" to KumlMetaValue.Flag(true),
                                            ),
                                    ),
                                    UmlState(id = "b", name = "B"),
                                ),
                            transitions = listOf(UmlTransition(id = "t", sourceId = "a", targetId = "b")),
                        ),
                    ),
                )
            out shouldContain "// TODO: the id \"_abc123\" of state machine \"Door\""
            out shouldContain "the visibility private of state machine \"Door\" is not printed"
            out shouldContain "the visibility protected of state \"A\" is not printed"
            out shouldContain "metadata (layout hints) of state \"A\" are not printed: \"x\""
        }

        test("the protected flag of a transition is printed, other metadata is reported") {
            val machine =
                UmlStateMachine(
                    id = "M",
                    name = "M",
                    vertices = listOf(UmlState(id = "a", name = "A"), UmlState(id = "b", name = "B")),
                    transitions =
                        listOf(
                            UmlTransition(
                                id = "t",
                                sourceId = "a",
                                targetId = "b",
                                metadata =
                                    mapOf(
                                        TransitionMetadataKeys.PROTECTED to KumlMetaValue.Flag(true),
                                        "k" to KumlMetaValue.Flag(true),
                                    ),
                            ),
                        ),
                )
            val out = UmlModelDslPrinter.print(diagramOf(machine))
            out shouldContain "protected = true"
            out shouldContain "metadata of transition \"t\" are not printed: \"k\""
        }

        test("the other diagram types keep their printers") {
            val cls =
                UmlModelDslPrinter.print(
                    KumlDiagram(id = "D", name = "D", type = DiagramType.CLASS, elements = listOf(UmlClass(id = "C", name = "C"))),
                )
            cls shouldContain "classDiagram(name = \"D\")"
            val dep = UmlModelDslPrinter.print(KumlDiagram(id = "D", name = "D", type = DiagramType.DEPLOYMENT, elements = emptyList()))
            dep shouldContain "deploymentDiagram(name = \"D\")"
        }
    })
