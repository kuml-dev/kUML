package dev.kuml.ui.layout.internal

import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.MainArrange
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSize
import dev.kuml.ui.layout.UiInteractiveBox
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiLayoutNode
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.layout.UiRect
import dev.kuml.ui.layout.UiRegionBox
import dev.kuml.ui.layout.UiScreenLayout
import dev.kuml.ui.layout.UiTextLayout
import dev.kuml.ui.layout.UiTextMetrics
import dev.kuml.ui.layout.UiTextStyle

/** Lays out one screen; appends its warnings (expansion first, then layout) to [warnings]. */
internal fun layoutScreen(
    model: UiModel,
    screen: UiScreen,
    metrics: UiTextMetrics,
    warnings: MutableList<UiLayoutWarning>,
): UiScreenLayout {
    val expandWarnings = ArrayList<UiLayoutWarning>()
    val layoutWarnings = ArrayList<UiLayoutWarning>()
    val ex = Expander(lang = model.lang, device = screen.device, warnings = expandWarnings)
    val engine = Engine(metrics = metrics, warnings = layoutWarnings)
    val profile = UiLayoutTokens.profile(screen.device)
    val phone = screen.device == Device.Phone
    val m = UiLayoutTokens.spacing(Spacing.M)

    val firstHeader = screen.regions.firstOrNull { it.kind == RegionKind.Header }
    // With a header the title shares the header edge (header padding) instead of the content edge.
    val titlePadX = if (firstHeader != null) UiLayoutTokens.spacing(firstHeader.padding) else m

    val title =
        LNode(
            id = "${screen.id}/title",
            sourceId = screen.id,
            kind = UiLayoutKind.ScreenTitle,
            axis = Axis.Leaf,
            text = TextSpec(text = screen.title, style = UiTextStyle.H1, noWrap = false),
            padX = titlePadX,
            padY = m,
            stretchable = true,
            collapsed = !screen.showTitle,
            hidden = !screen.showTitle,
        )

    fun region(
        r: UiRegion,
        fill: Boolean,
        widthOverride: Sz? = null,
    ): LNode =
        LNode(
            id = r.id,
            sourceId = r.id,
            kind = UiLayoutKind.Region,
            axis = if (r.kind == RegionKind.Navigation && phone) Axis.Flow else Axis.Column,
            width = widthOverride ?: ex.sz(u = r.width, id = r.id),
            height = if (fill && r.height == UiSize.Hug) Sz.Fill(1) else ex.sz(u = r.height, id = r.id),
            align = r.align,
            arrange = r.arrange,
            gap = UiLayoutTokens.spacing(if (r.kind == RegionKind.Navigation && phone) Spacing.S else r.spacing),
            padding = UiLayoutTokens.spacing(r.padding),
            stretchable = true,
            regionKind = r.kind,
            children = ex.expandAll(nodes = r.children, depth = 1, parent = Axis.Column),
        )

    val headers = screen.regions.filter { it.kind == RegionKind.Header }
    val navs = screen.regions.filter { it.kind == RegionKind.Navigation }
    val contents = screen.regions.filter { it.kind == RegionKind.Content }
    val footers = screen.regions.filter { it.kind == RegionKind.Footer }

    val rootKids = ArrayList<LNode>()
    rootKids += title
    headers.forEach { rootKids += region(it, fill = false) }
    if (phone || navs.isEmpty()) {
        navs.forEach { rootKids += region(it, fill = false) }
        contents.forEach { rootKids += region(it, fill = true) }
    } else {
        val navColumn =
            LNode(
                id = "${screen.id}/navigation",
                sourceId = screen.id,
                kind = UiLayoutKind.Container,
                axis = Axis.Column,
                width = Sz.Px(UiLayoutTokens.NAVIGATION_WIDTH),
                align = CrossAlign.Stretch,
                children = navs.map { region(it, fill = false) },
            )
        val main =
            contents.map { c ->
                region(c, fill = false, widthOverride = if (c.width == UiSize.Hug) Sz.Fill(1) else null)
            }
        rootKids +=
            LNode(
                id = "${screen.id}/body",
                sourceId = screen.id,
                kind = UiLayoutKind.Container,
                axis = Axis.Row,
                height = Sz.Fill(1),
                align = CrossAlign.Stretch,
                children = listOf(navColumn) + main,
            )
    }
    footers.forEach { rootKids += region(it, fill = false) }

    val root =
        LNode(
            id = screen.id,
            sourceId = screen.id,
            kind = UiLayoutKind.Screen,
            axis = Axis.Column,
            width = Sz.Px(profile.width),
            align = CrossAlign.Stretch,
            children = rootKids,
        )
    val first = engine.layout(n = root, w = profile.width, forcedH = null)
    val placed = if (first.h < profile.minHeight) engine.layout(n = root, w = profile.width, forcedH = profile.minHeight) else first

    val interactive = ArrayList<UiInteractiveBox>()
    val regions = ArrayList<UiRegionBox>()
    val frame =
        toNode(
            p = placed,
            x = 0,
            y = 0,
            frameId = screen.id,
            metrics = metrics,
            targetMin = profile.targetMin,
            interactive = interactive,
            regions = regions,
        )

    val dialogs =
        screen.dialogs.map { d ->
            val node = dialogNode(d = d, ex = ex, width = profile.dialogWidth)
            val p = engine.layout(n = node, w = profile.dialogWidth, forcedH = null)
            toNode(
                p = p,
                x = 0,
                y = 0,
                frameId = d.id,
                metrics = metrics,
                targetMin = profile.targetMin,
                interactive = interactive,
                regions = regions,
            )
        }
    warnings += expandWarnings
    warnings += layoutWarnings
    return UiScreenLayout(
        screenId = screen.id,
        device = screen.device,
        frame = frame,
        dialogs = dialogs,
        readingOrder = readingOrder(screen),
        interactive = interactive,
        regions = regions,
    )
}

private fun dialogNode(
    d: UiDialog,
    ex: Expander,
    width: Int,
): LNode {
    val s = UiLayoutTokens.spacing(Spacing.S)
    val body = ex.expandAll(nodes = d.children, depth = 1, parent = Axis.Column)
    val footerKids = ex.expandAll(nodes = d.footer, depth = 1, parent = Axis.Row)
    if (d.actions == DialogActions.Stretch) footerKids.forEach { it.width = Sz.Fill(1) }
    val kids = ArrayList<LNode>()
    kids +=
        LNode(
            id = "${d.id}/title",
            sourceId = d.id,
            kind = UiLayoutKind.Heading,
            axis = Axis.Leaf,
            text = TextSpec(text = d.title, style = UiTextStyle.H2, noWrap = false),
            stretchable = true,
        )
    kids += body
    if (footerKids.isNotEmpty()) {
        kids +=
            LNode(
                id = "${d.id}/footer",
                sourceId = d.id,
                kind = UiLayoutKind.DialogFooter,
                axis = Axis.Row,
                arrange = if (d.actions == DialogActions.End) MainArrange.End else MainArrange.Start,
                gap = s,
                stretchable = true,
                children = footerKids,
            )
    }
    return LNode(
        id = d.id,
        sourceId = d.id,
        kind = UiLayoutKind.Dialog,
        axis = Axis.Column,
        width = Sz.Px(width),
        align = CrossAlign.Stretch,
        gap = UiLayoutTokens.spacing(d.spacing),
        padding = UiLayoutTokens.spacing(d.padding),
        children = kids,
    )
}

private fun toNode(
    p: Placed,
    x: Int,
    y: Int,
    frameId: String,
    metrics: UiTextMetrics,
    targetMin: Int,
    interactive: MutableList<UiInteractiveBox>,
    regions: MutableList<UiRegionBox>,
): UiLayoutNode {
    val n = p.node
    val rect = UiRect(x = x, y = y, width = p.w, height = p.h)
    if (n.interactive) {
        val extra = maxOf(0, maxOf(n.hitMinHeight, targetMin) - p.h)
        val extraW = maxOf(0, targetMin - p.w)
        interactive +=
            UiInteractiveBox(
                id = n.id,
                sourceId = n.sourceId,
                kind = n.kind,
                frameId = frameId,
                rect =
                    UiRect(
                        x = maxOf(0, x - extraW / 2),
                        y =
                            maxOf(
                                0,
                                y - extra / 2,
                            ),
                        width = p.w + extraW,
                        height = p.h + extra,
                    ),
            )
    }
    val rk = n.regionKind
    if (rk != null) regions += UiRegionBox(id = n.id, kind = rk, rect = rect)
    val text =
        n.text?.let { t ->
            UiTextLayout(style = t.style, lines = p.lines ?: emptyList(), lineHeight = metrics.lineHeight(t.style), align = t.align)
        }
    val kids =
        p.kids.map {
            toNode(
                p = it.p,
                x = clampCoord(x.toLong() + it.dx),
                y = clampCoord(y.toLong() + it.dy),
                frameId = frameId,
                metrics = metrics,
                targetMin = targetMin,
                interactive = interactive,
                regions = regions,
            )
        }
    return UiLayoutNode(
        id = n.id,
        sourceId = n.sourceId,
        kind = n.kind,
        rect = rect,
        text = text,
        visuallyHidden = n.hidden,
        children = kids,
    )
}
