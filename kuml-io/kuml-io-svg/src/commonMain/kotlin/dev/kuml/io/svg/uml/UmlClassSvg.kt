package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.io.svg.xmlEscapeContent
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.UmlCollaborationUseGeometry
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.Stereotypable
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInheritedOperation
import dev.kuml.uml.UmlInheritedProperty
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.hasRowParts
import dev.kuml.uml.inheritedLine

/**
 * Rendert eine klassen-förmige Box (drei-Sektions-Rechteck) für [UmlClass]
 * und [UmlAssociationClass] — beide teilen sich exakt dieselbe visuelle
 * Darstellung:
 * - Header: `«appliedStereotypes»` (wenn vorhanden) + Name (fett, kursiv wenn
 *   `isAbstract` gemäß UML 2.5 — keine erfundene `«abstract»`-Stereotyp-Zeile)
 * - Optional: Tagged-Value-Compartment (wenn `theme.stereotypes.showTaggedValues = true`)
 * - Mitte: Attribute
 * - Unten: Operationen
 *
 * [renderUmlClass] (beide Overloads) delegiert hierher, statt die Zeichen-
 * logik zu duplizieren — die beiden Elementtypen unterscheiden sich nur in
 * ihrer zusätzlichen Relationship-Natur (siehe [UmlAssociationClass]-KDoc),
 * nicht in ihrem Box-Erscheinungsbild.
 */
private fun renderClassBox(
    id: String,
    name: String,
    isAbstract: Boolean,
    stereotypable: Stereotypable,
    attributes: List<UmlProperty>,
    operations: List<UmlOperation>,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    showVisibility: Boolean,
    inheritedAttributes: List<UmlInheritedProperty> = emptyList(),
    inheritedOperations: List<UmlInheritedOperation> = emptyList(),
    parts: List<UmlPart> = emptyList(),
    internalConnectors: List<UmlConnector> = emptyList(),
    templateParameters: List<UmlTemplateParameter> = emptyList(),
    partsInRow: Boolean = false,
    collaborationUseBand: List<UmlCollaborationUseGeometry.Item> = emptyList(),
    operationDetails: OperationDetails = NO_OPERATION_DETAILS,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val bo = theme.borders

    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-class"))

        var cy = 18f
        var columnPartRects: Map<String, Rect> = emptyMap()

        // UML-0003: a template class gets a taller header so that the parameter box stays above the first divider.
        var templateExtra = 0f
        if (templateParameters.isNotEmpty()) {
            val stereoAdvance =
                if (StereotypeHelper.headerLabel(element = stereotypable, theme = theme.stereotypes) == null) {
                    0f
                } else {
                    theme.stereotypes.headerFontSize + 4f
                }
            val naturalHeader = cy + stereoAdvance + 6f
            val boxHeight = UmlTemplateGeometry.boxSize(templateParameters).height
            templateExtra = maxOf(0f, UmlTemplateGeometry.requiredHeaderHeight(boxHeight) - naturalHeader)
            cy += templateExtra / 2f
        }

        // Applied stereotypes header (V1.1)
        val stereoAdv = StereotypeHelper.renderHeader(element = stereotypable, theme = theme, builder = this, cx = w / 2f, cy = cy)
        if (stereoAdv > 0f) {
            cy += stereoAdv
        }

        // Type name (bold, centered). Abstract classes get the italics-via-style hint (UML 2.5),
        // independent of whether a real stereotype header was rendered above it.
        val nameClass = if (isAbstract) "kuml-title kuml-title-abstract" else "kuml-title"
        val nameAttrs =
            buildMap<String, String> {
                put("class", nameClass)
                put("x", fmt(w / 2f))
                put("y", fmt(cy))
                put("text-anchor", "middle")
                if (isAbstract) put("font-style", "italic")
            }
        tag(name = "text", attrs = nameAttrs) { text(name) }
        cy += 6f + templateExtra / 2f

        // Tagged-value compartment (V1.1, opt-in)
        val tvAdv = StereotypeHelper.renderTaggedValues(element = stereotypable, theme = theme, builder = this, w = w, cy = cy)
        cy += tvAdv

        val hasAttributes = attributes.isNotEmpty() || inheritedAttributes.isNotEmpty()
        val hasOperations = operations.isNotEmpty() || inheritedOperations.isNotEmpty()
        if (hasAttributes || hasOperations) {
            tag(
                name = "line",
                attrs =
                    mapOf(
                        "x1" to "0",
                        "y1" to fmt(cy),
                        "x2" to fmt(w),
                        "y2" to fmt(cy),
                        "class" to "kuml-divider",
                    ),
            )
            cy += 14f
        }

        for (attr in attributes) {
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = attr, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
            ) {
                rawXml(
                    stereoPrefix +
                        staticUnderline(
                            escapedContent = xmlEscapeContent(attr.format(showVisibility = showVisibility)),
                            isStatic = attr.isStatic,
                        ),
                )
            }
            cy += 13f
        }

        // UML-0016: inherited attributes follow the own ones, each with a leading `^`.
        for (inheritedAttribute in inheritedAttributes) {
            val attr = inheritedAttribute.property
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = attr, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
            ) {
                rawXml(
                    stereoPrefix +
                        staticUnderline(
                            escapedContent = xmlEscapeContent(inheritedLine(attr.format(showVisibility = showVisibility))),
                            isStatic = attr.isStatic,
                        ),
                )
            }
            cy += 13f
        }

        if (hasAttributes && hasOperations) {
            tag(
                name = "line",
                attrs =
                    mapOf(
                        "x1" to "0",
                        "y1" to fmt(cy),
                        "x2" to fmt(w),
                        "y2" to fmt(cy),
                        "class" to "kuml-divider",
                    ),
            )
            cy += 14f
        }

        for (op in operations) {
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = op, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
            ) {
                rawXml(
                    stereoPrefix +
                        staticUnderline(
                            escapedContent = xmlEscapeContent(op.format(theme = theme, showVisibility = showVisibility)),
                            isStatic = op.isStatic,
                        ),
                )
            }
            cy += 13f
            cy = operationDetailLines(op = op, lines = operationDetails(op), x = bo.thinPx + 4f, cy = cy)
        }

        // UML-0016: inherited operations follow the own ones, each with a leading `^`.
        for (inheritedOperation in inheritedOperations) {
            val op = inheritedOperation.operation
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = op, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
            ) {
                rawXml(
                    stereoPrefix +
                        staticUnderline(
                            escapedContent = xmlEscapeContent(inheritedLine(op.format(theme = theme, showVisibility = showVisibility))),
                            isStatic = op.isStatic,
                        ),
                )
            }
            cy += 13f
        }

        // Parts compartment (UML-0009)
        if (parts.isNotEmpty()) {
            tag(
                name = "line",
                attrs = mapOf("x1" to "0", "y1" to fmt(cy), "x2" to fmt(w), "y2" to fmt(cy), "class" to "kuml-divider"),
            )
            if (partsInRow) {
                // UML-0034
                val rects = partRowRects(parts = parts, connectors = internalConnectors, width = w, top = cy + PART_TOP_GAP)
                drawParts(parts = parts, rects = rects)
                drawPartRowConnectors(parts = parts, connectors = internalConnectors, rects = rects)
            } else {
                val rects = partRects(parts = parts, width = w, top = cy + PART_TOP_GAP)
                columnPartRects = rects
                drawParts(parts = parts, rects = rects)
                drawPartConnectors(connectors = internalConnectors, rects = rects, classWidth = w)
            }
        }

        // Collaboration uses (UML-0045): a band at the bottom edge, below the parts.
        renderCollaborationUseBand(items = collaborationUseBand, w = w, h = h, partRects = columnPartRects)

        // Template parameter box (UML-0003), last so that it lies on top of the class box.
        if (templateParameters.isNotEmpty()) drawTemplateBox(params = templateParameters, classWidth = w)
    }
}

internal fun renderUmlClass(
    element: UmlClass,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    showVisibility: Boolean = true,
    internalConnectors: List<UmlConnector> = emptyList(),
    collaborations: Map<String, UmlCollaboration> = emptyMap(),
    inherited: UmlInheritedMembers? = null,
    operationDetails: OperationDetails = NO_OPERATION_DETAILS,
) = renderClassBox(
    id = element.id,
    name = element.name,
    isAbstract = element.isAbstract,
    stereotypable = element,
    attributes = element.attributes,
    operations = element.operations,
    layout = layout,
    theme = theme,
    builder = builder,
    showVisibility = showVisibility,
    inheritedAttributes = inherited?.attributesOf(element.id).orEmpty(),
    inheritedOperations = inherited?.operationsOf(element.id).orEmpty(),
    operationDetails = operationDetails,
    parts = element.parts,
    internalConnectors = internalConnectors,
    templateParameters = element.templateParameters,
    partsInRow = element.hasRowParts(),
    collaborationUseBand = collaborationUseItems(owner = element, collaborations = collaborations),
)

/**
 * Renders a [UmlAssociationClass] as the exact same box shape as [UmlClass]
 * (see [renderClassBox] KDoc). The association line and the dashed tether to
 * this box are drawn separately — see `renderUmlAssociation` (edge overload)
 * and `renderUmlAssociationClassTether` in `UmlEdgesSvg.kt`.
 */
internal fun renderUmlClass(
    element: UmlAssociationClass,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    showVisibility: Boolean = true,
    inherited: UmlInheritedMembers? = null,
    operationDetails: OperationDetails = NO_OPERATION_DETAILS,
) = renderClassBox(
    id = element.id,
    name = element.name,
    isAbstract = element.isAbstract,
    stereotypable = element,
    attributes = element.attributes,
    operations = element.operations,
    layout = layout,
    theme = theme,
    builder = builder,
    showVisibility = showVisibility,
    inheritedAttributes = inherited?.attributesOf(element.id).orEmpty(),
    inheritedOperations = inherited?.operationsOf(element.id).orEmpty(),
    operationDetails = operationDetails,
    templateParameters = element.templateParameters,
)

private fun fmt(v: Float): String = fmt2(v)
