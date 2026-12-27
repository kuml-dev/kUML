package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A UML generalization set: a named grouping of [UmlGeneralization]s, optionally typed by a power type.
 *
 * The set holds the IDs of its members; the generalizations carry no back reference, so membership is
 * many-to-many (one generalization can belong to several sets). It is a [UmlNamedElement] so that it can be
 * a member of a [UmlPackage] (UML-0056), but it is never drawn as a box and never laid out as a node or an
 * edge of its own: renderers and the layout bridge skip it.
 *
 * Whether the members of a set share one arrowhead is a presentation choice stored in the metadata key
 * `kuml.layout.sharedTarget`; when unset the diagram's `mergeEdges` applies.
 *
 * @property name Name of the set; may be empty.
 * @property visibility Visibility as a package member; never drawn.
 * @property stereotypes Stereotype names; never drawn.
 * @property isCovering `true` for `{complete}`.
 * @property isDisjoint `true` for `{disjoint}`.
 * @property powertypeId [UmlElement.id] of the power type classifier, or `null`.
 * @property generalizationIds IDs of the member generalizations, in order of first mention.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlGeneralizationSet(
    override val id: String,
    override val name: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isCovering: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isDisjoint: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val powertypeId: String? = null,
    val generalizationIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val visibility: Visibility = Visibility.PUBLIC,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlNamedElement
