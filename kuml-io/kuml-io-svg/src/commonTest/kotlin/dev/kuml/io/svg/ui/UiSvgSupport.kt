package dev.kuml.io.svg.ui

import dev.kuml.ui.Device
import dev.kuml.ui.UiModel
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.ui

internal fun contentModel(
    device: Device = Device.Desktop,
    lang: String = "en",
    block: ContentScope.() -> Unit,
): UiModel = ui(name = "m", lang = lang) { screen(title = "S", device = device, id = "s", block = block) }

/** All SVG strings of a result (screens first, then each screen's dialogs). */
internal fun UiSvgResult.allSvgs(): List<String> = screens.flatMap { listOf(it.svg) + it.dialogs.map { d -> d.svg } }

/**
 * Font-independent skeleton: one line per element with a `data-kuml-id`, indented by tree depth, with
 * role and the geometry of its direct `rect` children. No glyph or text width is involved.
 */
internal fun skeleton(svg: String): String {
    val sb = StringBuilder()

    fun walk(
        e: XElem,
        depth: Int,
    ) {
        var d = depth
        val id = e.attr("data-kuml-id")
        if (e.name == "g" && id != null) {
            sb
                .append("  ".repeat(depth))
                .append(id)
                .append(" role=")
                .append(e.attr("role") ?: "-")
            val rects = e.children.filter { it.name == "rect" }
            if (rects.isNotEmpty()) {
                sb.append(" rects=")
                sb.append(rects.joinToString(";") { "${it.attr("x")},${it.attr("y")} ${it.attr("width")}x${it.attr("height")}" })
            }
            sb.append('\n')
            d++
        }
        e.children.forEach { walk(it, d) }
    }
    walk(MiniXml.parse(svg), 0)
    return sb.toString()
}
