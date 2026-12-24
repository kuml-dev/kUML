package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityVariableActionChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** Wave D4: variables, the four variable actions, their JSON and `KUML-UML-E072` to `E077`, `W036`, `W037`. */
class ActivityVariableActionTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val natural = "UnlimitedNatural"
        val plain = UmlVariable(id = "A.var.total", name = "total", type = "Integer")
        val list = UmlVariable(id = "A.var.items", name = "items", type = "Item", multiplicity = "0..*", isOrdered = true, isUnique = false)
        val set = UmlVariable(id = "A.var.tags", name = "tags", type = "Tag", multiplicity = "*", isOrdered = false, isUnique = true)

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
            type: String? = null,
            multiplicity: String? = null,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir, type = type, multiplicity = multiplicity)

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            variable: UmlVariable? = plain,
            pins: List<UmlPin> = emptyList(),
            replaceAll: Boolean = false,
            removeDuplicates: Boolean = false,
            owner: String? = "A",
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            pins = pins,
            ownerActivityId = owner,
            variableId = variable?.id,
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
        )

        fun activity(vararg variables: UmlVariable) = UmlActivity(id = "A", name = "A", variables = variables.toList())

        fun findings(vararg elements: KumlElement) = ActivityParameterChecks.check(elements.toList())

        fun codes(
            code: String,
            vararg elements: KumlElement,
        ) = findings(*elements).filter { it.code == code }

        fun read(
            id: String,
            v: UmlVariable = plain,
        ) = node(id, UmlActivityNodeKind.READ_VARIABLE, v, listOf(pin(id, "result", UmlPinDirection.OUT, v.type)))

        fun add(
            id: String,
            v: UmlVariable = plain,
            insert: Boolean = false,
            replaceAll: Boolean = false,
        ) = node(
            id,
            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
            v,
            listOf(pin(id, "value", UmlPinDirection.IN, v.type)) +
                (if (insert) listOf(pin(id, "insertAt", UmlPinDirection.IN, natural)) else emptyList()),
            replaceAll = replaceAll,
        )

        fun remove(
            id: String,
            v: UmlVariable = plain,
            byPosition: Boolean = false,
            duplicates: Boolean = false,
        ) = node(
            id,
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
            v,
            listOf(
                if (byPosition) pin(id, "removeAt", UmlPinDirection.IN, natural) else pin(id, "value", UmlPinDirection.IN, v.type),
            ),
            removeDuplicates = duplicates,
        )

        fun clear(
            id: String,
            v: UmlVariable = plain,
        ) = node(id, UmlActivityNodeKind.CLEAR_VARIABLE, v)

        test("the new kinds are appended after BROADCAST_SIGNAL and isVariableAction covers exactly them") {
            UmlActivityNodeKind.entries.subList(
                UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal + 1,
                UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal + 5,
            ) shouldBe
                listOf(
                    UmlActivityNodeKind.READ_VARIABLE,
                    UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                    UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                    UmlActivityNodeKind.CLEAR_VARIABLE,
                )
            UmlActivityNodeKind.entries.filter { it.isVariableAction } shouldBe
                UmlActivityNodeKind.entries.subList(
                    UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal + 1,
                    UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal + 5,
                )
            UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal shouldBe 20
            UmlActivityNodeKind.entries[UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal + 1] shouldBe UmlActivityNodeKind.READ_VARIABLE
        }

        test("defaults are not serialized and the new fields round-trip") {
            Json.encodeToString(
                UmlActivityNode.serializer(),
                UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION),
            ) shouldBe
                """{"id":"a","name":"a","kind":"ACTION"}"""
            Json.encodeToString(UmlActivity.serializer(), UmlActivity(id = "A", name = "A")).contains("variables") shouldBe false
            val full = activity(plain, list)
            json.decodeFromString(UmlElement.serializer(), json.encodeToString(UmlElement.serializer(), full)) shouldBe full
            for (n in listOf(read("r"), add("a", replaceAll = true), remove("m", duplicates = true), clear("c"))) {
                json.decodeFromString(UmlElement.serializer(), json.encodeToString(UmlElement.serializer(), n)) shouldBe n
            }
            Json.encodeToString(UmlActivityNode.serializer(), add("a", replaceAll = true)).contains("\"isReplaceAll\":true") shouldBe true
        }

        test("the variable label shows type, multiplicity and the non-default flags only") {
            plain.labelText() shouldBe "total : Integer"
            list.labelText() shouldBe "items : Item [0..*] {ordered, nonunique}"
            set.labelText() shouldBe "tags : Tag [*]"
        }

        test("display name is the variable name for a blank action name and resolves through the owning activity") {
            val a = activity(plain)
            val n = read("r").copy(name = "")
            n.displayName(mapOf("A" to a)) shouldBe "total"
            n.displayName(emptyMap()) shouldBe ""
            read("r").copy(name = "Read it").displayName(mapOf("A" to a)) shouldBe "Read it"
        }

        test("valid variable actions give no error and the only warning is a variable that is never read") {
            val ok =
                arrayOf<KumlElement>(
                    activity(plain, list, set),
                    read("r1"),
                    add("a1", replaceAll = true),
                    read("r2", list),
                    add("a2", list, insert = true),
                    remove("m2", list, byPosition = true),
                    clear("c2", list),
                    read("r3", set),
                    add("a3", set),
                    remove("m3", set),
                )
            findings(*ok) shouldBe emptyList()
        }

        test("E072: no variable, a foreign variable, flags and a variable on another kind") {
            val others = UmlActivity(id = "B", name = "B", variables = listOf(UmlVariable(id = "B.var.x", name = "x")))
            val none = read("r").copy(variableId = null)
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), none).map { it.subjectId } shouldBe listOf("r")
            val blank = read("r").copy(variableId = " ")
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), blank).size shouldBe 1
            val foreign = read("r").copy(variableId = "B.var.x")
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), others, foreign).size shouldBe 1
            val unknown = read("r").copy(variableId = "nope")
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), unknown).size shouldBe 1
            val noOwner = read("r").copy(ownerActivityId = null)
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), noOwner).size shouldBe 1
            val onAction = UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION, variableId = "A.var.total")
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), onAction).size shouldBe 1
            val wrongFlag = read("r").copy(isReplaceAll = true, isRemoveDuplicates = true)
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), wrongFlag).size shouldBe 2
            val flagOnAction = UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION, isReplaceAll = true)
            codes(ActivityVariableActionChecks.VARIABLE_REFERENCE_INVALID, activity(plain), flagOnAction).size shouldBe 1
        }

        test("E073: repeated and blank names, repeated IDs and the cap") {
            val dup = plain.copy(id = "A.var.total2")
            codes(ActivityVariableActionChecks.VARIABLE_DECLARATION_INVALID, activity(plain, dup)).size shouldBe 1
            codes(ActivityVariableActionChecks.VARIABLE_DECLARATION_INVALID, activity(plain.copy(name = " "))).size shouldBe 1
            codes(ActivityVariableActionChecks.VARIABLE_DECLARATION_INVALID, activity(plain, plain.copy(name = "other"))).size shouldBe 1
            val many = (0..UmlActivity.MAX_VARIABLES).map { UmlVariable(id = "A.var.v$it", name = "v$it") }
            codes(ActivityVariableActionChecks.VARIABLE_DECLARATION_INVALID, activity(*many.toTypedArray())).size shouldBe 1
            codes(
                ActivityVariableActionChecks.VARIABLE_DECLARATION_INVALID,
                activity(*many.take(UmlActivity.MAX_VARIABLES).toTypedArray()),
            ) shouldBe
                emptyList()
        }

        test("E074: pin type differs from the variable type, only when both are set") {
            val bad = read("r").copy(pins = listOf(pin("r", "result", UmlPinDirection.OUT, "String")))
            codes(ActivityVariableActionChecks.VARIABLE_TYPE_MISMATCH, activity(plain), bad).size shouldBe 1
            val badValue = add("a").copy(pins = listOf(pin("a", "value", UmlPinDirection.IN, "String")))
            codes(ActivityVariableActionChecks.VARIABLE_TYPE_MISMATCH, activity(plain), badValue).size shouldBe 1
            val untypedPin = read("r").copy(pins = listOf(pin("r", "result", UmlPinDirection.OUT)))
            codes(ActivityVariableActionChecks.VARIABLE_TYPE_MISMATCH, activity(plain), untypedPin) shouldBe emptyList()
            val untypedVariable = plain.copy(type = null)
            codes(ActivityVariableActionChecks.VARIABLE_TYPE_MISMATCH, activity(untypedVariable), read("r")) shouldBe emptyList()
        }

        test("E075: pin set, direction, multiplicity and UnlimitedNatural") {
            val e = ActivityVariableActionChecks.VARIABLE_PINS_INVALID
            codes(e, activity(plain), read("r").copy(pins = emptyList())).size shouldBe 1
            codes(e, activity(plain), read("r").copy(pins = listOf(pin("r", "result", UmlPinDirection.IN)))).size shouldBe 2
            codes(e, activity(plain), read("r").copy(pins = listOf(pin("r", "other", UmlPinDirection.OUT)))).size shouldBe 2
            codes(e, activity(plain), clear("c").copy(pins = listOf(pin("c", "value", UmlPinDirection.IN)))).size shouldBe 1
            codes(e, activity(plain), add("a").copy(pins = listOf(pin("a", "value", UmlPinDirection.OUT)))).size shouldBe 2
            codes(e, activity(plain), add("a").copy(pins = emptyList())).size shouldBe 1
            codes(e, activity(plain), add("a").copy(pins = add("a").pins + add("a").pins)).size shouldBe 1
            codes(e, activity(plain), add("a").copy(pins = listOf(pin("a", "value", UmlPinDirection.IN, "Integer", "0..*")))).size shouldBe
                1
            codes(
                e,
                activity(list),
                add(
                    "a",
                    list,
                    insert = true,
                ).copy(pins = listOf(pin("a", "value", UmlPinDirection.IN, "Item"), pin("a", "insertAt", UmlPinDirection.IN, "Integer"))),
            ).size shouldBe
                1
            codes(
                e,
                activity(list),
                remove("m", list, byPosition = true).copy(pins = listOf(pin("m", "removeAt", UmlPinDirection.IN))),
            ).size shouldBe
                1
            val tooMany = clear("c").copy(pins = (0..UmlPin.MAX_PER_ACTION).map { pin("c", "p$it", UmlPinDirection.IN) })
            codes(e, activity(plain), tooMany).size shouldBe 1
        }

        test("E076: insertAt of an ordered variable") {
            val e = ActivityVariableActionChecks.VARIABLE_INSERT_AT_INVALID
            codes(e, activity(list), add("a", list)).size shouldBe 1
            codes(e, activity(list), add("a", list, insert = true)) shouldBe emptyList()
            codes(e, activity(list), add("a", list, replaceAll = true)) shouldBe emptyList()
            codes(e, activity(plain), add("a", plain, insert = true)).size shouldBe 1
        }

        test("E077: the pins of a remove action follow 16.9.3.4") {
            val e = ActivityVariableActionChecks.VARIABLE_REMOVE_PINS_INVALID
            codes(e, activity(list), remove("m", list, byPosition = true)) shouldBe emptyList()
            codes(e, activity(list), remove("m", list)).size shouldBe 1
            codes(e, activity(list), remove("m", list, byPosition = true, duplicates = true)).size shouldBe 1
            codes(e, activity(list), remove("m", list, duplicates = true)) shouldBe emptyList()
            codes(e, activity(plain), remove("m", plain, byPosition = true)).size shouldBe 1
            codes(e, activity(plain), remove("m", plain)) shouldBe emptyList()
            val both = remove("m", list, byPosition = true).copy(pins = remove("m", list, byPosition = true).pins + remove("m", list).pins)
            codes(e, activity(list), both).size shouldBe 1
        }

        test("W036: insertAt together with isReplaceAll is ignored") {
            val w = ActivityVariableActionChecks.INSERT_AT_IGNORED
            codes(w, activity(list), add("a", list, insert = true, replaceAll = true)).single().isError shouldBe false
            codes(w, activity(list), add("a", list, insert = true)) shouldBe emptyList()
        }

        test("W037: a variable that is written but never read, or not used at all") {
            val w = ActivityVariableActionChecks.VARIABLE_NEVER_READ
            codes(w, activity(plain), add("a")).single().message.contains("never read") shouldBe true
            codes(w, activity(plain)).single().message.contains("not used") shouldBe true
            codes(w, activity(plain), add("a"), read("r")) shouldBe emptyList()
            codes(w, activity(plain), clear("c")).size shouldBe 1
            codes(w, activity(plain)).single().isError shouldBe false
        }

        test("F2: a 1..1 multiplicity counts as exactly one on the value pin") {
            val e = ActivityVariableActionChecks.VARIABLE_PINS_INVALID
            codes(e, activity(plain), add("a").copy(pins = listOf(pin("a", "value", UmlPinDirection.IN, "Integer", "1..1")))) shouldBe
                emptyList()
            codes(e, activity(plain), add("a").copy(pins = listOf(pin("a", "value", UmlPinDirection.IN, "Integer", "1..*")))).size shouldBe
                1
        }
    })
