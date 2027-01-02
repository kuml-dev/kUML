package dev.kuml.desktop.preview

import dev.kuml.desktop.i18n.UiViewStrings
import dev.kuml.desktop.render.UiViewInfo
import dev.kuml.io.svg.ui.UiArtefactKind
import dev.kuml.io.svg.ui.UiCatalogEntry

/**
 * The view list that belongs to the shown image. [answeredKey] is the chosen key of the render that produced it,
 * [documentSerial] the document it was rendered from.
 */
internal data class UiViewState(
    val info: UiViewInfo,
    val answeredKey: String?,
    val documentSerial: Int = 0,
)

/** What the view list says below its heading. */
internal enum class UiViewNotice {
    NONE,

    /** The chosen view is being rendered. */
    PENDING,

    /** The chosen view cannot be rendered because the script has an error. */
    PENDING_ERROR,

    /** The chosen view is no longer in the model; another one is shown. */
    FALLBACK,
}

/** Everything the view list and the "View > UI view" menu show. Derived, never stored. */
internal data class UiViewModel(
    val visible: Boolean = false,
    val entries: List<UiCatalogEntry> = emptyList(),
    val total: Int = 0,
    val duplicateKey: Boolean = false,
    val markedKey: String? = null,
    val shownKey: String? = null,
    val wantedKey: String? = null,
    val notice: UiViewNotice = UiViewNotice.NONE,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val warnings: List<String> = emptyList(),
)

/**
 * The list is shown for more than one view, and also while a notice needs it (fallback, or a choice that waits for
 * a fixed script). A [view] of another document ([currentSerial]) is never listed.
 */
internal fun uiViewModel(
    view: UiViewState?,
    wantedKey: String?,
    hasError: Boolean,
    currentSerial: Int = 0,
): UiViewModel {
    if (view == null || view.documentSerial != currentSerial) return UiViewModel()
    val info = view.info
    val shown = info.shownKey
    val pending = wantedKey != null && wantedKey != view.answeredKey
    val fallback = !pending && view.answeredKey != null && shown != view.answeredKey
    val notice =
        when {
            pending && hasError -> UiViewNotice.PENDING_ERROR
            pending -> UiViewNotice.PENDING
            fallback -> UiViewNotice.FALLBACK
            else -> UiViewNotice.NONE
        }
    return UiViewModel(
        visible = info.catalog.total > 1 || fallback || notice == UiViewNotice.PENDING_ERROR,
        entries = info.catalog.entries,
        total = info.catalog.total,
        duplicateKey = info.catalog.duplicateKey,
        markedKey = if (pending) wantedKey else shown,
        shownKey = shown,
        wantedKey = wantedKey,
        notice = notice,
        canPrevious = stepViewKey(view = view, wantedKey = wantedKey, delta = -1) != null,
        canNext = stepViewKey(view = view, wantedKey = wantedKey, delta = 1) != null,
        warnings = info.warnings,
    )
}

/** The key [delta] entries away from the chosen (else shown) view; `null` at either end (no wrap-around). */
internal fun stepViewKey(
    view: UiViewState?,
    wantedKey: String?,
    delta: Int,
): String? {
    val entries =
        view
            ?.info
            ?.catalog
            ?.entries
            .orEmpty()
    if (entries.isEmpty()) return null
    val wanted = entries.indexOfFirst { it.key == wantedKey }
    val from = if (wanted >= 0) wanted else entries.indexOfFirst { it.key == view?.info?.shownKey }
    if (from < 0) return null
    return entries.getOrNull(from + delta)?.key
}

/** Screen titles that occur on more than one screen; their entries additionally name the screen id. */
internal fun ambiguousScreenTitles(entries: List<UiCatalogEntry>): Set<String> =
    entries
        .filter { it.kind == UiArtefactKind.Screen }
        .groupingBy { it.screenTitle }
        .eachCount()
        .filterValues { it > 1 }
        .keys

private const val MAX_SHOWN_ID = 80

/** A raw model id made safe to show: no control or format (bidi) characters, at most 80 characters. */
private fun shownId(id: String): String = id.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.take(MAX_SHOWN_ID)

private fun screenName(
    entry: UiCatalogEntry,
    ambiguous: Set<String>,
): String = if (entry.screenTitle in ambiguous) "${entry.screenTitle} [${shownId(entry.screenId)}]" else entry.screenTitle

/** Full name of a view, used in notices and for screen readers. */
internal fun uiViewLabel(
    entry: UiCatalogEntry,
    ambiguous: Set<String>,
    strings: UiViewStrings,
): String =
    when (entry.kind) {
        UiArtefactKind.Screen -> screenName(entry = entry, ambiguous = ambiguous)
        UiArtefactKind.Variant -> strings.variantLabel.format(entry.title, screenName(entry = entry, ambiguous = ambiguous))
        UiArtefactKind.Dialog -> strings.dialogLabel.format(entry.title, screenName(entry = entry, ambiguous = ambiguous))
    }

/** Row text: variants and dialogs sit below their screen, so the screen title is not repeated. */
internal fun uiViewRowText(
    entry: UiCatalogEntry,
    ambiguous: Set<String>,
    strings: UiViewStrings,
): String =
    when (entry.kind) {
        UiArtefactKind.Screen -> screenName(entry = entry, ambiguous = ambiguous)
        UiArtefactKind.Variant -> strings.variantShort.format(entry.title)
        UiArtefactKind.Dialog -> strings.dialogShort.format(entry.title)
    }

/** Text of the notice below the heading, or `null`. */
internal fun uiViewNoticeText(
    model: UiViewModel,
    strings: UiViewStrings,
): String? {
    val ambiguous = ambiguousScreenTitles(model.entries)

    fun label(key: String?): String =
        model.entries.firstOrNull { it.key == key }?.let { uiViewLabel(entry = it, ambiguous = ambiguous, strings = strings) }
            ?: shownId(key.orEmpty())

    return when (model.notice) {
        UiViewNotice.NONE -> null
        UiViewNotice.PENDING -> strings.updating.format(label(model.wantedKey))
        UiViewNotice.PENDING_ERROR -> strings.pendingError.format(label(model.wantedKey), label(model.shownKey))
        UiViewNotice.FALLBACK -> strings.fallback.format(label(model.shownKey))
    }
}
