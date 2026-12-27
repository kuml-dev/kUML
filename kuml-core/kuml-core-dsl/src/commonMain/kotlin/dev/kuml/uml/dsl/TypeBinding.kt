package dev.kuml.uml.dsl

import dev.kuml.uml.MAX_MULTIPLICITY_SYMBOL_LENGTH
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.isValidMultiplicitySymbol

// ── Type references ───────────────────────────────────────────────────────────

/**
 * Creates a [UmlTypeRef] from a plain type name string.
 *
 * Use this for external or primitive types that are not modelled as
 * [UmlClassifier] elements (e.g. `"UUID"`, `"String"`, `"Int"`).
 *
 * ```kotlin
 * attribute(name = "id", type = typeRef("UUID"))
 * // or the convenience overload:
 * attribute(name = "id", type = "UUID")
 * ```
 */
public fun typeRef(name: String): UmlTypeRef = UmlTypeRef(name = name)

/**
 * Creates a [UmlTypeRef] from a [UmlClassifier] builder handle.
 *
 * The [referencedId][UmlTypeRef.referencedId] is set so that tools can resolve
 * the reference without string matching.
 *
 * ```kotlin
 * val status = enumOf("OrderStatus") { literal("DRAFT"); literal("CONFIRMED") }
 * attribute(name = "status", type = typeRef(status))
 * // or the convenience overload:
 * attribute(name = "status", type = status)
 * ```
 */
public fun typeRef(classifier: UmlClassifier): UmlTypeRef = UmlTypeRef(name = classifier.name, referencedId = classifier.id)

/**
 * Creates a [UmlTypeRef] with an explicit [referencedId], for cases where the
 * referenced classifier is not available as a builder handle (e.g. when
 * reconstructing a model from serialized data, such as
 * [dev.kuml.uml.dsl.print.UmlModelDslPrinter]'s round-trip output).
 *
 * ```kotlin
 * attribute(name = "status", type = typeRef("OrderStatus", referencedId = "OrderStatus"))
 * ```
 */
public fun typeRef(
    name: String,
    referencedId: String?,
): UmlTypeRef = UmlTypeRef(name = name, referencedId = referencedId)

// ── Multiplicity parsing ──────────────────────────────────────────────────────

/**
 * Parses a multiplicity string into a [Multiplicity].
 *
 * Supported formats:
 * - `"1"` → exactly one
 * - `"0..1"` → optional
 * - `"1..*"` → one or more
 * - `"0..*"` → zero or more
 * - `"*"` → zero or more, remembered as the shorthand `*` for notation
 * - `"m..n"` → explicit lower..upper
 * - symbolic bounds (UML-0026): `"0..k"`, `"k..*"`, `"k..m"`, or a single symbol such as `"n+1"`
 *   (used for both bounds). A bound that is neither an integer nor `*` is a symbol; see
 *   [dev.kuml.uml.isValidMultiplicitySymbol] for the allowed form. Symbols are not resolved against
 *   template parameters.
 *
 * @throws IllegalArgumentException if the format is not recognised.
 */
public fun parseMultiplicity(spec: String): Multiplicity =
    when (val s = spec.trim()) {
        "1" -> Multiplicity(lower = 1, upper = 1)
        "0..1" -> Multiplicity(lower = 0, upper = 1)
        "0..*" -> Multiplicity(lower = 0, upper = null)
        "*" -> Multiplicity(lower = 0, upper = null, starShorthand = true)
        "1..*" -> Multiplicity(lower = 1, upper = null)
        else -> if (s.contains("..")) parseRange(s = s, spec = spec) else parseSingle(s = s, spec = spec)
    }

private fun parseRange(
    s: String,
    spec: String,
): Multiplicity {
    val parts = s.split("..")
    require(parts.size == 2) { "Invalid multiplicity: ${safe(spec)}" }
    val lowerText = parts[0].trim()
    val upperText = parts[1].trim()
    require(lowerText.isNotEmpty() && upperText.isNotEmpty()) { "Invalid multiplicity (empty bound): ${safe(spec)}" }
    require(lowerText != "*") { "Invalid multiplicity lower bound ('*' is only allowed as upper bound): ${safe(spec)}" }
    val lowerInt = lowerText.toIntOrNull()
    val lowerSymbol = if (lowerInt == null) symbolOrFail(text = lowerText, spec = spec, bound = "lower") else null
    var upper: Int? = null
    var upperSymbol: String? = null
    if (upperText != "*") {
        upper = upperText.toIntOrNull()
        if (upper == null) upperSymbol = symbolOrFail(text = upperText, spec = spec, bound = "upper")
    }
    return Multiplicity(lower = lowerInt ?: 0, upper = upper, lowerSymbol = lowerSymbol, upperSymbol = upperSymbol)
}

private fun parseSingle(
    s: String,
    spec: String,
): Multiplicity {
    val n = s.toIntOrNull()
    if (n != null) return Multiplicity(lower = n, upper = n)
    val symbol = symbolOrFail(text = s, spec = spec, bound = "")
    return Multiplicity(lower = 0, upper = null, lowerSymbol = symbol, upperSymbol = symbol)
}

private fun symbolOrFail(
    text: String,
    spec: String,
    bound: String,
): String {
    require(isValidMultiplicitySymbol(text)) {
        "Invalid multiplicity ${bound.let { if (it.isEmpty()) "" else "$it bound " }}symbol " +
            "(non-empty, at most $MAX_MULTIPLICITY_SYMBOL_LENGTH characters, no '*', '..', brackets, braces " +
            "or control characters, not a plain integer): ${safe(spec)}"
    }
    return text
}

/** [spec] shortened and stripped of control characters for use in an error message. */
private fun safe(spec: String): String = spec.take(MAX_ECHO).filterNot { it.isISOControl() }

private const val MAX_ECHO = 80
