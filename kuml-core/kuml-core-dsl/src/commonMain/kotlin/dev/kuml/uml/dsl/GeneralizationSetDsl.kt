package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.ids.UmlIds

/**
 * Body of a [generalizationSet] block: declares member generalizations ([generalization]) or adds
 * existing ones ([include]). Members are deduplicated and keep the order of their first mention.
 */
@KumlDsl
class GeneralizationSetBuilder internal constructor(
    private val host: UmlGeneralizationSetHost,
) {
    internal val memberIds: LinkedHashSet<String> = linkedSetOf()
    internal var firstGeneralId: String? = null

    /** Declares a generalization on the diagram and makes it a member of this set. */
    fun generalization(
        specific: UmlClassifier,
        general: UmlClassifier,
        id: String? = null,
    ): UmlGeneralization = generalization(specificId = specific.id, generalId = general.id, id = id)

    /** Overload with classifier IDs. */
    fun generalization(
        specificId: String,
        generalId: String,
        id: String? = null,
    ): UmlGeneralization {
        val created = host.generalization(specificId = specificId, generalId = generalId, id = id)
        include(generalization = created)
        return created
    }

    /** Adds an existing generalization to this set. */
    fun include(generalization: UmlGeneralization) {
        if (firstGeneralId == null) firstGeneralId = generalization.generalId
        memberIds += generalization.id
    }

    /** Adds an existing generalization to this set by ID; prefer the handle form. */
    fun include(generalizationId: String) {
        memberIds += generalizationId
    }
}

/**
 * Declares a UML generalization set.
 *
 * ```kotlin
 * generalizationSet(name = "category", isCovering = true, isDisjoint = true, powertype = deviceCategory) {
 *     generalization(specific = phone, general = device)
 *     generalization(specific = tablet, general = device)
 * }
 * ```
 *
 * @param name Name of the set; may be empty.
 * @param isCovering `true` for `{complete}`.
 * @param isDisjoint `true` for `{disjoint}`.
 * @param powertype Power type classifier, shown as `name : Powertype`.
 * @param sharedTarget `true`: the members share one arrowhead; `false`: each has its own; `null`: follow
 *   the diagram's `mergeEdges`.
 * @param id Explicit ID; derived from the general classifier and the name when `null`.
 */
fun UmlGeneralizationSetHost.generalizationSet(
    name: String = "",
    isCovering: Boolean = false,
    isDisjoint: Boolean = false,
    powertype: UmlClassifier? = null,
    sharedTarget: Boolean? = null,
    id: String? = null,
    block: GeneralizationSetBuilder.() -> Unit = {},
): UmlGeneralizationSet =
    buildGeneralizationSet(
        host = this,
        name = name,
        isCovering = isCovering,
        isDisjoint = isDisjoint,
        powertypeId = powertype?.id,
        sharedTarget = sharedTarget,
        id = id,
        block = block,
    )

/** Overload with the power type given by ID. */
fun UmlGeneralizationSetHost.generalizationSet(
    name: String = "",
    isCovering: Boolean = false,
    isDisjoint: Boolean = false,
    powertypeId: String?,
    sharedTarget: Boolean? = null,
    id: String? = null,
    block: GeneralizationSetBuilder.() -> Unit = {},
): UmlGeneralizationSet =
    buildGeneralizationSet(
        host = this,
        name = name,
        isCovering = isCovering,
        isDisjoint = isDisjoint,
        powertypeId = powertypeId,
        sharedTarget = sharedTarget,
        id = id,
        block = block,
    )

private fun buildGeneralizationSet(
    host: UmlGeneralizationSetHost,
    name: String,
    isCovering: Boolean,
    isDisjoint: Boolean,
    powertypeId: String?,
    sharedTarget: Boolean?,
    id: String?,
    block: GeneralizationSetBuilder.() -> Unit,
): UmlGeneralizationSet {
    val body = GeneralizationSetBuilder(host = host).apply(block)
    val setId =
        id
            ?: UmlIds.disambiguate(
                candidate =
                    UmlIds.generalizationSet(
                        generalId = body.firstGeneralId,
                        discriminator = name.ifBlank { "${host.generalizationSetCount + 1}" },
                    ),
                taken = host.takenIds,
            )
    val set =
        UmlGeneralizationSet(
            id = setId,
            name = name,
            isCovering = isCovering,
            isDisjoint = isDisjoint,
            powertypeId = powertypeId,
            generalizationIds = body.memberIds.toList(),
            metadata =
                sharedTarget?.let { mapOf(LayoutMetaKeys.SHARED_TARGET to KumlMetaValue.Flag(it)) } ?: emptyMap(),
        )
    host.addGeneralizationSet(set = set)
    return set
}
