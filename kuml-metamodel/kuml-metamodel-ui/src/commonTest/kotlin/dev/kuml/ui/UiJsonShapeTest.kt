package dev.kuml.ui

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.test.Test
import kotlin.test.assertTrue

/** Guards the JSON format: stable `@type` names and complete key sets (with explicit nulls and defaults). */
class UiJsonShapeTest {
    private val common = setOf("id", "width", "height", "state", "a11y")
    private val containerAlign = setOf("align", "arrange", "spacing", "padding", "children")

    private val typed: Map<String, List<Set<String>>> =
        mapOf(
            "section" to listOf(common + setOf("title", "layout", "align", "arrange", "spacing", "padding", "children")),
            "divider" to listOf(common),
            "card" to listOf(common + setOf("title", "elevation") + containerAlign),
            "text" to listOf(common + setOf("content", "style"), emptySet()),
            "icon" to listOf(common + setOf("name", "label")),
            "image" to listOf(common + setOf("alt", "ratio")),
            "placeholder" to listOf(common + setOf("label", "kind", "ratio")),
            "stat" to listOf(common + setOf("label", "value", "delta", "trend")),
            "notice" to listOf(common + setOf("message", "severity", "title")),
            "detail" to listOf(common + setOf("title", "entries")),
            "form" to listOf(common + setOf("title", "layout", "errorSummary", "align", "spacing", "children")),
            "field" to listOf(common + setOf("label", "kind", "required", "hint", "value", "placeholder", "autocomplete")),
            "action" to listOf(common + setOf("label", "intent", "emphasis", "target", "icon")),
            "collection" to listOf(common + setOf("title", "presentation", "density", "rowTarget", "cols", "rows", "slots")),
            "tabs" to listOf(common + setOf("label", "tabs")),
            "chip" to listOf(common + setOf("label", "selectable", "icon")),
            "column" to listOf(common + containerAlign),
            "row" to listOf(common + containerAlign),
            "box" to listOf(common + setOf("align", "padding", "children")),
            "spacer" to listOf(common + setOf("size")),
            "default" to listOf(emptySet()),
            "disabled" to listOf(emptySet()),
            "loading" to listOf(emptySet()),
            "error" to listOf(setOf("message")),
            "focused" to listOf(emptySet()),
            "selected" to listOf(emptySet()),
            "empty" to listOf(emptySet()),
            "element" to listOf(setOf("id")),
            "screenStart" to listOf(emptySet()),
            "hug" to listOf(emptySet()),
            "fill" to listOf(setOf("weight")),
            "fixedToken" to listOf(setOf("token")),
            "fixedDp" to listOf(setOf("dp")),
            "stack" to listOf(emptySet()),
            "grid" to listOf(setOf("columns")),
            "secret" to listOf(emptySet()),
            "choice" to listOf(setOf("options", "selection", "selected")),
            "toggle" to listOf(setOf("on")),
        )

    // Untyped objects, identified by their exact key set.
    private val plain: Set<Set<String>> =
        setOf(
            setOf("name", "lang", "schemaVersion", "screens", "metadata"),
            setOf("id", "title", "showTitle", "device", "state", "regions", "dialogs", "a11y", "variants"),
            setOf("name", "screenState", "patches"),
            setOf("targetId", "state", "open", "selectedTabId"),
            setOf("id", "kind", "label", "align", "arrange", "spacing", "padding", "width", "height", "state", "a11y", "children"),
            setOf(
                "id",
                "title",
                "returnFocusTo",
                "initialFocus",
                "actions",
                "closeOnEscape",
                "open",
                "spacing",
                "padding",
                "state",
                "a11y",
                "children",
                "footer",
            ),
            setOf(
                "role",
                "label",
                "description",
                "focusable",
                "tabIndex",
                "readingOrder",
                "hidden",
                "decorative",
                "liveRegion",
                "headingLevel",
            ),
            setOf("id", "label", "value"),
            setOf("id", "header", "width", "align"),
            setOf("id", "cells", "state"),
            setOf("empty", "loading", "error"),
            setOf("id", "label", "selected", "icon", "state", "children"),
        )

    private fun walk(
        element: JsonElement,
        seenTyped: MutableSet<String>,
        seenPlain: MutableSet<Set<String>>,
    ) {
        when (element) {
            is JsonArray -> element.forEach { walk(element = it, seenTyped = seenTyped, seenPlain = seenPlain) }
            is JsonObject -> {
                val type = (element["@type"] as? JsonPrimitive)?.contentOrNull
                val keys = element.keys - "@type"
                if (type != null) {
                    val expected = typed[type] ?: throw AssertionError("Unexpected @type '$type'")
                    if (keys !in expected) throw AssertionError("Keys of '$type' differ: $keys vs $expected")
                    seenTyped += type
                } else if (keys.isNotEmpty()) {
                    if (keys !in plain) throw AssertionError("Unexpected object with keys $keys")
                    seenPlain += keys
                }
                element.values.forEach { walk(element = it, seenTyped = seenTyped, seenPlain = seenPlain) }
            }
            else -> Unit
        }
    }

    @Test
    fun keySetsAreCompleteAndStable() {
        val tree = UiJson.json.parseToJsonElement(UiJson.encode(fullModel()))
        val seenTyped = mutableSetOf<String>()
        val seenPlain = mutableSetOf<Set<String>>()
        walk(element = tree, seenTyped = seenTyped, seenPlain = seenPlain)
        // Every node type and every plain object kind is exercised by the fixture.
        for (node in listOf(
            "section",
            "divider",
            "card",
            "text",
            "icon",
            "image",
            "placeholder",
            "stat",
            "notice",
            "detail",
            "form",
            "field",
        )) {
            assertTrue(node in seenTyped, "Node type not exercised: $node")
        }
        for (node in listOf("action", "collection", "tabs", "chip", "column", "row", "box", "spacer")) {
            assertTrue(node in seenTyped, "Node type not exercised: $node")
        }
        plain.forEach { assertTrue(it in seenPlain, "Plain object not exercised: $it") }
    }

    @Test
    fun nullsAndDefaultsAreWritten() {
        val text = UiJson.encode(fullModel())
        assertTrue("\"schemaVersion\":1" in text)
        assertTrue("\"title\":null" in text)
        assertTrue("\"hint\":null" in text)
        assertTrue("\"metadata\":{}" in text)
        assertTrue("\"children\":[]" in text)
    }

    @Test
    fun choiceAndToggleDefaultsAreWritten() {
        val model =
            UiModel(
                name = "n",
                lang = "de",
                screens =
                    listOf(
                        testScreen().copy(
                            regions =
                                listOf(
                                    region(
                                        kind = RegionKind.Content,
                                        children =
                                            listOf(
                                                allNodeSamples().filterIsInstance<UiField>().single().copy(
                                                    kind = FieldKind.Choice(options = listOf("a")),
                                                ),
                                                allNodeSamples().filterIsInstance<UiField>().single().copy(
                                                    id = "t",
                                                    kind = FieldKind.Toggle(),
                                                ),
                                            ),
                                    ),
                                ),
                            dialogs = emptyList(),
                        ),
                    ),
            )
        val text = UiJson.encode(model)
        assertTrue("\"selection\":\"Single\"" in text)
        assertTrue("\"selected\":[]" in text)
        assertTrue("\"on\":false" in text)
    }

    @Test
    fun autocompleteIsThreeValued() {
        val base = allNodeSamples().filterIsInstance<UiField>().single()
        val values = listOf("email", "", null)
        for (v in values) {
            val model =
                UiModel(
                    name = "n",
                    lang = "de",
                    screens =
                        listOf(
                            testScreen().copy(
                                regions = listOf(region(kind = RegionKind.Content, children = listOf(base.copy(autocomplete = v)))),
                                dialogs = emptyList(),
                            ),
                        ),
                )
            val text = UiJson.encode(model)
            val expected = if (v == null) "\"autocomplete\":null" else "\"autocomplete\":\"$v\""
            assertTrue(expected in text, "Missing $expected")
            val back = UiJson.decode(text)
            val field = (
                back.screens
                    .single()
                    .regions
                    .single()
                    .children
                    .single() as UiField
            )
            field.autocomplete shouldBe v
        }
    }

    @Test
    fun encodingIsDeterministic() {
        UiJson.encode(fullModel()) shouldBe UiJson.encode(fullModel())
    }
}
