package dev.kuml.io.svg.ui

import dev.kuml.ui.layout.UiLayoutWarning

/**
 * What to render of a UI model (ADR-0019 wave 1d-3a).
 *
 * @property screenId render only this screen (single-image mode); `null` renders every screen of the model
 * @property variantName render this variant of [screenId]; needs [screenId]
 * @property textScalePercent text enlargement in percent for the layout checks, 50..400
 */
public data class UiRenderSelection(
    val screenId: String? = null,
    val variantName: String? = null,
    val textScalePercent: Int = 100,
)

/** Kind of one rendered image. */
public enum class UiArtefactKind { Screen, Variant, Dialog }

/**
 * One rendered image. [suffix] is the file-name part that tells the images of a multi-image run apart
 * (`login`, `login+fehler`, `login@hilfe`); it is `null` in single-image mode.
 */
public data class UiArtefact(
    val suffix: String?,
    val kind: UiArtefactKind,
    val screenId: String,
    val variantName: String?,
    val dialogId: String?,
    val svg: String,
)

/** The images of one render run plus the warnings of the layout and the renderer and human-readable notes. */
public data class UiRenderOutput(
    val artefacts: List<UiArtefact>,
    val warnings: List<UiLayoutWarning>,
    val notes: List<String>,
)

/** A UI render request the user can fix (unknown screen, bad option value, model with errors). */
public class UiRenderException(
    message: String,
) : IllegalArgumentException(message)
