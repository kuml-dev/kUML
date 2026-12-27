package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlPackage

/** `KUML-UML-W003` to `W007`: generalization sets the renderer cannot draw as meant; `KUML-UML-E007`: powertype inside its own hierarchy. */
public object GeneralizationSetChecks {
    private const val MAX_NAME_CHARS = 80

    public fun check(
        elements: List<KumlElement>,
        diagramMergeEdges: Boolean,
    ): List<UmlReferenceFinding> {
        val sets = GeneralizationSets.setsOf(elements)
        if (sets.isEmpty()) return emptyList()
        val generalizations = GeneralizationSets.generalizationsById(elements)
        val allIds = UmlReferenceChecks.elementIds(elements)
        val classifiers = classifierIds(elements)

        val unknown = mutableListOf<UmlReferenceFinding>()
        val mixed = mutableListOf<UmlReferenceFinding>()
        val powertype = mutableListOf<UmlReferenceFinding>()
        val empty = mutableListOf<UmlReferenceFinding>()
        val powertypeInHierarchy = mutableListOf<UmlReferenceFinding>()
        val allGeneralizations = generalizations.values.toList()
        for (set in sets) {
            val label = label(set)
            if (set.generalizationIds.isEmpty()) {
                empty +=
                    finding(code = UmlFindingCodes.GSET_EMPTY, subjectId = set.id, message = "Generalization set '$label' has no members.")
            }
            for (memberId in set.generalizationIds) {
                if (memberId in generalizations) continue
                val suffix = if (memberId in allIds) " (not a generalization)" else ""
                unknown +=
                    finding(
                        code = UmlFindingCodes.GSET_UNKNOWN_MEMBER,
                        subjectId = set.id,
                        message =
                            "Generalization set '$label' references unknown generalization '${safe(memberId)}'$suffix.",
                    )
            }
            val generals = set.generalizationIds.mapNotNull { generalizations[it]?.generalId }.distinct()
            if (generals.size > 1) {
                mixed +=
                    finding(
                        code = UmlFindingCodes.GSET_MIXED_GENERAL,
                        subjectId = set.id,
                        message =
                            "Generalization set '$label' has members with different general classifiers: " +
                                "'${safe(generals[0])}' and '${safe(generals[1])}'.",
                    )
            }
            val type = set.powertypeId
            if (type != null && type in classifiers) {
                val hierarchy = hierarchyOf(set = set, generalizations = generalizations, allGeneralizations = allGeneralizations)
                if (type in hierarchy) {
                    powertypeInHierarchy +=
                        UmlReferenceFinding(
                            code = UmlFindingCodes.GSET_POWERTYPE_IN_HIERARCHY,
                            subjectId = set.id,
                            message =
                                "Generalization set '$label' has powertype '${safe(type)}', which is a member of its own hierarchy.",
                            isError = true,
                        )
                }
            }
            if (type != null && type !in classifiers) {
                powertype +=
                    finding(
                        code = UmlFindingCodes.GSET_UNKNOWN_POWERTYPE,
                        subjectId = set.id,
                        message =
                            "Generalization set '$label' has powertype '${safe(type)}', which is not a classifier of this diagram.",
                    )
            }
        }

        // Generalizations that are in several sets with a shared arrowhead; the first declared one draws it.
        val sharedSets = mutableMapOf<String, MutableList<UmlGeneralizationSet>>()
        for (set in sets) {
            if (!GeneralizationSets.effectiveSharedTarget(set = set, diagramMergeEdges = diagramMergeEdges)) continue
            for (memberId in set.generalizationIds.distinct()) {
                if (memberId in generalizations) sharedSets.getOrPut(memberId) { mutableListOf() } += set
            }
        }
        val conflicts =
            sharedSets.filterValues { it.size > 1 }.map { (memberId, owners) ->
                val names = owners.take(2).joinToString(", ") { "'${label(it)}'" }
                finding(
                    code = UmlFindingCodes.GSET_SHARED_CONFLICT,
                    subjectId = memberId,
                    message =
                        "Generalization '${safe(memberId)}' is in several generalization sets with a shared arrowhead " +
                            "($names); the first declared set '${label(owners[0])}' draws it.",
                )
            }

        return UmlReferenceChecks.capped(findings = unknown, code = UmlFindingCodes.GSET_UNKNOWN_MEMBER) +
            UmlReferenceChecks.capped(findings = mixed, code = UmlFindingCodes.GSET_MIXED_GENERAL) +
            UmlReferenceChecks.capped(findings = powertype, code = UmlFindingCodes.GSET_UNKNOWN_POWERTYPE) +
            UmlReferenceChecks.capped(findings = powertypeInHierarchy, code = UmlFindingCodes.GSET_POWERTYPE_IN_HIERARCHY) +
            UmlReferenceChecks.capped(findings = empty, code = UmlFindingCodes.GSET_EMPTY) +
            UmlReferenceChecks.capped(findings = conflicts, code = UmlFindingCodes.GSET_SHARED_CONFLICT)
    }

    /** The members' general and specific classifiers plus all their transitive ancestors; cycle-safe. */
    private fun hierarchyOf(
        set: UmlGeneralizationSet,
        generalizations: Map<String, UmlGeneralization>,
        allGeneralizations: List<UmlGeneralization>,
    ): Set<String> {
        val parentsOf = allGeneralizations.groupBy({ it.specificId }, { it.generalId })
        val members = set.generalizationIds.mapNotNull { generalizations[it] }
        val visited = mutableSetOf<String>()
        val pending = ArrayDeque<String>()
        members.forEach {
            pending += it.generalId
            pending += it.specificId
        }
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            parentsOf[id]?.let { pending.addAll(it) }
        }
        return visited
    }

    private fun finding(
        code: String,
        subjectId: String,
        message: String,
    ) = UmlReferenceFinding(code = code, subjectId = subjectId, message = message)

    private fun label(set: UmlGeneralizationSet): String = safe(set.name.ifBlank { set.id })

    /** Cuts and strips control characters, so that a name cannot forge terminal or log lines. */
    private fun safe(text: String): String =
        text
            .take(MAX_NAME_CHARS)
            .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
            .joinToString("")

    private fun classifierIds(elements: List<KumlElement>): Set<String> {
        val ids = mutableSetOf<String>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            if (element is UmlClassifier) ids += element.id
            if (element is UmlPackage) pending.addAll(element.members)
        }
        return ids
    }
}
