package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys

/**
 * The single source of the generalization set rules, shared by the layout bridge, the renderer and the checks.
 * All functions are total: unknown or wrong member IDs are skipped, nothing throws.
 */
object GeneralizationSets {
    /** Longest name or power type name that appears in a label. */
    const val MAX_LABEL_NAME_CHARS: Int = 120

    /** The sets among [elements] (top level only), in declaration order. */
    fun setsOf(elements: List<KumlElement>): List<UmlGeneralizationSet> = elements.filterIsInstance<UmlGeneralizationSet>()

    /** All generalizations of [elements] by ID, including those inside packages. */
    fun generalizationsById(elements: List<KumlElement>): Map<String, UmlGeneralization> {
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

    /** `true` when the members of [set] share one arrowhead; without an own setting [diagramMergeEdges] applies. */
    fun effectiveSharedTarget(
        set: UmlGeneralizationSet,
        diagramMergeEdges: Boolean,
    ): Boolean = (set.metadata[LayoutMetaKeys.SHARED_TARGET] as? KumlMetaValue.Flag)?.value ?: diagramMergeEdges

    /**
     * For every member generalization the set that decides its arrowhead, with that set's effective shared
     * setting: the first declared set with a shared arrowhead, otherwise the first declared set.
     */
    fun decidingSetByGeneralization(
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
     * The label of [set]: first line `name : Powertype`, `name` or `: Powertype`; second line the constraints
     * `{complete|incomplete, disjoint|overlapping}`, only if one of the two flags is set. Empty without content.
     */
    fun labelLines(
        set: UmlGeneralizationSet,
        powertypeName: String?,
    ): List<String> {
        val name = clean(set.name)
        val type = powertypeName?.let(::clean).orEmpty()
        val first =
            when {
                name.isNotEmpty() && type.isNotEmpty() -> "$name : $type"
                name.isNotEmpty() -> name
                type.isNotEmpty() -> ": $type"
                else -> null
            }
        val second =
            if (set.isCovering || set.isDisjoint) {
                val covering = if (set.isCovering) "complete" else "incomplete"
                val disjoint = if (set.isDisjoint) "disjoint" else "overlapping"
                "{$covering, $disjoint}"
            } else {
                null
            }
        return listOfNotNull(first, second)
    }

    private fun clean(text: String): String =
        text
            .take(MAX_LABEL_NAME_CHARS)
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .trim()
}
