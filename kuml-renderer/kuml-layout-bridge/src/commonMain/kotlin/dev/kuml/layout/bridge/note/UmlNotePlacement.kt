package dev.kuml.layout.bridge.note

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.note.isHint
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Rect
import dev.kuml.uml.Stereotypable
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.labelLines

/**
 * Note placement for UML diagrams (Nacharbeit 99). UML notes are ordinary ELK nodes joined to their anchors by
 * comment-link edges, so ELK decides where they sit. A note that carries a side hint (ABOVE/BELOW/LEFT/RIGHT) is
 * instead taken out of the ELK result and placed by [NotePlacer] against the finished layout, exactly like the C4 and
 * SysML 2 notes; a hint that no free position on the requested side can satisfy falls back to the default rules and
 * is reported as `KUML-NOTE-W004`.
 *
 * Sequence diagrams are skipped here: their notes are placed by [SeqNotePlacer], which evaluates the hint itself
 * (Nacharbeit 102).
 *
 * Since Nacharbeit 120 a hinted note also avoids the centre label of every edge (the real rectangle since Nacharbeit 131, an estimate only for edges the caller did not plan): stereotype header and
 * name. Since Nacharbeit 124 the multiplicity and role labels at the edge ends are obstacles too, when the caller passes
 * [place]'s `endLabelRects` (the SVG renderer does). Notes without a hint still ignore labels.
 *
 * Notes without a hint (and NEAR hints), notes without a resolvable anchor and every layout without a hinted note stay
 * byte-identical: [place] returns the layout it was given.
 */
public object UmlNotePlacement {
    /**
     * Places the hinted notes of [diagram] in [layout]; returns [layout] unchanged when there is nothing to do.
     *
     * [centreLabelRects] (Nacharbeit 131) gives the real centre-label rectangle per edge id, computed on the layout
     * without the hinted notes. Three states per edge id: key present with a rect = the drawn centre label, used as
     * obstacle instead of the estimate; key present with `null` = planned edge without centre label, no obstacle;
     * key absent = edge not planned (e.g. UML component diagrams), the old estimate applies.
     */
    public fun place(
        diagram: KumlDiagram,
        layout: LayoutResult,
        config: NotePlacementConfig = NotePlacementConfig(),
        endLabelRects: (LayoutResult) -> Map<String, List<Rect>> = { emptyMap() },
        centreLabelRects: (LayoutResult) -> Map<String, Rect?> = { emptyMap() },
    ): NotePlacementResult {
        val none = NotePlacementResult(layout = layout, unresolved = emptyList(), truncated = emptyList())
        if (diagram.type == DiagramType.SEQUENCE) return none
        val comments = diagram.elements.filterIsInstance<UmlComment>().filter { it.placement.isHint() || it.pin != null }
        if (comments.isEmpty()) return none
        val links = diagram.elements.filterIsInstance<UmlCommentLink>()

        val hinted = comments.filter { it.id in layoutNodeIds(layout) }.map { it.id }.toSet()
        if (hinted.isEmpty()) return none
        val linkIdsOfHinted = links.filter { it.commentId in hinted }.map { it.id }.toSet()

        // The layout without the hinted notes and their anchor lines: what the placer measures against.
        val stripped =
            layout.copy(
                nodes = layout.nodes.filterKeys { it.value !in hinted },
                edges = layout.edges.filterKeys { it.value !in linkIdsOfHinted },
            )
        val resolver = AnchorGeometryResolver(layout = stripped)
        val inputs =
            comments
                .filter { it.id in hinted }
                .mapNotNull { c ->
                    val anchors =
                        links
                            .filter { it.commentId == c.id && resolver.canResolve(it.annotatedElementId) }
                            .map { NoteAnchorRef(linkId = it.id, targetId = it.annotatedElementId) }
                    if (anchors.isEmpty()) {
                        c.pin?.let { reportUndrawablePin(noteId = c.id, side = it.side) }
                        null
                    } else {
                        NotePlacementInput(
                            noteId = c.id,
                            body = c.body,
                            kind = c.kind,
                            placement = c.placement,
                            anchors = anchors,
                            pin = c.pin,
                        )
                    }
                }
        if (inputs.isEmpty()) return none

        // Only the notes the placer takes over leave the ELK result; every other note stays where ELK put it.
        val taken = inputs.map { it.noteId }.toSet()
        val takenLinks = links.filter { it.commentId in taken }.map { it.id }.toSet()
        val base =
            layout.copy(
                nodes = layout.nodes.filterKeys { it.value !in taken },
                edges = layout.edges.filterKeys { it.value !in takenLinks },
            )
        // Nacharbeit 120: the centre label (stereotype header, name) of an edge is an obstacle for the hinted notes.
        val labelLines = centreLabelLines(diagram)
        // Nacharbeit 124: multiplicity and role labels at the edge ends, planned on the same [base] the placer measures
        // against (hinted notes taken over by the placer are absent; ELK-placed notes and their links are still there).
        val endLabels = endLabelRects(base)
        // Nacharbeit 131: the real centre label where the caller planned one; the estimate only for unplanned edges.
        val centre = centreLabelRects(base)
        val placedCentre: Map<String, Rect> = centre.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
        val obstacles =
            Sysml2NotePlacement.obstaclesOf(
                layout = base,
                edgeLabels = { id -> if (id in centre) emptyList() else labelLines[id].orEmpty() },
                placedLabels = placedCentre,
                endLabels = endLabels,
            )
        val placed =
            NotePlacer.place(
                layout = base,
                notes = inputs,
                resolver = AnchorGeometryResolver(layout = base),
                obstacles = obstacles,
                config = config,
            )
        NotePlacementMissCollector.report(placed.findings)
        return placed
    }

    /**
     * The lines of the centre label of every UML edge element by element id, in drawn order: the stereotype header
     * `«a, b»` (if any), then the name (if any). Mirrors the label plan of the SVG renderer (which this module cannot
     * call); the sizes derived from it are estimates, as for the notes. Multiplicity and role labels are covered by `endLabelRects` of [place], not here.
     */
    internal fun centreLabelLines(diagram: KumlDiagram): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        for (el in diagram.elements) {
            val lines: List<String> =
                when (el) {
                    is UmlAssociation -> listOfNotNull(header(el), el.name)
                    is UmlAssociationClass -> listOfNotNull(header(el), el.name)
                    is UmlDependency -> listOfNotNull(header(el), el.name)
                    is UmlConnector -> listOfNotNull(header(el), el.name)
                    is UmlCommunicationPath -> listOfNotNull(header(el), el.name)
                    is UmlGeneralization -> listOfNotNull(header(el))
                    is UmlInterfaceRealization -> listOfNotNull(header(el))
                    is dev.kuml.uml.UmlRealization -> listOfNotNull(header(el))
                    is UmlInclude -> listOf("«include»")
                    is UmlExtend -> listOf("«extend»")
                    is dev.kuml.uml.UmlTemplateBinding -> el.labelLines()
                    is dev.kuml.uml.UmlSubstitution -> listOfNotNull(header(el), "«substitute»")
                    is dev.kuml.uml.UmlManifestation -> listOfNotNull(header(el), "«manifest»", el.name)
                    is dev.kuml.uml.UmlDeploymentSpecLink -> listOfNotNull(header(el), dev.kuml.uml.UmlDeploymentSpecification.KEYWORD)
                    else -> emptyList()
                }.filter { it.isNotBlank() }
            if (lines.isNotEmpty()) out[el.id] = lines
        }
        return out
    }

    private fun header(el: Stereotypable): String? {
        val plain =
            when (el) {
                is UmlNamedElement -> el.stereotypes
                is UmlAssociation -> el.stereotypes
                else -> emptyList()
            }
        val names = (el.appliedStereotypes.map { it.stereotypeName } + plain.filter { it.isNotBlank() }).distinct()
        return if (names.isEmpty()) null else "«" + names.joinToString(", ") + "»"
    }

    private fun layoutNodeIds(layout: LayoutResult): Set<String> =
        layout.nodes.keys
            .map { it.value }
            .toSet()
}
