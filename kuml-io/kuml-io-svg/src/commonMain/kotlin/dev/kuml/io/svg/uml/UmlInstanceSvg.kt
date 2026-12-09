package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.UmlDeploymentInstanceGeometry
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValueFormat
import dev.kuml.uml.headerText

/**
 * Renders an [UmlInstanceSpecification] as a rectangle:
 *  - Header: `name : ClassifierName`, underlined per UML 2.x convention.
 *  - Instance value (optional): centred below the header, without a divider.
 *  - Slot compartment: one `feature = value` line per slot.
 *
 * Anonymous instances (empty [UmlInstanceSpecification.name]) render with a
 * leading colon: `: ClassifierName`.
 */
internal fun renderUmlInstance(
    element: UmlInstanceSpecification,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    instancesById: Map<String, UmlInstanceSpecification> = emptyMap(),
    showSlotTypes: Boolean = true,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val bo = theme.borders

    val deploymentKind = element.deploymentKind
    if (deploymentKind != null) {
        renderDeploymentInstance(
            element = element,
            kind = deploymentKind,
            layout = layout,
            builder = builder,
            instancesById = instancesById,
            showSlotTypes = showSlotTypes,
        )
        return
    }

    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-instance"))

        // Underlined header: `name : Classifier` (or `: Classifier` if anonymous).
        // Several classifiers are listed after the colon (`bob : Person, Employee`); none draws the bare name.
        val header = element.headerText

        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title",
                    "x" to fmt(w / 2f),
                    "y" to "18",
                    "text-anchor" to "middle",
                    "text-decoration" to "underline",
                ),
        ) { text(header) }

        val specification = element.specification
        if (specification != null) {
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(w / 2f), "y" to "38", "text-anchor" to "middle"),
            ) { text(UmlInstanceValueFormat.valueText(value = specification, instancesById = instancesById)) }
        }

        if (element.slots.isNotEmpty()) {
            var cy = if (specification != null) 46f else 24f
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
            for (slot in element.slots) {
                tag(
                    name = "text",
                    attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
                ) {
                    text(UmlInstanceValueFormat.slotText(slot = slot, instancesById = instancesById, showType = showSlotTypes))
                }
                cy += 13f
            }
        }
    }
}

/**
 * A node, device, execution environment or artifact instance (UML-0055): the box of the type-level node or artifact
 * (same classes, no new CSS), the keyword line, the underlined header `name : Type` and, for a leaf instance, a body
 * with the instance value and the slots. An instance that holds nested instances is drawn as the frame of a group, so
 * its body is left out: the nested instances take the inside.
 */
private fun renderDeploymentInstance(
    element: UmlInstanceSpecification,
    kind: UmlDeploymentInstanceKind,
    layout: NodeLayout,
    builder: SvgBuilder,
    instancesById: Map<String, UmlInstanceSpecification>,
    showSlotTypes: Boolean,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val geometry = UmlDeploymentInstanceGeometry
    val nodeLike = geometry.isNodeLike(kind)
    // The text is centred on the front face of a node (the cube takes the depth on the right).
    val faceW = if (nodeLike) w - geometry.NODE_DEPTH else w
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        if (nodeLike) drawNodeBox(w = w, h = h, depth = geometry.NODE_DEPTH) else drawArtifactBox(w = w, h = h, ear = geometry.ARTIFACT_EAR)
        geometry.keyword(kind)?.let { keyword ->
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-stereotype",
                        "x" to fmt(faceW / 2f),
                        "y" to fmt(geometry.keywordBaseline(kind)),
                        "text-anchor" to "middle",
                    ),
            ) { text(keyword) }
        }
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title",
                    "x" to fmt(faceW / 2f),
                    "y" to fmt(geometry.titleBaseline(kind)),
                    "text-anchor" to "middle",
                    "text-decoration" to "underline",
                ),
        ) { text(element.headerText) }
        if (element.deployedInstances.isEmpty()) {
            val body =
                (
                    listOfNotNull(
                        element.specification?.let { UmlInstanceValueFormat.valueText(value = it, instancesById = instancesById) },
                    ) +
                        element.slots.map {
                            UmlInstanceValueFormat.slotText(slot = it, instancesById = instancesById, showType = showSlotTypes)
                        }
                ).take(geometry.MAX_BODY_LINES)
            if (body.isNotEmpty()) {
                val dividerY = geometry.headerBottom(kind)
                tag(
                    name = "line",
                    attrs =
                        mapOf(
                            "x1" to "0",
                            "y1" to fmt(dividerY),
                            "x2" to fmt(faceW),
                            "y2" to fmt(dividerY),
                            "class" to "kuml-divider",
                        ),
                )
                var cy = geometry.bodyTop(kind)
                for (line in body) {
                    tag(name = "text", attrs = mapOf("class" to "kuml-body", "x" to "6", "y" to fmt(cy))) { text(line) }
                    cy += geometry.BODY_LINE_H
                }
            }
        }
    }
}

private fun fmt(v: Float): String = fmt2(v)
