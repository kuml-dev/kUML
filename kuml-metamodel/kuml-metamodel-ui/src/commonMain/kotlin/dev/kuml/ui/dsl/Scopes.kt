package dev.kuml.ui.dsl

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.DetailEntry
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.ElementRef
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.FormLayout
import dev.kuml.ui.HAlign
import dev.kuml.ui.MainArrange
import dev.kuml.ui.Patch
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.RowDensity
import dev.kuml.ui.ScreenRef
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.toFocusReturn

/** Root scope of `ui(...) { }`: holds the screens. */
@UiDsl
public class UiModelScope internal constructor(
    private val ctx: BuildContext,
) {
    internal val screens = mutableListOf<UiScreen>()

    /** Adds a screen. Returns a handle usable as `target` of actions. */
    public fun screen(
        title: String,
        device: Device? = null,
        showTitle: Boolean? = null,
        id: String? = null,
        a11y: A11yOverride? = null,
        block: ScreenScope.() -> Unit,
    ): ScreenRef {
        val screenId = ctx.resolveId(id = id, kind = "screen")
        if (a11y != null) {
            ctx.overrides[screenId] = a11y
        }
        val scope = ScreenScope(ctx = ctx).apply(block)
        val regions = ctx.assembleRegions(explicit = scope.regions, direct = scope.nodes)
        screens +=
            UiScreen(
                id = screenId,
                title = title,
                showTitle = showTitle ?: ctx.defaults.screenShowTitle,
                device = device ?: ctx.defaults.screenDevice,
                state = ctx.defaults.screenState,
                regions = regions,
                dialogs = scope.dialogs.toList(),
                a11y = PENDING_A11Y,
                variants = scope.variants.toList(),
            )
        return ScreenRef(id = screenId)
    }
}

/** Base of every scope that collects nodes. */
@UiDsl
public abstract class NodeCollector internal constructor(
    internal val ctx: BuildContext,
) {
    internal val nodes = mutableListOf<UiNode>()

    internal fun add(node: UiNode): ElementRef {
        nodes += node
        return ElementRef(id = node.id)
    }
}

/** Building blocks that every content scope offers (also inside a form). */
@UiDsl
public abstract class BasicScope internal constructor(
    ctx: BuildContext,
) : NodeCollector(ctx = ctx) {
    /** Divider line. */
    public fun divider(
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        a11y: A11yOverride? = null,
    ): ElementRef = add(ctx.makeDivider(common = CommonArgs(id = id, width = width, height = height, a11y = a11y)))

    /** Text. */
    public fun text(
        content: String,
        style: TypeStyle? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeText(
                content = content,
                style = style,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Icon; without [label] it is decorative. */
    public fun icon(
        name: String,
        label: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeIcon(
                name = name,
                label = label,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Image stand-in; [alt] is mandatory, `null` means decorative. */
    public fun image(
        alt: String?,
        ratio: AspectRatio? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeImage(
                alt = alt,
                ratio = ratio,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Labelled placeholder for an image, chart or map. */
    public fun placeholder(
        label: String,
        kind: PlaceholderKind? = null,
        ratio: AspectRatio? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makePlaceholder(
                label = label,
                kind = kind,
                ratio = ratio,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Key figure. */
    public fun stat(
        label: String,
        value: String,
        delta: String? = null,
        trend: Trend? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeStat(
                label = label,
                value = value,
                delta = delta,
                trend = trend,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Notice message. */
    public fun notice(
        message: String,
        severity: Severity? = null,
        title: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeNotice(
                message = message,
                severity = severity,
                title = title,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Detail block with label/value entries. */
    public fun detail(
        title: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: DetailScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeDetail(
                title = title,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Input field. [autocomplete]: `null` derives from [kind], `""` means deliberately no token. */
    public fun field(
        label: String,
        kind: FieldKind? = null,
        required: Boolean? = null,
        hint: String? = null,
        value: String? = null,
        placeholder: String? = null,
        autocomplete: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeField(
                label = label,
                kind = kind,
                required = required,
                hint = hint,
                value = value,
                placeholder = placeholder,
                autocomplete = autocomplete,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Action (button or link). */
    public fun action(
        label: String,
        intent: ActionIntent? = null,
        emphasis: ActionEmphasis? = null,
        target: ScreenRef? = null,
        icon: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeAction(
                label = label,
                intent = intent,
                emphasis = emphasis,
                target = target,
                icon = icon,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Chip; selectable chips can be `Selected`. */
    public fun chip(
        label: String,
        selectable: Boolean? = null,
        icon: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeChip(
                label = label,
                selectable = selectable,
                icon = icon,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Empty space; [size] `null` means flexible. */
    public fun spacer(
        size: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        a11y: A11yOverride? = null,
    ): ElementRef = add(ctx.makeSpacer(size = size, common = CommonArgs(id = id, width = width, height = height, a11y = a11y)))

    /** Vertical layout container. */
    public fun column(
        align: CrossAlign? = null,
        arrange: MainArrange? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeColumn(
                align = align,
                arrange = arrange,
                spacing = spacing,
                padding = padding,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Horizontal layout container. */
    public fun row(
        align: CrossAlign? = null,
        arrange: MainArrange? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeRow(
                align = align,
                arrange = arrange,
                spacing = spacing,
                padding = padding,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Overlay container; children overlap. */
    public fun box(
        align: BoxAlign? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeBox(
                align = align,
                padding = padding,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )
}

/** Scope of a form: the content blocks without section, card, form, collection and tabs. */
@UiDsl
public class FormScope internal constructor(
    ctx: BuildContext,
) : BasicScope(ctx = ctx)

/** Content scope of regions, sections, cards, layout containers and tabs. */
@UiDsl
public open class ContentScope internal constructor(
    ctx: BuildContext,
) : BasicScope(ctx = ctx) {
    /** Titled section. */
    public fun section(
        title: String? = null,
        layout: SectionLayout? = null,
        align: CrossAlign? = null,
        arrange: MainArrange? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeSection(
                title = title,
                layout = layout,
                align = align,
                arrange = arrange,
                spacing = spacing,
                padding = padding,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Card. */
    public fun card(
        title: String? = null,
        elevation: Elevation? = null,
        align: CrossAlign? = null,
        arrange: MainArrange? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeCard(
                title = title,
                elevation = elevation,
                align = align,
                arrange = arrange,
                spacing = spacing,
                padding = padding,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Form. A form inside a form, also through a row, column or box, is UI-STR-005. */
    public fun form(
        title: String? = null,
        layout: FormLayout? = null,
        errorSummary: ErrorSummary? = null,
        align: CrossAlign? = null,
        spacing: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: FormScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeForm(
                title = title,
                layout = layout,
                errorSummary = errorSummary,
                align = align,
                spacing = spacing,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Collection (list, table or cards) with sample rows. */
    public fun collection(
        title: String? = null,
        presentation: CollectionView? = null,
        density: RowDensity? = null,
        rowTarget: ScreenRef? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: CollectionScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeCollection(
                title = title,
                presentation = presentation,
                density = density,
                rowTarget = rowTarget,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )

    /** Tabs block. */
    public fun tabs(
        label: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: TabsScope.() -> Unit,
    ): ElementRef =
        add(
            ctx.makeTabs(
                label = label,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
                block = block,
            ),
        )
}

/** Scope of a dialog: all content blocks plus the footer. */
@UiDsl
public class DialogScope internal constructor(
    ctx: BuildContext,
) : ContentScope(ctx = ctx) {
    internal var footerNodes: List<UiNode>? = null

    /** Footer of the dialog (actions and text); at most once per dialog. */
    public fun footer(block: FooterScope.() -> Unit) {
        if (footerNodes != null) {
            throw UiBuildException(ruleId = null, message = "footer may be declared only once per dialog.")
        }
        footerNodes = FooterScope(ctx = ctx).apply(block).nodes.toList()
    }
}

/** Scope of the dialog footer: actions and text. */
@UiDsl
public class FooterScope internal constructor(
    ctx: BuildContext,
) : NodeCollector(ctx = ctx) {
    /** Action in the footer. */
    public fun action(
        label: String,
        intent: ActionIntent? = null,
        emphasis: ActionEmphasis? = null,
        target: ScreenRef? = null,
        icon: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeAction(
                label = label,
                intent = intent,
                emphasis = emphasis,
                target = target,
                icon = icon,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Text in the footer. */
    public fun text(
        content: String,
        style: TypeStyle? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeText(
                content = content,
                style = style,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )
}

/** Scope of a collection slot: text, icon, image, placeholder, notice and action. */
@UiDsl
public class SlotScope internal constructor(
    ctx: BuildContext,
) : NodeCollector(ctx = ctx) {
    /** Text. */
    public fun text(
        content: String,
        style: TypeStyle? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeText(
                content = content,
                style = style,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Icon. */
    public fun icon(
        name: String,
        label: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeIcon(
                name = name,
                label = label,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Image stand-in; [alt] is mandatory, `null` means decorative. */
    public fun image(
        alt: String?,
        ratio: AspectRatio? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeImage(
                alt = alt,
                ratio = ratio,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Placeholder. */
    public fun placeholder(
        label: String,
        kind: PlaceholderKind? = null,
        ratio: AspectRatio? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makePlaceholder(
                label = label,
                kind = kind,
                ratio = ratio,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Notice. */
    public fun notice(
        message: String,
        severity: Severity? = null,
        title: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeNotice(
                message = message,
                severity = severity,
                title = title,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )

    /** Action. */
    public fun action(
        label: String,
        intent: ActionIntent? = null,
        emphasis: ActionEmphasis? = null,
        target: ScreenRef? = null,
        icon: String? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
    ): ElementRef =
        add(
            ctx.makeAction(
                label = label,
                intent = intent,
                emphasis = emphasis,
                target = target,
                icon = icon,
                common = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            ),
        )
}

/** Scope of a collection: columns, sample rows and the situation slots. */
@UiDsl
public class CollectionScope internal constructor(
    private val ctx: BuildContext,
) {
    internal val cols = mutableListOf<CollectionCol>()
    internal val rows = mutableListOf<CollectionRow>()
    internal var empty: List<UiNode>? = null
    internal var loading: List<UiNode>? = null
    internal var error: List<UiNode>? = null

    /** Column. The cell count of the sample rows is a validator rule (UI-VOC-003), not checked here. */
    public fun col(
        header: String,
        width: UiSize? = null,
        align: HAlign? = null,
        id: String? = null,
    ) {
        val colId = ctx.resolveId(id = id, kind = "col")
        cols +=
            CollectionCol(
                id = colId,
                header = header,
                width = width ?: ctx.defaults.colWidth,
                align = align ?: ctx.defaults.colAlign,
            )
    }

    /** Sample row; the state matrix allows `Default` and `Selected`. */
    public fun sampleRow(
        vararg cells: String,
        state: UiState? = null,
        id: String? = null,
    ) {
        val c = ctx.resolveCommon(block = UiBlock.SampleRow, kind = "samplerow", args = CommonArgs(id = id, state = state))
        rows += CollectionRow(id = c.id, cells = cells.toList(), state = c.state)
    }

    /** Content for the empty situation; at most once. */
    public fun whenEmpty(block: SlotScope.() -> Unit) {
        empty = slot(name = "whenEmpty", existing = empty, block = block)
    }

    /** Content for the loading situation; at most once. */
    public fun whenLoading(block: SlotScope.() -> Unit) {
        loading = slot(name = "whenLoading", existing = loading, block = block)
    }

    /** Content for the error situation; at most once. */
    public fun whenError(block: SlotScope.() -> Unit) {
        error = slot(name = "whenError", existing = error, block = block)
    }

    private fun slot(
        name: String,
        existing: List<UiNode>?,
        block: SlotScope.() -> Unit,
    ): List<UiNode> {
        if (existing != null) {
            throw UiBuildException(ruleId = null, message = "$name may be declared only once per collection.")
        }
        return SlotScope(ctx = ctx).apply(block).nodes.toList()
    }
}

/** Scope of a tabs block. */
@UiDsl
public class TabsScope internal constructor(
    private val ctx: BuildContext,
) {
    internal val tabs = mutableListOf<UiTab>()

    /** Tab with its own content. The `Selected` state is not allowed on a tab; use [selected]. */
    public fun tab(
        label: String,
        selected: Boolean? = null,
        icon: String? = null,
        state: UiState? = null,
        id: String? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef {
        val c = ctx.resolveCommon(block = UiBlock.Tab, kind = "tab", args = CommonArgs(id = id, state = state))
        val children = ctx.collectContent(block = block)
        tabs +=
            UiTab(
                id = c.id,
                label = label,
                selected = selected ?: ctx.defaults.tabSelected,
                icon = icon,
                state = c.state,
                children = children,
            )
        return ElementRef(id = c.id)
    }
}

/** Scope of a detail block. */
@UiDsl
public class DetailScope internal constructor(
    private val ctx: BuildContext,
) {
    internal val entries = mutableListOf<DetailEntry>()

    /** Label/value entry. */
    public fun entry(
        label: String,
        value: String,
        id: String? = null,
    ) {
        entries += DetailEntry(id = ctx.resolveId(id = id, kind = "entry"), label = label, value = value)
    }
}

/** Scope of a variant: the patches. */
@UiDsl
public class VariantScope internal constructor(
    private val name: String,
) {
    internal val patches = mutableListOf<Patch>()

    /**
     * Changes one element of the screen in this variant. At most one patch per target; a patch must set
     * at least one of `state`, `open` and `selectedTab`. The screen itself is changed through
     * `variant(screenState = ...)`, not through a patch.
     */
    public fun patch(
        target: ElementRef,
        block: PatchScope.() -> Unit,
    ) {
        val scope = PatchScope().apply(block)
        val patch =
            Patch(
                targetId = target.id,
                state = scope.state,
                open = scope.open,
                selectedTabId = scope.selectedTab?.id,
            )
        requirePatchShape(variant = name, patch = patch, existing = patches)
        patches += patch
    }
}

/** Fields of a patch; only the fields that are set take effect. */
@UiDsl
public class PatchScope internal constructor() {
    /** New state of the target; which states are allowed depends on the target (state matrix). */
    public var state: UiState? = null

    /** Opens (true) or closes (false) a dialog target. */
    public var open: Boolean? = null

    /** Tab of a `tabs` target that becomes the selected one. */
    public var selectedTab: ElementRef? = null
}

/** Scope of a screen: regions, dialogs and, as short form, content directly. */
@UiDsl
public class ScreenScope internal constructor(
    ctx: BuildContext,
) : ContentScope(ctx = ctx) {
    internal val regions = mutableListOf<UiRegion>()
    internal val dialogs = mutableListOf<UiDialog>()
    internal val variants = mutableListOf<ScreenVariant>()

    /**
     * Named variant of this screen: the screen in another situation, described by [patch]es over the
     * base screen (ADR-0019 wave 1c). [screenState] changes the state of the screen itself. The name
     * `error` is reserved and needs `screenState = UiState.Error("...")` (UI-STA-004). Names must be
     * unique within the screen (UI-STA-002). Variants take no ids and are not part of the base layout.
     */
    public fun variant(
        name: String,
        screenState: UiState? = null,
        block: VariantScope.() -> Unit,
    ) {
        requireVariantHeader(name = name, screenState = screenState, existing = variants)
        val scope = VariantScope(name = name).apply(block)
        variants += ScreenVariant(name = name, screenState = screenState, patches = scope.patches.toList())
    }

    /** Region (landmark). Regions are kept in canonical order: Header, Navigation, Content, Footer. */
    public fun region(
        kind: RegionKind,
        label: String? = null,
        align: CrossAlign? = null,
        arrange: MainArrange? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        width: UiSize? = null,
        height: UiSize? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: ContentScope.() -> Unit,
    ): ElementRef {
        val c =
            ctx.resolveCommon(
                block = UiBlock.Region,
                kind = "region",
                args = CommonArgs(id = id, width = width, height = height, state = state, a11y = a11y),
            )
        val context: DefaultsContext = ctx.defaults.contextFor(kind = kind)
        val children = ctx.collectContent(block = block)
        regions +=
            UiRegion(
                id = c.id,
                kind = kind,
                label = label,
                align = align ?: ctx.defaults.alignRegion,
                arrange = arrange ?: ctx.defaults.arrange,
                spacing = ctx.spacing(context = context, value = spacing),
                padding = ctx.padding(context = context, value = padding),
                width = c.width,
                height = c.height,
                state = c.state,
                a11y = PENDING_A11Y,
                children = children,
            )
        return ElementRef(id = c.id)
    }

    /** Dialog; it has no width or height (the theme decides). */
    public fun dialog(
        title: String,
        returnFocusTo: FocusTarget,
        initialFocus: ElementRef? = null,
        actions: DialogActions? = null,
        closeOnEscape: Boolean? = null,
        open: Boolean? = null,
        spacing: Spacing? = null,
        padding: Spacing? = null,
        id: String? = null,
        state: UiState? = null,
        a11y: A11yOverride? = null,
        block: DialogScope.() -> Unit,
    ): ElementRef {
        val c =
            ctx.resolveCommon(
                block = UiBlock.Dialog,
                kind = "dialog",
                args = CommonArgs(id = id, state = state, a11y = a11y),
            )
        val scope = DialogScope(ctx = ctx).apply(block)
        dialogs +=
            UiDialog(
                id = c.id,
                title = title,
                returnFocusTo = returnFocusTo.toFocusReturn(),
                initialFocus = initialFocus?.id ?: ctx.defaults.dialogInitialFocus,
                actions = actions ?: ctx.defaults.dialogActions,
                closeOnEscape = closeOnEscape ?: ctx.defaults.dialogCloseOnEscape,
                open = open ?: ctx.defaults.dialogOpen,
                spacing = ctx.spacing(context = DefaultsContext.Dialog, value = spacing),
                padding = ctx.padding(context = DefaultsContext.Dialog, value = padding),
                state = c.state,
                a11y = PENDING_A11Y,
                children = scope.nodes.toList(),
                footer = scope.footerNodes ?: emptyList(),
            )
        return ElementRef(id = c.id)
    }
}
