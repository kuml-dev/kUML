package dev.kuml.ui.dsl

import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion

/** Canonical rank: Header, Navigation(s), Content, Footer. */
internal fun regionRank(kind: RegionKind): Int =
    when (kind) {
        RegionKind.Header -> 0
        RegionKind.Navigation -> 1
        RegionKind.Content -> 2
        RegionKind.Footer -> 3
    }

private fun BuildContext.regionWith(
    kind: RegionKind,
    children: List<UiNode>,
): UiRegion {
    val context = defaults.contextFor(kind = kind)
    return UiRegion(
        id = nextKey(kind = "region"),
        kind = kind,
        label = null,
        align = defaults.alignRegion,
        arrange = defaults.arrange,
        spacing = spacing(context = context, value = null),
        padding = padding(context = context, value = null),
        width = defaults.width,
        height = defaults.height,
        state = defaults.state,
        a11y = PENDING_A11Y,
        children = children,
    )
}

/**
 * The regions of a screen in canonical order. Direct content (short form) becomes the implicit
 * `Content` region; it is rejected next to any explicit region (UI-STR-002). A screen always gets a
 * `Content` region. Duplicate Header/Content/Footer regions are not rejected here (UI-STR-008).
 */
internal fun BuildContext.assembleRegions(
    explicit: List<UiRegion>,
    direct: List<UiNode>,
): List<UiRegion> {
    if (explicit.isNotEmpty() && direct.isNotEmpty()) {
        throw UiBuildException(
            ruleId = "UI-STR-002",
            message =
                "Inhalt direkt im Screen neben einer region(...) ist nicht erlaubt. " +
                    "Packen Sie diesen Inhalt in region(RegionKind.Content) { ... }.",
        )
    }
    val all = explicit.toMutableList()
    if (direct.isNotEmpty()) {
        all += regionWith(kind = RegionKind.Content, children = direct)
    } else if (all.none { it.kind == RegionKind.Content }) {
        all += regionWith(kind = RegionKind.Content, children = emptyList())
    }
    return all.sortedBy { regionRank(kind = it.kind) }
}
