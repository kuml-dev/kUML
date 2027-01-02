package dev.kuml.io.svg.ui

import dev.kuml.io.svg.ui.validate.UiRenderValidator
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiScreen
import dev.kuml.ui.applyVariant
import dev.kuml.ui.layout.UiLayout
import dev.kuml.ui.layout.UiLayoutWarning
import dev.kuml.ui.validate.DiagnosticLevel
import dev.kuml.ui.validate.UiDiagnostic

/**
 * Composition of layout, renderer and variant application for the front ends (CLI, web, desktop, Gradle,
 * AsciiDoc, MCP): one place that decides which images a UI model yields and how they are named.
 * Pure `commonMain`, no state, no platform code.
 *
 * Two modes: with a [UiRenderSelection.screenId] (or a model of one plain screen) the result is exactly one
 * image with `suffix == null`; otherwise one image per screen, per variant and per dialog, in model order,
 * with the suffixes `<screen>`, `<screen>+<variant slug>` and `<screen>@<dialog>`.
 */
public object UiRendering {
    /** Upper bound of the images of one run, so that a hostile model cannot exhaust memory. */
    public const val MAX_ARTEFACTS: Int = 500

    private const val MIN_SCALE = 50
    private const val MAX_SCALE = 400
    private const val MAX_TEXT = 200
    private const val MAX_TITLE = 80
    private const val MAX_KEY = 200
    private const val KEY_PREFIX = 180
    private const val MAX_SUFFIX = 100
    private const val SUFFIX_EXTRA = "._+@~-"

    /** Renders [model] as selected; see the type description for the two modes. */
    public fun render(
        model: UiModel,
        selection: UiRenderSelection = UiRenderSelection(),
        theme: UiTheme = UiTheme.Wireframe,
    ): UiRenderOutput {
        checkSelection(model = model, selection = selection)
        val screenId = selection.screenId
        val plain = model.screens.size == 1 && model.screens[0].variants.isEmpty() && model.screens[0].dialogs.isEmpty()
        return when {
            screenId != null -> single(model = model, screenId = screenId, selection = selection, theme = theme)
            plain -> single(model = model, screenId = model.screens[0].id, selection = selection, theme = theme, announce = false)
            else -> multi(model = model, selection = selection, theme = theme)
        }
    }

    /**
     * For front ends that show one image: the first screen when nothing is selected. Returns the image and the
     * output (whose notes say what is not shown).
     */
    public fun singleSvg(
        model: UiModel,
        selection: UiRenderSelection = UiRenderSelection(),
        theme: UiTheme = UiTheme.Wireframe,
    ): Pair<String, UiRenderOutput> {
        if (model.screens.isEmpty()) throw UiRenderException("The UI model '${shown(model.name)}' has no screens to render")
        val effective = if (selection.screenId == null) selection.copy(screenId = model.screens[0].id) else selection
        val out = render(model = model, selection = effective, theme = theme)
        return out.artefacts[0].svg to out
    }

    /**
     * The views of [model] for front ends that show one image at a time. No layout is computed; it does not fail
     * for too many views (the catalog is cut to [MAX_ARTEFACTS]) or for clashing variant names (the keys get
     * `~2`, `~3` and [UiCatalog.duplicateKey] is set).
     */
    public fun catalog(model: UiModel): UiCatalog {
        val entries = ArrayList<UiCatalogEntry>()
        val used = HashSet<String>()
        var duplicate = false
        for ((index, planned) in plan(model).take(MAX_ARTEFACTS).withIndex()) {
            var key = catalogKey(raw = planned.key, index = index)
            if (!used.add(key)) {
                duplicate = true
                var n = 2
                while (!used.add("$key~$n")) n++
                key = "$key~$n"
            }
            val screenTitle = sanitize(text = planned.screen.title, max = MAX_TITLE)
            val title =
                when (planned.kind) {
                    UiArtefactKind.Screen -> screenTitle
                    UiArtefactKind.Variant -> sanitize(text = planned.variantName.orEmpty(), max = MAX_TITLE)
                    UiArtefactKind.Dialog -> sanitize(text = planned.screen.dialogs[planned.ordinal].title, max = MAX_TITLE)
                }
            entries +=
                UiCatalogEntry(
                    key = key,
                    kind = planned.kind,
                    screenId = planned.screen.id,
                    screenTitle = screenTitle,
                    variantName = planned.variantName,
                    dialogId = planned.dialogId,
                    title = title,
                )
        }
        return UiCatalog(entries = entries, total = viewCount(model), duplicateKey = duplicate)
    }

    /**
     * Renders exactly the view [entry] of [model]; only the screen of the entry is laid out. The image is the same
     * as the one [render] writes for this view. The output has one artefact (suffix `null`) and no notes.
     */
    public fun renderEntry(
        model: UiModel,
        entry: UiCatalogEntry,
        textScalePercent: Int = 100,
        theme: UiTheme = UiTheme.Wireframe,
    ): UiRenderOutput {
        checkTextScale(textScalePercent)
        val screen =
            model.screens.firstOrNull { it.id == entry.screenId }
                ?: throw UiRenderException("unknown screen '${shown(entry.screenId)}'")
        val variantName = entry.variantName
        val effective =
            if (variantName == null) model else effective(model = model, screenId = screen.id, variantName = variantName)
        val only = effective.copy(screens = listOf(effective.screens.first { it.id == screen.id }))
        val result =
            if (variantName == null) {
                UiSvgRenderer.render(
                    model = model,
                    layout = UiLayout.layout(model = only, textScalePercent = textScalePercent),
                    theme = theme,
                )
            } else {
                renderModel(model = only, scale = textScalePercent, theme = theme)
            }
        val rendered = result.screens.first { it.screenId == screen.id }
        val svg =
            if (entry.kind == UiArtefactKind.Dialog) {
                rendered.dialogs.firstOrNull { it.dialogId == entry.dialogId }?.svg
                    ?: throw UiRenderException("unknown dialog '${shown(entry.dialogId.orEmpty())}'")
            } else {
                rendered.svg
            }
        val artefact =
            UiArtefact(
                suffix = null,
                kind = entry.kind,
                screenId = screen.id,
                variantName = variantName,
                dialogId = entry.dialogId,
                svg = svg,
            )
        return UiRenderOutput(artefacts = listOf(artefact), warnings = result.warnings.distinct(), notes = emptyList())
    }

    /** [key] made safe as part of a file name: anything outside `[A-Za-z0-9._+@~-]` becomes `-`, at most 100 characters. */
    public fun fileSuffix(key: String): String =
        buildString {
            for (c in key.take(MAX_SUFFIX)) {
                append(if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in SUFFIX_EXTRA) c else '-')
            }
        }

    /** All findings of the model rules, the layout rules and the theme rules; never throws for a hostile model. */
    public fun validate(model: UiModel): List<UiDiagnostic> =
        try {
            UiRenderValidator.validateAll(model = model)
        } catch (e: Exception) {
            listOf(internalFailure(e))
        }

    /**
     * Throws a [UiRenderException] with one `<rule id>: <message>` line per error if [model] has errors; the
     * text is made safe for logs and terminals (user text is quoted by the rules). Warnings and hints pass.
     */
    public fun requireRenderable(model: UiModel) {
        val errors = validate(model).filter { it.level == DiagnosticLevel.Error }
        if (errors.isEmpty()) return
        val shown = errors.take(MAX_SHOWN_ERRORS).joinToString("\n") { "${sanitize(text = it.ruleId)}: ${sanitize(text = it.message)}" }
        val more = if (errors.size > MAX_SHOWN_ERRORS) "\n... and ${errors.size - MAX_SHOWN_ERRORS} more" else ""
        throw UiRenderException("The UI model has ${errors.size} error(s):\n$shown$more")
    }

    /**
     * [text] made safe for terminal, log and JSON output: line breaks and tabs become spaces, other control
     * characters and bidirectional controls are removed, the result is cut to [max] characters (marked `...`).
     */
    public fun sanitize(
        text: String,
        max: Int = 500,
    ): String {
        val prefix = text.take(max * 2 + 1)
        val cleaned = StringBuilder(prefix.length)
        for (c in prefix) {
            when {
                c == '\n' || c == '\r' || c == '\t' -> cleaned.append(' ')
                isRemoved(c) -> Unit
                else -> cleaned.append(c)
            }
        }
        return if (cleaned.length > max || text.length > prefix.length) cleaned.take(max).toString() + "..." else cleaned.toString()
    }

    /** Name part of a variant in a file name: lower case, umlauts transliterated, anything else becomes `-`. */
    internal fun variantSlug(
        name: String,
        index: Int,
    ): String {
        val mapped = StringBuilder()
        for (c in name.take(MAX_TEXT).lowercase()) {
            when (c) {
                'ä' -> mapped.append("ae")
                'ö' -> mapped.append("oe")
                'ü' -> mapped.append("ue")
                'ß' -> mapped.append("ss")
                in 'a'..'z', in '0'..'9' -> mapped.append(c)
                else -> mapped.append('-')
            }
        }
        val slug = mapped.toString().replace(Regex("-+"), "-").trim('-')
        return slug.ifEmpty { "variant-${index + 1}" }
    }

    private const val MAX_SHOWN_ERRORS = 20

    private fun internalFailure(cause: Throwable): UiDiagnostic =
        UiDiagnostic(
            ruleId = "UI-INTERNAL",
            level = DiagnosticLevel.Error,
            message = "UI validation could not complete: ${cause::class.simpleName}",
            screenId = null,
            elementId = null,
            variant = null,
        )

    private fun isRemoved(c: Char): Boolean {
        val code = c.code
        return code < 0x20 ||
            code == 0x7f ||
            code in 0x80..0x9f ||
            code == 0x061c ||
            code == 0x200e ||
            code == 0x200f ||
            code in 0x202a..0x202e ||
            code in 0x2066..0x2069
    }

    private fun shown(text: String): String = sanitize(text = text, max = MAX_TEXT)

    private fun checkTextScale(percent: Int) {
        if (percent !in MIN_SCALE..MAX_SCALE) {
            throw UiRenderException("--text-scale must be between $MIN_SCALE and $MAX_SCALE, got $percent")
        }
    }

    private fun checkSelection(
        model: UiModel,
        selection: UiRenderSelection,
    ) {
        checkTextScale(selection.textScalePercent)
        if (model.screens.isEmpty()) throw UiRenderException("The UI model '${shown(model.name)}' has no screens to render")
        val screenId = selection.screenId
        if (selection.variantName != null && screenId == null) {
            val withVariants = model.screens.filter { it.variants.isNotEmpty() }.map { it.id }
            throw UiRenderException(
                if (withVariants.isEmpty()) {
                    "--variant requires --screen; no screen of this model has variants"
                } else {
                    "--variant requires --screen; variants exist on: ${withVariants.joinToString { shown(it) }}"
                },
            )
        }
        if (screenId != null && model.screens.none { it.id == screenId }) {
            val hint = closest(raw = screenId, candidates = model.screens.map { it.id })?.let { "; did you mean '${shown(it)}'?" }.orEmpty()
            throw UiRenderException("unknown screen '${shown(screenId)}'$hint")
        }
    }

    private fun effective(
        model: UiModel,
        screenId: String,
        variantName: String?,
    ): UiModel =
        if (variantName == null) {
            model
        } else {
            try {
                model.applyVariant(screenId = screenId, variantName = variantName)
            } catch (e: IllegalArgumentException) {
                throw UiRenderException(e.message ?: "unknown variant")
            }
        }

    private fun single(
        model: UiModel,
        screenId: String,
        selection: UiRenderSelection,
        theme: UiTheme,
        announce: Boolean = true,
    ): UiRenderOutput {
        val eff = effective(model = model, screenId = screenId, variantName = selection.variantName)
        val result = renderModel(model = eff, scale = selection.textScalePercent, theme = theme)
        val svg = result.screens.first { it.screenId == screenId }.svg
        val screen = model.screens.first { it.id == screenId }
        val kind = if (selection.variantName != null) UiArtefactKind.Variant else UiArtefactKind.Screen
        val artefact =
            UiArtefact(
                suffix = null,
                kind = kind,
                screenId = screenId,
                variantName = selection.variantName,
                dialogId = null,
                svg = svg,
            )
        val notes = if (announce) notesFor(model = model, screen = screen, variantName = selection.variantName) else emptyList()
        return UiRenderOutput(artefacts = listOf(artefact), warnings = result.warnings.distinct(), notes = notes)
    }

    private fun notesFor(
        model: UiModel,
        screen: UiScreen,
        variantName: String?,
    ): List<String> {
        val shownWhat =
            if (variantName == null) {
                "screen '${shown(screen.id)}'"
            } else {
                "variant '${shown(variantName)}' of screen '${shown(screen.id)}'"
            }
        val missing = ArrayList<String>()
        val otherScreens = model.screens.size - 1
        if (otherScreens > 0) missing += "$otherScreens other screen(s)"
        val variants = screen.variants.size - if (variantName != null) 1 else 0
        if (variants > 0) missing += "$variants variant(s)"
        if (variantName != null) missing += "the base screen"
        if (screen.dialogs.isNotEmpty()) missing += "${screen.dialogs.size} dialog(s)"
        if (missing.isEmpty()) return emptyList()
        return listOf("Showing $shownWhat. Not shown: ${missing.joinToString()}. Render without --screen to get every image.")
    }

    /** One view of the plan: its raw key (the file suffix of [render]) and what it shows. */
    private class Planned(
        val key: String,
        val kind: UiArtefactKind,
        val screen: UiScreen,
        /** Position among the variants or dialogs of the screen. */
        val ordinal: Int,
        val variantName: String?,
        val slug: String?,
        val dialogId: String?,
    )

    /** The only enumeration of the views: per screen the screen itself, its variants, its dialogs. */
    private fun plan(model: UiModel): Sequence<Planned> =
        sequence {
            for (screen in model.screens) {
                yield(
                    Planned(
                        key = screen.id,
                        kind = UiArtefactKind.Screen,
                        screen = screen,
                        ordinal = 0,
                        variantName = null,
                        slug = null,
                        dialogId = null,
                    ),
                )
                for ((index, variant) in screen.variants.withIndex()) {
                    val slug = variantSlug(name = variant.name, index = index)
                    yield(
                        Planned(
                            key = "${screen.id}+$slug",
                            kind = UiArtefactKind.Variant,
                            screen = screen,
                            ordinal = index,
                            variantName = variant.name,
                            slug = slug,
                            dialogId = null,
                        ),
                    )
                }
                for ((index, dialog) in screen.dialogs.withIndex()) {
                    val local = dialog.id.removePrefix("${screen.id}.")
                    yield(
                        Planned(
                            key = "${screen.id}@$local",
                            kind = UiArtefactKind.Dialog,
                            screen = screen,
                            ordinal = index,
                            variantName = null,
                            slug = null,
                            dialogId = dialog.id,
                        ),
                    )
                }
            }
        }

    private fun viewCount(model: UiModel): Int = model.screens.sumOf { 1 + it.variants.size + it.dialogs.size }

    private fun catalogKey(
        raw: String,
        index: Int,
    ): String {
        val clean = sanitize(text = raw, max = MAX_KEY + 1)
        return if (clean.length > MAX_KEY) clean.take(KEY_PREFIX) + "#" + index else clean
    }

    private fun multi(
        model: UiModel,
        selection: UiRenderSelection,
        theme: UiTheme,
    ): UiRenderOutput {
        val total = viewCount(model)
        if (total > MAX_ARTEFACTS) {
            throw UiRenderException(
                "The model would produce $total images; the limit is $MAX_ARTEFACTS. Render single screens with --screen.",
            )
        }
        val scale = selection.textScalePercent
        val base = renderModel(model = model, scale = scale, theme = theme)
        val warnings = ArrayList<UiLayoutWarning>(base.warnings)
        val artefacts = ArrayList<UiArtefact>()
        var slugs = HashMap<String, String>()
        for (planned in plan(model)) {
            val screen = planned.screen
            val baseScreen = base.screens.first { it.screenId == screen.id }
            val svg =
                when (planned.kind) {
                    UiArtefactKind.Screen -> {
                        slugs = HashMap()
                        baseScreen.svg
                    }
                    UiArtefactKind.Variant -> {
                        val name = checkNotNull(planned.variantName)
                        val slug = checkNotNull(planned.slug)
                        val clash = slugs.put(slug, name)
                        if (clash != null) {
                            throw UiRenderException(
                                "variants '${shown(clash)}' and '${shown(name)}' of screen '${shown(screen.id)}' " +
                                    "give the same file name part '$slug'; rename one of them",
                            )
                        }
                        val eff = effective(model = model, screenId = screen.id, variantName = name)
                        val only = eff.copy(screens = eff.screens.filter { it.id == screen.id })
                        val result = renderModel(model = only, scale = scale, theme = theme)
                        warnings += result.warnings
                        result.screens.first { it.screenId == screen.id }.svg
                    }
                    UiArtefactKind.Dialog -> baseScreen.dialogs[planned.ordinal].svg
                }
            artefacts +=
                UiArtefact(
                    suffix = planned.key,
                    kind = planned.kind,
                    screenId = screen.id,
                    variantName = planned.variantName,
                    dialogId = if (planned.kind == UiArtefactKind.Dialog) baseScreen.dialogs[planned.ordinal].dialogId else null,
                    svg = svg,
                )
        }
        return UiRenderOutput(artefacts = artefacts, warnings = warnings.distinct(), notes = emptyList())
    }

    private fun renderModel(
        model: UiModel,
        scale: Int,
        theme: UiTheme,
    ) = UiSvgRenderer.render(model = model, layout = UiLayout.layout(model = model, textScalePercent = scale), theme = theme)

    private fun closest(
        raw: String,
        candidates: List<String>,
    ): String? {
        val word = raw.take(MAX_TEXT)
        val best = candidates.map { it to distance(a = word, b = it.take(MAX_TEXT)) }.minByOrNull { it.second } ?: return null
        val limit = maxOf(2, word.length / 3)
        return if (best.second <= limit) best.first else null
    }

    private fun distance(
        a: String,
        b: String,
    ): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
