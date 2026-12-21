package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlVariable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

/** Wave D4: variables and the four variable actions through the Eclipse UML2 XMI export and import. */
class ActivityVariableActionXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        test("variables and the four variable actions round-trip with variable, flags and pins") {
            val items =
                UmlVariable(id = "act.var.items", name = "items", type = "Item", multiplicity = "0..*", isOrdered = true, isUnique = false)
            val total = UmlVariable(id = "act.var.total", name = "total", type = "Integer")
            val nodes =
                listOf(
                    UmlActivityNode(
                        id = "r",
                        name = "r",
                        kind = UmlActivityNodeKind.READ_VARIABLE,
                        ownerActivityId = "act",
                        variableId = total.id,
                        pins = listOf(pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "a",
                        name = "a",
                        kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                        ownerActivityId = "act",
                        variableId = items.id,
                        pins = listOf(pin("a", "value", UmlPinDirection.IN), pin("a", "insertAt", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "a2",
                        name = "a2",
                        kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                        ownerActivityId = "act",
                        variableId = total.id,
                        isReplaceAll = true,
                        pins = listOf(pin("a2", "value", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "m",
                        name = "m",
                        kind = UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                        ownerActivityId = "act",
                        variableId = items.id,
                        pins = listOf(pin("m", "removeAt", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "m2",
                        name = "m2",
                        kind = UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                        ownerActivityId = "act",
                        variableId = items.id,
                        isRemoveDuplicates = true,
                        pins = listOf(pin("m2", "value", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CLEAR_VARIABLE,
                        ownerActivityId = "act",
                        variableId = items.id,
                    ),
                )
            val file = File.createTempFile("kuml-waved4-", ".xmi")
            file.deleteOnExit()
            val exporter = XmiExporter()
            exporter.export(
                model = modelOf(UmlActivity(id = "act", name = "Process", variables = listOf(items, total)), *nodes.toTypedArray()),
                outputFile = file,
            )
            val xmi = file.readText()
            for (t in listOf("ReadVariableAction", "AddVariableValueAction", "RemoveVariableValueAction", "ClearVariableAction")) {
                xmi shouldContain "uml:$t"
            }
            xmi shouldContain "<variable "
            val back = (XmiImporter().import(file).root as KumlDiagram).elements
            val activity = back.filterIsInstance<UmlActivity>().single()
            activity.variables.map { it.name to it.type } shouldBe listOf("items" to "Item", "total" to "Integer")
            activity.variables[0].multiplicity shouldBe "0..*"
            activity.variables[0].isOrdered shouldBe true
            val actions = back.filterIsInstance<UmlActivityNode>()
            actions.map { it.id to it.kind } shouldBe nodes.map { it.id to it.kind }
            actions.map { it.variableId?.substringAfterLast('.') } shouldBe nodes.map { it.variableId?.substringAfterLast('.') }
            actions[2].isReplaceAll shouldBe true
            actions[4].isRemoveDuplicates shouldBe true
            actions.map { n -> n.pins.map { it.name to it.direction } } shouldBe
                nodes.map { n -> n.pins.map { it.name to it.direction } }
            exporter.warnings shouldBe emptyList()
        }
    })
