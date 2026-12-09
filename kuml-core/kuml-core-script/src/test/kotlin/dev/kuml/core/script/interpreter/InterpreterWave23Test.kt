package dev.kuml.core.script.interpreter

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.naryAssociation
import dev.kuml.uml.dsl.parseMultiplicity
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import dev.kuml.uml.dsl.realization
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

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

        test(name = "UML-0053 naryAssociation interprets like the builder and round-trips through both printers") {
            val expected =
                classDiagram(name = "N") {
                    val student = classOf(name = "Student", id = "Student")
                    val course = classOf(name = "Course", id = "Course")
                    val term = classOf(name = "Term", id = "Term")
                    naryAssociation(name = "Enrolment", id = "Enrolment") {
                        end(type = student, role = "learner", multiplicity = parseMultiplicity("0..*"))
                        end(type = course, navigable = false)
                        end(type = term)
                    }
                }
            val source =
                """
                classDiagram(name = "N") {
                    val student = classOf(name = "Student", id = "Student")
                    val course = classOf(name = "Course", id = "Course")
                    val term = classOf(name = "Term", id = "Term")
                    naryAssociation(name = "Enrolment", id = "Enrolment") {
                        end(type = student, role = "learner", multiplicity = "0..*")
                        end(type = course, navigable = false)
                        end(type = term)
                    }
                }
                """.trimIndent()
            diagramOf(source).elements.filterIsInstance<UmlAssociation>() shouldBe expected.elements.filterIsInstance<UmlAssociation>()
            val printed = InterpreterUmlModelDslPrinter.print(diagram = expected)
            diagramOf(printed).elements.filterIsInstance<UmlAssociation>() shouldBe
                expected.elements.filterIsInstance<UmlAssociation>()
            UmlModelDslPrinter.print(diagram = expected) shouldContain "naryAssociation(name = \"Enrolment\", id = \"Enrolment\")"
        }

        test(name = "UML-0053 naryAssociation in a script needs three ends and only accepts end") {
            fun failure(body: String): String {
                val result =
                    InterpreterScriptEvaluator.evaluate(
                        source =
                            "classDiagram(name = \"N\") {\n val a = classOf(name = \"A\")\n val b = classOf(name = \"B\")\n" +
                                "$body\n}",
                        fileName = "nary.kuml.kts",
                    )
                return (result as EvaluatedScript.Failure).toString()
            }
            failure("naryAssociation(name = \"P\") { end(type = a)\n end(type = b) }") shouldContain
                "naryAssociation 'P' needs at least 3 ends; use association(...) for a binary association."
            failure("naryAssociation(name = \"P\") { source { } }") shouldContain "only 'end' allowed"
            failure("naryAssociation(name = \"P\") { val x = classOf(name = \"X\") }") shouldContain
                "'val' bindings are not supported inside a naryAssociation body"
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
