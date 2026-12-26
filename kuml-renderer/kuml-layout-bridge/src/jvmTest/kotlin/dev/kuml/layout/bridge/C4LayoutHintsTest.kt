package dev.kuml.layout.bridge

import dev.kuml.c4.model.DynamicDiagram
import dev.kuml.c4.model.SystemContextDiagram
import dev.kuml.layout.LayoutHints
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class C4LayoutHintsTest :
    FunSpec({
        test("a dynamic diagram gets wider spacing") {
            val spacing = C4LayoutBridge.layoutHintsFor(DynamicDiagram(id = "d", name = "D")).spacing

            spacing.nodeToNode shouldBe 100f
            spacing.edgeToEdge shouldBe 28f
            spacing.layerToLayer shouldBe 120f
        }

        test("every other C4 diagram keeps the default hints") {
            C4LayoutBridge.layoutHintsFor(SystemContextDiagram(id = "s", name = "S")) shouldBe LayoutHints.DEFAULT
        }
    })
