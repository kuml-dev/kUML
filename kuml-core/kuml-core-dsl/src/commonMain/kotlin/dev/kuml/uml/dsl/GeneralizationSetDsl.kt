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
public class GeneralizationSetBuilder internal constructor(
    private val host: UmlGeneralizationSetHost,
) {
    internal val memberIds: LinkedHashSet<String> = linkedSetOf()
    internal var firstGeneralId: String? = null

    /** Declares a generalization on the diagram and makes it a member of this set. */
    public fun generalization(
        specific: UmlClassifier,
        general: UmlClassifier,
        id: String? = null,
        label: String? = null,
        isSubstitutable: Boolean = true,
    ): UmlGeneralization =
        generalization(specificId = specific.id, generalId = general.id, id = id, label = label, isSubstitutable = isSubstitutable)

    /** Overload with classifier IDs. */
    public fun generalization(
        specificId: String,
        generalId: String,
        id: String? = null,
        label: String? = null,
        isSubstitutable: Boolean = true,
    ): UmlGeneralization {
        val created =
            host.generalization(specificId = specificId, generalId = generalId, id = id, label = label, isSubstitutable = isSubstitutable)
        include(generalization = created)
        return created
    }

    /** Adds an existing generalization to this set. */
    public fun include(generalization: UmlGeneralization) {
        if (firstGeneralId == null) firstGeneralId = generalization.generalId
        memberIds += generalization.id
    }

    /** Adds an existing generalization to this set by ID; prefer the handle form. */
    public fun include(generalizationId: String) {
        memberIds += generalizationId
    }
}

/** How a generalization set is drawn (UML-0030). */
public enum class GeneralizationSetStyle {
    /** One dashed line across the member arrows with the label at its end (the default). */
    CROSS_LINE,

    /** No cross line: the set name sits at every member arrow, the constraints at the first one. */
    PER_ARROW,

    /** No cross line: the set name and constraints sit at the first arrow only; own member labels stay (UML-0036). */
    FIRST_ARROW,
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
 * @param style [GeneralizationSetStyle.CROSS_LINE] (cross line, always separate arrowheads) or
 *   [GeneralizationSetStyle.PER_ARROW] (label at every arrow) or [GeneralizationSetStyle.FIRST_ARROW] (name and
 *   constraints at the first arrow only); `null` keeps the default. Combining any but the default
 *   with `sharedTarget = true` is rejected.
 * @param constraints Free constraint text for the second label line, e.g. `"incomplete"`; put in braces when it
 *   has none. An empty text hides the line. It does not change [isCovering] or [isDisjoint].
 * @param powertypeText Text after the colon of the first label line instead of the power type name
 *   (`kind:TreeSpecies`).
 * @param id Explicit ID; derived from the general classifier and the name when `null`.
 */
public fun UmlGeneralizationSetHost.generalizationSet(
    name: String = "",
    isCovering: Boolean = false,
    isDisjoint: Boolean = false,
    powertype: UmlClassifier? = null,
    sharedTarget: Boolean? = null,
    style: GeneralizationSetStyle? = null,
    constraints: String? = null,
    powertypeText: String? = null,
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
        style = style,
        constraints = constraints,
        powertypeText = powertypeText,
        id = id,
        block = block,
    )

/** Overload with the power type given by ID. */
public fun UmlGeneralizationSetHost.generalizationSet(
    name: String = "",
    isCovering: Boolean = false,
    isDisjoint: Boolean = false,
    powertypeId: String?,
    sharedTarget: Boolean? = null,
    style: GeneralizationSetStyle? = null,
    constraints: String? = null,
    powertypeText: String? = null,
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
        style = style,
        constraints = constraints,
        powertypeText = powertypeText,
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
    style: GeneralizationSetStyle?,
    constraints: String?,
    powertypeText: String?,
    id: String?,
    block: GeneralizationSetBuilder.() -> Unit,
): UmlGeneralizationSet {
    require(style == null || sharedTarget != true) {
        val reason =
            if (style == GeneralizationSetStyle.PER_ARROW || style == GeneralizationSetStyle.FIRST_ARROW) {
                "needs separate arrowheads"
            } else {
                "draws a cross line and needs separate arrowheads"
            }
        "generalizationSet '$name': style = $style $reason; remove sharedTarget = true"
    }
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
                buildMap {
                    // CROSS_LINE implies separate arrowheads, so it is spelled out instead of following mergeEdges.
                    val shared = if (style == GeneralizationSetStyle.CROSS_LINE) false else sharedTarget
                    if (shared != null && style != GeneralizationSetStyle.PER_ARROW && style != GeneralizationSetStyle.FIRST_ARROW) {
                        put(LayoutMetaKeys.SHARED_TARGET, KumlMetaValue.Flag(shared))
                    }
                    style?.let { put(LayoutMetaKeys.GENERALIZATION_SET_STYLE, KumlMetaValue.Text(styleText(it))) }
                    constraints?.let { put(LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS, KumlMetaValue.Text(it)) }
                    powertypeText?.let { put(LayoutMetaKeys.GENERALIZATION_SET_POWERTYPE_TEXT, KumlMetaValue.Text(it)) }
                },
        )
    host.addGeneralizationSet(set = set)
    return set
}

private fun styleText(style: GeneralizationSetStyle): String =
    when (style) {
        GeneralizationSetStyle.CROSS_LINE -> "crossLine"
        GeneralizationSetStyle.PER_ARROW -> "perArrow"
        GeneralizationSetStyle.FIRST_ARROW -> "firstArrow"
    }
