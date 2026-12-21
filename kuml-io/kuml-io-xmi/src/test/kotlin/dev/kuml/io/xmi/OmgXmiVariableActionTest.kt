package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlVariable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D4: variables and variable actions in the OMG XMI export, as XML structure. */
class OmgXmiVariableActionTest :
    FunSpec({
        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        test("the variable is declared on the activity and each action refers to it with role-named pins") {
            val items =
                UmlVariable(id = "A.var.items", name = "items", type = "Item", multiplicity = "0..*", isOrdered = true, isUnique = false)
            val result =
                export(
                    UmlActivity(id = "A", name = "A", variables = listOf(items)),
                    UmlActivityNode(
                        id = "r",
                        name = "r",
                        kind = UmlActivityNodeKind.READ_VARIABLE,
                        ownerActivityId = "A",
                        variableId = items.id,
                        pins = listOf(pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "a",
                        name = "a",
                        kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                        ownerActivityId = "A",
                        variableId = items.id,
                        isReplaceAll = true,
                        pins = listOf(pin("a", "value", UmlPinDirection.IN), pin("a", "insertAt", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "m",
                        name = "m",
                        kind = UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                        ownerActivityId = "A",
                        variableId = items.id,
                        isRemoveDuplicates = true,
                        pins = listOf(pin("m", "removeAt", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CLEAR_VARIABLE,
                        ownerActivityId = "A",
                        variableId = items.id,
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val variable = doc.byName(xmiType = "uml:Variable", name = "items")
            variable.getAttribute("isOrdered") shouldBe "true"
            variable.getAttribute("isUnique") shouldBe "false"
            val read = doc.byName(xmiType = "uml:ReadVariableAction", name = "r")
            read.child("variable").idref() shouldBe variable.xmiId()
            read.child("result").xmiType() shouldBe "uml:OutputPin"
            val add = doc.byName(xmiType = "uml:AddVariableValueAction", name = "a")
            add.getAttribute("isReplaceAll") shouldBe "true"
            add.child("value").xmiType() shouldBe "uml:InputPin"
            add.child("insertAt").xmiType() shouldBe "uml:InputPin"
            val remove = doc.byName(xmiType = "uml:RemoveVariableValueAction", name = "m")
            remove.getAttribute("isRemoveDuplicates") shouldBe "true"
            remove.child("removeAt").xmiType() shouldBe "uml:InputPin"
            doc.byName(xmiType = "uml:ClearVariableAction", name = "c").child("variable").idref() shouldBe variable.xmiId()
        }
    })
