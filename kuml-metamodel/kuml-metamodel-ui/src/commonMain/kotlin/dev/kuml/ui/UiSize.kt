package dev.kuml.ui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Width or height of a node. */
@Serializable
public sealed interface UiSize {
    /** Size follows the content. */
    @Serializable
    @SerialName("hug")
    public data object Hug : UiSize

    /** Fills the remaining space with the given [weight] (at least 1). */
    @Serializable
    @SerialName("fill")
    public data class Fill(
        val weight: Int = 1,
    ) : UiSize {
        init {
            require(weight >= 1) { "Fill.weight must be >= 1 but was $weight" }
        }
    }

    /** Fixed size from the [Dimension] token scale. */
    @Serializable
    @SerialName("fixedToken")
    public data class FixedToken(
        val token: Dimension,
    ) : UiSize

    /** Fixed size in dp (at least 1). */
    @Serializable
    @SerialName("fixedDp")
    public data class FixedDp(
        val dp: Int,
    ) : UiSize {
        init {
            require(dp >= 1) { "FixedDp.dp must be >= 1 but was $dp" }
        }
    }
}
