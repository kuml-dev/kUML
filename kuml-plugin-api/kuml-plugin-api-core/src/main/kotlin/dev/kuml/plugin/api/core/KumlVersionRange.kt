package dev.kuml.plugin.api.core

import kotlinx.serialization.Serializable

/**
 * Version range for plugin compatibility checks.
 *
 * Two syntaxes are accepted:
 * - conditions joined by `,` that must all hold: `>=a`, `>a`, `<=a`, `<a`, `=a`, e.g. `>=3.0.27, <4.0.0`;
 * - an interval with two bounds: `[a,b]`, `[a,b)`, `(a,b]`, `(a,b)`. Open-ended intervals are not supported.
 *
 * Bounds must satisfy [PluginVersion.parseOrNull]. The range is at most 256 characters long. An invalid range
 * contains no version; [validationError] says why. [toString] does not normalise [raw].
 *
 * Versions are compared by strict SemVer precedence without special rules for pre-releases: `4.0.0-rc.1` and
 * `4.0.0-SNAPSHOT` satisfy `<4.0.0` and do not satisfy `>=4.0.0`. For the same reason `0.0.0-x` lies below [ANY].
 */
@Serializable
public data class KumlVersionRange(
    val raw: String,
) {
    /** Returns true if [version] satisfies this range; false for an invalid range. */
    public fun contains(version: PluginVersion): Boolean =
        when (val spec = parseSpec(raw)) {
            is Spec.Valid -> spec.constraints.all { it.accepts(version) }
            is Spec.Invalid -> false
        }

    /** Null if the range is well-formed, otherwise a fixed description that does not repeat the input. */
    public fun validationError(): String? = (parseSpec(raw) as? Spec.Invalid)?.reason

    public companion object {
        /** Wildcard range that accepts any released kUML version. */
        public val ANY: KumlVersionRange = KumlVersionRange(">=0.0.0")

        private const val MAX_LENGTH = 256

        private val INTERVAL_REGEX = Regex("""^([\[(])([^,\[\]()]*),([^,\[\]()]*)([\])])$""")

        // Longer operators first, so that ">=" is not read as ">".
        private val OPERATORS =
            listOf(
                ">=" to Operator.AT_LEAST,
                ">" to Operator.ABOVE,
                "<=" to Operator.AT_MOST,
                "<" to Operator.BELOW,
                "=" to Operator.EXACTLY,
            )

        private const val BAD_BOUND = "version bound is not a valid version"

        private fun parseSpec(raw: String): Spec {
            if (raw.length > MAX_LENGTH) return Spec.Invalid("range is longer than $MAX_LENGTH characters")
            val text = raw.trim()
            if (text.isEmpty()) return Spec.Invalid("range is empty")
            return if (text.startsWith('[') || text.startsWith('(')) parseInterval(text) else parseConditions(text)
        }

        private fun parseInterval(text: String): Spec {
            val match =
                INTERVAL_REGEX.matchEntire(text)
                    ?: return Spec.Invalid("interval must have the form [a,b], [a,b), (a,b] or (a,b)")
            val (open, lowerText, upperText, close) = match.destructured
            val lower = PluginVersion.parseOrNull(lowerText) ?: return Spec.Invalid(BAD_BOUND)
            val upper = PluginVersion.parseOrNull(upperText) ?: return Spec.Invalid(BAD_BOUND)
            val order = lower.compareTo(upper)
            if (order > 0 || (order == 0 && (open != "[" || close != "]"))) return Spec.Invalid("interval is empty")
            return Spec.Valid(
                listOf(
                    Constraint(operator = if (open == "[") Operator.AT_LEAST else Operator.ABOVE, bound = lower),
                    Constraint(operator = if (close == "]") Operator.AT_MOST else Operator.BELOW, bound = upper),
                ),
            )
        }

        private fun parseConditions(text: String): Spec {
            val constraints =
                text.split(',').map { part ->
                    val condition = part.trim()
                    if (condition.isEmpty()) return Spec.Invalid("empty condition")
                    val (symbol, operator) =
                        OPERATORS.firstOrNull { condition.startsWith(it.first) } ?: return Spec.Invalid("unknown operator")
                    val bound = PluginVersion.parseOrNull(condition.removePrefix(symbol)) ?: return Spec.Invalid(BAD_BOUND)
                    Constraint(operator = operator, bound = bound)
                }
            return Spec.Valid(constraints)
        }
    }

    private enum class Operator { AT_LEAST, ABOVE, AT_MOST, BELOW, EXACTLY }

    private class Constraint(
        val operator: Operator,
        val bound: PluginVersion,
    ) {
        fun accepts(version: PluginVersion): Boolean {
            val order = version.compareTo(bound)
            return when (operator) {
                Operator.AT_LEAST -> order >= 0
                Operator.ABOVE -> order > 0
                Operator.AT_MOST -> order <= 0
                Operator.BELOW -> order < 0
                Operator.EXACTLY -> order == 0
            }
        }
    }

    private sealed interface Spec {
        class Valid(
            val constraints: List<Constraint>,
        ) : Spec

        class Invalid(
            val reason: String,
        ) : Spec
    }
}
