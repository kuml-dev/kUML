package dev.kuml.uml

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0050: the text lines under an operation for its parameter sets and methods. */
class OperationDetailLinesTest :
    FunSpec({
        val int = UmlTypeRef(name = "Int")

        fun operation(
            sets: List<UmlParameterSet> = emptyList(),
            methods: List<String> = emptyList(),
        ) = UmlOperation(
            id = "op",
            name = "find",
            parameters =
                listOf(
                    UmlParameter(id = "p1", name = "order", type = int),
                    UmlParameter(id = "p2", name = "coupon", type = int),
                ),
            parameterSets = sets,
            methodIds = methods,
        )

        fun set(
            name: String,
            vararg ids: String,
        ) = UmlParameterSet(id = "s-$name", name = name, parameterIds = ids.toList(), conditions = listOf("never shown"))

        test("an operation without sets and methods has no detail lines") {
            operation().operationDetailLines().shouldBeEmpty()
        }

        test("sets list their parameter names in model order, conditions are left out") {
            operation(sets = listOf(set("byOrder", "p1"), set("byCoupon", "p2", "p1"))).operationDetailLines() shouldBe
                listOf("{parameterSets: byOrder(order) | byCoupon(coupon, order)}")
        }

        test("an id no parameter carries is shown as the id") {
            operation(sets = listOf(set("s", "ghost"))).operationDetailLines() shouldBe listOf("{parameterSets: s(ghost)}")
        }

        test("eight sets are listed in full, nine are cut with the rest counted") {
            val eight = (1..8).map { set("s$it", "p1") }
            operation(sets = eight).operationDetailLines().single().contains("…") shouldBe false
            val nine = (1..9).map { set("s$it", "p1") }
            val line = operation(sets = nine).operationDetailLines().single()
            line.endsWith(" | … (+1)}") shouldBe true
            line.contains("s9") shouldBe false
        }

        test("methods use the resolved name, the id when unresolved, and are never cut") {
            val ids = (1..12).map { "m$it" }
            val lines =
                operation(methods = listOf("sm", "ghost")).operationDetailLines(behaviorName = {
                    if (it ==
                        "sm"
                    ) {
                        "OrderLifecycle"
                    } else {
                        null
                    }
                })
            lines shouldBe listOf("{method: OrderLifecycle, ghost}")
            operation(methods = ids).operationDetailLines().single() shouldBe "{method: ${ids.joinToString(", ")}}"
        }

        test("sets come first, then the methods") {
            operation(sets = listOf(set("s", "p1")), methods = listOf("m")).operationDetailLines() shouldBe
                listOf("{parameterSets: s(order)}", "{method: m}")
        }

        test("behaviorNameResolver finds a named element by id") {
            val resolver = behaviorNameResolver(listOf(UmlClass(id = "sm", name = "OrderLifecycle")))
            resolver("sm") shouldBe "OrderLifecycle"
            resolver("other") shouldBe null
        }
    })
