package dev.kuml.ui.dsl

import dev.kuml.ui.FocusTarget
import dev.kuml.ui.RegionKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class IdRuleTest {
    private val valid = listOf("a", "close", "a_b-1", "0x", "9", "x".repeat(200))
    private val invalid = listOf("", "A", "a.b", "a/b", "a b", "-a", "_a", "~a", "ä", "a\n", " ")

    /** One call per id-carrying function; each takes the explicit id. */
    private val withId: Map<String, (String) -> Unit> =
        mapOf(
            "screen" to { id ->
                ui(name = "m", lang = "en") { screen(title = "S", id = id) { } }
                Unit
            },
            "region" to
                { id ->
                    ui(name = "m", lang = "en") { screen(title = "S") { region(kind = RegionKind.Content, id = id) { } } }
                    Unit
                },
            "dialog" to { id ->
                ui(
                    name = "m",
                    lang = "en",
                ) { screen(title = "S") { dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, id = id) { } } }
                Unit
            },
            "section" to { id ->
                contentModel { section(id = id) { } }
                Unit
            },
            "divider" to { id ->
                contentModel { divider(id = id) }
                Unit
            },
            "card" to { id ->
                contentModel { card(id = id) { } }
                Unit
            },
            "text" to { id ->
                contentModel { text(content = "t", id = id) }
                Unit
            },
            "icon" to { id ->
                contentModel { icon(name = "i", id = id) }
                Unit
            },
            "image" to { id ->
                contentModel { image(alt = null, id = id) }
                Unit
            },
            "placeholder" to { id ->
                contentModel { placeholder(label = "p", id = id) }
                Unit
            },
            "stat" to { id ->
                contentModel { stat(label = "l", value = "v", id = id) }
                Unit
            },
            "notice" to { id ->
                contentModel { notice(message = "m", id = id) }
                Unit
            },
            "detail" to { id ->
                contentModel { detail(id = id) { } }
                Unit
            },
            "entry" to { id ->
                contentModel { detail { entry(label = "l", value = "v", id = id) } }
                Unit
            },
            "form" to { id ->
                contentModel { form(id = id) { } }
                Unit
            },
            "field" to { id ->
                contentModel { field(label = "f", id = id) }
                Unit
            },
            "action" to { id ->
                contentModel { action(label = "a", id = id) }
                Unit
            },
            "collection" to { id ->
                contentModel { collection(id = id) { } }
                Unit
            },
            "col" to { id ->
                contentModel { collection { col(header = "h", id = id) } }
                Unit
            },
            "sampleRow" to { id ->
                contentModel { collection { sampleRow("c", id = id) } }
                Unit
            },
            "tabs" to { id ->
                contentModel { tabs(id = id) { } }
                Unit
            },
            "tab" to { id ->
                contentModel { tabs { tab(label = "t", id = id) { } } }
                Unit
            },
            "chip" to { id ->
                contentModel { chip(label = "c", id = id) }
                Unit
            },
            "column" to { id ->
                contentModel { column(id = id) { } }
                Unit
            },
            "row" to { id ->
                contentModel { row(id = id) { } }
                Unit
            },
            "box" to { id ->
                contentModel { box(id = id) { } }
                Unit
            },
            "spacer" to { id ->
                contentModel { spacer(id = id) }
                Unit
            },
        )

    @Test
    fun validIdsPassEverywhere() {
        for ((name, build) in withId) {
            for (id in valid) {
                try {
                    build(id)
                } catch (e: UiBuildException) {
                    throw AssertionError("$name rejected valid id '$id': ${e.message}")
                }
            }
        }
    }

    @Test
    fun invalidIdsAreRejectedEverywhere() {
        for ((name, build) in withId) {
            for (id in invalid) {
                val e =
                    try {
                        build(id)
                        throw AssertionError("$name accepted invalid id '$id'")
                    } catch (e: UiBuildException) {
                        e
                    }
                e.ruleId shouldBe "UI-ID-005"
            }
        }
    }

    @Test
    fun longIdIsCutInTheMessage() {
        val e = expectRule(ruleId = "UI-ID-005") { contentModel { text(content = "t", id = "A".repeat(500)) } }
        (e.message!!.length < 300) shouldBe true
    }
}
