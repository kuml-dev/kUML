package dev.kuml.ui.validate

import dev.kuml.ui.UiBlock
import dev.kuml.ui.toBlock

/**
 * State-matrix block of an indexed element, or `null` for an element without state (a detail entry).
 * Regions and dialogs have no node, so the block comes from the element kind, not from [IndexedElement.node].
 */
internal fun IndexedElement.block(): UiBlock? =
    when (kind) {
        ElementKind.Region -> UiBlock.Region
        ElementKind.Dialog -> UiBlock.Dialog
        ElementKind.Tab -> UiBlock.Tab
        ElementKind.Row -> UiBlock.SampleRow
        ElementKind.Node -> node?.toBlock()
        ElementKind.Col -> UiBlock.Col
        ElementKind.Entry -> null
    }

/** Whether a patch may change this element at all (a column or detail entry has no state field). */
internal val IndexedElement.patchable: Boolean
    get() = kind != ElementKind.Col && kind != ElementKind.Entry
