package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.io.svg.xmlEscapeContent
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.inheritedLine

/**
 * Rendert eine [UmlInterface] — wie UmlClass, aber mit `«interface»`-Stereotyp-Header.
 *
 * In V1.1: Wenn [UmlInterface.appliedStereotypes] gesetzt sind, werden diese als
 * zusätzliche `«…»`-Zeile vor dem `«interface»`-Keyword gerendert.
 * Das `«interface»`-Keyword bleibt immer erhalten.
 */
internal fun renderUmlInterface(
    element: UmlInterface,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    showVisibility: Boolean = true,
    inherited: UmlInheritedMembers? = null,
    collaborations: Map<String, UmlCollaboration> = emptyMap(),
    operationDetails: OperationDetails = NO_OPERATION_DETAILS,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val inheritedAttributes = inherited?.attributesOf(element.id).orEmpty()
    val inheritedOperations = inherited?.operationsOf(element.id).orEmpty()
    val hasAttributes = element.attributes.isNotEmpty() || inheritedAttributes.isNotEmpty()
    val hasOperations = element.operations.isNotEmpty() || inheritedOperations.isNotEmpty()

    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-interface"))

        var cy = 18f

        // UML-0040: a template interface gets a taller header so that the parameter box stays above the first divider.
        var templateExtra = 0f
        if (element.templateParameters.isNotEmpty()) {
            val stereoAdvance =
                if (StereotypeHelper.headerLabel(element = element, theme = theme.stereotypes) == null) {
                    0f
                } else {
                    theme.stereotypes.headerFontSize + 4f
                }
            val naturalHeader = cy + stereoAdvance + 14f + 6f
            val boxHeight = UmlTemplateGeometry.boxSize(element.templateParameters).height
            templateExtra = maxOf(0f, UmlTemplateGeometry.requiredHeaderHeight(boxHeight) - naturalHeader)
            cy += templateExtra / 2f
        }

        // Applied stereotypes header (V1.1) — prepended before «interface»
        val stereoAdv = StereotypeHelper.renderHeader(element = element, theme = theme, builder = this, cx = w / 2f, cy = cy)
        cy += stereoAdv

        // Fixed «interface» keyword always present
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-keyword",
                    "x" to fmt(w / 2f),
                    "y" to fmt(cy),
                    "text-anchor" to "middle",
                ),
        ) { text("«interface»") }
        cy += 14f

        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to abstractTitleClass(base = "kuml-title", isAbstract = element.isAbstract),
                    "x" to fmt(w / 2f),
                    "y" to fmt(cy),
                    "text-anchor" to "middle",
                ) + abstractTitleStyle(element.isAbstract),
        ) { text(element.name) }
        cy += 6f + templateExtra / 2f

        // Tagged-value compartment (V1.1, opt-in)
        val tvAdv = StereotypeHelper.renderTaggedValues(element = element, theme = theme, builder = this, w = w, cy = cy)
        cy += tvAdv

        if (hasAttributes || hasOperations) {
            tag(
                name = "line",
                attrs = mapOf("x1" to "0", "y1" to fmt(cy), "x2" to fmt(w), "y2" to fmt(cy), "class" to "kuml-divider"),
            )
            cy += 14f
        }
        for (attr in element.attributes) {
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = attr, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to "8", "y" to fmt(cy)),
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
                attrs = mapOf("class" to "kuml-body", "x" to "8", "y" to fmt(cy)),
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
                attrs = mapOf("x1" to "0", "y1" to fmt(cy), "x2" to fmt(w), "y2" to fmt(cy), "class" to "kuml-divider"),
            )
            cy += 14f
        }
        for (op in element.operations) {
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = op, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to "8", "y" to fmt(cy)),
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
            cy = operationDetailLines(op = op, lines = operationDetails(op), x = 8f, cy = cy)
        }
        // UML-0016: inherited operations follow the own ones, each with a leading `^`.
        for (inheritedOperation in inheritedOperations) {
            val op = inheritedOperation.operation
            val stereoPrefix = StereotypeHelper.featureStereotypeTspan(element = op, theme = theme)
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to "8", "y" to fmt(cy)),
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

        // Collaboration uses (UML-0045): a band at the bottom edge.
        renderCollaborationUseBand(items = collaborationUseItems(owner = element, collaborations = collaborations), w = w, h = h)

        // Template parameter box (UML-0040), last so that it lies on top of the interface box.
        if (element.templateParameters.isNotEmpty()) drawTemplateBox(params = element.templateParameters, classWidth = w)
    }
}

private fun fmt(v: Float): String = fmt2(v)
