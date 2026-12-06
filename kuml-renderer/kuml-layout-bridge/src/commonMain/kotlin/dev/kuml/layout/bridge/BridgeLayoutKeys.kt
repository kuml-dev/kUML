package dev.kuml.layout.bridge

import dev.kuml.core.model.layout.LayoutMetaKeys

/**
 * Spiegel der Schlüssel aus `dev.kuml.core.dsl.layout.LayoutMetadataKeys`.
 *
 * Duplikat statt Cross-Modul-Abhängigkeit — die Bridge darf nicht auf `kuml-core-dsl`
 * hängen, da sie Renderer-seitig ist. Tests verifizieren die String-Identität
 * (alle Werte starten mit `kuml.layout`).
 */
internal object BridgeLayoutKeys {
    const val GRID_COL = LayoutMetaKeys.GRID_COL
    const val GRID_ROW = LayoutMetaKeys.GRID_ROW
    const val GRID_COL_SPAN = LayoutMetaKeys.GRID_COL_SPAN
    const val GRID_ROW_SPAN = LayoutMetaKeys.GRID_ROW_SPAN
    const val PINNED = LayoutMetaKeys.PINNED
    const val RELATIVE = LayoutMetaKeys.RELATIVE
    const val REL_KIND = LayoutMetaKeys.REL_KIND
    const val REL_OTHER = LayoutMetaKeys.REL_OTHER

    /** Diagramm-seitiger Override der Layout-Engine-ID (z.B. `"kuml.grid"`, `"elk.layered"`). */
    const val ENGINE = LayoutMetaKeys.ENGINE
    const val MERGE_EDGES = LayoutMetaKeys.MERGE_EDGES
    const val SHARED_TARGET = LayoutMetaKeys.SHARED_TARGET
    const val GENERALIZATION_LABEL = LayoutMetaKeys.GENERALIZATION_LABEL
}
