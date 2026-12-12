package dev.kuml.uml

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0091: the guard and weight text of an activity edge. */
class ActivityEdgeLabelTest :
    FunSpec(body = {
        test("no guard and no weight gives no label") {
            activityEdgeLabel(guard = null, weight = null) shouldBe null
        }
        test("guard only is the old bracketed text") {
            activityEdgeLabel(guard = "ok", weight = null) shouldBe "[ok]"
        }
        test("an empty guard stays [] unless blank guards are skipped") {
            activityEdgeLabel(guard = "", weight = null) shouldBe "[]"
            activityEdgeLabel(guard = " ", weight = null, skipBlankGuard = true) shouldBe null
        }
        test("weight only") {
            activityEdgeLabel(guard = null, weight = "3") shouldBe "{weight = 3}"
            activityEdgeLabel(guard = null, weight = "*") shouldBe "{weight = *}"
            activityEdgeLabel(guard = null, weight = "1") shouldBe "{weight = 1}"
        }
        test("guard and weight are separated by one space") {
            activityEdgeLabel(guard = "ok", weight = "2") shouldBe "[ok] {weight = 2}"
        }
        test("only the guard is shortened, never the weight") {
            activityEdgeLabel(guard = "abcdefgh", weight = "1000000", shorten = { it.take(4) + "…" }) shouldBe "[abc… {weight = 1000000}"
        }
        test("a weight over the cap is cut defensively, a blank weight is none") {
            activityEdgeLabel(guard = null, weight = "123456789012") shouldBe "{weight = 12345678}"
            activityEdgeLabel(guard = "g", weight = "  ") shouldBe "[g]"
        }
    })
