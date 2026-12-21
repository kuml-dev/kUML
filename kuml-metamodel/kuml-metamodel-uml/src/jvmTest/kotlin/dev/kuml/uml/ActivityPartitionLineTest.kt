package dev.kuml.uml

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML conformance wave 58: the line with the further partitions of an activity node. */
class ActivityPartitionLineTest :
    FunSpec({
        val names = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I")
        val activity = UmlActivity(id = "act", name = "act", partitions = names.map { UmlActivityPartition(id = "act.$it", name = it) })
        val nameOf = partitionNameResolver(listOf(activity))

        fun node(
            vararg ids: String,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(id = "n", name = "n", kind = kind, partitionIds = ids.toList())

        fun lineOfName(name: String) = node("first", "x").partitionLine { if (it == "x") name else null }

        test("no line with zero or one partition") {
            node().partitionLine(nameOf) shouldBe null
            node("act.A").partitionLine(nameOf) shouldBe null
        }

        test("the partitions after the first one, at most three, then the count of the rest") {
            node("act.A", "act.B").partitionLine(nameOf) shouldBe "(B)"
            node("act.A", "act.B", "act.C", "act.D").partitionLine(nameOf) shouldBe "(B, C, D)"
            node(*names.map { "act.$it" }.toTypedArray()).partitionLine(nameOf) shouldBe "(B, C, D, … (+5))"
        }

        test("a duplicate id counts once") {
            node("act.A", "act.A").partitionLine(nameOf) shouldBe null
            node("act.A", "act.B", "act.B").partitionLine(nameOf) shouldBe "(B)"
        }

        test("only action, call behavior action, object node and data store carry the line") {
            for (kind in UmlActivityNodeKind.entries) {
                val drawn =
                    kind == UmlActivityNodeKind.ACTION ||
                        kind == UmlActivityNodeKind.CALL_BEHAVIOR ||
                        kind == UmlActivityNodeKind.OBJECT ||
                        kind == UmlActivityNodeKind.DATA_STORE
                (node("act.A", "act.B", kind = kind).partitionLine(nameOf) != null) shouldBe drawn
            }
        }

        test("an unknown or blank name shows the id") {
            node("act.A", "nope").partitionLine(nameOf) shouldBe "(nope)"
            lineOfName("   ") shouldBe "(x)"
        }

        test("a long name is cut to 24 characters including the ellipsis") {
            lineOfName("a".repeat(24)) shouldBe "(${"a".repeat(24)})"
            lineOfName("a".repeat(25)) shouldBe "(${"a".repeat(23)}…)"
            lineOfName("a".repeat(100_000)) shouldBe "(${"a".repeat(23)}…)"
        }

        test("the cut never leaves half a surrogate pair") {
            val emoji = "\uD83D\uDE00"
            lineOfName("a".repeat(22) + emoji + "tail") shouldBe "(${"a".repeat(22)}…)"
        }

        test("control characters and line separators become a space") {
            lineOfName("a\nb\tc\u2028d\u2029e\u000Cf\u0085g") shouldBe "(a b c d e f g)"
        }

        test("the first partition wins on a duplicate partition id") {
            val second = UmlActivity(id = "two", name = "two", partitions = listOf(UmlActivityPartition(id = "act.B", name = "other")))
            partitionNameResolver(listOf(activity, second))("act.B") shouldBe "B"
        }
    })
