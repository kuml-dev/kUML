package dev.kuml.ui.dsl.print

import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiScreen
import dev.kuml.ui.dsl.UiBuildException
import dev.kuml.ui.dsl.VariantRefs
import dev.kuml.ui.dsl.VariantResolver
import dev.kuml.ui.dsl.patchTargetIndex
import dev.kuml.ui.dsl.requirePatchShape
import dev.kuml.ui.dsl.requireVariantHeader

/**
 * Prints the variants of [screen] after its dialogs, so that every target has ended before the
 * references to it: a reference is then a handle where the target has one, else `elementRef("...")`.
 * A variant the builder could not have produced is refused (the same rules as the builder, UI-STA-*).
 */
internal fun PrintSession.printVariants(screen: UiScreen) {
    val index = patchTargetIndex(screen = screen)
    val resolver = VariantResolver(screen = screen, refs = VariantRefs { raw, _ -> raw })
    val printed = mutableListOf<ScreenVariant>()
    for (variant in screen.variants) {
        requireRefsExist(screen = screen, variant = variant, known = index.keys)
        refuseUnbuildable(screen = screen, variant = variant, printed = printed, resolver = resolver)
        printVariant(variant = variant)
        printed += variant
    }
}

private fun requireRefsExist(
    screen: UiScreen,
    variant: ScreenVariant,
    known: Set<String>,
) {
    for (patch in variant.patches) {
        for (id in listOfNotNull(patch.targetId, patch.selectedTabId)) {
            if (id !in known) {
                throw UiPrintException(
                    message = "Screen '${screen.id}': variant '${variant.name}' points at '$id', which is no element of this screen.",
                )
            }
        }
    }
}

private fun refuseUnbuildable(
    screen: UiScreen,
    variant: ScreenVariant,
    printed: List<ScreenVariant>,
    resolver: VariantResolver,
) {
    try {
        requireVariantHeader(name = variant.name, screenState = variant.screenState, existing = printed)
        val seen = mutableListOf<Patch>()
        for (patch in variant.patches) {
            requirePatchShape(variant = variant.name, patch = patch, existing = seen)
            seen += patch
        }
        resolver.resolve(variant = variant)
    } catch (e: UiBuildException) {
        throw UiPrintException(message = "Screen '${screen.id}': variant '${variant.name}' cannot be printed: ${e.message}")
    }
}

private fun PrintSession.printVariant(variant: ScreenVariant) {
    tick++
    val args =
        listOfNotNull(
            quote(value = variant.name),
            variant.screenState?.let { "screenState = ${stateLiteral(state = it)}" },
        )
    emitCall(prefix = "", name = "variant", args = args) {
        for (patch in variant.patches) printPatch(variant = variant, patch = patch)
    }
    tick++
}

private fun PrintSession.printPatch(
    variant: ScreenVariant,
    patch: Patch,
) {
    val where = "patch target of variant '${variant.name}'"
    val target = elementRefText(targetId = patch.targetId, sourceTick = tick++, where = where)
    val fields =
        listOfNotNull(
            patch.state?.let { "state = ${stateLiteral(state = it)}" },
            patch.open?.let { "open = $it" },
            patch.selectedTabId?.let {
                "selectedTab = ${elementRefText(targetId = it, sourceTick = tick++, where = "selectedTab of variant '${variant.name}'")}"
            },
        )
    if (fields.size == 1) {
        val oneLine = "patch($target) { ${fields.single()} }"
        if (INDENT.length * depth + oneLine.length <= MAX_LINE_WIDTH) {
            line(text = oneLine)
            return
        }
    }
    emitCall(prefix = "", name = "patch", args = listOf(target)) {
        fields.forEach { line(text = it) }
    }
}
