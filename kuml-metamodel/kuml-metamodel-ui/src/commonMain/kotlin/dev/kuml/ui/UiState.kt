package dev.kuml.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Presentation state of a node. Which states a building block allows is data in [UiStateMatrix];
 * the checks are validator rules (later wave), so loaded models stay checkable. Refer to
 * [Error] always qualified as `UiState.Error`.
 */
@Serializable
sealed interface UiState {
    /** Normal state. */
    @Serializable
    @SerialName("default")
    data object Default : UiState

    /** Not interactive. */
    @Serializable
    @SerialName("disabled")
    data object Disabled : UiState

    /** Content is loading. */
    @Serializable
    @SerialName("loading")
    data object Loading : UiState

    /** Error with a [message]; the message must be non-empty (validator rule, not enforced here). */
    @Serializable
    @SerialName("error")
    data class Error(
        val message: String,
    ) : UiState

    /** Keyboard focus shown (transient). */
    @Serializable
    @SerialName("focused")
    data object Focused : UiState

    /** Selected. */
    @Serializable
    @SerialName("selected")
    data object Selected : UiState

    /** No data. */
    @Serializable
    @SerialName("empty")
    data object Empty : UiState
}

/** Where focus returns when a dialog closes (resolved model form; the DSL only knows [FocusTarget]). */
@Serializable
sealed interface FocusReturn {
    /** Return to the element with the given id. */
    @Serializable
    @SerialName("element")
    data class Element(
        val id: String,
    ) : FocusReturn

    /** Return to the start of the screen. */
    @Serializable
    @SerialName("screenStart")
    data object ScreenStart : FocusReturn
}
