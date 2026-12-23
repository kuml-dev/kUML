package dev.kuml.ui.layout.internal

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.Dimension
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.HAlign
import dev.kuml.ui.RowDensity
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDivider
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import dev.kuml.ui.layout.UiLayoutCodes
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiLayoutSeverity
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.layout.UiString
import dev.kuml.ui.layout.UiStrings
import dev.kuml.ui.layout.UiTextStyle

/** Hug width of media (image, placeholder) with a fixed aspect ratio: 480 dp, capped by the available width. */
private val MEDIA_HUG_WIDTH: Int get() = UiLayoutTokens.dimension(Dimension.L)

/** Expands model nodes into layout nodes; every layout node id is `<sourceId>/<slot>`. */
internal class Expander(
    lang: String,
    private val device: Device,
    private val warnings: MutableList<UiLayoutWarning>,
) {
    private val strings = UiStrings.of(lang)
    private val phone = device == Device.Phone
    private val profile = UiLayoutTokens.profile(device)

    private fun s(k: UiString): String = strings.getValue(k)

    private fun sp(s: Spacing): Int = UiLayoutTokens.spacing(s)

    private fun warn(
        code: String,
        sev: UiLayoutSeverity,
        id: String,
        msg: String,
    ) {
        warnings += UiLayoutWarning(code = code, severity = sev, elementId = id, message = msg)
    }

    private fun adapted(
        id: String,
        msg: String,
    ) = warn(code = UiLayoutCodes.DEVICE_ADAPTED, sev = UiLayoutSeverity.Info, id = id, msg = msg)

    private val adaptedIds = HashSet<String>()

    private fun adaptedOnce(
        id: String,
        msg: String,
    ) {
        if (adaptedIds.add("$id|$msg")) adapted(id = id, msg = msg)
    }

    fun sz(
        u: UiSize,
        id: String,
    ): Sz =
        when (u) {
            UiSize.Hug -> Sz.Hug
            is UiSize.Fill -> Sz.Fill(u.weight)
            is UiSize.FixedToken -> Sz.Px(UiLayoutTokens.dimension(u.token))
            is UiSize.FixedDp ->
                if (u.dp > UiLayoutTokens.MAX_DP) {
                    warn(
                        code = UiLayoutCodes.DP_CLAMPED,
                        sev = UiLayoutSeverity.Warning,
                        id = id,
                        msg = "Fixed size ${u.dp} dp clamped to ${UiLayoutTokens.MAX_DP}",
                    )
                    Sz.Px(UiLayoutTokens.MAX_DP)
                } else {
                    Sz.Px(u.dp)
                }
        }

    private fun textLeaf(
        id: String,
        src: String,
        kind: UiLayoutKind,
        text: String,
        style: UiTextStyle,
        stretchable: Boolean = true,
        noWrap: Boolean = false,
    ): LNode =
        LNode(
            id = id,
            sourceId = src,
            kind = kind,
            axis = Axis.Leaf,
            text = TextSpec(text = text, style = style, noWrap = noWrap),
            stretchable = stretchable,
        )

    private fun heading(
        id: String,
        src: String,
        text: String,
        level: Int?,
    ): LNode =
        textLeaf(
            id = id,
            src = src,
            kind = UiLayoutKind.Heading,
            text = text,
            style =
                if (level ==
                    2
                ) {
                    UiTextStyle.H2
                } else {
                    UiTextStyle.H3
                },
        )

    // ── lists ───────────────────────────────────────────────────────────

    fun expandAll(
        nodes: List<UiNode>,
        depth: Int,
        parent: Axis,
    ): List<LNode> = nodes.flatMap { expand(node = it, depth = depth, parent = parent) }

    fun expand(
        node: UiNode,
        depth: Int,
        parent: Axis,
    ): List<LNode> {
        if (depth > UiLayoutTokens.MAX_DEPTH) {
            warn(
                code = UiLayoutCodes.TOO_DEEP,
                sev = UiLayoutSeverity.Warning,
                id = node.id,
                msg = "Nesting deeper than ${UiLayoutTokens.MAX_DEPTH}; subtree cut off",
            )
            return listOf(LNode(id = node.id, sourceId = node.id, kind = UiLayoutKind.Container, axis = Axis.Column, collapsed = true))
        }
        val main = core(n = node, depth = depth, parent = parent)
        val st = node.state
        val extra =
            when {
                node is UiCollection || node is UiField -> null
                st is UiState.Loading ->
                    textLeaf(
                        id = "${node.id}/loading",
                        src = node.id,
                        kind = UiLayoutKind.Text,
                        text = s(UiString.Loading),
                        style = UiTextStyle.Caption,
                    )
                st is UiState.Empty ->
                    textLeaf(
                        id = "${node.id}/empty",
                        src = node.id,
                        kind = UiLayoutKind.Text,
                        text = s(UiString.EmptyMarker),
                        style = UiTextStyle.Caption,
                    )
                st is UiState.Error ->
                    textLeaf(
                        id = "${node.id}/error",
                        src = node.id,
                        kind = UiLayoutKind.Text,
                        text = "${s(UiString.ErrorPrefix)} ${st.message}",
                        style = UiTextStyle.Caption,
                    )
                else -> null
            }
        return if (extra == null) listOf(main) else listOf(main, extra)
    }

    private fun core(
        n: UiNode,
        depth: Int,
        parent: Axis,
    ): LNode =
        when (n) {
            is UiSection -> section(n = n, depth = depth)
            is UiCard -> card(n = n, depth = depth)
            is UiDivider -> divider(n = n, parent = parent)
            is UiText ->
                LNode(
                    id = n.id,
                    sourceId = n.id,
                    kind = UiLayoutKind.Text,
                    axis = Axis.Leaf,
                    width = sz(u = n.width, id = n.id),
                    height = sz(u = n.height, id = n.id),
                    text =
                        TextSpec(
                            text = n.content,
                            style =
                                if (n.style ==
                                    TypeStyle.Caption
                                ) {
                                    UiTextStyle.Caption
                                } else {
                                    UiTextStyle.Body
                                },
                            noWrap = false,
                        ),
                    stretchable = true,
                )
            is UiIcon -> icon(n)
            is UiImage ->
                LNode(
                    id = n.id,
                    sourceId = n.id,
                    kind = UiLayoutKind.Image,
                    axis = Axis.Leaf,
                    width = sz(u = n.width, id = n.id),
                    height = sz(u = n.height, id = n.id),
                    ratio = ratio(n.ratio),
                    baseW = MEDIA_HUG_WIDTH,
                )
            is UiPlaceholder -> placeholder(n)
            is UiStat -> stat(n)
            is UiNotice -> notice(n)
            is UiDetail -> detail(n)
            is UiForm -> form(n = n, depth = depth)
            is UiField -> field(n)
            is UiAction -> action(n)
            is UiCollection -> collection(n = n, depth = depth)
            is UiTabs -> tabs(n = n, depth = depth)
            is UiChip -> chip(n)
            is UiColumn ->
                LNode(
                    id = n.id,
                    sourceId = n.id,
                    kind = UiLayoutKind.Container,
                    axis = Axis.Column,
                    width = sz(u = n.width, id = n.id),
                    height = sz(u = n.height, id = n.id),
                    align = n.align,
                    arrange = n.arrange,
                    gap = sp(n.spacing),
                    padding = sp(n.padding),
                    stretchable = true,
                    children = expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Column),
                )
            is UiRow ->
                LNode(
                    id = n.id,
                    sourceId = n.id,
                    kind = UiLayoutKind.Container,
                    axis = Axis.Row,
                    width = sz(u = n.width, id = n.id),
                    height = sz(u = n.height, id = n.id),
                    align = n.align,
                    arrange = n.arrange,
                    gap = sp(n.spacing),
                    padding = sp(n.padding),
                    stretchable = true,
                    children = expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Row),
                )
            is UiBox ->
                LNode(
                    id = n.id,
                    sourceId = n.id,
                    kind = UiLayoutKind.Overlay,
                    axis = Axis.Overlay,
                    width = sz(u = n.width, id = n.id),
                    height = sz(u = n.height, id = n.id),
                    boxAlign = n.align,
                    padding = sp(n.padding),
                    stretchable = true,
                    children = expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Overlay),
                )
            is UiSpacer -> spacer(n = n, parent = parent)
        }

    private fun ratio(r: AspectRatio): Pair<Int, Int> =
        when (r) {
            AspectRatio.Square -> 1 to 1
            AspectRatio.R4x3 -> 4 to 3
            AspectRatio.R16x9 -> 16 to 9
        }

    // ── containers ──────────────────────────────────────────────────────

    private fun section(
        n: UiSection,
        depth: Int,
    ): LNode {
        val title = n.title?.let { heading(id = "${n.id}/title", src = n.id, text = it, level = n.a11y.headingLevel) }
        val kids = expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Column)
        var columns = 0
        val layout = n.layout
        if (layout is SectionLayout.Grid && layout.columns >= 1) {
            columns = layout.columns
            if (phone && columns > 2) {
                adapted(id = n.id, msg = "Grid with $columns columns shown with 2 columns on phone")
                columns = 2
            }
        }
        val body =
            if (columns >= 1) {
                listOf(
                    LNode(
                        id = "${n.id}/grid",
                        sourceId = n.id,
                        kind = UiLayoutKind.Container,
                        axis = Axis.Grid,
                        align = n.align,
                        gap = sp(n.spacing),
                        gridColumns = columns,
                        stretchable = true,
                        children = kids,
                    ),
                )
            } else {
                kids
            }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = n.align,
            arrange = n.arrange,
            gap = sp(n.spacing),
            padding = sp(n.padding),
            stretchable = true,
            children = listOfNotNull(title) + body,
        )
    }

    private fun card(
        n: UiCard,
        depth: Int,
    ): LNode {
        val title = n.title?.let { heading(id = "${n.id}/title", src = n.id, text = it, level = n.a11y.headingLevel) }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = n.align,
            arrange = n.arrange,
            gap = sp(n.spacing),
            padding = sp(n.padding),
            stretchable = true,
            children = listOfNotNull(title) + expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Column),
        )
    }

    private fun divider(
        n: UiDivider,
        parent: Axis,
    ): LNode =
        if (parent == Axis.Row) {
            LNode(
                id = n.id,
                sourceId = n.id,
                kind = UiLayoutKind.Divider,
                axis = Axis.Leaf,
                width = Sz.Px(UiLayoutTokens.DIVIDER_THICKNESS),
                alwaysStretch = true,
            )
        } else {
            LNode(
                id = n.id,
                sourceId = n.id,
                kind = UiLayoutKind.Divider,
                axis = Axis.Leaf,
                height = Sz.Px(UiLayoutTokens.DIVIDER_THICKNESS),
                alwaysStretch = true,
            )
        }

    private fun spacer(
        n: UiSpacer,
        parent: Axis,
    ): LNode {
        val size = n.size
        val horizontal = parent == Axis.Row
        val main: Sz = if (size == null) Sz.Fill(1) else Sz.Px(sp(size))
        return if (horizontal) {
            LNode(id = n.id, sourceId = n.id, kind = UiLayoutKind.Spacer, axis = Axis.Leaf, width = main)
        } else {
            LNode(id = n.id, sourceId = n.id, kind = UiLayoutKind.Spacer, axis = Axis.Leaf, height = main)
        }
    }

    private fun icon(n: UiIcon): LNode =
        LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Icon,
            axis = Axis.Leaf,
            width = if (n.width == UiSize.Hug) Sz.Px(UiLayoutTokens.ICON_SIZE) else sz(u = n.width, id = n.id),
            height = if (n.height == UiSize.Hug) Sz.Px(UiLayoutTokens.ICON_SIZE) else sz(u = n.height, id = n.id),
        )

    private fun placeholder(n: UiPlaceholder): LNode =
        LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Placeholder,
            axis = Axis.Overlay,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            boxAlign = BoxAlign.Center,
            ratio = ratio(n.ratio),
            baseW = MEDIA_HUG_WIDTH,
            children =
                listOf(
                    textLeaf(
                        id = "${n.id}/label",
                        src = n.id,
                        kind = UiLayoutKind.Text,
                        text = n.label,
                        style = UiTextStyle.Caption,
                        stretchable = false,
                    ),
                ),
        )

    private fun stat(n: UiStat): LNode {
        val kids = ArrayList<LNode>()
        kids += textLeaf(id = "${n.id}/label", src = n.id, kind = UiLayoutKind.Text, text = n.label, style = UiTextStyle.Caption)
        kids += textLeaf(id = "${n.id}/value", src = n.id, kind = UiLayoutKind.Text, text = n.value, style = UiTextStyle.H2)
        val delta =
            n.delta?.let {
                textLeaf(
                    id = "${n.id}/delta",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = it,
                    style = UiTextStyle.Caption,
                    stretchable = false,
                )
            }
        val trend =
            n.trend?.let {
                val t =
                    when (it) {
                        Trend.Up -> s(UiString.TrendUp)
                        Trend.Down -> s(UiString.TrendDown)
                        Trend.Flat -> s(UiString.TrendFlat)
                    }
                textLeaf(
                    id = "${n.id}/trend",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = t,
                    style = UiTextStyle.Caption,
                    stretchable = false,
                )
            }
        if (delta != null || trend != null) {
            kids +=
                LNode(
                    id = "${n.id}/change",
                    sourceId = n.id,
                    kind = UiLayoutKind.Container,
                    axis = Axis.Row,
                    gap = sp(Spacing.S),
                    children = listOfNotNull(delta, trend),
                )
        }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = CrossAlign.Start,
            gap = sp(Spacing.Xs),
            stretchable = true,
            children = kids,
        )
    }

    private fun notice(n: UiNotice): LNode {
        val sev =
            when (n.severity) {
                Severity.Info -> s(UiString.SeverityInfo)
                Severity.Success -> s(UiString.SeveritySuccess)
                Severity.Warning -> s(UiString.SeverityWarning)
                Severity.Error -> s(UiString.SeverityError)
            }
        val head =
            listOfNotNull(
                textLeaf(
                    id = "${n.id}/severity",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = sev,
                    style = UiTextStyle.Label,
                    stretchable = false,
                ),
                n.title?.let {
                    textLeaf(
                        id = "${n.id}/title",
                        src = n.id,
                        kind = UiLayoutKind.Text,
                        text = it,
                        style = UiTextStyle.Label,
                        stretchable = false,
                    )
                },
            )
        val textCol =
            LNode(
                id = "${n.id}/content",
                sourceId = n.id,
                kind = UiLayoutKind.Container,
                axis = Axis.Column,
                width = Sz.Fill(1),
                align = CrossAlign.Stretch,
                gap = sp(Spacing.Xs),
                children =
                    listOf(
                        LNode(
                            id = "${n.id}/head",
                            sourceId = n.id,
                            kind = UiLayoutKind.Container,
                            axis = Axis.Row,
                            gap = sp(Spacing.S),
                            children = head,
                        ),
                        textLeaf(id = "${n.id}/message", src = n.id, kind = UiLayoutKind.Text, text = n.message, style = UiTextStyle.Body),
                    ),
            )
        val icon =
            LNode(
                id = "${n.id}/icon",
                sourceId = n.id,
                kind = UiLayoutKind.Icon,
                axis = Axis.Leaf,
                width = Sz.Px(UiLayoutTokens.ICON_SIZE),
                height = Sz.Px(UiLayoutTokens.ICON_SIZE),
            )
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Row,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            gap = sp(Spacing.S),
            padding = sp(Spacing.S),
            stretchable = true,
            children = listOf(icon, textCol),
        )
    }

    private fun detail(n: UiDetail): LNode {
        if (phone) adapted(id = n.id, msg = "Detail entries stacked (label above value) on phone")
        val entries =
            n.entries.map { e ->
                val label =
                    textLeaf(id = "${e.id}/label", src = e.id, kind = UiLayoutKind.Text, text = e.label, style = UiTextStyle.Caption)
                val value = textLeaf(id = "${e.id}/value", src = e.id, kind = UiLayoutKind.Text, text = e.value, style = UiTextStyle.Body)
                if (phone) {
                    LNode(
                        id = e.id,
                        sourceId = e.id,
                        kind = UiLayoutKind.Container,
                        axis = Axis.Column,
                        align = CrossAlign.Stretch,
                        stretchable = true,
                        children = listOf(label, value),
                    )
                } else {
                    label.width = Sz.Px(UiLayoutTokens.DETAIL_LABEL_WIDTH)
                    value.width = Sz.Fill(1)
                    LNode(
                        id = e.id,
                        sourceId = e.id,
                        kind = UiLayoutKind.Container,
                        axis = Axis.Row,
                        gap = sp(Spacing.M),
                        stretchable = true,
                        children = listOf(label, value),
                    )
                }
            }
        val title = n.title?.let { heading(id = "${n.id}/title", src = n.id, text = it, level = n.a11y.headingLevel) }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = CrossAlign.Stretch,
            gap = sp(Spacing.S),
            stretchable = true,
            children = listOfNotNull(title) + entries,
        )
    }

    // ── forms and fields ────────────────────────────────────────────────

    private fun form(
        n: UiForm,
        depth: Int,
    ): LNode {
        var layout = n.layout
        if (phone && layout != FormLayout.Stacked) {
            adapted(id = n.id, msg = "Form layout $layout shown stacked on phone")
            layout = FormLayout.Stacked
        }
        val title = n.title?.let { heading(id = "${n.id}/title", src = n.id, text = it, level = n.a11y.headingLevel) }
        val summary = if (n.errorSummary == ErrorSummary.Top) errorSummary(n) else null
        val gap = sp(n.spacing)
        val body: List<LNode> =
            when (layout) {
                FormLayout.Stacked -> expandAll(nodes = n.children, depth = depth + 1, parent = Axis.Column)
                FormLayout.Inline -> {
                    val kids = ArrayList<LNode>()
                    for (c in n.children) {
                        val ex = expand(node = c, depth = depth + 1, parent = Axis.Row)
                        if (c is UiField && c.width == UiSize.Hug) ex.first().width = Sz.Fill(1)
                        kids += ex
                    }
                    listOf(
                        LNode(
                            id = "${n.id}/body",
                            sourceId = n.id,
                            kind = UiLayoutKind.Container,
                            axis = Axis.Row,
                            align = CrossAlign.End,
                            gap = gap,
                            stretchable = true,
                            children = kids,
                        ),
                    )
                }
                FormLayout.TwoColumn -> {
                    val kids = ArrayList<LNode>()
                    for (c in n.children) {
                        val ex = expand(node = c, depth = depth + 1, parent = Axis.Column)
                        kids +=
                            if (c is UiField) ex else ex.map { withFullRow(it) }
                    }
                    listOf(
                        LNode(
                            id = "${n.id}/body",
                            sourceId = n.id,
                            kind = UiLayoutKind.Container,
                            axis = Axis.Grid,
                            align = CrossAlign.Stretch,
                            gap = gap,
                            gridColumns = 2,
                            stretchable = true,
                            children = kids,
                        ),
                    )
                }
            }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = n.align,
            gap = gap,
            stretchable = true,
            children = listOfNotNull(title, summary) + body,
        )
    }

    private fun withFullRow(l: LNode): LNode =
        LNode(
            id = l.id,
            sourceId = l.sourceId,
            kind = l.kind,
            axis = l.axis,
            width = l.width,
            height = l.height,
            align = l.align,
            arrange = l.arrange,
            boxAlign = l.boxAlign,
            gap = l.gap,
            padding = l.padding,
            padX = l.padX,
            padY = l.padY,
            gridColumns = l.gridColumns,
            colSizes = l.colSizes,
            text = l.text,
            stretchable = l.stretchable,
            alwaysStretch = l.alwaysStretch,
            fillsAvailable = l.fillsAvailable,
            fullRow = true,
            collapsed = l.collapsed,
            hidden = l.hidden,
            minH = l.minH,
            baseW = l.baseW,
            extraW = l.extraW,
            ratio = l.ratio,
            interactive = l.interactive,
            hitMinHeight = l.hitMinHeight,
            regionKind = l.regionKind,
            children = l.children,
        )

    private fun errorSummary(form: UiForm): LNode? {
        val errors = ArrayList<UiField>()

        fun walk(nodes: List<UiNode>) {
            for (c in nodes) {
                when (c) {
                    is UiField -> if (c.state is UiState.Error) errors += c
                    is UiSection -> walk(c.children)
                    is UiCard -> walk(c.children)
                    is UiForm -> walk(c.children)
                    is UiColumn -> walk(c.children)
                    is UiRow -> walk(c.children)
                    is UiBox -> walk(c.children)
                    else -> Unit
                }
            }
        }
        walk(form.children)
        if (errors.isEmpty()) return null
        val id = "${form.id}/errorSummary"
        val kids = ArrayList<LNode>()
        kids +=
            textLeaf(id = "$id/heading", src = form.id, kind = UiLayoutKind.Text, text = s(UiString.ErrorPrefix), style = UiTextStyle.Label)
        for ((k, f) in errors.withIndex()) {
            val msg = (f.state as UiState.Error).message
            kids +=
                LNode(
                    id = "$id/${k + 1}",
                    sourceId = f.id,
                    kind = UiLayoutKind.Link,
                    axis = Axis.Leaf,
                    text = TextSpec(text = "${f.label}: $msg", style = UiTextStyle.Body, noWrap = false),
                    stretchable = true,
                    interactive = true,
                    hitMinHeight = profile.linkHitHeight,
                )
        }
        return LNode(
            id = id,
            sourceId = form.id,
            kind = UiLayoutKind.ErrorSummary,
            axis = Axis.Column,
            align = CrossAlign.Stretch,
            gap = sp(Spacing.Xs),
            padding = sp(Spacing.S),
            stretchable = true,
            children = kids,
        )
    }

    private fun field(n: UiField): LNode {
        val kind = n.kind
        val head = ArrayList<LNode>()
        val label =
            textLeaf(
                id = "${n.id}/label",
                src = n.id,
                kind = UiLayoutKind.Text,
                text = n.label,
                style = UiTextStyle.Label,
                stretchable = false,
            )
        val required =
            if (n.required) {
                textLeaf(
                    id = "${n.id}/required",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = s(UiString.Required),
                    style = UiTextStyle.Caption,
                    stretchable = false,
                )
            } else {
                null
            }
        val kids = ArrayList<LNode>()
        if (kind is FieldKind.Toggle) {
            val track =
                LNode(
                    id = "${n.id}/track",
                    sourceId = n.id,
                    kind = UiLayoutKind.ToggleTrack,
                    axis = Axis.Leaf,
                    width = Sz.Px(UiLayoutTokens.TOGGLE_TRACK_WIDTH),
                    height = Sz.Px(UiLayoutTokens.TOGGLE_TRACK_HEIGHT),
                )
            kids +=
                LNode(
                    id = "${n.id}/input",
                    sourceId = n.id,
                    kind = UiLayoutKind.Toggle,
                    axis = Axis.Row,
                    align = CrossAlign.Center,
                    gap = sp(Spacing.S),
                    stretchable = true,
                    interactive = true,
                    children = listOfNotNull(track, label, required),
                )
        } else {
            head += label
            if (required != null) head += required
            kids +=
                LNode(
                    id = "${n.id}/labelRow",
                    sourceId = n.id,
                    kind = UiLayoutKind.Container,
                    axis = Axis.Row,
                    gap = sp(Spacing.S),
                    align = CrossAlign.End,
                    children = head,
                )
            kids += control(n = n, kind = kind)
        }
        n.hint?.let { kids += textLeaf(id = "${n.id}/hint", src = n.id, kind = UiLayoutKind.Text, text = it, style = UiTextStyle.Caption) }
        val st = n.state
        if (st is UiState.Error) {
            kids +=
                textLeaf(
                    id = "${n.id}/error",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = "${s(UiString.ErrorPrefix)} ${st.message}",
                    style = UiTextStyle.Caption,
                )
        }
        if (st is UiState.Loading) {
            kids +=
                textLeaf(
                    id = "${n.id}/loading",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = s(UiString.Loading),
                    style = UiTextStyle.Caption,
                )
        }
        if (st is UiState.Empty) {
            kids +=
                textLeaf(
                    id = "${n.id}/empty",
                    src = n.id,
                    kind = UiLayoutKind.Text,
                    text = s(UiString.EmptyMarker),
                    style = UiTextStyle.Caption,
                )
        }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = CrossAlign.Stretch,
            gap = sp(Spacing.Xs),
            stretchable = true,
            children = kids,
        )
    }

    private fun control(
        n: UiField,
        kind: FieldKind,
    ): LNode {
        val raw: String =
            when (kind) {
                FieldKind.Secret -> n.value?.let { "\u2022".repeat(it.length) } ?: n.placeholder.orEmpty()
                is FieldKind.Choice ->
                    if (kind.selected.isNotEmpty()) kind.selected.joinToString(", ") else n.placeholder.orEmpty()
                else -> n.value ?: n.placeholder.orEmpty()
            }
        val multiline = kind == FieldKind.Multiline
        val choiceExtra = if (kind is FieldKind.Choice) UiLayoutTokens.ICON_SIZE else 0
        return LNode(
            id = "${n.id}/input",
            sourceId = n.id,
            kind = UiLayoutKind.Input,
            axis = Axis.Leaf,
            text = TextSpec(text = raw, style = UiTextStyle.Body, noWrap = !multiline),
            padX = UiLayoutTokens.INPUT_PAD_X,
            padY = if (multiline) UiLayoutTokens.CELL_PAD_Y else 0,
            minH = if (multiline) UiLayoutTokens.MULTILINE_HEIGHT else profile.controlHeight,
            baseW = UiLayoutTokens.INPUT_WIDTH,
            extraW = choiceExtra,
            stretchable = true,
            interactive = true,
        )
    }

    private fun action(n: UiAction): LNode {
        val iconExtra = if (n.icon != null) UiLayoutTokens.ICON_SIZE + UiLayoutTokens.ICON_GAP else 0
        val w = sz(u = n.width, id = n.id)
        return if (n.emphasis == ActionEmphasis.Link) {
            LNode(
                id = n.id,
                sourceId = n.id,
                kind = UiLayoutKind.Link,
                axis = Axis.Leaf,
                width = w,
                height = sz(u = n.height, id = n.id),
                text = TextSpec(text = n.label, style = UiTextStyle.Body, noWrap = false),
                extraW = iconExtra,
                interactive = true,
                hitMinHeight = profile.linkHitHeight,
            )
        } else {
            LNode(
                id = n.id,
                sourceId = n.id,
                kind = UiLayoutKind.Button,
                axis = Axis.Leaf,
                width = w,
                height = sz(u = n.height, id = n.id),
                text = TextSpec(text = n.label, style = UiTextStyle.Label, noWrap = true),
                padX = UiLayoutTokens.BUTTON_PAD_X,
                minH = profile.controlHeight,
                extraW = iconExtra,
                interactive = true,
            )
        }
    }

    private fun chip(n: UiChip): LNode =
        LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Chip,
            axis = Axis.Leaf,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            text = TextSpec(text = n.label, style = UiTextStyle.Label, noWrap = true),
            padX = UiLayoutTokens.CHIP_PAD_X,
            minH = UiLayoutTokens.CHIP_PILL_HEIGHT,
            hitMinHeight = if (n.selectable) profile.chipHitHeight else 0,
            // a leading icon, or the check mark of a selected chip, takes room in front of the label
            extraW = if (n.icon != null || n.state is UiState.Selected) UiLayoutTokens.ICON_SIZE + UiLayoutTokens.ICON_GAP else 0,
            interactive = n.selectable,
        )

    // ── collection and tabs ─────────────────────────────────────────────

    private fun collection(
        n: UiCollection,
        depth: Int,
    ): LNode {
        val title = n.title?.let { heading(id = "${n.id}/title", src = n.id, text = it, level = n.a11y.headingLevel) }
        val st = n.state
        val body: List<LNode> =
            when (st) {
                is UiState.Empty ->
                    slot(
                        n = n,
                        name = "empty",
                        nodes = n.slots.empty,
                        fallback = s(UiString.CollectionEmpty),
                        depth = depth,
                    )
                is UiState.Loading ->
                    slot(
                        n = n,
                        name = "loading",
                        nodes = n.slots.loading,
                        fallback = s(UiString.CollectionLoading),
                        depth = depth,
                    )
                is UiState.Error ->
                    slot(
                        n = n,
                        name = "error",
                        nodes = n.slots.error,
                        fallback = st.message.ifBlank { s(UiString.CollectionError) }.let { "${s(UiString.ErrorPrefix)} $it" },
                        depth = depth,
                    )
                else ->
                    when (n.presentation) {
                        CollectionView.Table -> listOf(tableOf(n))
                        CollectionView.List -> listOf(listBody(n))
                        CollectionView.Cards -> listOf(cardsOf(n))
                    }
            }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = CrossAlign.Stretch,
            gap = sp(Spacing.S),
            stretchable = true,
            children = listOfNotNull(title) + body,
        )
    }

    private fun slot(
        n: UiCollection,
        name: String,
        nodes: List<UiNode>?,
        fallback: String,
        depth: Int,
    ): List<LNode> =
        if (nodes != null) {
            listOf(
                LNode(
                    id = "${n.id}/$name",
                    sourceId = n.id,
                    kind = UiLayoutKind.Container,
                    axis = Axis.Column,
                    align = CrossAlign.Stretch,
                    gap = sp(Spacing.M),
                    stretchable = true,
                    children = expandAll(nodes = nodes, depth = depth + 1, parent = Axis.Column),
                ),
            )
        } else {
            listOf(textLeaf(id = "${n.id}/$name", src = n.id, kind = UiLayoutKind.Text, text = fallback, style = UiTextStyle.Body))
        }

    private fun rowMin(n: UiCollection): Int =
        if (n.density ==
            RowDensity.Compact
        ) {
            if (phone) adaptedOnce(id = n.id, msg = "Compact rows shown with ${profile.rowCompact} dp on phone (target size)")
            profile.rowCompact
        } else {
            UiLayoutTokens.ROW_REGULAR
        }

    private fun cell(
        id: String,
        src: String,
        kind: UiLayoutKind,
        text: String,
        style: UiTextStyle,
        link: Boolean,
        align: HAlign = HAlign.Start,
    ): LNode =
        LNode(
            id = id,
            sourceId = src,
            kind = if (link) UiLayoutKind.Link else kind,
            axis = Axis.Leaf,
            text = TextSpec(text = text, style = style, noWrap = false, align = align),
            padX = UiLayoutTokens.CELL_PAD_X,
            padY = UiLayoutTokens.CELL_PAD_Y,
            interactive = link,
        )

    private fun tableOf(n: UiCollection): LNode {
        val cols = n.cols
        val head =
            LNode(
                id = "${n.id}/head",
                sourceId = n.id,
                kind = UiLayoutKind.TableHeader,
                axis = Axis.Row,
                minH = rowMin(n),
                children =
                    cols.map { c ->
                        cell(
                            id = "${c.id}/header",
                            src = c.id,
                            kind = UiLayoutKind.TableHeaderCell,
                            text = c.header,
                            style = UiTextStyle.Label,
                            link = false,
                            align = c.align,
                        )
                    },
            )
        val rows =
            n.rows.map { r ->
                LNode(
                    id = r.id,
                    sourceId = r.id,
                    kind = UiLayoutKind.TableRow,
                    axis = Axis.Row,
                    minH = rowMin(n),
                    children =
                        cols.indices.map { j ->
                            cell(
                                id = "${r.id}/cell-${j + 1}",
                                src = r.id,
                                kind = UiLayoutKind.TableCell,
                                text = r.cells.getOrElse(j) { "" },
                                style = UiTextStyle.Body,
                                link =
                                    j == 0 && n.rowTarget != null,
                                align = cols[j].align,
                            )
                        },
                )
            }
        return LNode(
            id = "${n.id}/table",
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Table,
            stretchable = true,
            colSizes = cols.map { sz(u = it.width, id = it.id) },
            children = listOf(head) + rows,
        )
    }

    private fun listBody(n: UiCollection): LNode =
        LNode(
            id = "${n.id}/list",
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            align = CrossAlign.Stretch,
            stretchable = true,
            children =
                n.rows.map { r ->
                    LNode(
                        id = r.id,
                        sourceId = r.id,
                        kind = UiLayoutKind.ListRow,
                        axis = Axis.Column,
                        align = CrossAlign.Stretch,
                        minH = rowMin(n),
                        padding = sp(Spacing.S),
                        stretchable = true,
                        children =
                            r.cells.mapIndexed { j, t ->
                                LNode(
                                    id = "${r.id}/cell-${j + 1}",
                                    sourceId = r.id,
                                    kind =
                                        if (j == 0 &&
                                            n.rowTarget != null
                                        ) {
                                            UiLayoutKind.Link
                                        } else {
                                            UiLayoutKind.TableCell
                                        },
                                    axis = Axis.Leaf,
                                    text =
                                        TextSpec(
                                            text = t,
                                            style =
                                                if (j ==
                                                    0
                                                ) {
                                                    UiTextStyle.Body
                                                } else {
                                                    UiTextStyle.Caption
                                                },
                                            noWrap = false,
                                        ),
                                    stretchable = true,
                                    interactive = j == 0 && n.rowTarget != null,
                                    hitMinHeight = if (j == 0 && n.rowTarget != null) profile.linkHitHeight else 0,
                                )
                            },
                    )
                },
        )

    private fun cardsOf(n: UiCollection): LNode {
        if (phone) adapted(id = n.id, msg = "Cards shown in one column on phone")
        return LNode(
            id = "${n.id}/cards",
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Grid,
            align = CrossAlign.Stretch,
            gap = sp(Spacing.M),
            gridColumns = profile.cardColumns,
            stretchable = true,
            children =
                n.rows.map { r ->
                    LNode(
                        id = r.id,
                        sourceId = r.id,
                        kind = UiLayoutKind.CardItem,
                        axis = Axis.Column,
                        align = CrossAlign.Stretch,
                        padding = sp(Spacing.M),
                        gap = sp(Spacing.Xs),
                        stretchable = true,
                        children =
                            r.cells.mapIndexed { j, t ->
                                LNode(
                                    id = "${r.id}/cell-${j + 1}",
                                    sourceId = r.id,
                                    kind =
                                        if (j == 0 &&
                                            n.rowTarget != null
                                        ) {
                                            UiLayoutKind.Link
                                        } else {
                                            UiLayoutKind.TableCell
                                        },
                                    axis = Axis.Leaf,
                                    text =
                                        TextSpec(
                                            text = t,
                                            style =
                                                if (j ==
                                                    0
                                                ) {
                                                    UiTextStyle.Body
                                                } else {
                                                    UiTextStyle.Caption
                                                },
                                            noWrap = false,
                                        ),
                                    stretchable = true,
                                    interactive = j == 0 && n.rowTarget != null,
                                    hitMinHeight = if (j == 0 && n.rowTarget != null) profile.linkHitHeight else 0,
                                )
                            },
                    )
                },
        )
    }

    private fun tabs(
        n: UiTabs,
        depth: Int,
    ): LNode {
        val selected = n.tabs.firstOrNull { it.selected } ?: n.tabs.firstOrNull()
        val list =
            LNode(
                id = "${n.id}/list",
                sourceId = n.id,
                kind = UiLayoutKind.TabList,
                axis = Axis.Row,
                stretchable = true,
                children =
                    n.tabs.map { t ->
                        LNode(
                            id = t.id,
                            sourceId = t.id,
                            kind = UiLayoutKind.Tab,
                            axis = Axis.Leaf,
                            text = TextSpec(text = t.label, style = UiTextStyle.Label, noWrap = true),
                            padX = UiLayoutTokens.BUTTON_PAD_X,
                            minH = profile.tabHeight,
                            interactive = true,
                            extraW = if (t.icon != null) UiLayoutTokens.ICON_SIZE + UiLayoutTokens.ICON_GAP else 0,
                        )
                    },
            )
        val panel =
            selected?.let { t ->
                LNode(
                    id = "${t.id}/panel",
                    sourceId = t.id,
                    kind = UiLayoutKind.TabPanel,
                    axis = Axis.Column,
                    align = CrossAlign.Stretch,
                    gap = sp(Spacing.M),
                    padding = sp(Spacing.M),
                    stretchable = true,
                    children = expandAll(nodes = t.children, depth = depth + 1, parent = Axis.Column),
                )
            }
        return LNode(
            id = n.id,
            sourceId = n.id,
            kind = UiLayoutKind.Container,
            axis = Axis.Column,
            width = sz(u = n.width, id = n.id),
            height = sz(u = n.height, id = n.id),
            align = CrossAlign.Stretch,
            stretchable = true,
            children = listOfNotNull(list, panel),
        )
    }
}
