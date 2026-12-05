package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.constraint.GeneralizationSetChecks
import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class GeneralizationSetChecksTest :
    FunSpec(body = {
        val device = UmlClass(id = "Device", name = "Device")
        val phone = UmlClass(id = "Phone", name = "Phone")
        val tablet = UmlClass(id = "Tablet", name = "Tablet")
        val category = UmlClass(id = "DeviceCategory", name = "DeviceCategory")
        val g1 = UmlGeneralization(id = "g1", specificId = "Phone", generalId = "Device")
        val g2 = UmlGeneralization(id = "g2", specificId = "Tablet", generalId = "Device")
        val g3 = UmlGeneralization(id = "g3", specificId = "Tablet", generalId = "Phone")
        val base: List<KumlElement> = listOf(device, phone, tablet, g1, g2, g3)

        fun set(
            id: String = "s",
            name: String = "kind",
            members: List<String> = listOf("g1", "g2"),
            powertype: String? = null,
            shared: Boolean? = null,
        ) = UmlGeneralizationSet(
            id = id,
            name = name,
            powertypeId = powertype,
            generalizationIds = members,
            metadata = shared?.let { mapOf(LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(it)) } ?: emptyMap(),
        )

        fun check(
            vararg extra: KumlElement,
            merge: Boolean = false,
        ) = GeneralizationSetChecks.check(elements = base + extra, diagramMergeEdges = merge)

        test(name = "a well formed set has no finding, also with a power type inside a package") {
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(category))
            check(set(powertype = "DeviceCategory"), pkg) shouldBe emptyList()
            check(set(), set(id = "t", members = listOf("g1"))) shouldBe emptyList()
        }

        test(name = "W003 names the set and the unknown or wrong ID") {
            val findings = check(set(members = listOf("g1", "nope", "Phone")))
            findings.map { it.code } shouldContainExactly List(2) { UmlFindingCodes.GSET_UNKNOWN_MEMBER }
            findings[0].message shouldBe "Generalization set 'kind' references unknown generalization 'nope'."
            findings[1].message shouldContain "'Phone' (not a generalization)"
        }

        test(name = "W004, W005 and W006") {
            check(set(members = listOf("g1", "g3"))).single().code shouldBe UmlFindingCodes.GSET_MIXED_GENERAL
            check(set(powertype = "Missing")).single().code shouldBe UmlFindingCodes.GSET_UNKNOWN_POWERTYPE
            check(set(powertype = "g1")).single().code shouldBe UmlFindingCodes.GSET_UNKNOWN_POWERTYPE
            val empty = check(set(name = "", members = emptyList())).single()
            empty.code shouldBe UmlFindingCodes.GSET_EMPTY
            empty.message shouldBe "Generalization set 's' has no members."
        }

        test(name = "W007 only for two shared sets, including shared by mergeEdges") {
            val a = set(id = "a", name = "a", members = listOf("g1"), shared = true)
            check(a, set(id = "b", name = "b", members = listOf("g1"))) shouldBe emptyList()
            val finding = check(a, set(id = "b", name = "b", members = listOf("g1"), shared = true)).single()
            finding.code shouldBe UmlFindingCodes.GSET_SHARED_CONFLICT
            finding.subjectId shouldBe "g1"
            finding.message shouldContain "'a', 'b'"
            check(
                set(id = "a", name = "a", members = listOf("g1")),
                set(id = "b", name = "b", members = listOf("g1")),
                merge = true,
            ).single().code shouldBe UmlFindingCodes.GSET_SHARED_CONFLICT
        }

        test(name = "findings are capped and control characters are removed") {
            val many = set(members = (1..500).map { "x$it" })
            check(many).size shouldBe UmlReferenceChecks.MAX_FINDINGS + 1
            val message = check(set(name = "evil\n\u001B[31m", members = listOf("n\r\nope"))).single().message
            message shouldNotContain "\n"
            message shouldNotContain "\r"
            message shouldNotContain "\u001B"
        }
    })
