package dev.kuml.io.svg.bpmn.edge

import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.io.svg.EdgePathBuilder
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.layout.EdgeRoute
import dev.kuml.renderer.theme.core.KumlTheme

/**
 * Renders a [DataAssociation] as a dotted line with an open arrow head at its target. Names of associations are not
 * drawn.
 */
internal fun renderBpmnDataAssociation(
    association: DataAssociation,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val edgeColor = theme.colors.edge.toHex()
    // Unique marker ID derived from the association ID.
    val safeId = association.id.replace(Regex("[^a-zA-Z0-9]"), "_")
    val markerId = "bpmn-data-arrow-$safeId"

    builder.rawXml(
        """<defs><marker id="$markerId" markerWidth="8" markerHeight="7" refX="7" refY="3.5" orient="auto">""" +
            """<path d="M0.5,0.5 L7,3.5 L0.5,6.5" fill="none" stroke="$edgeColor" stroke-width="1"/></marker></defs>""",
    )
    val (tagName, attrs) = EdgePathBuilder.build(route)
    builder.tag(
        name = tagName,
        attrs =
            attrs +
                mapOf(
                    "fill" to "none",
                    "stroke" to edgeColor,
                    "stroke-width" to "1.2",
                    "stroke-dasharray" to "2,3",
                    "marker-end" to "url(#$markerId)",
                ),
    )
}
