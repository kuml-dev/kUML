package dev.kuml.core.script.interpreter

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

/** UML-0050 in the interpreter dialect: `parameterSet(...)` and `methodIds`. */
class InterpreterWave35Test :
    FunSpec(body = {
        fun eval(source: String): EvaluatedScript =
            InterpreterScriptEvaluator.evaluate(source = source.trimIndent(), fileName = "w35.kuml.kts")

        fun diagramOf(source: String): KumlDiagram {
            val result = eval(source = source)
            require(result is EvaluatedScript.Success) { "failed: $result\n$source" }
            return (result.diagram as ExtractedDiagram.Uml).diagram
        }

        fun operationOf(diagram: KumlDiagram): UmlOperation =
            diagram.elements
                .filterIsInstance<UmlClass>()
                .single()
                .operations
                .single()

        val source =
            """
            classDiagram(name = "d") {
                classOf(name = "Shop") {
                    operation(name = "find") {
                        methodIds = listOf("m1", "m2")
                        parameter(name = "id", type = "Int")
                        parameter(name = "code", type = "String")
                        parameterSet("byId", "id")
                        parameterSet("byCode", "code", "id", conditions = listOf("code <> ''"))
                    }
                }
            }
            """

        test("parameterSet and methodIds arrive with resolved parameter ids") {
            val op = operationOf(diagramOf(source))
            op.methodIds shouldBe listOf("m1", "m2")
            op.parameterSets.map { it.name } shouldBe listOf("byId", "byCode")
            val nameOf = op.parameters.associate { it.id to it.name }
            op.parameterSets[0].parameterIds.map { nameOf[it] } shouldBe listOf("id")
            op.parameterSets[1].parameterIds.map { nameOf[it] } shouldBe listOf("code", "id")
        }

        test("conditions are optional") {
            val op = operationOf(diagramOf(source))
            op.parameterSets[0].conditions.shouldBeEmpty()
            op.parameterSets[1].conditions shouldBe listOf("code <> ''")
        }

        test("a parameterSet before its parameters is accepted, an unknown parameter name is kept as given") {
            val op =
                operationOf(
                    diagramOf(
                        """
                        classDiagram(name = "d") {
                            classOf(name = "A") {
                                operation(name = "op") {
                                    parameterSet("s", "p", "ghost")
                                    parameter(name = "p", type = "Int")
                                }
                            }
                        }
                        """,
                    ),
                )
            val set = op.parameterSets.single()
            set.parameterIds.size shouldBe 2
            set.parameterIds[0] shouldBe op.parameters.single().id
            set.parameterIds[1] shouldBe "ghost"
        }

        test("a duplicate parameter name resolves to the first match, deterministically") {
            val op =
                operationOf(
                    diagramOf(
                        """
                        classDiagram(name = "d") {
                            classOf(name = "A") {
                                operation(name = "op") {
                                    parameter(name = "p", type = "Int")
                                    parameter(name = "p", type = "String")
                                    parameterSet("s", "p")
                                }
                            }
                        }
                        """,
                    ),
                )
            op.parameterSets
                .single()
                .parameterIds
                .single() shouldBe op.parameters.first().id
        }

        test("methodIds that is not a list of strings fails with the line") {
            val result =
                eval(
                    """
                    classDiagram(name = "d") {
                        classOf(name = "A") {
                            operation(name = "op") {
                                methodIds = "m1"
                            }
                        }
                    }
                    """,
                )
            result.shouldBeInstanceOf<EvaluatedScript.Failure>()
            result.toString() shouldContain "listOf"
        }

        test("the interpreter printer output is read back with the same sets, conditions and methods") {
            val original = operationOf(diagramOf(source))
            val printed = InterpreterUmlModelDslPrinter.print(diagramOf(source))
            printed shouldContain "parameterSet("
            printed shouldContain "methodIds = listOf(\"m1\", \"m2\")"
            val reread = operationOf(diagramOf(printed))
            reread.methodIds shouldBe original.methodIds
            reread.parameterSets.map { it.name } shouldBe original.parameterSets.map { it.name }
            reread.parameterSets.map { it.conditions } shouldBe original.parameterSets.map { it.conditions }
            val before = original.parameters.associate { it.id to it.name }
            val after = reread.parameters.associate { it.id to it.name }
            reread.parameterSets.map { s -> s.parameterIds.map { after[it] } } shouldBe
                original.parameterSets.map { s -> s.parameterIds.map { before[it] } }
        }

        test("both printers emit identical parameterSet and methodIds lines") {
            val diagram = diagramOf(source)

            fun lines(text: String) =
                text.lines().map { it.trim() }.filter { it.startsWith("parameterSet(") || it.startsWith("methodIds =") }
            val a = lines(InterpreterUmlModelDslPrinter.print(diagram))
            val b = lines(UmlModelDslPrinter.print(diagram))
            a.size shouldBe 3
            a shouldBe b
        }

        test("showOperationDetails = false reaches the diagram config and survives both printers") {
            val diagram =
                diagramOf(
                    """
                    classDiagram(name = "d") {
                        showOperationDetails = false
                        classOf(name = "A")
                    }
                    """,
                )
            (diagram.config as dev.kuml.core.model.ClassDiagramConfig).showOperationDetails shouldBe false
            val printed = InterpreterUmlModelDslPrinter.print(diagram)
            printed shouldContain "showOperationDetails = false"
            UmlModelDslPrinter.print(diagram) shouldContain "showOperationDetails = false"
            (diagramOf(printed).config as dev.kuml.core.model.ClassDiagramConfig).showOperationDetails shouldBe false
        }

        test("the default is on and nothing is printed") {
            val diagram = diagramOf("classDiagram(name = \"d\") { classOf(name = \"A\") }")
            (diagram.config as dev.kuml.core.model.ClassDiagramConfig).showOperationDetails shouldBe true
            InterpreterUmlModelDslPrinter.print(diagram) shouldNotContain "showOperationDetails"
        }
    })
