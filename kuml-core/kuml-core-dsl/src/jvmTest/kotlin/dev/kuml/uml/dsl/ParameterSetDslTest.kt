package dev.kuml.uml.dsl

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML conformance wave 31: parameterSet(...) and methods in the operation DSL. */
class ParameterSetDslTest :
    FunSpec(body = {
        fun operationOf(diagram: dev.kuml.core.model.KumlDiagram) =
            diagram.elements
                .filterIsInstance<UmlClass>()
                .first()
                .operations
                .single()

        test("parameter names resolve to the parameter IDs") {
            val diagram =
                classDiagram(name = "D") {
                    classOf(name = "C", id = "C") {
                        operation(name = "move") {
                            parameter(name = "x", type = "Int")
                            parameter(name = "y", type = "Int")
                            parameterSet(name = "xy", "x", "y", conditions = listOf("x > 0"))
                        }
                    }
                }
            val op = operationOf(diagram)
            val set = op.parameterSets.single()
            set.name shouldBe "xy"
            set.parameterIds shouldContainExactly op.parameters.map { it.id }
            set.conditions shouldContainExactly listOf("x > 0")
        }

        test("an unknown parameter name is kept as given for validation to report") {
            val diagram =
                classDiagram(name = "D") {
                    classOf(name = "C", id = "C") {
                        operation(name = "move") {
                            parameter(name = "x", type = "Int")
                            parameterSet(name = "bad", "x", "ghost")
                        }
                    }
                }
            operationOf(diagram)
                .parameterSets
                .single()
                .parameterIds
                .last() shouldBe "ghost"
        }

        test("methods by handle and by ID are merged without duplicates") {
            val sm = UmlStateMachine(id = "sm", name = "sm")
            val diagram =
                classDiagram(name = "D") {
                    classOf(name = "C", id = "C") {
                        operation(name = "run") {
                            method = listOf(sm)
                            methodIds = listOf("sm", "other")
                        }
                    }
                }
            operationOf(diagram).methodIds shouldContainExactly listOf("sm", "other")
        }

        test("the DSL printer writes sets by parameter name and the methods") {
            val diagram =
                classDiagram(name = "D") {
                    classOf(name = "C", id = "C") {
                        operation(name = "move") {
                            parameter(name = "x", type = "Int")
                            parameter(name = "y", type = "Int")
                            parameterSet(name = "xy", "x", "y", conditions = listOf("x > 0"))
                            methodIds = listOf("sm")
                        }
                    }
                }
            val text =
                UmlModelDslPrinter.print(
                    KumlModel(root = diagram, language = ModelingLanguage.UML, level = ModelLevel.PIM, name = "D"),
                )
            text shouldContain """parameterSet("xy", "x", "y", conditions = listOf("x > 0"))"""
            text shouldContain """methodIds = listOf("sm")"""
        }
    })
