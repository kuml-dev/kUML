package dev.kuml.core.script.interpreter

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.dsl.realization
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML conformance wave 23: the interpreter and both printers for the small findings. */
class InterpreterWave23Test :
    FunSpec(body = {
        fun diagramOf(source: String): KumlDiagram {
            val result = InterpreterScriptEvaluator.evaluate(source = source, fileName = "wave23.kuml.kts")
            require(result is EvaluatedScript.Success) { "failed: $result\n$source" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        val expected =
            classDiagram(name = "R") {
                val order = classOf(name = "Order")
                val component = classOf(name = "OrderComponent")
                val api = interfaceOf(name = "Api")
                realization(client = order, supplier = component)
                realization(implementing = order, iface = api)
            }

        test(name = "UML-0046 client/supplier builds a general realization, an interface as second argument keeps the old one") {
            val actual =
                diagramOf(
                    """
                    classDiagram(name = "R") {
                        val order = classOf(name = "Order")
                        val component = classOf(name = "OrderComponent")
                        val api = interfaceOf(name = "Api")
                        realization(client = order, supplier = component)
                        realization(order, api)
                    }
                    """.trimIndent(),
                )
            actual.elements.filterIsInstance<UmlRealization>() shouldBe expected.elements.filterIsInstance<UmlRealization>()
            actual.elements.filterIsInstance<UmlInterfaceRealization>() shouldBe
                expected.elements.filterIsInstance<UmlInterfaceRealization>()
        }

        test(name = "UML-0046 a positional class as second argument is a general realization") {
            val actual =
                diagramOf(
                    """
                    classDiagram(name = "R") {
                        val a = classOf(name = "A")
                        val b = classOf(name = "B")
                        realization(a, b)
                    }
                    """.trimIndent(),
                )
            actual.elements
                .filterIsInstance<UmlRealization>()
                .single()
                .supplierId shouldBe "B"
            actual.elements.filterIsInstance<UmlInterfaceRealization>() shouldBe emptyList()
        }

        test(name = "UML-0046 the interpreter printer output is read back with the same realizations") {
            val reread = diagramOf(InterpreterUmlModelDslPrinter.print(expected))
            reread.elements.filterIsInstance<UmlRealization>() shouldBe expected.elements.filterIsInstance<UmlRealization>()
            reread.elements.filterIsInstance<UmlInterfaceRealization>() shouldBe
                expected.elements.filterIsInstance<UmlInterfaceRealization>()
        }

        test(name = "UML-0046 the compiler printer writes the general realization with IDs") {
            val printed = UmlModelDslPrinter.print(expected)
            printed.contains("realizationBetween(clientId = \"Order\", supplierId = \"OrderComponent\"") shouldBe true
        }
    })
