package dev.kuml.ui.layout

import dev.kuml.ui.Device
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Property test over several fixtures: no negative numbers, children inside parents, siblings do not overlap. */
class UiLayoutGeometryTest {
    private val models =
        listOf(
            "login desktop" to loginModel(),
            "login phone" to loginModel(device = Device.Phone),
            "login error" to loginModel(emailError = "bad"),
            "sink desktop" to kitchenSink(),
            "sink phone" to kitchenSink(Device.Phone),
        )

    @Test
    fun geometryIsSane() {
        for ((name, model) in models) {
            val result = UiLayout.layout(model = model)
            val warned =
                result.warnings
                    .filter { it.severity == UiLayoutSeverity.Warning }
                    .map { it.elementId }
                    .toSet()
            for (frame in result.screens.flatMap { listOf(it.frame) + it.dialogs }) {
                check(n = frame, warned = warned, model = name)
            }
        }
    }

    private fun check(
        n: UiLayoutNode,
        warned: Set<String>,
        model: String,
    ) {
        val r = n.rect
        (r.x >= 0 && r.y >= 0 && r.width >= 0 && r.height >= 0) shouldBe true
        val overlay = n.kind == UiLayoutKind.Overlay || n.kind == UiLayoutKind.Placeholder
        for (c in n.children) {
            val cr = c.rect
            if (!overlay && n.id !in warned && c.id !in warned && cr.width > 0) {
                val inside = cr.x >= r.x && cr.y >= r.y && cr.x + cr.width <= r.x + r.width && cr.y + cr.height <= r.y + r.height
                if (!inside) throw AssertionError("$model: ${c.id} $cr not inside ${n.id} $r")
            }
        }
        if (!overlay && n.id !in warned) {
            val kids = n.children.filter { it.rect.width > 0 && it.rect.height > 0 && it.id !in warned }
            for (i in kids.indices) {
                for (j in i + 1 until kids.size) {
                    val a = kids[i].rect
                    val b = kids[j].rect
                    val overlaps = a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height
                    if (overlaps) throw AssertionError("$model: ${kids[i].id} $a overlaps ${kids[j].id} $b")
                }
            }
        }
        n.children.forEach { check(n = it, warned = warned, model = model) }
    }

    @Test
    fun everyNodeIdIsUniquePerFrame() {
        for ((name, model) in models) {
            for (s in UiLayout.layout(model = model).screens) {
                for (frame in listOf(s.frame) + s.dialogs) {
                    val ids = frame.flatten().map { it.id }
                    if (ids.size !=
                        ids.toSet().size
                    ) {
                        throw AssertionError("$name: duplicate ids ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}")
                    }
                }
            }
        }
    }
}
