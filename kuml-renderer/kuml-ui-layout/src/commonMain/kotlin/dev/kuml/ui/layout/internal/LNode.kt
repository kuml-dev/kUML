package dev.kuml.ui.layout.internal

import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.HAlign
import dev.kuml.ui.MainArrange
import dev.kuml.ui.RegionKind
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiTextStyle

/** Size of one axis after token resolution. */
internal sealed interface Sz {
    data object Hug : Sz

    data class Fill(
        val weight: Int,
    ) : Sz

    data class Px(
        val value: Int,
    ) : Sz
}

internal enum class Axis { Column, Row, Overlay, Flow, Grid, Table, Leaf }

internal class TextSpec(
    val text: String,
    val style: UiTextStyle,
    val noWrap: Boolean,
    val align: HAlign = HAlign.Start,
)

/** Layout node before measuring. Built by the expansion; sizes are resolved to dp or weights. */
internal class LNode(
    val id: String,
    val sourceId: String,
    val kind: UiLayoutKind,
    val axis: Axis,
    var width: Sz = Sz.Hug,
    val height: Sz = Sz.Hug,
    val align: CrossAlign = CrossAlign.Start,
    val arrange: MainArrange = MainArrange.Start,
    val boxAlign: BoxAlign = BoxAlign.TopStart,
    val gap: Int = 0,
    val padding: Int = 0,
    val padX: Int = 0,
    val padY: Int = 0,
    val gridColumns: Int = 1,
    val colSizes: List<Sz> = emptyList(),
    val text: TextSpec? = null,
    val stretchable: Boolean = false,
    val alwaysStretch: Boolean = false,
    val fillsAvailable: Boolean = false,
    val fullRow: Boolean = false,
    val collapsed: Boolean = false,
    val hidden: Boolean = false,
    val minH: Int = 0,
    val baseW: Int = 0,
    val extraW: Int = 0,
    val ratio: Pair<Int, Int>? = null,
    val interactive: Boolean = false,
    val hitMinHeight: Int = 0,
    val regionKind: RegionKind? = null,
    val children: List<LNode> = emptyList(),
) {
    /** Cache of the max-content width, `-1` while unknown. */
    var intrinsicCache: Int = -1

    val hasFillWidthChild: Boolean = axis == Axis.Row && children.any { it.width is Sz.Fill }

    /** A row that distributes free space (SpaceBetween etc.) needs the full inner width to have free space at all. */
    val distributesWidth: Boolean = axis == Axis.Row && arrange != MainArrange.Start

    /** Whether giving the node more height than its natural one changes the placement of its children. */
    val heightSensitive: Boolean =
        when (axis) {
            Axis.Column -> arrange != MainArrange.Start || children.any { it.height is Sz.Fill }
            Axis.Row -> align != CrossAlign.Start || children.any { it.height is Sz.Fill }
            Axis.Overlay ->
                boxAlign != BoxAlign.TopStart && boxAlign != BoxAlign.Top && boxAlign != BoxAlign.TopEnd
            else -> false
        }
}
