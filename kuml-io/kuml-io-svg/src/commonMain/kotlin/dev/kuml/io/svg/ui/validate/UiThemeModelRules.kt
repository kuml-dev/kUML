package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiStatusMarker
import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.ui.Severity
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.validate.UiDiagnostic
import dev.kuml.ui.validate.UiDiagnosticText
import dev.kuml.ui.validate.UiRules

/** At most this many findings per screen; a screen with thousands of errors needs no thousand messages. */
private const val MAX_PER_SCREEN = 100

/**
 * UI-A11Y-011: a theme that marks states by color only (WCAG 1.4.1, use of color) shows every error in the
 * model by color alone. One finding per element in the error state, per failing notice and per variant patch.
 */
internal object UiThemeModelRules {
    fun check(
        model: UiModel,
        theme: UiTheme,
        out: MutableList<UiDiagnostic>,
    ) {
        if (theme.statusMarker != UiStatusMarker.ColorOnly) return
        for (screen in model.screens) screen(screen = screen, out = out)
    }

    private class Reporter(
        val screenId: String,
        val out: MutableList<UiDiagnostic>,
    ) {
        var count = 0

        fun report(
            elementId: String?,
            variant: String?,
        ) {
            count += 1
            if (count > MAX_PER_SCREEN) {
                if (count == MAX_PER_SCREEN + 1) {
                    out +=
                        UiRules.diagnostic(
                            ruleId = "UI-A11Y-011",
                            message = "Further elements of this screen shown as an error by color only are not listed.",
                            screenId = screenId,
                            elementId = null,
                            variant = null,
                        )
                }
                return
            }
            val what = if (elementId == null) "The screen" else "Element ${UiDiagnosticText.quoted(text = elementId)}"
            out +=
                UiRules.diagnostic(
                    ruleId = "UI-A11Y-011",
                    message = "$what is shown as an error by color only: the theme sets no icon and no text for it.",
                    screenId = screenId,
                    elementId = elementId,
                    variant = variant,
                )
        }
    }

    private fun screen(
        screen: UiScreen,
        out: MutableList<UiDiagnostic>,
    ) {
        val r = Reporter(screenId = screen.id, out = out)
        if (screen.state is UiState.Error) r.report(elementId = null, variant = null)
        val stack = ArrayDeque<UiNode>()
        for (region in screen.regions) {
            if (region.state is UiState.Error) r.report(elementId = region.id, variant = null)
            region.children.asReversed().forEach { stack.addLast(it) }
        }
        for (dialog in screen.dialogs) {
            if (dialog.state is UiState.Error) r.report(elementId = dialog.id, variant = null)
            dialog.footer.asReversed().forEach { stack.addLast(it) }
            dialog.children.asReversed().forEach { stack.addLast(it) }
        }
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            val failing = node.state is UiState.Error || (node is UiNotice && node.severity == Severity.Error)
            if (failing) r.report(elementId = node.id, variant = null)
            if (node is UiTabs) {
                for (tab in node.tabs) if (tab.state is UiState.Error) r.report(elementId = tab.id, variant = null)
            }
            if (node is UiCollection) {
                for (row in node.rows) if (row.state is UiState.Error) r.report(elementId = row.id, variant = null)
            }
            children(node = node).asReversed().forEach { stack.addLast(it) }
        }
        for (variant in screen.variants) {
            if (variant.screenState is UiState.Error) r.report(elementId = null, variant = variant.name)
            for (patch in variant.patches) {
                if (patch.state is UiState.Error) r.report(elementId = patch.targetId, variant = variant.name)
            }
        }
    }

    private fun children(node: UiNode): List<UiNode> =
        when (node) {
            is UiSection -> node.children
            is UiCard -> node.children
            is UiForm -> node.children
            is UiColumn -> node.children
            is UiRow -> node.children
            is UiBox -> node.children
            is UiTabs -> node.tabs.flatMap { it.children }
            is UiCollection -> listOfNotNull(node.slots.empty, node.slots.loading, node.slots.error).flatten()
            else -> emptyList()
        }
}
