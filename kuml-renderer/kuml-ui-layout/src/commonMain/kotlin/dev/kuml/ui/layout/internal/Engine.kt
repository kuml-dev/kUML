package dev.kuml.ui.layout.internal

import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.layout.UiLayoutCodes
import dev.kuml.ui.layout.UiLayoutSeverity
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.layout.UiTextMetrics

/** Measured and placed node: size plus children with offsets relative to this node. */
internal class Placed(
    val node: LNode,
    val w: Int,
    val h: Int,
    val lines: List<String>?,
    val kids: List<Kid>,
)

internal class Kid(
    val dx: Int,
    val dy: Int,
    val p: Placed,
)

private const val MAX_COORD = 1_000_000_000L

internal fun clampCoord(v: Long): Int = v.coerceIn(0L, MAX_COORD).toInt()

/**
 * Two-pass integer layout. Widths flow top-down (the parent decides the width of each child from
 * the max-content width, which is cached per node), heights flow bottom-up (a child's height is
 * computed once, after its width is known). Fill and stretch re-lay a subtree out at most once per
 * level and only when the subtree reacts to extra height; a work budget (a pure function of the
 * model, not of time) switches that re-layout off on pathological trees.
 */
internal class Engine(
    private val metrics: UiTextMetrics,
    private val warnings: MutableList<UiLayoutWarning>,
) {
    private var work = 0L
    private val canRelayout: Boolean get() = work < RELAYOUT_BUDGET

    private val seen = HashSet<String>()

    fun warn(
        code: String,
        id: String,
        message: String,
    ) {
        // A subtree may be laid out twice (natural, then stretched); report each finding once.
        if (seen.add("$code|$id|$message")) {
            warnings +=
                UiLayoutWarning(code = code, severity = UiLayoutSeverity.Warning, elementId = id, message = message)
        }
    }

    // ── max-content width ───────────────────────────────────────────────

    fun intrinsic(n: LNode): Int {
        if (n.collapsed) return 0
        val fixed = n.width
        if (fixed is Sz.Px) return fixed.value
        if (n.intrinsicCache >= 0) return n.intrinsicCache
        val kids = n.children.filter { !it.collapsed }
        val v: Long =
            when (n.axis) {
                Axis.Leaf -> {
                    val t = n.text
                    val tw = if (t == null) 0L else metrics.lineWidth(line = t.text, style = t.style).toLong()
                    maxOf(n.baseW.toLong(), tw + 2L * n.padX + n.extraW)
                }
                Axis.Column, Axis.Overlay -> {
                    val content = (kids.maxOfOrNull { intrinsic(it) } ?: 0).toLong() + 2L * n.padding
                    if (n.axis == Axis.Overlay && n.ratio != null) maxOf(n.baseW.toLong(), content) else content
                }
                Axis.Row, Axis.Flow ->
                    kids.fold(0L) { a, c -> a + intrinsic(c) } + gapsOf(count = kids.size, gap = n.gap) + 2L * n.padding
                Axis.Grid -> {
                    val cols = maxOf(1, n.gridColumns)
                    val widest = kids.maxOfOrNull { intrinsic(it) } ?: 0
                    cols.toLong() * widest + gapsOf(count = cols, gap = n.gap) + 2L * n.padding
                }
                Axis.Table -> tableHints(n).fold(0L) { a, b -> a + b }
            }
        n.intrinsicCache = v.coerceIn(0L, UiLayoutTokens.MAX_DP.toLong()).toInt()
        return n.intrinsicCache
    }

    private fun gapsOf(
        count: Int,
        gap: Int,
    ): Long = if (count > 1) (count - 1).toLong() * gap else 0L

    private fun tableHints(n: LNode): List<Int> {
        val cols = n.colSizes.size
        val out = IntArray(cols)
        for (row in n.children) {
            for ((j, cell) in row.children.withIndex()) {
                if (j < cols) out[j] = maxOf(out[j], intrinsic(cell))
            }
        }
        return out.toList()
    }

    // ── width rules ─────────────────────────────────────────────────────

    /** Width of [c] in a context with [avail] inner width and cross alignment [align]. */
    private fun crossW(
        c: LNode,
        avail: Int,
        align: CrossAlign,
    ): Int {
        if (c.collapsed) return 0
        return when (val w = c.width) {
            is Sz.Px -> w.value
            is Sz.Fill -> avail
            Sz.Hug ->
                when {
                    c.alwaysStretch || c.fillsAvailable || c.hasFillWidthChild || c.distributesWidth -> avail
                    align == CrossAlign.Stretch && c.stretchable -> avail
                    else -> minOf(intrinsic(c), avail)
                }
        }
    }

    private fun alignOffset(
        align: CrossAlign,
        avail: Int,
        size: Int,
    ): Int =
        when (align) {
            CrossAlign.Start, CrossAlign.Stretch -> 0
            CrossAlign.Center -> maxOf(0, (avail - size) / 2)
            CrossAlign.End -> maxOf(0, avail - size)
        }

    // ── layout ──────────────────────────────────────────────────────────

    fun layout(
        n: LNode,
        w: Int,
        forcedH: Int?,
    ): Placed {
        work++
        if (n.collapsed) return Placed(node = n, w = 0, h = 0, lines = null, kids = emptyList())
        val h0 = (n.height as? Sz.Px)?.value ?: forcedH
        return when (n.axis) {
            Axis.Leaf -> leaf(n = n, w = w, h0 = h0)
            Axis.Column -> column(n = n, w = w, h0 = h0)
            Axis.Row -> row(n = n, w = w, h0 = h0)
            Axis.Overlay -> overlay(n = n, w = w, h0 = h0)
            Axis.Flow -> flow(n = n, w = w, h0 = h0)
            Axis.Grid -> grid(n = n, w = w, h0 = h0)
            Axis.Table -> table(n = n, w = w)
        }
    }

    private fun leaf(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val t = n.text
        var lines: List<String>? = null
        var contentH = 0
        if (t != null) {
            val inner = maxOf(0, w - 2 * n.padX - n.extraW)
            val l =
                if (t.noWrap) {
                    if (t.text.isEmpty()) emptyList() else listOf(t.text)
                } else {
                    metrics.wrap(text = t.text, style = t.style, maxWidth = inner).lines
                }
            lines = l
            val widest = l.maxOfOrNull { metrics.lineWidth(line = it, style = t.style) } ?: 0
            if (widest > inner) warn(code = UiLayoutCodes.TEXT_OVERFLOW, id = n.id, message = "Text is wider than its box")
            contentH = (if (t.noWrap) 1 else l.size) * metrics.lineHeight(t.style)
        }
        var h = maxOf(n.minH, contentH + 2 * n.padY)
        val r = n.ratio
        if (r != null) h = clampCoord(w.toLong() * r.second / r.first)
        if (h0 != null &&
            h > h0
        ) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the fixed height")
        }
        return Placed(node = n, w = w, h = h0 ?: h, lines = lines, kids = emptyList())
    }

    private fun column(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val pad = n.padding
        val innerW = maxOf(0, w - 2 * pad)
        val kids = n.children
        val placed = arrayOfNulls<Placed>(kids.size)
        val cws = IntArray(kids.size)
        val definiteInner = h0?.let { maxOf(0, it - 2 * pad) }
        var sumH = 0L
        var visible = 0
        val fillIdx = ArrayList<Int>()
        for ((i, c) in kids.withIndex()) {
            if (c.collapsed) {
                placed[i] = layout(n = c, w = 0, forcedH = null)
                continue
            }
            visible++
            cws[i] = crossW(c = c, avail = innerW, align = n.align)
            if (c.height is Sz.Fill && definiteInner != null) {
                fillIdx += i
            } else {
                val p = layout(n = c, w = cws[i], forcedH = null)
                placed[i] = p
                sumH += p.h
            }
        }
        val gaps = gapsOf(count = visible, gap = n.gap)
        if (fillIdx.isNotEmpty()) {
            val rest = clampCoord((definiteInner ?: 0) - sumH - gaps)
            val shares = distribute(rest = rest, weights = fillIdx.map { (kids[it].height as Sz.Fill).weight })
            for ((k, i) in fillIdx.withIndex()) {
                val p = layout(n = kids[i], w = cws[i], forcedH = shares[k])
                placed[i] = p
                sumH += p.h
            }
        }
        val natural = sumH + gaps + 2L * pad
        val h = h0 ?: clampCoord(maxOf(n.minH.toLong(), natural))
        if (h0 != null &&
            natural > h0
        ) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the fixed height")
        }
        val free = clampCoord(h - natural)
        val off = arrangeOffsets(arrange = n.arrange, free = free, count = visible)
        val out = ArrayList<Kid>(kids.size)
        var y = pad.toLong() + off.start
        var vi = 0
        var warned = false
        for ((i, c) in kids.withIndex()) {
            val p = placed[i]!!
            if (c.collapsed) {
                out += Kid(dx = pad, dy = clampCoord(y), p = p)
                continue
            }
            if (vi > 0) y += n.gap + off.extraBefore(vi)
            if (cws[i] > innerW && !warned) {
                warned = true
                warn(code = UiLayoutCodes.HORIZONTAL_OVERFLOW, id = c.id, message = "Element is wider than its container")
            }
            out += Kid(dx = pad + alignOffset(align = n.align, avail = innerW, size = cws[i]), dy = clampCoord(y), p = p)
            y += p.h
            vi++
        }
        return Placed(node = n, w = w, h = h, lines = null, kids = out)
    }

    private fun row(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val pad = n.padding
        val innerW = maxOf(0, w - 2 * pad)
        val kids = n.children
        val visible = kids.count { !it.collapsed }
        val gaps = gapsOf(count = visible, gap = n.gap)
        val widths = IntArray(kids.size)
        var fixedSum = 0L
        for ((i, c) in kids.withIndex()) {
            val cw = c.width
            if (!c.collapsed && cw is Sz.Px) {
                widths[i] = cw.value
                fixedSum += cw.value
            }
        }
        val rest = innerW - gaps - fixedSum
        var hugAvail = if (rest < 0) innerW.toLong() else rest
        var hugSum = 0L
        for ((i, c) in kids.withIndex()) {
            if (c.collapsed || c.width !is Sz.Hug) continue
            val cw = if (c.hasFillWidthChild || c.distributesWidth) hugAvail.toInt() else minOf(intrinsic(c).toLong(), hugAvail).toInt()
            widths[i] = cw
            hugAvail -= cw
            hugSum += cw
        }
        val fillIdx = kids.indices.filter { !kids[it].collapsed && kids[it].width is Sz.Fill }
        val fillRest = clampCoord(rest - hugSum)
        val shares = distribute(rest = fillRest, weights = fillIdx.map { (kids[it].width as Sz.Fill).weight })
        for ((k, i) in fillIdx.withIndex()) widths[i] = shares[k]
        val used = widths.fold(0L) { a, b -> a + b } + gaps
        if (used > innerW) {
            warn(code = UiLayoutCodes.HORIZONTAL_OVERFLOW, id = n.id, message = "Children are wider than the container")
        }
        val placed = kids.mapIndexed { i, c -> layout(n = c, w = widths[i], forcedH = null) }.toMutableList()
        val maxH = placed.maxOfOrNull { it.h } ?: 0
        val h = h0 ?: clampCoord(maxOf(n.minH.toLong(), maxH.toLong() + 2L * pad))
        if (h0 != null && maxH.toLong() + 2L * pad > h0) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the available height")
        }
        val innerH = maxOf(0, h - 2 * pad)
        for ((i, c) in kids.withIndex()) {
            val p = placed[i]
            val wants =
                !c.collapsed &&
                    c.height !is Sz.Px &&
                    (c.height is Sz.Fill || c.alwaysStretch || (n.align == CrossAlign.Stretch && c.stretchable))
            if (wants && p.h < innerH) {
                placed[i] =
                    if (c.heightSensitive && canRelayout) {
                        layout(n = c, w = widths[i], forcedH = innerH)
                    } else {
                        Placed(node = p.node, w = p.w, h = innerH, lines = p.lines, kids = p.kids)
                    }
            }
        }
        val free = if (fillIdx.isEmpty()) clampCoord(innerW - used) else 0
        val off = arrangeOffsets(arrange = n.arrange, free = free, count = visible)
        val out = ArrayList<Kid>(kids.size)
        var x = pad.toLong() + off.start
        var vi = 0
        for ((i, c) in kids.withIndex()) {
            val p = placed[i]
            if (c.collapsed) {
                out += Kid(dx = clampCoord(x), dy = pad, p = p)
                continue
            }
            if (vi > 0) x += n.gap + off.extraBefore(vi)
            val dy = pad + alignOffset(align = n.align, avail = innerH, size = p.h)
            out += Kid(dx = clampCoord(x), dy = dy, p = p)
            x += p.w
            vi++
        }
        return Placed(node = n, w = w, h = h, lines = null, kids = out)
    }

    private fun overlay(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val pad = n.padding
        val innerW = maxOf(0, w - 2 * pad)
        val kids = n.children
        val placed =
            kids.map { c ->
                val cw =
                    when (val s = c.width) {
                        is Sz.Px -> s.value
                        is Sz.Fill -> innerW
                        Sz.Hug -> if (c.collapsed) 0 else minOf(intrinsic(c), innerW)
                    }
                layout(n = c, w = cw, forcedH = null)
            }
        val maxH = placed.maxOfOrNull { it.h } ?: 0
        val r = n.ratio
        val h =
            when {
                r != null && !(n.height is Sz.Px && h0 != null) -> clampCoord(w.toLong() * r.second / r.first)
                else -> h0 ?: clampCoord(maxOf(n.minH.toLong(), maxH.toLong() + 2L * pad))
            }
        if (r == null && h0 != null && maxH.toLong() + 2L * pad > h0) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the available height")
        }
        val innerH = maxOf(0, h - 2 * pad)
        val out =
            placed.map { p ->
                val horizontal =
                    when (n.boxAlign) {
                        BoxAlign.TopStart, BoxAlign.Start, BoxAlign.BottomStart -> 0
                        BoxAlign.Top, BoxAlign.Center, BoxAlign.Bottom -> maxOf(0, (innerW - p.w) / 2)
                        BoxAlign.TopEnd, BoxAlign.End, BoxAlign.BottomEnd -> maxOf(0, innerW - p.w)
                    }
                val vertical =
                    when (n.boxAlign) {
                        BoxAlign.TopStart, BoxAlign.Top, BoxAlign.TopEnd -> 0
                        BoxAlign.Start, BoxAlign.Center, BoxAlign.End -> maxOf(0, (innerH - p.h) / 2)
                        BoxAlign.BottomStart, BoxAlign.Bottom, BoxAlign.BottomEnd -> maxOf(0, innerH - p.h)
                    }
                Kid(dx = pad + horizontal, dy = pad + vertical, p = p)
            }
        return Placed(node = n, w = w, h = h, lines = null, kids = out)
    }

    private fun flow(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val pad = n.padding
        val innerW = maxOf(0, w - 2 * pad)
        val out = ArrayList<Kid>()
        var x = 0L
        var y = 0L
        var lineH = 0
        var first = true
        for (c in n.children) {
            if (c.collapsed) {
                out += Kid(dx = pad, dy = pad, p = layout(n = c, w = 0, forcedH = null))
                continue
            }
            val cw = minOf(intrinsic(c), innerW)
            val p = layout(n = c, w = cw, forcedH = null)
            if (!first && x + p.w > innerW) {
                y += lineH + n.gap
                x = 0
                lineH = 0
            }
            out += Kid(dx = clampCoord(pad + x), dy = clampCoord(pad + y), p = p)
            x += p.w + n.gap
            lineH = maxOf(lineH, p.h)
            first = false
        }
        val natural = if (first) 2L * pad else y + lineH + 2L * pad
        val h = h0 ?: clampCoord(maxOf(n.minH.toLong(), natural))
        if (h0 != null && natural > h0) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the available height")
        }
        return Placed(node = n, w = w, h = h, lines = null, kids = out)
    }

    private fun grid(
        n: LNode,
        w: Int,
        h0: Int?,
    ): Placed {
        val pad = n.padding
        val innerW = maxOf(0, w - 2 * pad)
        val cols = maxOf(1, n.gridColumns)
        val colW = distribute(rest = innerW - ((cols - 1) * n.gap).coerceAtLeast(0), weights = List(cols) { 1 })
        val rows = ArrayList<Pair<List<Int>, Boolean>>()
        var current = ArrayList<Int>()
        val out = ArrayList<Kid>()
        for ((i, c) in n.children.withIndex()) {
            if (c.collapsed) {
                out += Kid(dx = pad, dy = pad, p = layout(n = c, w = 0, forcedH = null))
                continue
            }
            if (c.fullRow) {
                if (current.isNotEmpty()) rows += current to false
                current = ArrayList()
                rows += listOf(i) to true
            } else {
                current += i
                if (current.size == cols) {
                    rows += current to false
                    current = ArrayList()
                }
            }
        }
        if (current.isNotEmpty()) rows += current to false
        var y = pad.toLong()
        var warned = false
        for ((ri, row) in rows.withIndex()) {
            if (ri > 0) y += n.gap
            val (idx, full) = row
            var rowH = 0
            val cells = ArrayList<Kid>()
            var x = pad.toLong()
            for ((j, i) in idx.withIndex()) {
                val c = n.children[i]
                val cellW = if (full) innerW else colW[j]
                val cw = crossW(c = c, avail = cellW, align = n.align)
                if (cw > cellW && !warned) {
                    warned = true
                    warn(code = UiLayoutCodes.HORIZONTAL_OVERFLOW, id = c.id, message = "Element is wider than its grid cell")
                }
                val p = layout(n = c, w = cw, forcedH = null)
                cells += Kid(dx = clampCoord(x + alignOffset(align = n.align, avail = cellW, size = cw)), dy = clampCoord(y), p = p)
                rowH = maxOf(rowH, p.h)
                x += cellW + n.gap
            }
            out += cells
            y += rowH
        }
        val natural = y + pad
        val h = h0 ?: clampCoord(maxOf(n.minH.toLong(), natural))
        if (h0 != null && natural > h0) {
            warn(code = UiLayoutCodes.VERTICAL_OVERFLOW, id = n.id, message = "Content is taller than the available height")
        }
        return Placed(node = n, w = w, h = h, lines = null, kids = out)
    }

    private fun table(
        n: LNode,
        w: Int,
    ): Placed {
        val cols = n.colSizes.size
        val hints = tableHints(n)
        val colW = IntArray(cols)
        var fixedSum = 0L
        var hugSum = 0L
        for ((j, s) in n.colSizes.withIndex()) {
            when (s) {
                is Sz.Px -> {
                    colW[j] = s.value
                    fixedSum += s.value
                }
                Sz.Hug -> {
                    colW[j] = hints[j]
                    hugSum += hints[j]
                }
                is Sz.Fill -> Unit
            }
        }
        val fillIdx = n.colSizes.indices.filter { n.colSizes[it] is Sz.Fill }
        val rest = w - fixedSum - hugSum
        val shares = distribute(rest = clampCoord(rest), weights = fillIdx.map { (n.colSizes[it] as Sz.Fill).weight })
        for ((k, j) in fillIdx.withIndex()) colW[j] = shares[k]
        if (colW.fold(0L) { a, b -> a + b } >
            w
        ) {
            warn(code = UiLayoutCodes.HORIZONTAL_OVERFLOW, id = n.id, message = "Columns are wider than the table")
        }
        val rows = ArrayList<Kid>()
        var y = 0L
        for (rowNode in n.children) {
            val cells = rowNode.children.mapIndexed { j, c -> layout(n = c, w = if (j < cols) colW[j] else 0, forcedH = null) }
            val rowH = maxOf(rowNode.minH, cells.maxOfOrNull { it.h } ?: 0)
            var x = 0L
            val kids =
                cells.mapIndexed { j, p ->
                    val k = Kid(dx = clampCoord(x), dy = 0, p = Placed(node = p.node, w = p.w, h = rowH, lines = p.lines, kids = p.kids))
                    x += if (j < cols) colW[j] else 0
                    k
                }
            rows += Kid(dx = 0, dy = clampCoord(y), p = Placed(node = rowNode, w = w, h = rowH, lines = null, kids = kids))
            y += rowH
        }
        return Placed(node = n, w = w, h = clampCoord(y), lines = null, kids = rows)
    }

    private companion object {
        const val RELAYOUT_BUDGET: Long = 4_000_000L
    }
}
