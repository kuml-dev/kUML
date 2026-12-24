package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityStructuralFeatureActionChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** Wave D5: the four structural feature actions, their JSON and `KUML-UML-E078` to `E080`, `W038`, `W039`. */
class ActivityStructuralFeatureActionTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }
        val natural = "UnlimitedNatural"
        val total = UmlProperty(id = "Order.total", name = "total", type = UmlTypeRef(name = "Integer"))
        val items = UmlProperty(id = "Order.items", name = "items", type = UmlTypeRef(name = "Item"), isOrdered = true, isUnique = false)
        val tags = UmlProperty(id = "Order.tags", name = "tags", type = UmlTypeRef(name = "Tag"))
        val counter = UmlProperty(id = "Order.counter", name = "counter", type = UmlTypeRef(name = "Integer"), isStatic = true)
        val frozen = UmlProperty(id = "Order.frozen", name = "frozen", type = UmlTypeRef(name = "Integer"), isReadOnly = true)
        val order = UmlClass(id = "Order", name = "Order", attributes = listOf(total, items, tags, counter, frozen))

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
            feature: String? = "total",
            pins: List<UmlPin> = emptyList(),
            replaceAll: Boolean = false,
            removeDuplicates: Boolean = false,
            cls: String? = "Order",
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            pins = pins,
            ownerActivityId = "A",
            featuringClassifierName = cls,
            structuralFeatureName = feature,
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
        )

        val activity = UmlActivity(id = "A", name = "A")

        fun codes(
            code: String,
            vararg elements: KumlElement,
        ) = ActivityParameterChecks.check(listOf(activity, order) + elements.toList()).filter { it.code == code }

        fun obj(id: String) = pin(id, "object", UmlPinDirection.IN, "Order")

        fun read(
            id: String,
            feature: String = "total",
            type: String? = null,
        ) = node(id, UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, feature, listOf(obj(id), pin(id, "result", UmlPinDirection.OUT, type)))

        fun clear(
            id: String,
            feature: String = "total",
        ) = node(id, UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE, feature, listOf(obj(id)))

        fun add(
            id: String,
            feature: String = "total",
            insert: Boolean = false,
            replaceAll: Boolean = false,
        ) = node(
            id,
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            feature,
            listOf(obj(id), pin(id, "value", UmlPinDirection.IN)) +
                (if (insert) listOf(pin(id, "insertAt", UmlPinDirection.IN, natural)) else emptyList()),
            replaceAll = replaceAll,
        )

        fun remove(
            id: String,
            feature: String = "total",
            byPosition: Boolean = false,
            duplicates: Boolean = false,
        ) = node(
            id,
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            feature,
            listOf(obj(id), if (byPosition) pin(id, "removeAt", UmlPinDirection.IN, natural) else pin(id, "value", UmlPinDirection.IN)),
            removeDuplicates = duplicates,
        )

        test("the new kinds are appended after CLEAR_VARIABLE; the old ordinals stay") {
            UmlActivityNodeKind.entries.filter { it.isStructuralFeatureAction } shouldBe
                listOf(
                    UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                    UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                    UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                    UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                )
            UmlActivityNodeKind.entries.filter { it.isStructuralFeatureAction } shouldBe
                UmlActivityNodeKind.entries.filter { it.isStructuralFeatureAction }
            UmlActivityNodeKind.entries.filter { it.isWriteStructuralFeatureAction } shouldBe
                UmlActivityNodeKind.entries.filter { it.isStructuralFeatureAction }.takeLast(2)
            UmlActivityNodeKind.BROADCAST_SIGNAL.ordinal shouldBe 20
            UmlActivityNodeKind.CLEAR_VARIABLE.ordinal shouldBe 24
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE.ordinal shouldBe 25
        }

        test("JSON round trip keeps the feature; defaults are not serialized") {
            val n = add("a", "items", insert = true, replaceAll = true)
            val text = json.encodeToString(UmlActivityNode.serializer(), n)
            json.decodeFromString(UmlActivityNode.serializer(), text) shouldBe n
            val plain =
                json.encodeToString(
                    UmlActivityNode.serializer(),
                    UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION),
                )
            plain.contains("featuringClassifierName") shouldBe false
            plain.contains("structuralFeatureName") shouldBe false
        }

        test("the label shows Class::feature and ? for an empty part") {
            read("r").structuralFeatureLabel() shouldBe "Order::total"
            node("x", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, feature = null).structuralFeatureLabel() shouldBe "Order::?"
            node("x", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, cls = " ").structuralFeatureLabel() shouldBe "?::total"
        }

        test("valid actions give no errors") {
            for (n in listOf(
                read("r"),
                clear("c"),
                add("a"),
                remove("m"),
                add("a2", "items", insert = true),
                remove("m2", "items", byPosition = true),
            )) {
                ActivityParameterChecks.check(listOf(activity, order, n)).filter { it.isError } shouldBe emptyList()
            }
        }

        test("E078: missing feature, foreign data, wrong flag, static, too long") {
            val e = ActivityStructuralFeatureActionChecks.FEATURE_REFERENCE_INVALID
            codes(e, read("r").copy(structuralFeatureName = null)).size shouldBe 1
            codes(e, read("r").copy(featuringClassifierName = " ")).size shouldBe 1
            codes(
                e,
                UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION, structuralFeatureName = "total"),
            ).size shouldBe
                1
            codes(e, read("r").copy(isReplaceAll = true)).size shouldBe 1
            codes(e, add("a").copy(isRemoveDuplicates = true)).size shouldBe 1
            codes(e, remove("m").copy(isReplaceAll = true)).size shouldBe 1
            codes(e, read("r", "counter")).size shouldBe 1
            codes(e, read("r").copy(structuralFeatureName = "x".repeat(UmlActivityNode.MAX_EVENT_TEXT_CHARS + 1))).size shouldBe 1
        }

        test("the flags of the new kinds raise no variable action error") {
            ActivityParameterChecks
                .check(listOf(activity, order, add("a", replaceAll = true), remove("m", duplicates = true)))
                .filter { it.code == "KUML-UML-E072" } shouldBe emptyList()
        }

        test("E079: pin set, direction, multiplicity, types") {
            val e = ActivityStructuralFeatureActionChecks.FEATURE_PINS_INVALID
            codes(e, read("r").copy(pins = listOf(obj("r")))).size shouldBe 1
            codes(e, read("r").copy(pins = listOf(pin("r", "result", UmlPinDirection.OUT)))).size shouldBe 1
            codes(e, clear("c").copy(pins = emptyList())).size shouldBe 1
            codes(e, clear("c").copy(pins = listOf(obj("c"), pin("c", "value", UmlPinDirection.IN)))).size shouldBe 1
            codes(e, clear("c").copy(pins = listOf(obj("c"), pin("c", "result", UmlPinDirection.OUT, "Order")))) shouldBe emptyList()
            codes(e, clear("c").copy(pins = listOf(obj("c"), pin("c", "result", UmlPinDirection.OUT, "Other")))).size shouldBe 1
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.OUT)))).size shouldBe 2
            codes(e, clear("c").copy(pins = listOf(obj("c"), obj("c")))).size shouldBe 1
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.IN, "Order", "0..*")))).size shouldBe 1
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.IN, "Wrong")))).size shouldBe 1
            codes(e, add("a").copy(pins = listOf(obj("a")))).size shouldBe 1
            codes(e, read("r", "total", "String")).size shouldBe 1
            codes(e, read("r", "total", "Integer")) shouldBe emptyList()
            codes(e, add("a").copy(pins = listOf(obj("a"), pin("a", "value", UmlPinDirection.IN, "String")))).size shouldBe 1
            codes(
                e,
                add(
                    "a",
                    "items",
                    insert = true,
                ).copy(pins = listOf(obj("a"), pin("a", "value", UmlPinDirection.IN), pin("a", "insertAt", UmlPinDirection.IN, "Integer"))),
            ).size shouldBe
                1
            val tooMany = clear("c").copy(pins = (0..UmlPin.MAX_PER_ACTION).map { pin("c", "p$it", UmlPinDirection.IN) })
            codes(e, tooMany).size shouldBe 1
        }

        test("E080: insertAt and removeAt against ordered, unique and the flags") {
            val e = ActivityStructuralFeatureActionChecks.FEATURE_POSITION_INVALID
            codes(e, add("a", "items")).size shouldBe 1
            codes(e, add("a", "items", insert = true)) shouldBe emptyList()
            codes(e, add("a", "items", replaceAll = true)) shouldBe emptyList()
            codes(e, add("a", "total", insert = true)).size shouldBe 1
            codes(e, remove("m", "items", byPosition = true)) shouldBe emptyList()
            codes(e, remove("m", "items")).size shouldBe 1
            codes(e, remove("m", "items", duplicates = true)) shouldBe emptyList()
            codes(e, remove("m", "total", byPosition = true)).size shouldBe 1
            val both = remove("m", "items", byPosition = true).let { it.copy(pins = it.pins + pin("m", "value", UmlPinDirection.IN)) }
            codes(e, both).size shouldBe 1
            codes(e, remove("m").copy(pins = listOf(obj("m")))).size shouldBe 1
        }

        test("W038: an unresolved feature only gets the structural checks") {
            val w = ActivityStructuralFeatureActionChecks.FEATURE_UNRESOLVED
            codes(w, read("r", "missing")).single().isError shouldBe false
            codes(w, read("r").copy(featuringClassifierName = "Unknown")).size shouldBe 1
            codes(w, read("r")) shouldBe emptyList()
            codes(ActivityStructuralFeatureActionChecks.FEATURE_POSITION_INVALID, add("a", "missing")) shouldBe emptyList()
        }

        test("W039: write on a read-only feature, insertAt with isReplaceAll") {
            val w = ActivityStructuralFeatureActionChecks.FEATURE_WRITE_QUESTIONABLE
            codes(w, add("a", "frozen")).size shouldBe 1
            codes(w, read("r", "frozen")) shouldBe emptyList()
            codes(w, add("a", "items", insert = true, replaceAll = true)).size shouldBe 1
            codes(w, add("a", "items", insert = true)) shouldBe emptyList()
        }

        test("duplicate IDs do not crash") {
            ActivityParameterChecks.check(listOf(activity, order, read("r"), read("r"))).filter { it.isError } shouldBe emptyList()
        }

        test("F2: a 1..1 multiplicity counts as exactly one on the object pin") {
            val e = ActivityStructuralFeatureActionChecks.FEATURE_PINS_INVALID
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.IN, "Order", "1..1")))) shouldBe emptyList()
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.IN, "Order", "1")))) shouldBe emptyList()
            codes(e, clear("c").copy(pins = listOf(pin("c", "object", UmlPinDirection.IN, "Order", "1..*")))).size shouldBe 1
        }
    })
