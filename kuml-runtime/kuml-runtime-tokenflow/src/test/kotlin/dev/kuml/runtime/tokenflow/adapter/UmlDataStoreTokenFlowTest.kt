package dev.kuml.runtime.tokenflow.adapter

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.runtime.tokenflow.TokenNodeKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D1: for the token flow a data store is an object node; exception handlers change nothing. */
class UmlDataStoreTokenFlowTest :
    FunSpec({
        fun spec(handlers: List<UmlExceptionHandler>) =
            UmlActivityTokenFlowAdapter.toSpec(
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(id = "act", name = "A", exceptionHandlers = handlers),
                            UmlActivityNode(id = "i", name = "i", kind = UmlActivityNodeKind.INITIAL),
                            UmlActivityNode(id = "d", name = "Store", kind = UmlActivityNodeKind.DATA_STORE),
                            UmlActivityNode(id = "f", name = "f", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                            UmlActivityEdge(id = "e1", sourceId = "i", targetId = "d"),
                            UmlActivityEdge(id = "e2", sourceId = "d", targetId = "f"),
                        ),
                ),
            )

        test("a data store maps to an object node and handlers are ignored") {
            val plain = spec(emptyList())
            plain.nodes.getValue("d").kind shouldBe TokenNodeKind.OBJECT_NODE
            val withHandler =
                spec(
                    listOf(
                        UmlExceptionHandler(
                            id = "h",
                            protectedNodeId = "i",
                            handlerBodyId = "f",
                            exceptionInputPinId = "f.e",
                            exceptionTypes = listOf("X"),
                        ),
                    ),
                )
            withHandler.nodes.keys shouldBe plain.nodes.keys
            withHandler.edges shouldBe plain.edges
        }
    })
