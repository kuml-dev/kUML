package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterSet
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** UML conformance wave 31: parameter sets travel through XMI, methods are left out with a warning. */
class ParameterSetXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        val int = UmlTypeRef(name = "Int")

        fun operation(
            name: String,
            sets: List<UmlParameterSet>,
            methods: List<String> = emptyList(),
        ) = UmlOperation(
            id = "C.$name",
            name = name,
            parameters =
                listOf(
                    UmlParameter(id = "$name.a", name = "a", type = int),
                    UmlParameter(id = "$name.b", name = "b", type = int),
                ),
            parameterSets = sets,
            methodIds = methods,
        )

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, List<UmlOperation>> {
            val file = File.createTempFile("kuml-wave31-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            val back = XmiImporter().import(file).root as KumlDiagram
            return file.readText() to back.elements.filterIsInstance<UmlClass>().flatMap { it.operations }
        }

        test("a parameter set with parameters and a condition is exported and imported again") {
            val set =
                UmlParameterSet(id = "move.set-ab", name = "ab", parameterIds = listOf("move.a", "move.b"), conditions = listOf("a > 0"))
            val (xmi, operations) = roundTrip(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("move", listOf(set))))))
            xmi shouldContain "<ownedParameterSet name=\"ab\""
            val back = operations.single().parameterSets.single()
            back.name shouldBe "ab"
            back.parameterIds shouldContainExactly listOf("move.a", "move.b")
            back.conditions shouldContainExactly listOf("a > 0")
        }

        test("the same set name in two operations does not collide") {
            val first = UmlParameterSet(id = "x", name = "s", parameterIds = listOf("one.a"))
            val second = UmlParameterSet(id = "y", name = "s", parameterIds = listOf("two.b"))
            val (_, operations) =
                roundTrip(
                    modelOf(
                        UmlClass(
                            id = "C",
                            name = "C",
                            operations = listOf(operation("one", listOf(first)), operation("two", listOf(second))),
                        ),
                    ),
                )
            operations.map { it.parameterSets.single().parameterIds } shouldContainExactly listOf(listOf("one.a"), listOf("two.b"))
        }

        test("an unknown parameter ID is left out with a warning") {
            val set = UmlParameterSet(id = "s", name = "s", parameterIds = listOf("move.a", "ghost"))
            val converter = UmlToEmfConverter()
            converter.convert(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("move", listOf(set))))))
            converter.warnings.filter { it.contains("ghost") } shouldHaveSize 1
        }

        test("methods travel as kuml:method comments in order, the behaviors are not exported") {
            val converter = UmlToEmfConverter()
            val model = modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("run", emptyList(), listOf("sm", "act")))))
            converter.convert(model)
            converter.warnings.single { it.contains("method") } shouldContain "the behaviors themselves are not exported"
            val (xmi, operations) = roundTrip(model)
            xmi shouldContain "kuml:method=sm"
            operations.single().methodIds shouldContainExactly listOf("sm", "act")
        }

        test("zero and one method round-trip") {
            val (_, none) = roundTrip(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("a", emptyList())))))
            none.single().methodIds shouldBe emptyList()
            val (_, one) = roundTrip(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("a", emptyList(), listOf("m"))))))
            one.single().methodIds shouldContainExactly listOf("m")
        }

        test("foreign XMI without the comment has no methods, and the comment is not imported as a model comment") {
            val (_, operations) = roundTrip(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("a", emptyList())))))
            operations.single().methodIds shouldBe emptyList()
            val model = modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("a", emptyList(), listOf("m")))))
            val file = File.createTempFile("kuml-wave35-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            val back = XmiImporter().import(file).root as KumlDiagram
            back.elements.filterIsInstance<dev.kuml.uml.UmlComment>() shouldBe emptyList()
        }

        test("export, import, export is idempotent for methods and parameter sets") {
            val set = UmlParameterSet(id = "a.set-s", name = "s", parameterIds = listOf("a.a"), conditions = listOf("a > 0"))
            val model = modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("a", listOf(set), listOf("m1", "m2")))))
            val file = File.createTempFile("kuml-wave35-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            val once = XmiImporter().import(file)
            val second = File.createTempFile("kuml-wave35b-", ".xmi")
            second.deleteOnExit()
            XmiExporter().export(model = once, outputFile = second)
            val twice = XmiImporter().import(second).root as KumlDiagram
            val op =
                twice.elements
                    .filterIsInstance<UmlClass>()
                    .single()
                    .operations
                    .single()
            op.methodIds shouldContainExactly listOf("m1", "m2")
            op.parameterSets.single().conditions shouldContainExactly listOf("a > 0")
            second.readText().split("kuml:method=").size shouldBe 3
        }

        test("an operation without sets exports no parameter set") {
            val (xmi, _) = roundTrip(modelOf(UmlClass(id = "C", name = "C", operations = listOf(operation("plain", emptyList())))))
            xmi.contains("ParameterSet") shouldBe false
        }
    })
