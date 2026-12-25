package dev.kuml.io.svg.ui

import dev.kuml.ui.Device
import dev.kuml.ui.UiModel
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * Checks the ARIA attributes of every fixture render against ARIA 1.2 (ADR-0019 open point, wave 1d-1): roles are real
 * and not abstract, required context and required states are present, states sit only on roles that support them, names
 * exist where a role needs them, and a presentational element is neither focusable nor named. The table below is the
 * subset of ARIA 1.2 that the renderer can emit; it is written down here, not derived from the renderer.
 *
 * Findings that are deliberate are listed in [allowed] with the reason; everything else fails the test.
 */
class UiAriaConformanceTest {
    private val roles: Set<String> =
        setOf(
            "alert",
            "alertdialog",
            "banner",
            "button",
            "cell",
            "columnheader",
            "combobox",
            "contentinfo",
            "definition",
            "dialog",
            "document",
            "form",
            "group",
            "heading",
            "img",
            "link",
            "list",
            "listbox",
            "listitem",
            "main",
            "navigation",
            "note",
            "paragraph",
            "presentation",
            "region",
            "row",
            "searchbox",
            "separator",
            "spinbutton",
            "status",
            "switch",
            "tab",
            "table",
            "tablist",
            "tabpanel",
            "term",
            "textbox",
        )

    /** role to the roles of which it must be an owned element (an ancestor with one of these roles). */
    private val requiredContext: Map<String, Set<String>> =
        mapOf(
            "row" to setOf("table", "grid", "rowgroup", "treegrid"),
            "cell" to setOf("row"),
            "columnheader" to setOf("row"),
            "listitem" to setOf("list"),
            "tab" to setOf("tablist"),
        )

    /** role to the attributes ARIA 1.2 requires on it. */
    private val requiredAttributes: Map<String, Set<String>> =
        mapOf(
            "heading" to setOf("aria-level"),
            "switch" to setOf("aria-checked"),
            "combobox" to setOf("aria-expanded"),
        )

    /** state or property to the roles that support it; absent means global. */
    private val supportedOn: Map<String, Set<String>> =
        mapOf(
            "aria-pressed" to setOf("button"),
            "aria-selected" to setOf("tab", "option", "gridcell", "row"),
            "aria-checked" to setOf("switch", "checkbox", "radio", "option", "menuitemcheckbox"),
            "aria-level" to setOf("heading", "listitem", "row", "treeitem"),
            "aria-expanded" to setOf("combobox", "button", "link", "row", "listitem", "tab", "region"),
            "aria-required" to setOf("textbox", "searchbox", "combobox", "spinbutton", "listbox", "switch", "checkbox"),
            "aria-invalid" to setOf("textbox", "searchbox", "combobox", "spinbutton", "listbox", "switch", "checkbox"),
            "aria-modal" to setOf("dialog", "alertdialog"),
        )

    private val globalStates: Set<String> =
        setOf("aria-current", "aria-busy", "aria-disabled", "aria-live", "aria-hidden", "aria-label", "aria-labelledby")

    /** roles that must carry an accessible name. */
    private val nameRequired: Set<String> = setOf("dialog", "alertdialog", "img", "form", "region")

    /** roles on which ARIA 1.2 prohibits a name. */
    private val nameProhibited: Set<String> = setOf("presentation", "paragraph", "generic")

    /** Deliberate deviations, each with its reason. Key: `check:role` or `check:role:attribute`. */
    private val allowed: Map<String, String> =
        mapOf(
            "context:cell" to
                "The list and card presentations of a collection draw their cells as role cell inside a listitem; ARIA 1.2 wants " +
                "a row as owner. The renderer's role depends only on the layout kind, not on the parent, so fixing it needs a " +
                "parent-aware role (planned with the next renderer wave, reported in wave 1d-1).",
        )

    private fun fixtures(): List<Pair<String, UiModel>> =
        listOf(
            "login" to loginModel(),
            "login-phone" to loginModel(device = Device.Phone),
            "login-error" to loginModel(emailError = "bad", openDialog = true),
            "list" to listModel(),
            "list-phone" to listModel(device = Device.Phone),
            "detail" to detailModel(),
            "form" to formModel(),
            "dashboard" to dashboardModel(),
            "states" to statesModel(),
            "sink" to kitchenSink(),
            "sink-phone" to kitchenSink(device = Device.Phone),
            "evil" to evilModel(),
        )

    private class Node(
        val el: XElem,
        val ancestors: List<XElem>,
    )

    private fun nodes(): List<Pair<String, Node>> {
        val out = ArrayList<Pair<String, Node>>()
        for ((name, model) in fixtures()) {
            for (svg in render(model = model).second.allSvgs()) {
                fun walk(
                    e: XElem,
                    anc: List<XElem>,
                ) {
                    out += name to Node(el = e, ancestors = anc)
                    e.children.forEach { walk(it, anc + e) }
                }
                walk(MiniXml.parse(svg), emptyList())
            }
        }
        return out
    }

    private fun failures(check: (Node) -> List<String>): List<String> =
        nodes()
            .flatMap { (fixture, node) -> check(node).map { key -> key to fixture } }
            .filter { (key, _) -> key !in allowed }
            .map { (key, fixture) -> "$key (in $fixture)" }
            .distinct()

    @Test
    fun everyRoleIsANonAbstractAria12Role() {
        failures { n ->
            listOfNotNull(
                n.el
                    .attr("role")
                    ?.takeIf { it !in roles }
                    ?.let { "unknown-role:$it" },
            )
        } shouldBe emptyList()
    }

    @Test
    fun requiredContextIsPresent() {
        failures { n ->
            val role = n.el.attr("role")
            val needed = requiredContext[role]
            if (needed == null || n.ancestors.any { it.attr("role") in needed }) emptyList() else listOf("context:$role")
        } shouldBe emptyList()
    }

    @Test
    fun requiredStatesAndPropertiesArePresent() {
        failures { n ->
            val role = n.el.attr("role")
            requiredAttributes[role].orEmpty().filter { n.el.attr(it) == null }.map { "required:$role:$it" }
        } shouldBe emptyList()
    }

    @Test
    fun statesSitOnlyOnRolesThatSupportThem() {
        failures { n ->
            val role = n.el.attr("role")
            n.el.attrs
                .map { it.first }
                .filter { it.startsWith("aria-") && it !in globalStates }
                .filter { attr -> supportedOn[attr]?.let { role !in it } ?: true }
                .map { "state:$role:$it" }
        } shouldBe emptyList()
    }

    @Test
    fun namesExistWhereARoleNeedsOne() {
        failures { n ->
            val role = n.el.attr("role")
            val named = !n.el.attr("aria-label").isNullOrBlank() || n.el.attr("aria-labelledby") != null
            if (role in nameRequired && !named && n.el.attr("aria-hidden") != "true") listOf("name:$role") else emptyList()
        } shouldBe emptyList()
    }

    @Test
    fun noNameIsSetWhereARoleProhibitsOne() {
        failures { n ->
            val role = n.el.attr("role")
            val named = n.el.attr("aria-label") != null
            when {
                named && role == null && n.el.name == "g" && n.el.attr("data-kuml-id") != null -> listOf("prohibited:no-role")
                named && role in nameProhibited -> listOf("prohibited:$role")
                else -> emptyList()
            }
        } shouldBe emptyList()
    }

    @Test
    fun aPresentationalElementIsNeverNamedOrDescribed() {
        failures { n ->
            if (n.el.attr("role") != "presentation") {
                emptyList()
            } else {
                listOfNotNull(
                    "presentation:named".takeIf { n.el.attr("aria-label") != null || n.el.attr("aria-labelledby") != null },
                    "presentation:focusable".takeIf { n.el.attr("tabindex") != null },
                )
            }
        } shouldBe emptyList()
    }

    @Test
    fun theSvgRootIsADocumentWithNameAndLanguage() {
        for ((name, model) in fixtures()) {
            for (svg in render(model = model).second.allSvgs()) {
                val root = MiniXml.parse(svg)
                (name to root.attr("role")) shouldBe (name to "document")
                val accessibleName = root.children.firstOrNull { it.name == "title" }?.text
                (name to accessibleName.isNullOrBlank()) shouldBe (name to false)
                (name to root.attr("lang").isNullOrBlank()) shouldBe (name to false)
            }
        }
    }
}
