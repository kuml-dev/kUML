package dev.kuml.io.svg.ui

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.Elevation
import dev.kuml.ui.FieldKind
import dev.kuml.ui.HAlign
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Severity
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiField
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiLayoutNode
import dev.kuml.ui.layout.UiLayoutSeverity
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.layout.UiTextMetrics
import dev.kuml.ui.layout.UiTextStyle

/** The renderer stops descending below this depth (the layout itself is capped far lower). */
internal const val MAX_RENDER_DEPTH: Int = 1024

private const val ICON_SMALL: Int = 16
private const val ICON_FULL: Int = 24
private const val PILL_HEIGHT: Int = 32
private const val SKELETON_BAR: Int = 8
private const val SKELETON_STEP: Int = 16

/**
 * Draws one layout frame (a screen or a dialog) into [out]. Layout nodes carry absolute coordinates inside
 * their frame, so nothing is nested in transforms. State, intent and severity come from [lookup].
 * Every `when` over [UiLayoutKind] lists all kinds without `else`, so a new kind breaks the compile.
 */
internal class UiFrameRenderer(
    private val theme: UiTheme,
    private val lookup: UiStateLookup,
    private val readingIndex: Map<String, Int>,
    private val warnCodes: Map<String, String>,
    private val rendererWarnings: MutableList<UiLayoutWarning>,
    private val reportedIds: MutableSet<String>,
    private val dialogIndex: Int,
    private val out: SvgOut,
) {
    private val metrics = UiTextMetrics()

    private fun warn(
        code: String,
        id: String,
        message: String,
    ) {
        if (reportedIds.add("$code|$id")) {
            rendererWarnings += UiLayoutWarning(code = code, severity = UiLayoutSeverity.Warning, elementId = id, message = message)
        }
    }

    fun node(
        n: UiLayoutNode,
        parent: UiLayoutNode?,
        depth: Int,
    ) {
        if (depth > MAX_RENDER_DEPTH) {
            warn(code = UiSvgCodes.TOO_DEEP, id = n.id, message = "Layout nested deeper than $MAX_RENDER_DEPTH; subtree not drawn")
            return
        }
        val item = lookup.item(n.sourceId)
        if (!isKnownItem(item)) {
            warn(
                code = UiSvgCodes.UNKNOWN_SOURCE,
                id = n.id,
                message = "No model element '${n.sourceId}' for layout node; drawn without state",
            )
        }
        val main = n.id == n.sourceId
        val st: UiState =
            if (main || n.kind == UiLayoutKind.Input || n.kind == UiLayoutKind.Toggle || n.kind == UiLayoutKind.ToggleTrack) {
                stateOfItem(item)
            } else {
                UiState.Default
            }
        out.open(name = "g", *attributes(n = n, item = item, main = main, st = st))
        val skeleton = main && st is UiState.Loading && usesSkeleton(n = n, item = item)
        paint(n = n, parent = parent, item = item, main = main, st = st, skeleton = skeleton)
        if (!skeleton) {
            for (c in n.children) node(n = c, parent = n, depth = depth + 1)
        }
        out.close()
    }

    // ── semantics ───────────────────────────────────────────────────────

    private fun attributes(
        n: UiLayoutNode,
        item: Any?,
        main: Boolean,
        st: UiState,
    ): Array<Attr> {
        val a = ArrayList<Attr>()
        readingIndex[n.id]?.let { a += "id" to "u$it" }
        if (n.kind == UiLayoutKind.Heading && item is UiDialog && n.id == "${item.id}/title") a += "id" to "dlgt$dialogIndex"
        a += "data-kuml-id" to n.id
        val a11y: A11y? = if (main) a11yOfItem(item) else null
        val hidden = a11y != null && (a11y.hidden || a11y.decorative)
        val role = roleOf(n = n, item = item, main = main, a11y = a11y)
        a += "role" to role
        when (n.kind) {
            UiLayoutKind.ScreenTitle -> {
                a += "aria-level" to "1"
                if (n.visuallyHidden) a += "aria-label" to ((item as? UiScreen)?.title ?: n.text?.lines?.joinToString(" "))
            }
            UiLayoutKind.Heading -> a += "aria-level" to headingLevel(n = n, item = item).toString()
            UiLayoutKind.Dialog -> {
                a += "aria-modal" to "true"
                a += "aria-labelledby" to "dlgt$dialogIndex"
            }
            UiLayoutKind.Input -> {
                val f = item as? UiField
                if (f != null) {
                    a += "aria-label" to (f.a11y.label ?: f.label)
                    if (f.required) a += "aria-required" to "true"
                    if (st is UiState.Error) a += "aria-invalid" to "true"
                    // ARIA 1.2 requires aria-expanded on a combobox; the static picture never shows the popup open
                    if (f.kind is FieldKind.Choice) a += "aria-expanded" to "false"
                }
            }
            UiLayoutKind.Toggle -> {
                val f = item as? UiField
                val on = (f?.kind as? FieldKind.Toggle)?.on == true
                a += "aria-checked" to on.toString()
                if (f != null) a += "aria-label" to (f.a11y.label ?: f.label)
                if (f?.required == true) a += "aria-required" to "true"
            }
            UiLayoutKind.ToggleTrack -> a += "aria-hidden" to "true"
            UiLayoutKind.Tab -> a += "aria-selected" to ((item as? UiTab)?.selected == true).toString()
            UiLayoutKind.Chip -> {
                val c = item as? UiChip
                if (c != null && c.selectable) a += "aria-pressed" to (st is UiState.Selected).toString()
            }
            UiLayoutKind.TableRow, UiLayoutKind.ListRow, UiLayoutKind.CardItem ->
                if (stateOfItem(item) is UiState.Selected) a += "aria-current" to "true"
            UiLayoutKind.Icon ->
                if (!main || (item as? UiIcon)?.label == null) {
                    a += "aria-hidden" to "true"
                } else {
                    a += "aria-label" to (item as UiIcon).label
                }
            UiLayoutKind.Image -> a += "aria-label" to (item as? UiImage)?.alt
            UiLayoutKind.Placeholder -> a += "aria-label" to (item as? UiPlaceholder)?.label
            UiLayoutKind.Region -> a += "aria-label" to (item as? UiRegion)?.label
            else -> Unit
        }
        if (main && a11y != null && item !is UiField && n.kind != UiLayoutKind.Region) {
            if (role != null && a.none { it.first == "aria-label" }) a += "aria-label" to a11y.label
            val live = a11y.liveRegion
            if (live != null) a += "aria-live" to live.name.lowercase()
        }
        if (hidden && a.none { it.first == "aria-hidden" }) a += "aria-hidden" to "true"
        if (main && st is UiState.Loading) a += "aria-busy" to "true"
        if (st is UiState.Disabled && isControl(n.kind)) a += "aria-disabled" to "true"
        warnCodes[n.id]?.let { a += "data-kuml-warning" to it }
        return a.toTypedArray()
    }

    private fun isControl(k: UiLayoutKind): Boolean =
        when (k) {
            UiLayoutKind.Input, UiLayoutKind.Toggle, UiLayoutKind.Button, UiLayoutKind.Link, UiLayoutKind.Chip, UiLayoutKind.Tab -> true
            else -> false
        }

    private fun headingLevel(
        n: UiLayoutNode,
        item: Any?,
    ): Int {
        if (item is UiDialog) return 2
        val modelLevel = a11yOfItem(item)?.headingLevel
        if (modelLevel != null) return modelLevel
        return when (n.text?.style) {
            UiTextStyle.H1 -> 1
            UiTextStyle.H2 -> 2
            else -> 3
        }
    }

    private fun roleOf(
        n: UiLayoutNode,
        item: Any?,
        main: Boolean,
        a11y: A11y?,
    ): String? =
        when (n.kind) {
            UiLayoutKind.Screen -> null
            UiLayoutKind.ScreenTitle, UiLayoutKind.Heading -> "heading"
            UiLayoutKind.Region -> a11y?.role?.let { ariaRole(it) } ?: regionRole((item as? UiRegion)?.kind)
            UiLayoutKind.Container -> containerRole(n = n, item = item, main = main, a11y = a11y)
            UiLayoutKind.Text -> null
            UiLayoutKind.Input ->
                when ((item as? UiField)?.kind) {
                    FieldKind.Search -> "searchbox"
                    FieldKind.Number -> "spinbutton"
                    is FieldKind.Choice -> "combobox"
                    else -> "textbox"
                }
            UiLayoutKind.Toggle -> "switch"
            UiLayoutKind.ToggleTrack -> null
            UiLayoutKind.Button -> "button"
            UiLayoutKind.Link -> "link"
            UiLayoutKind.Chip -> if ((item as? UiChip)?.selectable == true) "button" else null
            UiLayoutKind.Icon -> if (main && (item as? UiIcon)?.label != null) "img" else null
            UiLayoutKind.Image -> if ((item as? UiImage)?.alt != null) "img" else null
            UiLayoutKind.Placeholder -> "img"
            UiLayoutKind.Divider -> "separator"
            UiLayoutKind.Spacer -> null
            UiLayoutKind.Overlay -> if (main) a11y?.role?.let { ariaRole(it) } else null
            UiLayoutKind.ErrorSummary -> "alert"
            UiLayoutKind.TableHeader -> "row"
            UiLayoutKind.TableHeaderCell -> "columnheader"
            UiLayoutKind.TableRow -> "row"
            UiLayoutKind.TableCell -> "cell"
            UiLayoutKind.ListRow, UiLayoutKind.CardItem -> "listitem"
            UiLayoutKind.TabList -> "tablist"
            UiLayoutKind.Tab -> "tab"
            UiLayoutKind.TabPanel -> "tabpanel"
            UiLayoutKind.Dialog -> ariaRole(a11yOfItem(item)?.role ?: A11yRole.Dialog)
            UiLayoutKind.DialogFooter -> "group"
        }

    private fun containerRole(
        n: UiLayoutNode,
        item: Any?,
        main: Boolean,
        a11y: A11y?,
    ): String? {
        if (main) {
            if (item is UiField) return null
            return a11y?.role?.let { ariaRole(it) }
        }
        return when {
            n.id.endsWith("/table") && item is UiCollection -> "table"
            (n.id.endsWith("/list") || n.id.endsWith("/cards")) && item is UiCollection -> "list"
            else -> null
        }
    }

    private fun regionRole(k: RegionKind?): String? =
        when (k) {
            RegionKind.Header -> "banner"
            RegionKind.Content -> "main"
            RegionKind.Footer -> "contentinfo"
            RegionKind.Navigation -> "navigation"
            null -> null
        }

    private fun usesSkeleton(
        n: UiLayoutNode,
        item: Any?,
    ): Boolean =
        item !is UiField &&
            item !is UiCollection &&
            when (n.kind) {
                UiLayoutKind.Container, UiLayoutKind.Overlay, UiLayoutKind.Placeholder, UiLayoutKind.Image,
                UiLayoutKind.Button, UiLayoutKind.Chip, UiLayoutKind.Text,
                -> true
                UiLayoutKind.Screen, UiLayoutKind.ScreenTitle, UiLayoutKind.Region, UiLayoutKind.Heading,
                UiLayoutKind.Input, UiLayoutKind.Toggle, UiLayoutKind.ToggleTrack, UiLayoutKind.Link,
                UiLayoutKind.Icon, UiLayoutKind.Divider, UiLayoutKind.Spacer, UiLayoutKind.ErrorSummary,
                UiLayoutKind.TableHeader, UiLayoutKind.TableHeaderCell, UiLayoutKind.TableRow, UiLayoutKind.TableCell,
                UiLayoutKind.ListRow, UiLayoutKind.CardItem, UiLayoutKind.TabList, UiLayoutKind.Tab,
                UiLayoutKind.TabPanel, UiLayoutKind.Dialog, UiLayoutKind.DialogFooter,
                -> false
            }

    // ── painting ────────────────────────────────────────────────────────

    private fun paint(
        n: UiLayoutNode,
        parent: UiLayoutNode?,
        item: Any?,
        main: Boolean,
        st: UiState,
        skeleton: Boolean,
    ) {
        val r = n.rect
        if (skeleton) {
            skeleton(n)
            return
        }
        val disabled = st is UiState.Disabled
        when (n.kind) {
            UiLayoutKind.Screen -> rect(x = r.x, y = r.y, w = r.width, h = r.height, fill = theme.surfaceDefault, stroke = null, sw = 0)
            UiLayoutKind.ScreenTitle ->
                if (!n.visuallyHidden) {
                    text(
                        n = n,
                        x0 = r.x + titleInset(item as? UiScreen),
                        y0 = r.y + PAD_TITLE,
                        color = theme.textDefault,
                    )
                }
            UiLayoutKind.Heading -> text(n = n, x0 = r.x, y0 = r.y, color = theme.textDefault)
            UiLayoutKind.Region, UiLayoutKind.Spacer, UiLayoutKind.Overlay, UiLayoutKind.TabPanel, UiLayoutKind.DialogFooter -> Unit
            UiLayoutKind.Container -> container(n = n, item = item, main = main, st = st)
            UiLayoutKind.Text -> stateText(n = n, item = item)
            UiLayoutKind.Input -> input(n = n, item = item, st = st)
            UiLayoutKind.Toggle -> Unit
            UiLayoutKind.ToggleTrack -> toggleTrack(n = n, item = item, st = st)
            UiLayoutKind.Button -> button(n = n, item = item, st = st)
            UiLayoutKind.Link -> link(n = n, parent = parent, item = item, st = st)
            UiLayoutKind.Chip -> chip(n = n, item = item, st = st)
            UiLayoutKind.Icon -> icon(n = n, item = item, main = main)
            UiLayoutKind.Image -> image(n)
            UiLayoutKind.Placeholder -> placeholder(n = n, item = item)
            UiLayoutKind.Divider -> rect(x = r.x, y = r.y, w = r.width, h = r.height, fill = theme.divider, stroke = null, sw = 0)
            UiLayoutKind.ErrorSummary ->
                rect(
                    x = r.x,
                    y = r.y,
                    w = r.width,
                    h = r.height,
                    fill = theme.surfaceDefault,
                    stroke = theme.borderStrong,
                    sw = theme.strokeThick,
                    rx = theme.radiusControl,
                )
            UiLayoutKind.TableHeader -> {
                rect(x = r.x, y = r.y, w = r.width, h = r.height, fill = theme.surfaceSubtle, stroke = null, sw = 0)
                rect(x = r.x, y = r.y + r.height - 2, w = r.width, h = 2, fill = theme.borderStrong, stroke = null, sw = 0)
            }
            UiLayoutKind.TableHeaderCell -> cellText(n = n, parent = parent)
            UiLayoutKind.TableRow, UiLayoutKind.ListRow -> row(n = n, item = item)
            UiLayoutKind.TableCell -> cellText(n = n, parent = parent)
            UiLayoutKind.CardItem -> {
                val selected = stateOfItem(item) is UiState.Selected
                rect(
                    x = r.x,
                    y = r.y,
                    w = r.width,
                    h = r.height,
                    fill = if (selected) theme.surfaceSunken else theme.surfaceDefault,
                    stroke = if (selected) theme.borderStrong else theme.borderDefault,
                    sw = if (selected) theme.strokeThick else theme.strokeThin,
                    rx = theme.radiusControl,
                )
            }
            UiLayoutKind.TabList ->
                rect(
                    x = r.x,
                    y = r.y + r.height - 1,
                    w = r.width,
                    h = 1,
                    fill = theme.borderDefault,
                    stroke = null,
                    sw = 0,
                )
            UiLayoutKind.Tab -> tab(n = n, item = item, st = st)
            UiLayoutKind.Dialog ->
                rect(
                    x = r.x,
                    y = r.y,
                    w = r.width,
                    h = r.height,
                    fill = theme.surfaceDefault,
                    stroke = theme.borderStrong,
                    sw = theme.strokeThick,
                    rx = theme.radiusDialog,
                )
        }
        if (disabled && n.kind == UiLayoutKind.Container && main && item !is UiField && item !is UiCard) {
            rect(
                x = r.x,
                y = r.y,
                w = r.width,
                h = r.height,
                fill = null,
                stroke = theme.borderDefault,
                sw = theme.strokeThin,
                rx = theme.radiusControl,
                dashed = true,
            )
        }
    }

    private fun container(
        n: UiLayoutNode,
        item: Any?,
        main: Boolean,
        st: UiState,
    ) {
        val r = n.rect
        if (!main) return
        when (item) {
            is UiCard -> {
                val raised = item.elevation == Elevation.Raised
                if (raised) {
                    rect(
                        x = r.x + SHADOW,
                        y = r.y + SHADOW,
                        w = r.width,
                        h = r.height,
                        fill = theme.surfaceSunken,
                        stroke = null,
                        sw = 0,
                        rx = theme.radiusControl,
                    )
                }
                rect(
                    x = r.x,
                    y = r.y,
                    w = r.width,
                    h = r.height,
                    fill = theme.surfaceDefault,
                    stroke = if (raised) theme.borderStrong else theme.borderDefault,
                    sw = if (raised) theme.strokeThick else theme.strokeThin,
                    rx = theme.radiusControl,
                    dashed = st is UiState.Disabled,
                )
            }
            is UiNotice -> {
                rect(
                    x = r.x,
                    y = r.y,
                    w = r.width,
                    h = r.height,
                    fill = theme.surfaceSubtle,
                    stroke = theme.borderDefault,
                    sw = theme.strokeThin,
                )
                rect(x = r.x, y = r.y, w = NOTICE_BAR, h = r.height, fill = theme.borderStrong, stroke = null, sw = 0)
            }
            else -> Unit
        }
        if (st is UiState.Error && item !is UiField && item !is UiCollection) {
            rect(
                x = r.x,
                y = r.y,
                w = r.width,
                h = r.height,
                fill = null,
                stroke = theme.borderStrong,
                sw = theme.strokeThick,
                rx = theme.radiusControl,
            )
        }
        if (st is UiState.Selected && item !is UiField) {
            rect(
                x = r.x,
                y = r.y,
                w = r.width,
                h = r.height,
                fill = null,
                stroke = theme.borderStrong,
                sw = theme.strokeThick,
                rx = theme.radiusControl,
            )
        }
    }

    private fun stateText(
        n: UiLayoutNode,
        item: Any?,
    ) {
        val r = n.rect
        val suffixes = listOf("/error", "/empty", "/loading")
        val kindIcon =
            suffixes.firstOrNull { n.id == n.sourceId + it }?.let {
                when (it) {
                    "/error" -> UiIcons.ERROR
                    "/empty" -> UiIcons.EMPTY
                    else -> UiIcons.LOADING
                }
            }
        if (kindIcon != null) {
            val lh = n.text?.lineHeight ?: ICON_SMALL
            icon(path = kindIcon, x = r.x, y = r.y + (lh - ICON_SMALL) / 2, size = ICON_SMALL, color = theme.textDefault)
            text(n = n, x0 = r.x + ICON_SMALL + 4, y0 = r.y, color = theme.textDefault)
            return
        }
        if (n.id == n.sourceId + "/required" && item is UiField) {
            text(n = n, x0 = r.x, y0 = r.y, color = theme.textMuted, wrapLines = { "($it)" })
            return
        }
        val color = if (n.text?.style == UiTextStyle.Caption) theme.textMuted else theme.textDefault
        text(n = n, x0 = r.x, y0 = r.y, color = color)
    }

    /** Same rule as the layout: with a header region the title shares the header edge, else the content edge. */
    private fun titleInset(screen: UiScreen?): Int {
        val header = screen?.regions?.firstOrNull { it.kind == RegionKind.Header } ?: return PAD_TITLE
        return UiLayoutTokens.spacing(header.padding)
    }

    private fun cellText(
        n: UiLayoutNode,
        parent: UiLayoutNode?,
    ) {
        val r = n.rect
        val inTable = parent?.kind == UiLayoutKind.TableRow || parent?.kind == UiLayoutKind.TableHeader
        val px = if (inTable) CELL_PAD_X else 0
        val py = if (inTable) CELL_PAD_Y else 0
        val color = if (n.text?.style == UiTextStyle.Caption) theme.textMuted else theme.textDefault
        val align = n.text?.align ?: HAlign.Start
        when (align) {
            HAlign.Start -> text(n = n, x0 = r.x + px, y0 = r.y + py, color = color)
            HAlign.Center -> text(n = n, x0 = r.x + r.width / 2, y0 = r.y + py, color = color, anchor = "middle")
            HAlign.End -> text(n = n, x0 = r.x + r.width - px, y0 = r.y + py, color = color, anchor = "end")
        }
    }

    private fun row(
        n: UiLayoutNode,
        item: Any?,
    ) {
        val r = n.rect
        if ((item as? CollectionRow)?.state is UiState.Selected) {
            rect(x = r.x, y = r.y, w = r.width, h = r.height, fill = theme.surfaceSunken, stroke = null, sw = 0)
            rect(x = r.x, y = r.y, w = ROW_BAR, h = r.height, fill = theme.borderStrong, stroke = null, sw = 0)
        }
        rect(x = r.x, y = r.y + r.height - 1, w = r.width, h = 1, fill = theme.divider, stroke = null, sw = 0)
    }

    private fun input(
        n: UiLayoutNode,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val f = item as? UiField
        val disabled = st is UiState.Disabled
        val error = st is UiState.Error
        rect(
            x = r.x,
            y = r.y,
            w = r.width,
            h = r.height,
            fill = if (disabled) theme.surfaceSubtle else theme.surfaceDefault,
            stroke = if (error) theme.borderStrong else theme.borderDefault,
            sw = if (error) theme.strokeThick else theme.strokeThin,
            rx = theme.radiusControl,
            dashed = disabled,
        )
        if (st is UiState.Focused) ring(x = r.x, y = r.y, w = r.width, h = r.height, rx = theme.radiusControl)
        val hasValue =
            when (val k = f?.kind) {
                is FieldKind.Choice -> k.selected.isNotEmpty()
                else -> f?.value != null
            }
        val color =
            when {
                disabled -> theme.textDisabled
                hasValue -> theme.textDefault
                else -> theme.textMuted
            }
        val lines = n.text?.lines ?: emptyList()
        val lh = n.text?.lineHeight ?: 0
        val multiline = f?.kind == FieldKind.Multiline
        val y0 = if (multiline) r.y + CELL_PAD_Y else r.y + (r.height - lines.size * lh) / 2
        text(n = n, x0 = r.x + INPUT_PAD_X, y0 = y0, color = color)
        if (f?.kind is FieldKind.Choice) {
            icon(
                path = UiIcons.CHEVRON,
                x = r.x + r.width - ICON_FULL - INPUT_PAD_X / 2,
                y = r.y + (r.height - ICON_FULL) / 2,
                size = ICON_FULL,
                color = color,
            )
        }
    }

    private fun toggleTrack(
        n: UiLayoutNode,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val on = ((item as? UiField)?.kind as? FieldKind.Toggle)?.on == true
        val disabled = st is UiState.Disabled
        val h = r.height
        rect(
            x = r.x,
            y = r.y,
            w = r.width,
            h = h,
            fill =
                if (on && !disabled) {
                    theme.surfaceInverse
                } else if (disabled) {
                    theme.surfaceSubtle
                } else {
                    theme.surfaceDefault
                },
            stroke = if (on && !disabled) theme.surfaceInverse else theme.borderDefault,
            sw = theme.strokeThin,
            rx = h / 2,
            dashed = disabled,
        )
        val knobR = h / 2 - 4
        val cx = if (on) r.x + r.width - h / 2 else r.x + h / 2
        out.leaf(
            name = "circle",
            "cx" to cx.s(),
            "cy" to (r.y + h / 2).s(),
            "r" to knobR.s(),
            "fill" to if (on && !disabled) theme.textInverse else theme.borderDefault,
        )
        if (st is UiState.Focused) ring(x = r.x, y = r.y, w = r.width, h = h, rx = h / 2)
    }

    private fun button(
        n: UiLayoutNode,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val a = item as? UiAction
        val disabled = st is UiState.Disabled
        val intent = a?.intent ?: ActionIntent.Secondary
        val fill: String
        val stroke: String?
        val sw: Int
        val ink: String
        when {
            disabled -> {
                fill = theme.surfaceSubtle
                stroke = theme.borderDefault
                sw = theme.strokeThin
                ink = theme.textDisabled
            }
            intent == ActionIntent.Primary -> {
                fill = theme.surfaceInverse
                stroke = null
                sw = 0
                ink = theme.textInverse
            }
            intent == ActionIntent.Destructive -> {
                fill = theme.surfaceDefault
                stroke = theme.borderStrong
                sw = theme.strokeThick
                ink = theme.textDefault
            }
            else -> {
                fill = theme.surfaceDefault
                stroke = theme.borderStrong
                sw = theme.strokeThin
                ink = theme.textDefault
            }
        }
        rect(
            x = r.x,
            y = r.y,
            w = r.width,
            h = r.height,
            fill = fill,
            stroke = stroke,
            sw = sw,
            rx = theme.radiusControl,
            dashed = disabled,
        )
        if (st is UiState.Focused) ring(x = r.x, y = r.y, w = r.width, h = r.height, rx = theme.radiusControl)
        centered(n = n, color = ink, iconPath = if (a?.icon != null) UiIcons.GENERIC else null)
    }

    private fun link(
        n: UiLayoutNode,
        parent: UiLayoutNode?,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val a = item as? UiAction
        val disabled = st is UiState.Disabled && a != null
        val color = if (disabled) theme.textDisabled else theme.textDefault
        val inTable = parent?.kind == UiLayoutKind.TableRow
        val px = if (inTable) CELL_PAD_X else 0
        val py = if (inTable) CELL_PAD_Y else 0
        val iconShift = if (a?.icon != null) ICON_FULL + ICON_GAP else 0
        if (st is UiState.Focused && a != null) ring(x = r.x, y = r.y, w = r.width, h = r.height, rx = 2)
        if (a?.icon != null) icon(path = UiIcons.GENERIC, x = r.x + px, y = r.y + py, size = ICON_FULL, color = color)
        text(n = n, x0 = r.x + px + iconShift, y0 = r.y + py, color = color, underline = true)
    }

    private fun chip(
        n: UiLayoutNode,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val c = item as? UiChip
        val selected = st is UiState.Selected
        val disabled = st is UiState.Disabled
        val py = r.y + (r.height - PILL_HEIGHT) / 2
        rect(
            x = r.x,
            y = py,
            w = r.width,
            h = PILL_HEIGHT,
            fill =
                if (selected) {
                    theme.surfaceInverse
                } else if (disabled) {
                    theme.surfaceSubtle
                } else {
                    theme.surfaceDefault
                },
            stroke = if (selected) theme.surfaceInverse else theme.borderDefault,
            sw = theme.strokeThin,
            rx = theme.radiusChip,
            dashed = disabled,
        )
        if (st is UiState.Focused) ring(x = r.x, y = py, w = r.width, h = PILL_HEIGHT, rx = theme.radiusChip)
        val ink =
            when {
                selected -> theme.textInverse
                disabled -> theme.textDisabled
                else -> theme.textDefault
            }
        val lead =
            when {
                selected -> UiIcons.CHECK
                c?.icon != null -> UiIcons.GENERIC
                else -> null
            }
        centered(n = n, color = ink, iconPath = lead, iconSize = ICON_SMALL, rectY = py, rectH = PILL_HEIGHT)
    }

    private fun tab(
        n: UiLayoutNode,
        item: Any?,
        st: UiState,
    ) {
        val r = n.rect
        val t = item as? UiTab
        val selected = t?.selected == true
        if (selected) {
            rect(
                x = r.x,
                y = r.y + r.height - TAB_UNDERLINE,
                w = r.width,
                h = TAB_UNDERLINE,
                fill = theme.borderStrong,
                stroke = null,
                sw = 0,
            )
        }
        if (st is UiState.Focused) ring(x = r.x, y = r.y, w = r.width, h = r.height, rx = 2)
        val ink = if (st is UiState.Disabled) theme.textDisabled else theme.textDefault
        centered(n = n, color = ink, iconPath = if (t?.icon != null) UiIcons.GENERIC else null, weight = if (selected) 700 else null)
    }

    private fun icon(
        n: UiLayoutNode,
        item: Any?,
        main: Boolean,
    ) {
        val r = n.rect
        val path =
            when {
                item is UiNotice ->
                    when (item.severity) {
                        Severity.Info -> UiIcons.INFO
                        Severity.Success -> UiIcons.SUCCESS
                        Severity.Warning -> UiIcons.WARNING
                        Severity.Error -> UiIcons.ERROR
                    }
                item is UiIcon -> namedIcon(item.name)
                else -> UiIcons.GENERIC
            }
        icon(path = path, x = r.x, y = r.y, size = minOf(r.width, r.height).coerceAtLeast(1), color = theme.textDefault)
    }

    private fun namedIcon(name: String): String =
        when (name.lowercase()) {
            "info" -> UiIcons.INFO
            "check", "success" -> UiIcons.CHECK
            "warning" -> UiIcons.WARNING
            "error" -> UiIcons.ERROR
            "chevron-down", "expand" -> UiIcons.CHEVRON
            else -> UiIcons.GENERIC
        }

    private fun image(n: UiLayoutNode) {
        val r = n.rect
        rect(x = r.x, y = r.y, w = r.width, h = r.height, fill = theme.surfaceSunken, stroke = theme.borderDefault, sw = theme.strokeThin)
        line(x1 = r.x, y1 = r.y, x2 = r.x + r.width, y2 = r.y + r.height, color = theme.borderDefault, sw = 1)
        line(x1 = r.x + r.width, y1 = r.y, x2 = r.x, y2 = r.y + r.height, color = theme.borderDefault, sw = 1)
    }

    private fun placeholder(
        n: UiLayoutNode,
        item: Any?,
    ) {
        val r = n.rect
        rect(
            x = r.x,
            y = r.y,
            w = r.width,
            h = r.height,
            fill = theme.surfaceSunken,
            stroke = theme.borderDefault,
            sw = theme.strokeThin,
            rx = theme.radiusControl,
            dashed = true,
        )
        if (r.width >= GLYPH_MIN && r.height >= GLYPH_MIN) {
            val path =
                when ((item as? UiPlaceholder)?.kind) {
                    PlaceholderKind.Chart -> UiIcons.GLYPH_CHART
                    PlaceholderKind.Map -> UiIcons.GLYPH_MAP
                    PlaceholderKind.Image, null -> UiIcons.GLYPH_IMAGE
                }
            icon(path = path, x = r.x + GLYPH_PAD, y = r.y + GLYPH_PAD, size = GLYPH_SIZE, color = theme.borderDefault)
        }
    }

    private fun skeleton(n: UiLayoutNode) {
        val r = n.rect
        rect(
            x = r.x,
            y = r.y,
            w = r.width,
            h = r.height,
            fill = null,
            stroke = theme.borderDefault,
            sw = theme.strokeThin,
            rx = theme.radiusControl,
            dashed = true,
        )
        val bars = ((r.height - SKELETON_BAR) / SKELETON_STEP).coerceIn(1, 3)
        val widths = listOf(100, 80, 60)
        for (i in 0 until bars) {
            val w = ((r.width - 2 * SKELETON_BAR) * widths[i] / 100).coerceAtLeast(1)
            rect(
                x = r.x + SKELETON_BAR,
                y = r.y + SKELETON_BAR + i * SKELETON_STEP,
                w = w,
                h = SKELETON_BAR,
                fill = theme.surfaceSunken,
                stroke = null,
                sw = 0,
                rx = SKELETON_BAR / 2,
            )
        }
    }

    // ── primitives ──────────────────────────────────────────────────────

    private fun baseline(
        lineHeight: Int,
        fontSize: Int,
    ): Int = (lineHeight + fontSize * 7 / 10) / 2

    private fun text(
        n: UiLayoutNode,
        x0: Int,
        y0: Int,
        color: String,
        weight: Int? = null,
        wrapLines: ((String) -> String)? = null,
        underline: Boolean = false,
        anchor: String? = null,
    ) {
        val t = n.text ?: return
        val spec = theme.type(t.style)
        for ((i, line) in t.lines.withIndex()) {
            out.text(
                name = "text",
                content = if (wrapLines != null) wrapLines(line) else line,
                "x" to x0.s(),
                "y" to (y0 + i * t.lineHeight + baseline(lineHeight = t.lineHeight, fontSize = spec.fontSize)).s(),
                "font-size" to spec.fontSize.s(),
                "font-weight" to (weight ?: spec.weight).s(),
                "fill" to color,
                "text-decoration" to if (underline) "underline" else null,
                "text-anchor" to anchor,
            )
        }
    }

    /** Text (and an optional leading icon) centered in the node, or in the given rectangle band. */
    private fun centered(
        n: UiLayoutNode,
        color: String,
        iconPath: String?,
        iconSize: Int = ICON_FULL,
        rectY: Int = n.rect.y,
        rectH: Int = n.rect.height,
        weight: Int? = null,
    ) {
        val t = n.text ?: return
        val r = n.rect
        val spec = theme.type(t.style)
        val textW = t.lines.maxOfOrNull { metrics.lineWidth(line = it, style = t.style) } ?: 0
        val lead = if (iconPath != null) iconSize + ICON_GAP else 0
        val total = lead + textW
        val startX = r.x + (r.width - total) / 2
        if (iconPath != null) icon(path = iconPath, x = startX, y = rectY + (rectH - iconSize) / 2, size = iconSize, color = color)
        val blockH = t.lines.size * t.lineHeight
        val y0 = rectY + (rectH - blockH) / 2
        for ((i, line) in t.lines.withIndex()) {
            out.text(
                name = "text",
                content = line,
                "x" to (if (iconPath == null) r.x + r.width / 2 else startX + lead).s(),
                "y" to (y0 + i * t.lineHeight + baseline(lineHeight = t.lineHeight, fontSize = spec.fontSize)).s(),
                "font-size" to spec.fontSize.s(),
                "font-weight" to (weight ?: spec.weight).s(),
                "fill" to color,
                "text-anchor" to if (iconPath == null) "middle" else null,
            )
        }
    }

    private fun rect(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        fill: String?,
        stroke: String?,
        sw: Int,
        rx: Int = 0,
        dashed: Boolean = false,
    ) {
        out.leaf(
            name = "rect",
            "x" to x.s(),
            "y" to y.s(),
            "width" to w.s(),
            "height" to h.s(),
            "rx" to if (rx > 0) rx.s() else null,
            "fill" to (fill ?: "none"),
            "stroke" to stroke,
            "stroke-width" to if (stroke != null) sw.s() else null,
            "stroke-dasharray" to if (dashed) "4 3" else null,
        )
    }

    private fun ring(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        rx: Int,
    ) {
        out.leaf(
            name = "rect",
            "x" to (x - 1).s(),
            "y" to (y - 1).s(),
            "width" to (w + 2).s(),
            "height" to (h + 2).s(),
            "rx" to (rx + 1).s(),
            "fill" to "none",
            "stroke" to theme.surfaceDefault,
            "stroke-width" to "2",
        )
        out.leaf(
            name = "rect",
            "x" to (x - 3).s(),
            "y" to (y - 3).s(),
            "width" to (w + 6).s(),
            "height" to (h + 6).s(),
            "rx" to (rx + 3).s(),
            "fill" to "none",
            "stroke" to theme.borderFocus,
            "stroke-width" to "2",
        )
    }

    private fun line(
        x1: Int,
        y1: Int,
        x2: Int,
        y2: Int,
        color: String,
        sw: Int,
    ) {
        out.leaf(name = "line", "x1" to x1.s(), "y1" to y1.s(), "x2" to x2.s(), "y2" to y2.s(), "stroke" to color, "stroke-width" to sw.s())
    }

    private fun icon(
        path: String,
        x: Int,
        y: Int,
        size: Int,
        color: String,
    ) {
        out.open(
            name = "svg",
            "x" to x.s(),
            "y" to y.s(),
            "width" to size.s(),
            "height" to size.s(),
            "viewBox" to "0 0 24 24",
            "aria-hidden" to "true",
        )
        out.leaf(
            name = "path",
            "d" to path,
            "fill" to "none",
            "stroke" to color,
            "stroke-width" to "2",
            "stroke-linecap" to "round",
            "stroke-linejoin" to "round",
        )
        out.close()
    }

    private companion object {
        const val PAD_TITLE = 16
        const val CELL_PAD_X = 12
        const val CELL_PAD_Y = 8
        const val INPUT_PAD_X = 12
        const val ICON_GAP = 8
        const val SHADOW = 3
        const val NOTICE_BAR = 4
        const val ROW_BAR = 4
        const val TAB_UNDERLINE = 3
        const val GLYPH_MIN = 64
        const val GLYPH_PAD = 12
        const val GLYPH_SIZE = 32
    }
}

/** ARIA 1.2 role name of a model role; `null` means no role (generic or text). */
internal fun ariaRole(r: A11yRole): String? =
    when (r) {
        A11yRole.Generic, A11yRole.Text -> null
        A11yRole.Banner -> "banner"
        A11yRole.Main -> "main"
        A11yRole.ContentInfo -> "contentinfo"
        A11yRole.Navigation -> "navigation"
        A11yRole.Region -> "region"
        A11yRole.Group -> "group"
        A11yRole.Form -> "form"
        A11yRole.Dialog -> "dialog"
        A11yRole.AlertDialog -> "alertdialog"
        A11yRole.Alert -> "alert"
        A11yRole.Status -> "status"
        A11yRole.Note -> "note"
        A11yRole.Heading -> "heading"
        A11yRole.Paragraph -> "paragraph"
        A11yRole.Img -> "img"
        A11yRole.Presentational -> "presentation"
        A11yRole.Separator -> "separator"
        A11yRole.Button -> "button"
        A11yRole.Link -> "link"
        A11yRole.TextBox -> "textbox"
        A11yRole.SearchBox -> "searchbox"
        A11yRole.SpinButton -> "spinbutton"
        A11yRole.Switch -> "switch"
        A11yRole.ComboBox -> "combobox"
        A11yRole.ListBox -> "listbox"
        A11yRole.List -> "list"
        A11yRole.ListItem -> "listitem"
        A11yRole.Table -> "table"
        A11yRole.Row -> "row"
        A11yRole.Cell -> "cell"
        A11yRole.ColumnHeader -> "columnheader"
        A11yRole.TabList -> "tablist"
        A11yRole.Tab -> "tab"
        A11yRole.TabPanel -> "tabpanel"
        A11yRole.DescriptionList -> "group"
        A11yRole.Term -> "term"
        A11yRole.Definition -> "definition"
    }
