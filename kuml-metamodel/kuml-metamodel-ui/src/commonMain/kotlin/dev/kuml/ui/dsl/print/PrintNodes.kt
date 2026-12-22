package dev.kuml.ui.dsl.print

import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.Spacing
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
import dev.kuml.ui.UiStateMatrix
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import dev.kuml.ui.dsl.A11yCtx
import dev.kuml.ui.dsl.childA11yCtx
import dev.kuml.ui.dsl.kindOf
import dev.kuml.ui.dsl.mergeA11y
import dev.kuml.ui.dsl.standardA11y
import dev.kuml.ui.toBlock

/** Which blocks the surrounding scope of the DSL offers (ADR-0019 1.2). */
internal enum class NodeScope { Content, Footer, Slot }

/** What a node's print function needs besides the node itself. */
internal class NodeEnv(
    val prefix: String,
    val start: Int,
    val ctx: A11yCtx,
    val childCtx: A11yCtx,
    val inForm: Boolean,
    val a11y: String?,
)

internal fun optionalArg(
    name: String,
    value: String?,
): String? = value?.let { "$name = ${quote(value = it)}" }

internal fun flagArg(
    name: String,
    actual: Boolean,
    default: Boolean,
): String? = if (actual == default) null else "$name = $actual"

internal fun sizeArg(
    name: String,
    actual: UiSize,
    default: UiSize,
): String? = diffArg(name = name, actual = actual, default = default, render = ::sizeLiteral)

internal fun stateArg(
    actual: UiState,
    default: UiState,
): String? = diffArg(name = "state", actual = actual, default = default, render = ::stateLiteral)

internal fun PrintSession.idArg(id: String): String? = if (isExplicit(id = id)) "id = ${quote(value = id)}" else null

internal fun PrintSession.spacingDefault(context: DefaultsContext): Spacing =
    checkNotNull(defaults.spacingPadding.getValue(context).spacing) { "No spacing default for $context" }

internal fun PrintSession.paddingDefault(context: DefaultsContext): Spacing =
    checkNotNull(defaults.spacingPadding.getValue(context).padding) { "No padding default for $context" }

internal fun PrintSession.commonTail(
    n: UiNode,
    env: NodeEnv,
    withState: Boolean = true,
): List<String> =
    listOfNotNull(
        idArg(id = n.id),
        sizeArg(name = "width", actual = n.width, default = defaults.width),
        sizeArg(name = "height", actual = n.height, default = defaults.height),
        if (withState) stateArg(actual = n.state, default = defaults.state) else null,
        env.a11y?.let { "a11y = $it" },
    )

private fun checkScope(
    node: UiNode,
    scope: NodeScope,
    inForm: Boolean,
) {
    val ok =
        when (scope) {
            NodeScope.Content ->
                !(inForm && (node is UiSection || node is UiCard || node is UiForm || node is UiCollection || node is UiTabs))
            NodeScope.Footer -> node is UiAction || node is UiText
            NodeScope.Slot ->
                node is UiText || node is UiIcon || node is UiImage || node is UiPlaceholder || node is UiNotice || node is UiAction
        }
    if (!ok) {
        val where =
            when (scope) {
                NodeScope.Content -> "inside a form (also not through a row, column or box)"
                NodeScope.Footer -> "in a dialog footer (only action and text)"
                NodeScope.Slot -> "in a collection slot (only text, icon, image, placeholder, notice and action)"
            }
        throw unprintable(id = node.id, reason = "${kindOf(node = node)} is not allowed $where")
    }
}

/** Prints [node] and its subtree. [direct] marks a statement that stands directly in the screen block. */
internal fun PrintSession.printNode(
    node: UiNode,
    ctx: A11yCtx,
    scope: NodeScope,
    inForm: Boolean,
    direct: Boolean,
) {
    checkScope(node = node, scope = scope, inForm = inForm)
    if (!UiStateMatrix.isAllowed(block = node.toBlock(), state = node.state)) {
        throw unprintable(id = node.id, reason = "its state ${stateLiteral(state = node.state)} is not allowed on ${node.toBlock()}")
    }
    element(id = node.id, kindName = kindOf(node = node), direct = direct) { start, handle ->
        val a11y =
            a11yArg(id = node.id, actual = node.a11y) { candidate ->
                mergeA11y(standard = standardA11y(node = node, ctx = ctx, override = candidate), override = candidate)
            }
        val env =
            NodeEnv(
                prefix = handlePrefix(handle = handle, direct = direct),
                start = start,
                ctx = ctx,
                childCtx = childA11yCtx(node = node, ctx = ctx),
                inForm = inForm,
                a11y = a11y,
            )
        printNodeBody(node = node, env = env)
    }
}

private fun PrintSession.printNodeBody(
    node: UiNode,
    env: NodeEnv,
) {
    when (node) {
        is UiSection -> printSection(n = node, env = env)
        is UiDivider ->
            emitCall(
                prefix = env.prefix,
                name = "divider",
                args = commonTail(n = node, env = env, withState = false),
                block = null,
            )
        is UiCard -> printCard(n = node, env = env)
        is UiText -> printText(n = node, env = env)
        is UiIcon -> printIcon(n = node, env = env)
        is UiImage -> printImage(n = node, env = env)
        is UiPlaceholder -> printPlaceholder(n = node, env = env)
        is UiStat -> printStat(n = node, env = env)
        is UiNotice -> printNotice(n = node, env = env)
        is UiDetail -> printDetail(n = node, env = env)
        is UiForm -> printForm(n = node, env = env)
        is UiField -> printField(n = node, env = env)
        is UiAction -> printAction(n = node, env = env)
        is UiCollection -> printCollection(n = node, env = env)
        is UiTabs -> printTabs(n = node, env = env)
        is UiChip -> printChip(n = node, env = env)
        is UiColumn -> printColumn(n = node, env = env)
        is UiRow -> printRow(n = node, env = env)
        is UiBox -> printBox(n = node, env = env)
        is UiSpacer -> printSpacer(n = node, env = env)
    }
}

internal fun PrintSession.printChildren(
    children: List<UiNode>,
    ctx: A11yCtx,
    scope: NodeScope,
    inForm: Boolean,
) {
    for (child in children) printNode(node = child, ctx = ctx, scope = scope, inForm = inForm, direct = false)
}

private fun PrintSession.printSection(
    n: UiSection,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            n.title?.let { quote(value = it) },
            diffArg(name = "layout", actual = n.layout, default = defaults.sectionLayout, render = ::layoutLiteral),
            enumArg(name = "align", type = "CrossAlign", actual = n.align, default = defaults.alignSection),
            enumArg(name = "arrange", type = "MainArrange", actual = n.arrange, default = defaults.arrange),
            enumArg(name = "spacing", type = "Spacing", actual = n.spacing, default = spacingDefault(context = DefaultsContext.Section)),
            enumArg(name = "padding", type = "Spacing", actual = n.padding, default = paddingDefault(context = DefaultsContext.Section)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "section", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = env.inForm)
    }
}

private fun PrintSession.printCard(
    n: UiCard,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            n.title?.let { quote(value = it) },
            enumArg(name = "elevation", type = "Elevation", actual = n.elevation, default = defaults.cardElevation),
            enumArg(name = "align", type = "CrossAlign", actual = n.align, default = defaults.alignCard),
            enumArg(name = "arrange", type = "MainArrange", actual = n.arrange, default = defaults.arrange),
            enumArg(name = "spacing", type = "Spacing", actual = n.spacing, default = spacingDefault(context = DefaultsContext.Card)),
            enumArg(name = "padding", type = "Spacing", actual = n.padding, default = paddingDefault(context = DefaultsContext.Card)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "card", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = env.inForm)
    }
}

private fun PrintSession.printText(
    n: UiText,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            quote(value = n.content),
            enumArg(name = "style", type = "TypeStyle", actual = n.style, default = defaults.textStyle),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "text", args = args, block = null)
}

private fun PrintSession.printIcon(
    n: UiIcon,
    env: NodeEnv,
) {
    val args = listOfNotNull(quote(value = n.name), optionalArg(name = "label", value = n.label)) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "icon", args = args, block = null)
}

private fun PrintSession.printImage(
    n: UiImage,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            "alt = ${quoteOrNull(value = n.alt)}",
            enumArg(name = "ratio", type = "AspectRatio", actual = n.ratio, default = defaults.ratio),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "image", args = args, block = null)
}

private fun PrintSession.printPlaceholder(
    n: UiPlaceholder,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            quote(value = n.label),
            enumArg(name = "kind", type = "PlaceholderKind", actual = n.kind, default = defaults.placeholderKind),
            enumArg(name = "ratio", type = "AspectRatio", actual = n.ratio, default = defaults.ratio),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "placeholder", args = args, block = null)
}

private fun PrintSession.printStat(
    n: UiStat,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            quote(value = n.label),
            "value = ${quote(value = n.value)}",
            optionalArg(name = "delta", value = n.delta),
            n.trend?.let { "trend = Trend.${it.name}" },
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "stat", args = args, block = null)
}

private fun PrintSession.printNotice(
    n: UiNotice,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            quote(value = n.message),
            enumArg(name = "severity", type = "Severity", actual = n.severity, default = defaults.noticeSeverity),
            optionalArg(name = "title", value = n.title),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "notice", args = args, block = null)
}

private fun PrintSession.printDetail(
    n: UiDetail,
    env: NodeEnv,
) {
    val args = listOfNotNull(n.title?.let { quote(value = it) }) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "detail", args = args) {
        for (entry in n.entries) {
            val entryArgs =
                listOfNotNull(quote(value = entry.label), "value = ${quote(value = entry.value)}", idArg(id = entry.id))
            emitCall(prefix = "", name = "entry", args = entryArgs, block = null)
        }
    }
}

private fun PrintSession.printForm(
    n: UiForm,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            n.title?.let { quote(value = it) },
            enumArg(name = "layout", type = "FormLayout", actual = n.layout, default = defaults.formLayout),
            enumArg(name = "errorSummary", type = "ErrorSummary", actual = n.errorSummary, default = defaults.formErrorSummary),
            enumArg(name = "align", type = "CrossAlign", actual = n.align, default = defaults.alignForm),
            enumArg(name = "spacing", type = "Spacing", actual = n.spacing, default = spacingDefault(context = DefaultsContext.Form)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "form", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = true)
    }
}

private fun PrintSession.printField(
    n: UiField,
    env: NodeEnv,
) {
    val derived = defaults.autocompleteFor(kind = n.kind)
    val actual = n.autocomplete
    val autocomplete =
        when {
            actual == derived -> null
            actual == null -> throw unprintable(
                id = n.id,
                reason = "its autocomplete is null where '$derived' is derived, and the DSL cannot clear it",
            )
            else -> "autocomplete = ${quote(value = actual)}"
        }
    val args =
        listOfNotNull(
            quote(value = n.label),
            diffArg(name = "kind", actual = n.kind, default = defaults.fieldKind, render = ::fieldKindLiteral),
            flagArg(name = "required", actual = n.required, default = defaults.fieldRequired),
            optionalArg(name = "hint", value = n.hint),
            optionalArg(name = "value", value = n.value),
            optionalArg(name = "placeholder", value = n.placeholder),
            autocomplete,
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "field", args = args, block = null)
}

private fun PrintSession.printAction(
    n: UiAction,
    env: NodeEnv,
) {
    val target = n.target?.let { "target = ${screenRefText(targetId = it, sourceTick = env.start, where = "target of action '${n.id}'")}" }
    val args =
        listOfNotNull(
            quote(value = n.label),
            enumArg(name = "intent", type = "ActionIntent", actual = n.intent, default = defaults.actionIntent),
            enumArg(name = "emphasis", type = "ActionEmphasis", actual = n.emphasis, default = defaults.actionEmphasis),
            target,
            optionalArg(name = "icon", value = n.icon),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "action", args = args, block = null)
}

private fun PrintSession.printChip(
    n: UiChip,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            quote(value = n.label),
            flagArg(name = "selectable", actual = n.selectable, default = defaults.chipSelectable),
            optionalArg(name = "icon", value = n.icon),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "chip", args = args, block = null)
}

private fun PrintSession.printColumn(
    n: UiColumn,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            enumArg(name = "align", type = "CrossAlign", actual = n.align, default = defaults.alignColumn),
            enumArg(name = "arrange", type = "MainArrange", actual = n.arrange, default = defaults.arrange),
            enumArg(name = "spacing", type = "Spacing", actual = n.spacing, default = spacingDefault(context = DefaultsContext.Column)),
            enumArg(name = "padding", type = "Spacing", actual = n.padding, default = paddingDefault(context = DefaultsContext.Column)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "column", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = env.inForm)
    }
}

private fun PrintSession.printRow(
    n: UiRow,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            enumArg(name = "align", type = "CrossAlign", actual = n.align, default = defaults.alignRow),
            enumArg(name = "arrange", type = "MainArrange", actual = n.arrange, default = defaults.arrange),
            enumArg(name = "spacing", type = "Spacing", actual = n.spacing, default = spacingDefault(context = DefaultsContext.Row)),
            enumArg(name = "padding", type = "Spacing", actual = n.padding, default = paddingDefault(context = DefaultsContext.Row)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "row", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = env.inForm)
    }
}

private fun PrintSession.printBox(
    n: UiBox,
    env: NodeEnv,
) {
    val args =
        listOfNotNull(
            enumArg(name = "align", type = "BoxAlign", actual = n.align, default = defaults.alignBox),
            enumArg(name = "padding", type = "Spacing", actual = n.padding, default = paddingDefault(context = DefaultsContext.Box)),
        ) + commonTail(n = n, env = env)
    emitCall(prefix = env.prefix, name = "box", args = args) {
        printChildren(children = n.children, ctx = env.childCtx, scope = NodeScope.Content, inForm = env.inForm)
    }
}

private fun PrintSession.printSpacer(
    n: UiSpacer,
    env: NodeEnv,
) {
    val args = listOfNotNull(n.size?.let { "size = Spacing.${it.name}" }) + commonTail(n = n, env = env, withState = false)
    emitCall(prefix = env.prefix, name = "spacer", args = args, block = null)
}
