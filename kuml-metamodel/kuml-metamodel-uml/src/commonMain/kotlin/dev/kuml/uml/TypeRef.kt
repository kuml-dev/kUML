package dev.kuml.uml

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A reference to a UML type used in properties, parameters and ports.
 *
 * @property name Simple or qualified type name (e.g. `"UUID"`, `"domain::Order"`).
 * @property referencedId If the target type is a model element, its stable [UmlElement.id].
 *   `null` for primitive / external type names that are not modelled.
 */
@Serializable
data class UmlTypeRef(
    val name: String,
    val referencedId: String? = null,
)

/**
 * Multiplicity of a structural feature or association end.
 *
 * @property lower Minimum number of values (≥ 0).
 * @property upper Maximum number of values. `null` means unbounded (`*`).
 *
 * @property starShorthand `true` if an unbounded `0..*` was written as the shorthand `*`. It only affects
 *   the notation (and only for `lower == 0 && upper == null`).
 *
 * Common shorthands: `1` → `Multiplicity(1, 1)`, `0..*` → `Multiplicity(0, null)`,
 * `*` → `Multiplicity(0, null, starShorthand = true)`, `1..*` → `Multiplicity(1, null)`.
 *
 * [starShorthand] is notation, not meaning: [equals] and [hashCode] ignore it, so `*` equals `0..*`.
 * Change detection based on model equality therefore does not see a switch between the two spellings.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class Multiplicity(
    val lower: Int = 1,
    val upper: Int? = 1,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val starShorthand: Boolean = false,
) {
    override fun equals(other: Any?): Boolean = other is Multiplicity && lower == other.lower && upper == other.upper

    override fun hashCode(): Int = HASH_FACTOR * lower + (upper ?: -1)

    private companion object {
        const val HASH_FACTOR = 31
    }
}

/**
 * Display label for a multiplicity, or `null` if nothing should be drawn.
 *
 * An implicit `1..1` (the default) yields `null`; an explicit `1..1` yields `"1"`.
 * `lower == upper` gives `"n"`, otherwise `"lower..upper"` with `*` for an unbounded upper, so
 * `(0, null)` gives `"0..*"` — or `"*"` if it was written that way ([Multiplicity.starShorthand]).
 */
fun multiplicityLabel(
    multiplicity: Multiplicity,
    explicit: Boolean,
): String? {
    if (multiplicity.lower == 0 && multiplicity.upper == null && multiplicity.starShorthand) return "*"
    val upper = if (multiplicity.upper == null) "*" else multiplicity.upper.toString()
    val label = if (multiplicity.lower == multiplicity.upper) upper else "${multiplicity.lower}..$upper"
    return if (label == "1" && !explicit) null else label
}

/** Label of this end's multiplicity, honouring [UmlAssociationEnd.multiplicityExplicit]. */
fun UmlAssociationEnd.multiplicityLabel(): String? = multiplicityLabel(multiplicity = multiplicity, explicit = multiplicityExplicit)
