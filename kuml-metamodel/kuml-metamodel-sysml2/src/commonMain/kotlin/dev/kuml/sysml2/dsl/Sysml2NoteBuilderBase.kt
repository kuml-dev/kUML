package dev.kuml.sysml2.dsl

import dev.kuml.core.model.layout.LayoutSpecBuilder
import dev.kuml.core.model.layout.LayoutSpecCollector
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePin
import dev.kuml.core.model.note.NotePlacement
import dev.kuml.sysml2.Sysml2Comment
import dev.kuml.sysml2.Sysml2Element
import dev.kuml.sysml2.Sysml2LayoutSpec

/**
 * Shared note verbs for every SysML 2 diagram builder. A comment created inside
 * a diagram block is stored in the model and listed in that diagram's
 * `noteIds`.
 */
@Sysml2Dsl
public abstract class Sysml2NoteBuilderBase internal constructor(
    private val modelBuilder: Sysml2ModelBuilder,
) {
    private val noteIds = mutableListOf<String>()

    /** Adds a comment anchored to the elements with the given ids (none = free-standing). */
    public fun comment(
        text: String,
        vararg anchors: String,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): Sysml2Comment {
        val c = modelBuilder.addComment(text = text, anchorIds = anchors.toList(), id = id, kind = kind, placement = placement, pin = pin)
        noteIds += c.id
        return c
    }

    /** Adds a comment anchored to the given elements (typed handle overload). */
    public fun comment(
        text: String,
        firstAnchor: Sysml2Element,
        vararg moreAnchors: Sysml2Element,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): Sysml2Comment =
        comment(
            text = text,
            *(listOf(firstAnchor) + moreAnchors)
                .map {
                    it.id
                }.toTypedArray(),
            id = id,
            kind = kind,
            placement = placement,
            pin = pin,
        )

    /** Alias of [comment]. */
    public fun note(
        text: String,
        vararg anchors: String,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): Sysml2Comment = comment(text = text, *anchors, id = id, kind = kind, placement = placement, pin = pin)

    /** Alias of [comment]. */
    public fun note(
        text: String,
        firstAnchor: Sysml2Element,
        vararg moreAnchors: Sysml2Element,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): Sysml2Comment = comment(text = text, firstAnchor = firstAnchor, *moreAnchors, id = id, kind = kind, placement = placement, pin = pin)

    /** Lists a model-level comment in this diagram. */
    public fun include(comment: Sysml2Comment) {
        noteIds += comment.id
    }

    /** Lists a comment by id in this diagram (forward refs). */
    public fun includeCommentById(id: String) {
        noteIds += id
    }

    private val layoutCollector = LayoutSpecCollector()

    /**
     * Layout steering hints for this diagram:
     *
     * ```
     * layout {
     *     direction = Right
     *     wrapColumns = 4
     *     sameLayer(a, b)          // elements or id strings
     *     first(start)
     *     last(end)
     *     maxWidth = 1800
     *     aspectRatio = 1.6
     * }
     * ```
     * Several `layout` blocks merge. Hard bounds are checked by `Sysml2LayoutHintChecker`.
     */
    public fun layout(block: Sysml2LayoutBuilder.() -> Unit) {
        layoutCollector.add(Sysml2LayoutBuilder().apply(block).build())
    }

    internal fun layoutSpec(): Sysml2LayoutSpec? = layoutCollector.result()

    internal fun noteIds(): List<String> = noteIds.distinct()
}

/** Receiver of a SysML 2 diagram's `layout { }` block. Element overloads on top of the shared id-string ones. */
@Sysml2Dsl
public class Sysml2LayoutBuilder internal constructor() : LayoutSpecBuilder() {
    /** Places the given elements in the same layer. */
    public fun sameLayer(vararg elements: Sysml2Element) {
        addSameLayer(elements.map { it.id })
    }

    /**
     * Requirement diagrams (wave 2E-a): places the given requirement groups in the same grid row.
     */
    public fun sameLayer(vararg groups: dev.kuml.sysml2.RequirementGroup) {
        addSameLayer(groups.map { it.id })
    }

    /**
     * Requirement diagrams only (wave 2E-a): draw a «subject» edge for every requirement with a `subjectRef`.
     * Default `false`: the subject is shown as a `subject: <Name>` line in the card.
     */
    public var showSubjectEdges: Boolean?
        get() = showSubjectEdgesValue
        set(value) {
            showSubjectEdgesValue = value
        }

    /**
     * Use-case diagrams only (wave 2E-b): side of the subject frame the actors stand on.
     * `Auto` (default): up to two actors on the left, more are split left / right.
     */
    public var actorSide: dev.kuml.core.model.layout.ActorSide?
        get() = actorSideValue
        set(value) {
            actorSideValue = value
        }

    /** Id variant of [sameLayer]. */
    public fun sameLayerById(vararg ids: String) {
        addSameLayer(ids.toList())
    }

    /** Pins the given elements to the first layer. */
    public fun first(vararg elements: Sysml2Element) {
        addFirst(elements.map { it.id })
    }

    /** Requirement diagrams: pins the given top-level groups to the first grid cells. */
    public fun first(vararg groups: dev.kuml.sysml2.RequirementGroup) {
        addFirst(groups.map { it.id })
    }

    public fun firstById(vararg ids: String) {
        addFirst(ids.toList())
    }

    /** Pins the given elements to the last layer. */
    public fun last(vararg elements: Sysml2Element) {
        addLast(elements.map { it.id })
    }

    /** Requirement diagrams: pins the given top-level groups to the last grid cells. */
    public fun last(vararg groups: dev.kuml.sysml2.RequirementGroup) {
        addLast(groups.map { it.id })
    }

    public fun lastById(vararg ids: String) {
        addLast(ids.toList())
    }
}
