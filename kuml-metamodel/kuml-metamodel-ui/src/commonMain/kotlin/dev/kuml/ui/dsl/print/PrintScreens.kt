package dev.kuml.ui.dsl.print

import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiStateMatrix
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.A11yCtx
import dev.kuml.ui.dsl.dialogA11y
import dev.kuml.ui.dsl.mergeA11y
import dev.kuml.ui.dsl.regionA11y
import dev.kuml.ui.dsl.regionRank
import dev.kuml.ui.dsl.screenA11y

internal fun PrintSession.printCollection(
    n: UiCollection,
    env: NodeEnv,
) {
    val rowTarget =
        n.rowTarget?.let {
            "rowTarget = ${screenRefText(targetId = it, sourceTick = env.start, where = "rowTarget of collection '${n.id}'")}"
        }
    val args =
        listOfNotNull(
            n.title?.let { quote(value = it) },
            enumArg(name = "presentation", type = "CollectionView", actual = n.presentation, default = defaults.collectionPresentation),
            enumArg(name = "density", type = "RowDensity", actual = n.density, default = defaults.collectionDensity),
            rowTarget,
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "collection", args = args) {
        for (col in n.cols) {
            val colArgs =
                listOfNotNull(
                    quote(value = col.header),
                    sizeArg(name = "width", actual = col.width, default = defaults.colWidth),
                    enumArg(name = "align", type = "HAlign", actual = col.align, default = defaults.colAlign),
                    idArg(id = col.id),
                )
            emitCall(prefix = "", name = "col", args = colArgs, block = null)
        }
        for (row in n.rows) {
            if (!UiStateMatrix.isAllowed(block = UiBlock.SampleRow, state = row.state)) {
                throw unprintable(id = row.id, reason = "its state ${stateLiteral(state = row.state)} is not allowed on a sample row")
            }
            val rowArgs =
                row.cells.map { quote(value = it) } +
                    listOfNotNull(stateArg(actual = row.state, default = defaults.state), idArg(id = row.id))
            emitCall(prefix = "", name = "sampleRow", args = rowArgs, block = null)
        }
        printSlot(name = "whenEmpty", nodes = n.slots.empty, env = env)
        printSlot(name = "whenLoading", nodes = n.slots.loading, env = env)
        printSlot(name = "whenError", nodes = n.slots.error, env = env)
    }
}

private fun PrintSession.printSlot(
    name: String,
    nodes: List<UiNode>?,
    env: NodeEnv,
) {
    if (nodes == null) return
    emitCall(prefix = "", name = name, args = emptyList()) {
        printChildren(children = nodes, ctx = env.ctx, scope = NodeScope.Slot, inForm = false)
    }
}

internal fun PrintSession.printTabs(
    n: UiTabs,
    env: NodeEnv,
) {
    val selectedCount = n.tabs.count { it.selected }
    if (n.tabs.isNotEmpty() && selectedCount == 0) {
        throw unprintable(id = n.id, reason = "no tab is selected; the builder always selects one")
    }
    val args = listOfNotNull(n.label?.let { quote(value = it) }) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "tabs", args = args) {
        n.tabs.forEachIndexed { index, tab ->
            if (!UiStateMatrix.isAllowed(block = UiBlock.Tab, state = tab.state)) {
                throw unprintable(id = tab.id, reason = "its state ${stateLiteral(state = tab.state)} is not allowed on a tab")
            }
            element(id = tab.id, kindName = "tab", direct = false) { _, handle ->
                val firstOnly = defaults.tabsDefaultSelectsFirst && index == 0 && selectedCount == 1
                val tabArgs =
                    listOfNotNull(
                        quote(value = tab.label),
                        if (tab.selected != defaults.tabSelected && !firstOnly) "selected = ${tab.selected}" else null,
                        optionalArg(name = "icon", value = tab.icon),
                        stateArg(actual = tab.state, default = defaults.state),
                        idArg(id = tab.id),
                    )
                emitCall(prefix = handlePrefix(handle = handle, direct = false), name = "tab", args = tabArgs) {
                    printChildren(children = tab.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = false)
                }
            }
        }
    }
}

private fun PrintSession.printRegion(region: UiRegion) {
    if (!UiStateMatrix.isAllowed(block = UiBlock.Region, state = region.state)) {
        throw unprintable(id = region.id, reason = "its state ${stateLiteral(state = region.state)} is not allowed on a region")
    }
    element(id = region.id, kindName = "region", direct = true) { _, handle ->
        val context = defaults.contextFor(kind = region.kind)
        val a11y =
            a11yArg(id = region.id, actual = region.a11y) { candidate ->
                mergeA11y(standard = regionA11y(region = region), override = candidate)
            }
        val args =
            listOfNotNull(
                "RegionKind.${region.kind.name}",
                optionalArg(name = "label", value = region.label),
                enumArg(name = "align", type = "CrossAlign", actual = region.align, default = defaults.alignRegion),
                enumArg(name = "arrange", type = "MainArrange", actual = region.arrange, default = defaults.arrange),
                enumArg(name = "spacing", type = "Spacing", actual = region.spacing, default = spacingDefault(context = context)),
                enumArg(name = "padding", type = "Spacing", actual = region.padding, default = paddingDefault(context = context)),
                idArg(id = region.id),
                sizeArg(name = "width", actual = region.width, default = defaults.width),
                sizeArg(name = "height", actual = region.height, default = defaults.height),
                stateArg(actual = region.state, default = defaults.state),
                a11y?.let { "a11y = $it" },
            )
        emitCall(prefix = handlePrefix(handle = handle, direct = true), name = "region", args = args) {
            printChildren(children = region.children, ctx = A11yCtx(), scope = NodeScope.Content, inForm = false)
        }
    }
}

private fun PrintSession.printDialog(dialog: UiDialog) {
    if (!UiStateMatrix.isAllowed(block = UiBlock.Dialog, state = dialog.state)) {
        throw unprintable(id = dialog.id, reason = "its state ${stateLiteral(state = dialog.state)} is not allowed on a dialog")
    }
    element(id = dialog.id, kindName = "dialog", direct = true) { start, handle ->
        val ctx = A11yCtx(inDialog = true)
        val a11y =
            a11yArg(id = dialog.id, actual = dialog.a11y) { candidate ->
                mergeA11y(standard = dialogA11y(dialog = dialog), override = candidate)
            }
        val returnFocus =
            when (val target = dialog.returnFocusTo) {
                is FocusReturn.Element ->
                    elementRefText(targetId = target.id, sourceTick = start, where = "returnFocusTo of dialog '${dialog.id}'")
                FocusReturn.ScreenStart -> "FocusTarget.ScreenStart"
            }
        val initialFocus =
            dialog.initialFocus?.let {
                "initialFocus = ${elementRefText(targetId = it, sourceTick = start, where = "initialFocus of dialog '${dialog.id}'")}"
            }
        val args =
            listOfNotNull(
                quote(value = dialog.title),
                "returnFocusTo = $returnFocus",
                initialFocus,
                enumArg(name = "actions", type = "DialogActions", actual = dialog.actions, default = defaults.dialogActions),
                flagArg(name = "closeOnEscape", actual = dialog.closeOnEscape, default = defaults.dialogCloseOnEscape),
                flagArg(name = "open", actual = dialog.open, default = defaults.dialogOpen),
                enumArg(
                    name = "spacing",
                    type = "Spacing",
                    actual = dialog.spacing,
                    default = spacingDefault(context = DefaultsContext.Dialog),
                ),
                enumArg(
                    name = "padding",
                    type = "Spacing",
                    actual = dialog.padding,
                    default = paddingDefault(context = DefaultsContext.Dialog),
                ),
                idArg(id = dialog.id),
                stateArg(actual = dialog.state, default = defaults.state),
                a11y?.let { "a11y = $it" },
            )
        emitCall(prefix = handlePrefix(handle = handle, direct = true), name = "dialog", args = args) {
            printChildren(children = dialog.children, ctx = ctx, scope = NodeScope.Content, inForm = false)
            if (dialog.footer.isNotEmpty()) {
                emitCall(prefix = "", name = "footer", args = emptyList()) {
                    printChildren(children = dialog.footer, ctx = ctx, scope = NodeScope.Footer, inForm = false)
                }
            }
        }
    }
}

private fun PrintSession.isDefaultRegion(region: UiRegion): Boolean {
    val context = defaults.contextFor(kind = region.kind)
    return region.label == null &&
        region.align == defaults.alignRegion &&
        region.arrange == defaults.arrange &&
        region.spacing == spacingDefault(context = context) &&
        region.padding == paddingDefault(context = context) &&
        region.width == defaults.width &&
        region.height == defaults.height &&
        region.state == defaults.state &&
        !isExplicit(id = region.id) &&
        region.a11y == regionA11y(region = region)
}

internal fun PrintSession.printScreen(screen: UiScreen) {
    currentScreen = screen.id
    resetCounters()
    if (screen.state != defaults.screenState) {
        throw unprintable(
            id = screen.id,
            reason = "a screen state other than ${stateLiteral(state = defaults.screenState)} cannot be set in the DSL",
        )
    }
    val regions = screen.regions.sortedBy { regionRank(kind = it.kind) }
    if (regions.none { it.kind == RegionKind.Content }) {
        throw unprintable(id = screen.id, reason = "the screen has no Content region; the builder always adds one")
    }
    data.screenStart[screen.id] = tick++
    val handle = plan?.screenHandles?.get(screen.id)
    val a11y =
        a11yArg(id = screen.id, actual = screen.a11y) { candidate ->
            mergeA11y(standard = screenA11y(screen = screen), override = candidate)
        }
    val args =
        listOfNotNull(
            quote(value = screen.title),
            enumArg(name = "device", type = "Device", actual = screen.device, default = defaults.screenDevice),
            flagArg(name = "showTitle", actual = screen.showTitle, default = defaults.screenShowTitle),
            if (screen.id in ids.explicitScreens) "id = ${quote(value = screen.id)}" else null,
            a11y?.let { "a11y = $it" },
        )
    emitCall(prefix = if (handle == null) "" else "val $handle = ", name = "screen", args = args) {
        printLateinitDeclarations(screenId = screen.id)
        printScreenBody(screen = screen, regions = regions)
    }
    data.screenEnd[screen.id] = tick++
}

private fun PrintSession.printLateinitDeclarations(screenId: String) {
    val handles = plan?.elementHandles?.get(screenId) ?: return
    val infos = plan.data.elements[screenId] ?: return
    handles.entries
        .filter { (id, _) -> infos[id]?.direct == false }
        .sortedBy { (id, _) -> infos.getValue(id).startTick }
        .forEach { (_, name) -> line(text = "lateinit var $name: ElementRef") }
}

private fun PrintSession.printScreenBody(
    screen: UiScreen,
    regions: List<UiRegion>,
) {
    val shortForm = regions.size == 1 && regions.single().kind == RegionKind.Content && isDefaultRegion(region = regions.single())
    if (shortForm) {
        for (child in regions.single().children) {
            printNode(node = child, ctx = A11yCtx(), scope = NodeScope.Content, inForm = false, direct = true)
        }
    } else {
        val contentRegions = regions.count { it.kind == RegionKind.Content }
        for (region in regions) {
            // The builder adds an empty default Content region itself; writing it would only repeat that.
            val implicit =
                region.kind == RegionKind.Content && contentRegions == 1 && region.children.isEmpty() && isDefaultRegion(region = region)
            if (!implicit) printRegion(region = region)
        }
    }
    for (dialog in screen.dialogs) printDialog(dialog = dialog)
    printVariants(screen = screen)
}

/** Prints the whole model: the `ui(...)` call with its screens. */
internal fun PrintSession.printModel() {
    if (model.metadata.isNotEmpty()) {
        out.append("// TODO: metadata (${model.metadata.size} entries) is not representable in the DSL and was not printed.\n")
    }
    val args =
        listOfNotNull(
            "name = ${quote(value = model.name)}",
            "lang = ${quote(value = model.lang)}",
            schemaVersionArg(version = model.schemaVersion),
        )
    emitCall(prefix = "", name = "ui", args = args) {
        for (screen in model.screens) printScreen(screen = screen)
    }
}

/** The `schemaVersion = n` argument, written only for a version other than the entry default 1 (rule 7). */
internal fun schemaVersionArg(version: Int): String? = if (version == UiModel.DEFAULT_SCHEMA_VERSION) null else "schemaVersion = $version"
