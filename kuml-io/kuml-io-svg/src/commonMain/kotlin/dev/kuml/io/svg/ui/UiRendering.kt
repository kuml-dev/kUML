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

    private fun checkSelection(
        model: UiModel,
        selection: UiRenderSelection,
    ) {
        if (selection.textScalePercent !in MIN_SCALE..MAX_SCALE) {
            throw UiRenderException("--text-scale must be between $MIN_SCALE and $MAX_SCALE, got ${selection.textScalePercent}")
        }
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

    private fun multi(
        model: UiModel,
        selection: UiRenderSelection,
        theme: UiTheme,
    ): UiRenderOutput {
        val total = model.screens.sumOf { 1 + it.variants.size + it.dialogs.size }
        if (total > MAX_ARTEFACTS) {
            throw UiRenderException(
                "The model would produce $total images; the limit is $MAX_ARTEFACTS. Render single screens with --screen.",
            )
        }
        val scale = selection.textScalePercent
        val base = renderModel(model = model, scale = scale, theme = theme)
        val warnings = ArrayList<UiLayoutWarning>(base.warnings)
        val artefacts = ArrayList<UiArtefact>()
        for (screen in model.screens) {
            val baseScreen = base.screens.first { it.screenId == screen.id }
            artefacts +=
                UiArtefact(
                    suffix = screen.id,
                    kind = UiArtefactKind.Screen,
                    screenId = screen.id,
                    variantName = null,
                    dialogId = null,
                    svg = baseScreen.svg,
                )
            val slugs = HashMap<String, String>()
            screen.variants.forEachIndexed { index, variant ->
                val slug = variantSlug(name = variant.name, index = index)
                val clash = slugs.put(slug, variant.name)
                if (clash != null) {
                    throw UiRenderException(
                        "variants '${shown(clash)}' and '${shown(variant.name)}' of screen '${shown(screen.id)}' " +
                            "give the same file name part '$slug'; rename one of them",
                    )
                }
                val eff = effective(model = model, screenId = screen.id, variantName = variant.name)
                val only = eff.copy(screens = eff.screens.filter { it.id == screen.id })
                val result = renderModel(model = only, scale = scale, theme = theme)
                warnings += result.warnings
                artefacts +=
                    UiArtefact(
                        suffix = "${screen.id}+$slug",
                        kind = UiArtefactKind.Variant,
                        screenId = screen.id,
                        variantName = variant.name,
                        dialogId = null,
                        svg = result.screens.first { it.screenId == screen.id }.svg,
                    )
            }
            for (dialog in baseScreen.dialogs) {
                val local = dialog.dialogId.removePrefix("${screen.id}.")
                artefacts +=
                    UiArtefact(
                        suffix = "${screen.id}@$local",
                        kind = UiArtefactKind.Dialog,
                        screenId = screen.id,
                        variantName = null,
                        dialogId = dialog.dialogId,
                        svg = dialog.svg,
                    )
            }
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
