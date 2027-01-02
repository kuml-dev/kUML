package dev.kuml.io.svg.ui

/**
 * One selectable view of a UI model: a screen, a variant of a screen or a dialog.
 *
 * @property key stable key within one model (`screen`, `screen+variant-slug`, `screen@dialog`; a duplicate gets
 *   `~2`, `~3`); used to remember a choice across re-renders and to build the export suffix
 * @property screenId raw screen id of the model, for the lookup; front ends show [screenTitle]
 * @property screenTitle sanitized screen title, at most 80 characters
 * @property variantName raw variant name (for applying the variant), `null` unless [kind] is a variant
 * @property dialogId raw dialog id, `null` unless [kind] is a dialog
 * @property title sanitized title of the view itself (screen title, variant name or dialog title)
 */
public data class UiCatalogEntry(
    val key: String,
    val kind: UiArtefactKind,
    val screenId: String,
    val screenTitle: String,
    val variantName: String?,
    val dialogId: String?,
    val title: String,
)

/**
 * The views of a UI model, in the order [UiRendering.render] writes their images.
 *
 * @property entries at most [UiRendering.MAX_ARTEFACTS] views
 * @property total the real number of views of the model, also when [entries] is cut
 * @property duplicateKey two views had the same key (for example two variants with the same file name part)
 */
public data class UiCatalog(
    val entries: List<UiCatalogEntry>,
    val total: Int,
    val duplicateKey: Boolean,
) {
    /**
     * The entry to show for [wantedKey]: the exact key, else the base screen of that key, else the first entry;
     * `null` only for an empty catalog.
     */
    public fun resolve(wantedKey: String?): UiCatalogEntry? {
        if (wantedKey != null) {
            entries.firstOrNull { it.key == wantedKey }?.let { return it }
            // The part before '+' or '@' is the screen key; ids may contain these characters, so try every cut.
            for (i in wantedKey.indices.reversed()) {
                if (wantedKey[i] != '+' && wantedKey[i] != '@') continue
                val base = wantedKey.substring(0, i)
                entries.firstOrNull { it.kind == UiArtefactKind.Screen && it.key == base }?.let { return it }
            }
        }
        return entries.firstOrNull()
    }
}
