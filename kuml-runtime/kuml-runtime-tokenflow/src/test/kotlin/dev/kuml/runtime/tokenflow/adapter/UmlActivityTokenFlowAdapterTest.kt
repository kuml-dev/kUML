package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.runtime.tokenflow.GatewayFamily
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class UmlActivityTokenFlowAdapterTest :
    FunSpec({
        fun n(
            id: String,
            kind: UmlActivityNodeKind,
            metadata: Map<String, KumlMetaValue> = emptyMap(),
        ) = UmlActivityNode(id = id, name = id, kind = kind, metadata = metadata)

        test("pins on an action are ignored (UML-0074)") {
            val pinned =
                n("act", UmlActivityNodeKind.ACTION)
                    .copy(pins = listOf(UmlPin(id = "act.in", name = "in", direction = UmlPinDirection.IN)))
            val spec = UmlActivityTokenFlowAdapter.toSpec(KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(pinned)))
            spec.nodes.getValue("act").kind shouldBe TokenNodeKind.ACTION
        }

        test("every UmlActivityNodeKind maps to the expected TokenNodeKind/GatewaySpec") {
            val nodes =
                listOf(
                    n("init", UmlActivityNodeKind.INITIAL),
                    n("act", UmlActivityNodeKind.ACTION),
                    n("fin", UmlActivityNodeKind.ACTIVITY_FINAL),
                    n("ff", UmlActivityNodeKind.FLOW_FINAL),
                    n("obj", UmlActivityNodeKind.OBJECT),
                    n("dec", UmlActivityNodeKind.DECISION),
                    n("merge", UmlActivityNodeKind.MERGE),
                    n("fork", UmlActivityNodeKind.FORK),
                    n("join", UmlActivityNodeKind.JOIN),
                )
            val diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes)
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)

            spec.nodes.getValue("init").kind shouldBe TokenNodeKind.INITIAL
            spec.nodes.getValue("act").kind shouldBe TokenNodeKind.ACTION
            spec.nodes.getValue("fin").kind shouldBe TokenNodeKind.TERMINATE_FINAL
            spec.nodes.getValue("ff").kind shouldBe TokenNodeKind.FLOW_FINAL
            spec.nodes.getValue("obj").kind shouldBe TokenNodeKind.OBJECT_NODE

            val dec = spec.nodes.getValue("dec")
            dec.kind shouldBe TokenNodeKind.GATEWAY
            dec.gateway?.family shouldBe GatewayFamily.EXCLUSIVE
            dec.gateway?.diverging shouldBe true
            dec.gateway?.converging shouldBe false

            val merge = spec.nodes.getValue("merge")
            merge.gateway?.family shouldBe GatewayFamily.EXCLUSIVE
            merge.gateway?.converging shouldBe true
            merge.gateway?.diverging shouldBe false

            val fork = spec.nodes.getValue("fork")
            fork.gateway?.family shouldBe GatewayFamily.PARALLEL
            fork.gateway?.diverging shouldBe true

            val join = spec.nodes.getValue("join")
            join.gateway?.family shouldBe GatewayFamily.PARALLEL
            join.gateway?.converging shouldBe true
        }

        test("bpmn.gatewayType=INCLUSIVE metadata upgrades a Decision/Merge to the INCLUSIVE family") {
            val decision = n("dec", UmlActivityNodeKind.DECISION, mapOf("bpmn.gatewayType" to KumlMetaValue.Text("INCLUSIVE")))
            val diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(decision))
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)
            spec.nodes
                .getValue("dec")
                .gateway
                ?.family shouldBe GatewayFamily.INCLUSIVE
        }

        test("edges carry guard and isObjectFlow through unchanged") {
            val a = n("a", UmlActivityNodeKind.ACTION)
            val b = n("b", UmlActivityNodeKind.ACTION)
            val edge = UmlActivityEdge(id = "e1", sourceId = "a", targetId = "b", guard = "cond", isObjectFlow = true)
            val diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(a, b, edge))
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)
            val mapped = spec.edges.single()
            mapped.guard shouldBe "cond"
            mapped.isObjectFlow shouldBe true
        }

        test("pin-bound edges give the same spec as unbound ones (UML-0075)") {
            val a = n("a", UmlActivityNodeKind.ACTION)
            val b = n("b", UmlActivityNodeKind.ACTION)
            val plain = UmlActivityEdge(id = "e1", sourceId = "a", targetId = "b")
            val bound = plain.copy(sourcePinId = "a.out", targetPinId = "b.in")
            val specPlain =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(a, b, plain)),
                )
            val specBound =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(a, b, bound)),
                )
            specBound.edges shouldBe specPlain.edges
            specBound.nodes.keys shouldBe specPlain.nodes.keys
        }

        test("an INOUT parameter shown by an input and an output node gives two object nodes with the same name (UML-0084)") {
            val activity =
                UmlActivity(
                    id = "act",
                    name = "A",
                    parameters =
                        listOf(UmlParameter(id = "act.x", name = "x", type = UmlTypeRef(name = "T"), direction = ParameterDirection.INOUT)),
                )

            fun pn(
                id: String,
                role: UmlParameterNodeRole,
            ) = UmlActivityNode(
                id = id,
                name = "x",
                kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
                parameterId = "act.x",
                parameterRole = role,
            )
            val work = n("work", UmlActivityNodeKind.ACTION)
            val diagram =
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            activity,
                            pn("pn_in", UmlParameterNodeRole.INPUT),
                            pn("pn_out", UmlParameterNodeRole.OUTPUT),
                            work,
                            UmlActivityEdge(id = "e1", sourceId = "pn_in", targetId = "work", isObjectFlow = true),
                            UmlActivityEdge(id = "e2", sourceId = "work", targetId = "pn_out", isObjectFlow = true),
                        ),
                )
            val spec = UmlActivityTokenFlowAdapter.toSpec(diagram)
            val objects = spec.nodes.values.filter { it.kind == TokenNodeKind.OBJECT_NODE }
            objects.map { it.id }.toSet() shouldBe setOf("pn_in", "pn_out")
            objects.map { it.name } shouldBe listOf("x", "x")
            spec.edges.size shouldBe 2
        }

        test("edge weight is mapped; invalid texts count as 1 with a warning that hides the text (UML-0092)") {
            fun specFor(weight: String?) =
                UmlActivityTokenFlowAdapter.toSpec(
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements =
                            listOf(
                                n("init", UmlActivityNodeKind.INITIAL),
                                n("a", UmlActivityNodeKind.ACTION),
                                UmlActivityEdge(id = "e", sourceId = "init", targetId = "a", weight = weight),
                            ),
                    ),
                )
            specFor("3").edges.single().weight shouldBe 3
            specFor("*").edges.single().weightAll shouldBe true
            specFor(null).edges.single().weight shouldBe 1
            specFor(null).validate().none { it.code == "INVALID_EDGE_WEIGHT" } shouldBe true
            for (bad in listOf("0", "abc", "9999999", "1\nx")) {
                val spec = specFor(bad)
                spec.edges.single().weight shouldBe 1
                val issue = spec.validate().single { it.code == "INVALID_EDGE_WEIGHT" }
                issue.message shouldBe
                    "Edge 'e' has a weight that is not '*' or a positive integer up to 1000000; it is treated as 1."
            }
        }

        test("a non-ACTIVITY diagram is rejected") {
            val diagram = KumlDiagram(name = "d", type = DiagramType.CLASS, elements = emptyList())
            shouldThrow<IllegalArgumentException> { UmlActivityTokenFlowAdapter.toSpec(diagram) }
        }
    })
