package dev.kuml.io.svg.ui

import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiScreen
import dev.kuml.ui.layout.UiLayoutNode
import dev.kuml.ui.layout.UiLayoutResult
import dev.kuml.ui.layout.UiLayoutSeverity
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.layout.UiScreenLayout

private const val SVG_NS: String = "http://www.w3.org/2000/svg"
private const val DIALOG_MARGIN: Int = 24

/**
 * SVG renderer of the UI design model (ADR-0019 1b-2): `UiModel` + `UiLayoutResult` become one SVG per
 * screen and one per dialog. Deterministic (Int coordinates, fixed attribute order), pure Kotlin, no scripts,
 * no external resources. Layout warnings are passed through unchanged, every affected node also carries
 * `data-kuml-warning`.
 */
public object UiSvgRenderer {
    /** Renders every screen and dialog of [layout], which must come from [model]. */
    public fun render(
        model: UiModel,
        layout: UiLayoutResult,
        theme: UiTheme = UiTheme.Wireframe,
    ): UiSvgResult {
        val lookup = UiStateLookup(model)
        val codes = warningCodes(layout)
        val rendererWarnings = ArrayList<UiLayoutWarning>()
        val reported = HashSet<String>()
        val screens =
            layout.screens.map { sl ->
                val screen = lookup.item(sl.screenId) as? UiScreen
                if (screen == null) {
                    rendererWarnings +=
                        UiLayoutWarning(
                            code = UiSvgCodes.UNKNOWN_SOURCE,
                            severity = UiLayoutSeverity.Warning,
                            elementId = sl.screenId,
                            message = "No screen '${sl.screenId}' in the model",
                        )
                }
                renderScreen(
                    ctx =
                        Ctx(
                            lang = model.lang,
                            theme = theme,
                            lookup = lookup,
                            codes = codes,
                            warnings = rendererWarnings,
                            reported = reported,
                        ),
                    sl = sl,
                    screen = screen,
                )
            }
        return UiSvgResult(screens = screens, warnings = layout.warnings + rendererWarnings)
    }

    private class Ctx(
        val lang: String,
        val theme: UiTheme,
        val lookup: UiStateLookup,
        val codes: Map<String, String>,
        val warnings: MutableList<UiLayoutWarning>,
        val reported: MutableSet<String>,
    )

    private fun warningCodes(layout: UiLayoutResult): Map<String, String> {
        val byId = LinkedHashMap<String, MutableList<String>>()
        for (w in layout.warnings) {
            val list = byId.getOrPut(w.elementId) { ArrayList() }
            if (w.code !in list) list += w.code
        }
        return byId.mapValues { it.value.joinToString(" ") }
    }

    private fun renderScreen(
        ctx: Ctx,
        sl: UiScreenLayout,
        screen: UiScreen?,
    ): UiSvgScreen {
        val reading = HashMap<String, Int>()
        sl.readingOrder.forEachIndexed { i, id -> if (!reading.containsKey(id)) reading[id] = i }
        val frame = sl.frame
        val w = frame.rect.width
        val h = frame.rect.height
        val title = screen?.title ?: sl.screenId
        val desc = "${sl.device.name}, ${sl.regions.size} regions"
        val openDialogs = sl.dialogs.withIndex().filter { (_, d) -> (ctx.lookup.item(d.id) as? UiDialog)?.open == true }

        val out = SvgOut()
        rootOpen(out = out, ctx = ctx, w = w, h = h, title = title, desc = desc)
        out.open(name = "g", "aria-hidden" to if (openDialogs.isNotEmpty()) "true" else null)
        UiFrameRenderer(
            theme = ctx.theme,
            lookup = ctx.lookup,
            readingIndex = reading,
            warnCodes = ctx.codes,
            rendererWarnings = ctx.warnings,
            reportedIds = ctx.reported,
            dialogIndex = -1,
            out = out,
        ).node(n = frame, parent = null, depth = 0)
        out.close()
        for ((k, d) in openDialogs) {
            out.leaf(
                name = "rect",
                "x" to "0",
                "y" to "0",
                "width" to w.s(),
                "height" to h.s(),
                "fill" to ctx.theme.scrimColor,
                "fill-opacity" to opacity(ctx.theme.scrimPercent),
                "aria-hidden" to "true",
            )
            val dx = ((w - d.rect.width) / 2).coerceAtLeast(0)
            val dy = ((h - d.rect.height) / 2).coerceAtLeast(0)
            out.open(name = "g", "transform" to "translate(${dx.s()} ${dy.s()})")
            UiFrameRenderer(
                theme = ctx.theme,
                lookup = ctx.lookup,
                readingIndex = reading,
                warnCodes = ctx.codes,
                rendererWarnings = ctx.warnings,
                reportedIds = ctx.reported,
                dialogIndex = k,
                out = out,
            ).node(n = d, parent = null, depth = 0)
            out.close()
        }
        out.close()
        val dialogs =
            sl.dialogs.mapIndexed {
                k,
                d,
                ->
                UiSvgDialog(dialogId = d.id, svg = renderDialog(ctx = ctx, d = d, k = k, reading = reading))
            }
        return UiSvgScreen(screenId = sl.screenId, svg = out.result(), dialogs = dialogs)
    }

    private fun renderDialog(
        ctx: Ctx,
        d: UiLayoutNode,
        k: Int,
        reading: Map<String, Int>,
    ): String {
        val dialog = ctx.lookup.item(d.id) as? UiDialog
        val w = d.rect.width + 2 * DIALOG_MARGIN
        val h = d.rect.height + 2 * DIALOG_MARGIN
        val out = SvgOut()
        rootOpen(out = out, ctx = ctx, w = w, h = h, title = dialog?.title ?: d.id, desc = "Dialog")
        out.leaf(name = "rect", "x" to "0", "y" to "0", "width" to w.s(), "height" to h.s(), "fill" to ctx.theme.surfaceSubtle)
        out.open(name = "g", "transform" to "translate(${DIALOG_MARGIN.s()} ${DIALOG_MARGIN.s()})")
        UiFrameRenderer(
            theme = ctx.theme,
            lookup = ctx.lookup,
            readingIndex = reading,
            warnCodes = ctx.codes,
            rendererWarnings = ctx.warnings,
            reportedIds = ctx.reported,
            dialogIndex = k,
            out = out,
        ).node(n = d, parent = null, depth = 0)
        out.close()
        out.close()
        return out.result()
    }

    private fun rootOpen(
        out: SvgOut,
        ctx: Ctx,
        w: Int,
        h: Int,
        title: String,
        desc: String,
    ) {
        out.open(
            name = "svg",
            "xmlns" to SVG_NS,
            "role" to "document",
            "aria-labelledby" to "t",
            "lang" to ctx.lang,
            "width" to w.s(),
            "height" to h.s(),
            "viewBox" to "0 0 ${w.s()} ${h.s()}",
            "font-family" to ctx.theme.fontFamily,
        )
        out.text(name = "title", content = title, "id" to "t")
        out.text(name = "desc", content = desc)
    }

    private fun opacity(percent: Int): String {
        val p = percent.coerceIn(0, 100)
        return when {
            p == 100 -> "1"
            p % 10 == 0 -> "0.${p / 10}"
            else -> "0.${(p / 10)}${p % 10}"
        }
    }
}
