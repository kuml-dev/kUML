package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys

/**
 * The single source of the generalization set rules, shared by the layout bridge, the renderer and the checks.
 * All functions are total: unknown or wrong member IDs are skipped, nothing throws.
 */
public object GeneralizationSets {
    /** Longest name or power type name that appears in a label. */
    public const val MAX_LABEL_NAME_CHARS: Int = 120

    /** The sets among [elements], including those that are members of packages (UML-0056), in declaration order. */
    public fun setsOf(elements: List<KumlElement>): List<UmlGeneralizationSet> {
        val result = mutableListOf<UmlGeneralizationSet>()

        fun visit(list: List<KumlElement>) {
            for (element in list) {
                when (element) {
                    is UmlGeneralizationSet -> result += element
                    is UmlPackage -> visit(element.members)
                    else -> Unit
                }
            }
        }
        visit(elements)
        return result
    }

    /** All generalizations of [elements] by ID, including those inside packages. */
    public fun generalizationsById(elements: List<KumlElement>): Map<String, UmlGeneralization> {
        val result = linkedMapOf<String, UmlGeneralization>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            when (val element = pending.removeFirst()) {
                is UmlGeneralization -> if (element.id !in result) result[element.id] = element
                is UmlPackage -> pending.addAll(element.members)
                else -> Unit
            }
        }
        return result
    }

    /** Style value of [LayoutMetaKeys.GENERALIZATION_SET_STYLE] that puts the label at every arrow. */
    public const val STYLE_PER_ARROW: String = "perArrow"

    /** Style value of [LayoutMetaKeys.GENERALIZATION_SET_STYLE] that puts the set label at the first arrow only (UML-0036). */
    public const val STYLE_FIRST_ARROW: String = "firstArrow"

    /** `true` when [set] shows its label at every member arrow instead of one cross line. */
    public fun isPerArrow(set: UmlGeneralizationSet): Boolean =
        textOf(metadata = set.metadata, key = LayoutMetaKeys.GENERALIZATION_SET_STYLE) == STYLE_PER_ARROW

    /** `true` when [set] shows its name and constraints at the first member arrow only; own member labels stay (UML-0036). */
    public fun isFirstArrow(set: UmlGeneralizationSet): Boolean =
        textOf(metadata = set.metadata, key = LayoutMetaKeys.GENERALIZATION_SET_STYLE) == STYLE_FIRST_ARROW

    /** `true` when [set] is drawn arrow by arrow (no cross line, no shared head): per arrow or first arrow. */
    public fun drawsPerArrow(set: UmlGeneralizationSet): Boolean = isPerArrow(set) || isFirstArrow(set)

    /**
     * `true` when the members of [set] share one arrowhead; without an own setting [diagramMergeEdges] applies.
     * A set drawn per arrow (or at the first arrow) never shares an arrowhead, whatever else its metadata says.
     */
    public fun effectiveSharedTarget(
        set: UmlGeneralizationSet,
        diagramMergeEdges: Boolean,
    ): Boolean =
        !drawsPerArrow(set) &&
            ((set.metadata[LayoutMetaKeys.SHARED_TARGET] as? KumlMetaValue.Flag)?.value ?: diagramMergeEdges)

    /** The own label of [generalization] (cleaned, `null` when unset or blank). */
    public fun memberLabel(generalization: UmlGeneralization): String? =
        textOf(
            metadata = generalization.metadata,
            key = LayoutMetaKeys.GENERALIZATION_LABEL,
        )?.let { clean(text = it) }?.takeIf { it.isNotEmpty() }

    /**
     * For every member generalization the set that decides its arrowhead, with that set's effective shared
     * setting: the first declared set with a shared arrowhead, otherwise the first declared set.
     */
    public fun decidingSetByGeneralization(
        sets: List<UmlGeneralizationSet>,
        generalizations: Map<String, UmlGeneralization>,
        diagramMergeEdges: Boolean,
    ): Map<String, Pair<UmlGeneralizationSet, Boolean>> {
        val result = linkedMapOf<String, Pair<UmlGeneralizationSet, Boolean>>()
        for (set in sets) {
            val shared = effectiveSharedTarget(set = set, diagramMergeEdges = diagramMergeEdges)
            for (memberId in set.generalizationIds) {
                if (memberId !in generalizations) continue
                val current = result[memberId]
                if (current == null || (shared && !current.second)) result[memberId] = set to shared
            }
        }
        return result
    }

    /**
     * The label of [set]: first line ([constraintLine]) and second line ([nameLine]), as the specification draws
     * it (UML-0035). Empty without content.
     */
    public fun labelLines(
        set: UmlGeneralizationSet,
        powertypeName: String?,
    ): List<String> = listOfNotNull(constraintLine(set = set), nameLine(set = set, powertypeName = powertypeName))

    /**
     * Second label line (below the constraints): `name : Powertype`, `name` or `: Powertype`. An own power type text
     * ([LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT]) replaces the power type name and is joined without
     * spaces (`kind:TreeSpecies`), as the specification draws it.
     */
    public fun nameLine(
        set: UmlGeneralizationSet,
        powertypeName: String?,
    ): String? {
        val name = clean(text = set.name)
        val ownText =
            textOf(
                metadata = set.metadata,
                key = LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT,
            )?.let { clean(text = it) }.orEmpty()
        if (ownText.isNotEmpty()) return "$name:$ownText"
        val type = powertypeName?.let { clean(text = it) }.orEmpty()
        return when {
            name.isNotEmpty() && type.isNotEmpty() -> "$name : $type"
            name.isNotEmpty() -> name
            type.isNotEmpty() -> ": $type"
            else -> null
        }
    }

    /**
     * First label line. Without own constraint text it is `{complete|incomplete, disjoint|overlapping}`, only if
     * one of the two flags is set. An own text ([LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS]) replaces it,
     * is put in braces if it has none, and a blank text suppresses the line.
     */
    public fun constraintLine(set: UmlGeneralizationSet): String? {
        val own = textOf(metadata = set.metadata, key = LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS)
        if (own != null) {
            val trimmed = own.trim()
            val inner = if (trimmed.startsWith("{") && trimmed.endsWith("}")) trimmed.substring(1, trimmed.length - 1) else trimmed
            // Shorten the inner text first, so that the closing brace can never be cut off.
            val cleaned = clean(text = inner, limit = MAX_LABEL_NAME_CHARS - 2)
            return if (cleaned.isEmpty()) null else "{$cleaned}"
        }
        if (!set.isCovering && !set.isDisjoint) return null
        val covering = if (set.isCovering) "complete" else "incomplete"
        val disjoint = if (set.isDisjoint) "disjoint" else "overlapping"
        return "{$covering, $disjoint}"
    }

    private fun textOf(
        metadata: Map<String, KumlMetaValue>,
        key: String,
    ): String? = (metadata[key] as? KumlMetaValue.Text)?.value

    private fun clean(
        text: String,
        limit: Int = MAX_LABEL_NAME_CHARS,
    ): String =
        text
            .take(limit)
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .trim()
}
