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
public data class UmlTypeRef(
    val name: String,
    val referencedId: String? = null,
)

/** The type reference of an attribute that has no type (UML-0038): an empty name, no referenced element. */
public val UNTYPED_TYPE_REF: UmlTypeRef = UmlTypeRef(name = "")

/** `true` for an attribute type reference without a name and without a referenced element (UML-0038). */
public val UmlTypeRef.isUntyped: Boolean get() = name.isBlank() && referencedId == null

/**
 * Multiplicity of a structural feature or association end.
 *
 * @property lower Minimum number of values (≥ 0).
 * @property upper Maximum number of values. `null` means unbounded (`*`).
 *
 * @property starShorthand `true` if an unbounded `0..*` was written as the shorthand `*`. It only affects
 *   the notation (and only for `lower == 0 && upper == null`).
 * @property lowerSymbol A symbolic lower bound such as `k` or `n+1` (UML-0026), shown instead of [lower].
 *   [lower] is then `0` (a placeholder). Symbols are not resolved against template parameters.
 * @property upperSymbol A symbolic upper bound such as `k`, shown instead of [upper]. [upper] is then `null`
 *   (a placeholder), so code generation treats the feature as a collection.
 *
 * Common shorthands: `1` → `Multiplicity(1, 1)`, `0..*` → `Multiplicity(0, null)`,
 * `*` → `Multiplicity(0, null, starShorthand = true)`, `1..*` → `Multiplicity(1, null)`.
 *
 * [starShorthand] is notation, not meaning: [equals] and [hashCode] ignore it, so `*` equals `0..*`.
 * Change detection based on model equality therefore does not see a switch between the two spellings.
 * The symbols are meaning and take part in [equals] and [hashCode].
 *
 * Symbols are validated on construction (also when deserialised), see [isValidMultiplicitySymbol]:
 * they end up in SVG, LaTeX and XMI output.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class Multiplicity(
    val lower: Int = 1,
    val upper: Int? = 1,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val starShorthand: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val lowerSymbol: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val upperSymbol: String? = null,
) {
    init {
        lowerSymbol?.let { require(isValidMultiplicitySymbol(it)) { "Invalid multiplicity lower symbol: ${describeInvalid(it)}" } }
        upperSymbol?.let { require(isValidMultiplicitySymbol(it)) { "Invalid multiplicity upper symbol: ${describeInvalid(it)}" } }
    }

    override fun equals(other: Any?): Boolean =
        other is Multiplicity &&
            lower == other.lower &&
            upper == other.upper &&
            lowerSymbol == other.lowerSymbol &&
            upperSymbol == other.upperSymbol

    override fun hashCode(): Int {
        var h = HASH_FACTOR * lower + (upper ?: -1)
        h = HASH_FACTOR * h + (lowerSymbol?.hashCode() ?: 0)
        h = HASH_FACTOR * h + (upperSymbol?.hashCode() ?: 0)
        return h
    }

    private companion object {
        const val HASH_FACTOR = 31

        /** Short, safe description of a rejected symbol (never echoes control characters). */
        fun describeInvalid(symbol: String): String = "length ${symbol.length}, ${symbol.take(MAX_ECHO).filterNot { it.isISOControl() }}"

        const val MAX_ECHO = 16
    }
}

/** Longest allowed symbolic multiplicity bound, in characters (bounds layout and width estimation). */
public const val MAX_MULTIPLICITY_SYMBOL_LENGTH: Int = 64

/**
 * Whether [symbol] is an acceptable symbolic multiplicity bound (UML-0026), e.g. `k` or `n+1`.
 *
 * It must be trimmed and non-empty, at most [MAX_MULTIPLICITY_SYMBOL_LENGTH] characters, and must not be
 * `*`, contain `..`, brackets (`[ ] { }`) or control characters (including line breaks), nor be a plain
 * integer (integers are stored numerically).
 */
public fun isValidMultiplicitySymbol(symbol: String): Boolean =
    symbol.isNotEmpty() &&
        symbol == symbol.trim() &&
        symbol.length <= MAX_MULTIPLICITY_SYMBOL_LENGTH &&
        symbol != "*" &&
        !symbol.contains("..") &&
        symbol.none { it in "[]{}" || it.isISOControl() } &&
        symbol.toIntOrNull() == null &&
        !symbol.all { it.isDigit() }

/**
 * Display label for a multiplicity, or `null` if nothing should be drawn.
 *
 * An implicit `1..1` (the default) yields `null`; an explicit `1..1` yields `"1"`.
 * `lower == upper` gives `"n"`, otherwise `"lower..upper"` with `*` for an unbounded upper, so
 * `(0, null)` gives `"0..*"` — or `"*"` if it was written that way ([Multiplicity.starShorthand]).
 * Symbolic bounds are shown instead of their placeholders: `[0..k]`, `[n+1]`, `[k..*]`; equal symbols
 * on both bounds collapse to one (`n+1`).
 */
public fun multiplicityLabel(
    multiplicity: Multiplicity,
    explicit: Boolean,
): String? {
    val lowerSymbol = multiplicity.lowerSymbol
    val upperSymbol = multiplicity.upperSymbol
    val symbolic = lowerSymbol != null || upperSymbol != null
    if (!symbolic && multiplicity.lower == 0 && multiplicity.upper == null && multiplicity.starShorthand) return "*"
    val lowerText = lowerSymbol ?: multiplicity.lower.toString()
    val upperText = upperSymbol ?: (multiplicity.upper?.toString() ?: "*")
    val single = if (symbolic) lowerSymbol != null && lowerSymbol == upperSymbol else multiplicity.lower == multiplicity.upper
    val label = if (single) upperText else "$lowerText..$upperText"
    return if (label == "1" && !explicit) null else label
}

/** Label of this end's multiplicity, honouring [UmlAssociationEnd.multiplicityExplicit]. */
public fun UmlAssociationEnd.multiplicityLabel(): String? = multiplicityLabel(multiplicity = multiplicity, explicit = multiplicityExplicit)
