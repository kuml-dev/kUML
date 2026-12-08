package dev.kuml.core.script.print

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.InProcessScriptEvaluator
import dev.kuml.core.script.interpreter.InterpreterScriptEvaluator
import dev.kuml.uml.CallConcurrencyKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.ParameterEffectKind
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.operation
import dev.kuml.uml.dsl.print.InterpreterUmlModelDslPrinter
import dev.kuml.uml.dsl.print.UmlModelDslPrinter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0043/0048/0050/0052: model, DSL, model for the new flags. */
class MetamodelFlagsPrinterRoundTripTest :
    FunSpec(body = {
        fun unwrap(result: EvaluatedScript): KumlDiagram {
            require(result is EvaluatedScript.Success) { "re-parse failed: $result" }
            val extracted = result.diagram
            require(extracted is ExtractedDiagram.Uml) { "expected a UML diagram, got: $extracted" }
            return extracted.diagram
        }

        test("compiler printer: every new flag survives print and re-parse") {
            val original =
                classDiagram(name = "D") {
                    // The printer lists interfaces before classes, so declare them in that order.
                    val shape = interfaceOf(name = "Shape") { isAbstract = true }
                    val base = classOf(name = "Base") { isFinalSpecialization = true }
                    val leaf = classOf(name = "Leaf") { isLeaf = true }
                    classOf(name = "Holder") {
                        attribute(
                            name = "u",
                            type = "Int",
                            isDerived = true,
                            isReadOnly = true,
                            isDerivedUnion = true,
                            isID = true,
                            subsets = listOf("a", "b"),
                            isOrdered = true,
                            isUnique = false,
                            isLeaf = true,
                        )
                        operation(name = "size") {
                            isQuery = true
                            isLeaf = true
                            concurrency = CallConcurrencyKind.GUARDED
                            raisedExceptions = listOf("Err")
                            redefines = listOf("Base::size")
                            parameter(
                                name = "n",
                                type = "Int",
                                direction = ParameterDirection.OUT,
                                multiplicity = Multiplicity(lower = 0, upper = null),
                                isOrdered = true,
                                isUnique = false,
                                effect = ParameterEffectKind.CREATE,
                                isStream = true,
                            )
                        }
                    }
                    generalization(specific = leaf, general = base, isSubstitutable = false)
                    generalization(specific = base, general = shape)
                }
            val back = unwrap(InProcessScriptEvaluator.evaluate(source = UmlModelDslPrinter.print(original), fileName = "flags.kuml.kts"))
            back shouldBe original
        }

        test("interpreter printer: attribute and class flags survive print and re-parse") {
            val original =
                classDiagram(name = "D") {
                    classOf(name = "Holder") {
                        isFinalSpecialization = true
                        isLeaf = true
                        attribute(name = "u", type = "Int", isDerived = true, isReadOnly = true, isDerivedUnion = true, isID = true)
                        attribute(name = "o", type = "Int", isOrdered = true, isUnique = false, isLeaf = true)
                    }
                }
            val printed = InterpreterUmlModelDslPrinter.print(original)
            unwrap(InterpreterScriptEvaluator.evaluate(source = printed, fileName = "flags.kuml.kts")) shouldBe original
        }
    })
