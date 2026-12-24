package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.pins.UmlPinLayout
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.layout.bridge.uml.UmlDataStoreGeometry
import dev.kuml.layout.bridge.uml.UmlDeploymentSpecGeometry
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.layout.bridge.uml.UmlLinkActionGeometry
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.layout.bridge.uml.UmlStructuralFeatureActionGeometry
import dev.kuml.layout.bridge.uml.UmlStructuredControlGeometry
import dev.kuml.layout.bridge.uml.UmlVariableActionGeometry
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlInteractionFrameKind
import dev.kuml.uml.UmlInteractionOverviewFrame
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlTimingLifeline
import dev.kuml.uml.compartmentLines
import dev.kuml.uml.displayLabel
import dev.kuml.uml.displayName
import dev.kuml.uml.partitionLine
import dev.kuml.uml.partitionNameResolver

/**
 * V1.1 element renderers — kept compact and aligned with the V1 visual style.
 * Each rendering aims for the canonical UML 2.x notation but stays within the
 * single-rect → label idiom used throughout the codebase, with kind-specific
 * decorations.
 */

internal fun renderUmlNode(
    element: UmlNode,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
    /** Routes of the diagram's edges in the coordinates of [layout]; a title moves aside from them. */
    routes: List<List<Point>> = emptyList(),
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val depth = 8f
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        drawNodeBox(w = w, h = h, depth = depth)
        val stereotype =
            when (element.nodeKind) {
                "executionEnvironment" -> "«executionEnvironment»"
                "device" -> "«device»"
                else -> null
            }
        val title = nodeTitlePlacement(element = element, stereotype = stereotype, bounds = layout.bounds, depth = depth, routes = routes)
        var cy = depth + 16f
        stereotype?.let {
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-stereotype", "x" to fmt(title.x), "y" to fmt(cy), "text-anchor" to title.anchor),
            ) { text(it) }
            cy += 14f
        }
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-title", "x" to fmt(title.x), "y" to fmt(cy), "text-anchor" to title.anchor),
        ) { text(element.name) }
    }
}

private class TitlePlacement(
    val x: Float,
    val anchor: String,
)

/**
 * The title of a node is centred. A node that holds nested nodes may have an edge running through that spot (an edge
 * that ends on a nested node enters from above); the title then moves to the left or, failing that, to the right.
 */
private fun nodeTitlePlacement(
    element: UmlNode,
    stereotype: String?,
    bounds: Rect,
    depth: Float,
    routes: List<List<Point>>,
): TitlePlacement {
    val inner = bounds.size.width - depth
    val centred = TitlePlacement(x = inner / 2f, anchor = "middle")
    if (routes.isEmpty()) return centred
    // Generous character widths: the title is bold, the stereotype smaller.
    val width = maxOf(element.name.length * TITLE_CHAR_PX, (stereotype?.length ?: 0) * STEREOTYPE_CHAR_PX)
    // A title as wide as the frame has no side to move to.
    if (width > inner - 2 * TITLE_INSET) return centred
    val top = bounds.origin.y + depth + 2f
    val bottom = top + if (stereotype == null) 18f else 32f

    fun crossed(left: Float): Boolean =
        routes.any { route ->
            route.zipWithNext().any { (a, b) ->
                crossesBox(a = a, b = b, left = bounds.origin.x + left, top = top, right = bounds.origin.x + left + width, bottom = bottom)
            }
        }
    if (!crossed((inner - width) / 2f)) return centred
    return when {
        !crossed(TITLE_INSET) -> TitlePlacement(x = TITLE_INSET, anchor = "start")
        !crossed(inner - TITLE_INSET - width) -> TitlePlacement(x = inner - TITLE_INSET, anchor = "end")
        else -> centred
    }
}

/** True if the segment from [a] to [b] enters the box (clipping of the segment's parameter range). */
private fun crossesBox(
    a: Point,
    b: Point,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): Boolean {
    var from = 0f
    var to = 1f
    for ((start, delta, range) in listOf(Triple(a.x, b.x - a.x, left to right), Triple(a.y, b.y - a.y, top to bottom))) {
        if (delta == 0f) {
            if (start <= range.first || start >= range.second) return false
        } else {
            val first = (range.first - start) / delta
            val second = (range.second - start) / delta
            from = maxOf(from, minOf(first, second))
            to = minOf(to, maxOf(first, second))
        }
    }
    return from < to
}

private const val TITLE_CHAR_PX = 8.5f
private const val STEREOTYPE_CHAR_PX = 6.5f
private const val TITLE_INSET = 10f

internal fun renderUmlArtifact(
    element: UmlArtifact,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val ear = 10f
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        drawArtifactBox(w = w, h = h, ear = ear)
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-stereotype", "x" to fmt(w / 2f), "y" to "20", "text-anchor" to "middle"),
        ) { text("«artifact»") }
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to "36", "text-anchor" to "middle"),
        ) { text(element.name) }
    }
}

/**
 * A deployment specification (wave D2): a plain rectangle (no folded corner, so it cannot be mistaken for an artifact) with
 * the keyword in italics in the text colour (`kuml-keyword`, which keeps the text contrast in every theme), the name in bold, a divider and the properties, left aligned. Without properties there is no
 * compartment. Size and text positions come from [UmlDeploymentSpecGeometry], the lines from `compartmentLines()`.
 */
internal fun renderUmlDeploymentSpec(
    element: dev.kuml.uml.UmlDeploymentSpecification,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val lines = element.compartmentLines()
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-enum"))
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-keyword",
                    "x" to fmt(w / 2f),
                    "y" to fmt(UmlDeploymentSpecGeometry.KEYWORD_Y),
                    "text-anchor" to "middle",
                ),
        ) { text(dev.kuml.uml.UmlDeploymentSpecification.KEYWORD) }
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title",
                    "x" to fmt(w / 2f),
                    "y" to fmt(UmlDeploymentSpecGeometry.NAME_Y),
                    "text-anchor" to "middle",
                ),
        ) { text(element.name) }
        if (lines.isNotEmpty()) {
            val dividerY = UmlDeploymentSpecGeometry.DIVIDER_Y
            tag(
                name = "line",
                attrs = mapOf("x1" to "0", "y1" to fmt(dividerY), "x2" to fmt(w), "y2" to fmt(dividerY), "class" to "kuml-divider"),
            )
            lines.forEachIndexed { index, line ->
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-body",
                            "x" to fmt(UmlDeploymentSpecGeometry.TEXT_INSET),
                            "y" to fmt(UmlDeploymentSpecGeometry.lineY(index)),
                        ),
                ) { text(line) }
            }
        }
    }
}

internal fun renderUmlStereotype(
    element: UmlStereotype,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-stereotype-box"))
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-stereotype", "x" to fmt(w / 2f), "y" to "18", "text-anchor" to "middle"),
        ) { text("«stereotype»") }
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to "34", "text-anchor" to "middle"),
        ) { text(element.name) }
    }
}

internal fun renderUmlActivityNode(
    element: UmlActivityNode,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    parameter: UmlParameter? = null,
    activitiesById: Map<String, dev.kuml.uml.UmlActivity> = emptyMap(),
    deciderPinIds: Set<String> = emptySet(),
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    // UML-0083: a call behavior action carries the ID of the activity it calls, for tools; no link is drawn.
    val callsAttr =
        if (element.kind == UmlActivityNodeKind.CALL_BEHAVIOR && !element.calledActivityId.isNullOrBlank()) {
            mapOf("data-kuml-calls" to element.calledActivityId.orEmpty())
        } else {
            emptyMap()
        }
    // UML-0091: all partitions of the node for tools (the lane drawn is the first); absent without partitions.
    val partitionAttr =
        if (element.partitionIds.isNotEmpty()) {
            mapOf("data-kuml-partitions" to element.partitionIds.joinToString(" "))
        } else {
            emptyMap()
        }
    // Wave 58: the partitions after the first one, as a line above the name; `null` for almost every node.
    val partitionLine = element.partitionLine(partitionNameResolver(activitiesById.values))
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})") + callsAttr + partitionAttr,
    ) {
        when (element.kind) {
            UmlActivityNodeKind.CALL_BEHAVIOR -> {
                tag(
                    name = "rect",
                    attrs = mapOf("width" to fmt(w), "height" to fmt(h), "rx" to "12", "ry" to "12", "class" to "kuml-action"),
                )
                activityTitle(title = element.displayName(activitiesById), partitionLine = partitionLine, w = w, h = h)
                val segments = UmlCallBehaviorGeometry.rakeSegments(w = w, h = h)
                if (segments.isNotEmpty()) {
                    // The theme colour is set as attributes, so the document style sheet stays unchanged for all other diagrams.
                    tag(
                        name = "path",
                        attrs =
                            mapOf(
                                "class" to "kuml-call-rake",
                                "d" to
                                    segments.joinToString(" ") { (a, b) -> "M ${fmt(a.x)} ${fmt(a.y)} L ${fmt(b.x)} ${fmt(b.y)}" },
                                "fill" to "none",
                                "stroke" to theme.colors.border.toHex(),
                                "stroke-width" to "1",
                            ),
                    )
                }
                // UML-0089: pins last (box, title, rake, pins); they avoid the strip at the bottom where the rake sits.
                renderUmlActionPins(
                    pins = element.pins.take(UmlPin.MAX_PER_ACTION),
                    w = w,
                    h = h,
                    bottomReserve = UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE,
                )
            }
            UmlActivityNodeKind.ACTIVITY_PARAMETER -> {
                // UML-0076: a rectangle on the activity frame edge; the label is the parameter's `name : Type {..}`.
                tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-class kuml-activity-parameter"))
                val shiftLabel = if (parameter?.isException == true) UML_PIN_EXCEPTION_ROOM / 2f else 0f
                if (parameter?.isException == true) exceptionTriangle(tx = 10f, cy = h / 2f)
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-body kuml-activity-parameter-label",
                            "x" to fmt(w / 2f + shiftLabel),
                            "y" to fmt(h / 2f + 4f),
                            "text-anchor" to "middle",
                        ),
                ) { text(parameter?.displayLabel() ?: element.name) }
            }
            UmlActivityNodeKind.ACTION -> {
                tag(
                    name = "rect",
                    attrs = mapOf("width" to fmt(w), "height" to fmt(h), "rx" to "12", "ry" to "12", "class" to "kuml-action"),
                )
                activityTitle(title = element.name, partitionLine = partitionLine, w = w, h = h)
                renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION), w = w, h = h, deciderPinIds = deciderPinIds)
            }
            // Wave D7: a conditional, loop or sequence node without children is drawn as a small keyword box.
            UmlActivityNodeKind.CONDITIONAL_NODE,
            UmlActivityNodeKind.LOOP_NODE,
            UmlActivityNodeKind.SEQUENCE_NODE,
            -> {
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "width" to fmt(w),
                            "height" to fmt(h),
                            "rx" to "6",
                            "ry" to "6",
                            "class" to "kuml-action",
                            "data-kuml-action" to UmlStructuredControlGeometry.dataAttribute(element.kind),
                        ),
                )
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-small",
                            "x" to fmt(w / 2f),
                            "y" to "13",
                            "text-anchor" to "middle",
                            "style" to "font-size:11px",
                        ),
                ) { text(UmlStructuredControlGeometry.headerKeyword(element)) }
                activityTitle(title = element.name, partitionLine = partitionLine, w = w, h = h)
                val hidden = element.loopVariablePinIds.toSet()
                renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION).filter { it.id !in hidden }, w = w, h = h)
            }
            UmlActivityNodeKind.INITIAL ->
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "10", "class" to "kuml-pseudostate"),
                )
            UmlActivityNodeKind.ACTIVITY_FINAL -> {
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "12", "class" to "kuml-final-outer"),
                )
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "6", "class" to "kuml-pseudostate"),
                )
            }
            UmlActivityNodeKind.FLOW_FINAL -> {
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "10", "class" to "kuml-final-outer"),
                )
                tag(
                    name = "line",
                    attrs =
                        mapOf(
                            "x1" to fmt(w / 2f - 6f),
                            "y1" to fmt(h / 2f - 6f),
                            "x2" to fmt(w / 2f + 6f),
                            "y2" to fmt(h / 2f + 6f),
                            "class" to "kuml-edge",
                        ),
                )
                tag(
                    name = "line",
                    attrs =
                        mapOf(
                            "x1" to fmt(w / 2f - 6f),
                            "y1" to fmt(h / 2f + 6f),
                            "x2" to fmt(w / 2f + 6f),
                            "y2" to fmt(h / 2f - 6f),
                            "class" to "kuml-edge",
                        ),
                )
            }
            UmlActivityNodeKind.DECISION, UmlActivityNodeKind.MERGE -> {
                tag(
                    name = "polygon",
                    attrs =
                        mapOf(
                            "points" to "${fmt(w / 2f)},0 ${fmt(w)},${fmt(h / 2f)} ${fmt(w / 2f)},${fmt(h)} 0,${fmt(h / 2f)}",
                            "class" to "kuml-decision",
                        ),
                )
            }
            UmlActivityNodeKind.FORK, UmlActivityNodeKind.JOIN -> {
                // UML-0092: a bar taller than wide stands across a horizontal flow.
                val attrs =
                    if (h > w) {
                        mapOf("x" to fmt(w / 2f - 4f), "y" to "0", "width" to "8", "height" to fmt(h), "class" to "kuml-fork-bar")
                    } else {
                        mapOf("x" to "0", "y" to fmt(h / 2f - 4f), "width" to fmt(w), "height" to "8", "class" to "kuml-fork-bar")
                    }
                tag(name = "rect", attrs = attrs)
            }
            UmlActivityNodeKind.OBJECT -> {
                tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-class"))
                activityTitle(title = element.name, partitionLine = partitionLine, w = w, h = h)
            }
            UmlActivityNodeKind.DATA_STORE -> {
                // Wave D1: a rectangle like an object node; the stereotype line sits on top, the name in the rest of the box.
                val band = UmlDataStoreGeometry.STEREOTYPE_LINE_HEIGHT
                tag(
                    name = "rect",
                    attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-class", "data-kuml-node" to "datastore"),
                )
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-stereotype",
                            "x" to fmt(w / 2f),
                            "y" to fmt(UmlDataStoreGeometry.STEREOTYPE_BASELINE),
                            "text-anchor" to "middle",
                        ),
                ) { text(UmlDataStoreGeometry.STEREOTYPE) }
                tag(name = "g", attrs = mapOf("transform" to "translate(0,${fmt(band)})")) {
                    activityTitle(title = element.name, partitionLine = partitionLine, w = w, h = h - band)
                }
            }
            UmlActivityNodeKind.SEND_SIGNAL, UmlActivityNodeKind.ACCEPT_EVENT ->
                signalShape(element = element, displayName = element.displayName(activitiesById), w = w, h = h)
            UmlActivityNodeKind.ACCEPT_TIME_EVENT -> timeEventShape(element = element, w = w)
            UmlActivityNodeKind.CREATE_OBJECT,
            UmlActivityNodeKind.DESTROY_OBJECT,
            UmlActivityNodeKind.READ_SELF,
            UmlActivityNodeKind.VALUE_SPECIFICATION,
            UmlActivityNodeKind.RAISE_EXCEPTION,
            UmlActivityNodeKind.BROADCAST_SIGNAL,
            -> simpleActionShape(element = element, activitiesById = activitiesById, w = w, h = h)
            UmlActivityNodeKind.READ_VARIABLE,
            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
            UmlActivityNodeKind.CLEAR_VARIABLE,
            -> variableActionShape(element = element, activitiesById = activitiesById, w = w, h = h)
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            -> structuralFeatureActionShape(element = element, w = w, h = h)
            UmlActivityNodeKind.READ_LINK,
            UmlActivityNodeKind.CREATE_LINK,
            UmlActivityNodeKind.DESTROY_LINK,
            UmlActivityNodeKind.CLEAR_ASSOCIATION,
            -> linkActionShape(element = element, w = w, h = h)
        }
    }
}

/**
 * Wave D3: a simple action: a rounded rectangle like an action, the keyword (`«create»`, ...) in a band at the top, the
 * title below, then the payload and the destroy flags as body lines, and the pins last. The geometry is shared with
 * layout, Kuiver and LaTeX ([UmlSimpleActionGeometry]). The text is passed raw: [SvgBuilder.text] escapes it.
 */
private fun SvgBuilder.simpleActionShape(
    element: UmlActivityNode,
    activitiesById: Map<String, dev.kuml.uml.UmlActivity>,
    w: Float,
    h: Float,
) {
    val band = UmlSimpleActionGeometry.KEYWORD_BAND
    tag(
        name = "rect",
        attrs =
            mapOf(
                "width" to fmt(w),
                "height" to fmt(h),
                "rx" to "12",
                "ry" to "12",
                "class" to "kuml-action",
                "data-kuml-action" to UmlSimpleActionGeometry.dataAttribute(element.kind),
            ),
    )
    tag(
        name = "text",
        attrs =
            mapOf(
                "class" to "kuml-keyword",
                "x" to fmt(w / 2f),
                "y" to fmt(UmlSimpleActionGeometry.KEYWORD_BASELINE),
                "text-anchor" to "middle",
            ),
    ) { text(UmlSimpleActionGeometry.keyword(element.kind)) }
    val titles = UmlSimpleActionGeometry.titleLines(node = element, activitiesById = activitiesById)
    val body = titles.drop(1) + listOfNotNull(UmlSimpleActionGeometry.flagLine(element))
    val rows = 1 + body.size
    val line = UmlSimpleActionGeometry.EXTRA_LINE
    val firstBaseline = band + (h - band) / 2f + 5f - (rows - 1) * line / 2f
    tag(
        name = "text",
        attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(firstBaseline), "text-anchor" to "middle"),
    ) { text(titles.first()) }
    body.forEachIndexed { i, text ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt(w / 2f),
                    "y" to fmt(firstBaseline + (i + 1) * line),
                    "text-anchor" to "middle",
                ),
        ) { text(text) }
    }
    renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION), w = w, h = h)
}

/**
 * Wave D4: a variable action (read, add, remove, clear): the same shape as a simple action, the keyword in the top band
 * (`«readVariable»`, ...), then the action name (if any) and the variable line (`items {replaceAll}`). It also carries
 * `data-kuml-variable` with the variable ID. The text is passed raw: [SvgBuilder.text] escapes it.
 */
private fun SvgBuilder.variableActionShape(
    element: UmlActivityNode,
    activitiesById: Map<String, dev.kuml.uml.UmlActivity>,
    w: Float,
    h: Float,
) {
    val band = UmlVariableActionGeometry.KEYWORD_BAND
    tag(
        name = "rect",
        attrs =
            mapOf(
                "width" to fmt(w),
                "height" to fmt(h),
                "rx" to "12",
                "ry" to "12",
                "class" to "kuml-action",
                "data-kuml-action" to UmlVariableActionGeometry.dataAttribute(element.kind),
                "data-kuml-variable" to UmlVariableActionGeometry.variableAttribute(element),
            ),
    )
    tag(
        name = "text",
        attrs =
            mapOf(
                "class" to "kuml-keyword",
                "x" to fmt(w / 2f),
                "y" to fmt(UmlVariableActionGeometry.KEYWORD_BASELINE),
                "text-anchor" to "middle",
            ),
    ) { text(UmlVariableActionGeometry.keyword(element.kind)) }
    val titles = UmlVariableActionGeometry.titleLines(node = element, activitiesById = activitiesById)
    val body = titles.drop(1)
    val rows = 1 + body.size
    val line = UmlVariableActionGeometry.EXTRA_LINE
    val firstBaseline = band + (h - band) / 2f + 5f - (rows - 1) * line / 2f
    tag(
        name = "text",
        attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(firstBaseline), "text-anchor" to "middle"),
    ) { text(titles.first()) }
    body.forEachIndexed { i, text ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt(w / 2f),
                    "y" to fmt(firstBaseline + (i + 1) * line),
                    "text-anchor" to "middle",
                ),
        ) { text(text) }
    }
    renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION), w = w, h = h)
}

/**
 * Wave D5: a structural feature action (read, clear, add value, remove value): the same shape as a variable action, the
 * keyword in the top band (`«readFeature»`, ...; a kUML presentation extension), then the action name (if any) and the
 * feature line (`Order::items {replaceAll}`). It also carries `data-kuml-feature` with `Class::feature`. The text is
 * passed raw: [SvgBuilder.text] escapes it.
 */
private fun SvgBuilder.structuralFeatureActionShape(
    element: UmlActivityNode,
    w: Float,
    h: Float,
) {
    val band = UmlStructuralFeatureActionGeometry.KEYWORD_BAND
    tag(
        name = "rect",
        attrs =
            mapOf(
                "width" to fmt(w),
                "height" to fmt(h),
                "rx" to "12",
                "ry" to "12",
                "class" to "kuml-action",
                "data-kuml-action" to UmlStructuralFeatureActionGeometry.dataAttribute(element.kind),
                "data-kuml-feature" to UmlStructuralFeatureActionGeometry.featureAttribute(element),
            ),
    )
    tag(
        name = "text",
        attrs =
            mapOf(
                "class" to "kuml-keyword",
                "x" to fmt(w / 2f),
                "y" to fmt(UmlStructuralFeatureActionGeometry.KEYWORD_BASELINE),
                "text-anchor" to "middle",
            ),
    ) { text(UmlStructuralFeatureActionGeometry.keyword(element.kind)) }
    val titles = UmlStructuralFeatureActionGeometry.titleLines(node = element)
    val body = titles.drop(1)
    val rows = 1 + body.size
    val line = UmlStructuralFeatureActionGeometry.EXTRA_LINE
    val firstBaseline = band + (h - band) / 2f + 5f - (rows - 1) * line / 2f
    tag(
        name = "text",
        attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(firstBaseline), "text-anchor" to "middle"),
    ) { text(titles.first()) }
    body.forEachIndexed { i, text ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt(w / 2f),
                    "y" to fmt(firstBaseline + (i + 1) * line),
                    "text-anchor" to "middle",
                ),
        ) { text(text) }
    }
    renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION), w = w, h = h)
}

/**
 * Wave D6: a link action or clear association action: the same shape as a structural feature action, the keyword in the top
 * band (`«readLink»`, ...; a kUML presentation extension), then the action name (if any) and the association line. It also
 * carries `data-kuml-association` (the full name) and, on a link action, `data-kuml-link-ends` (all ends with their flags,
 * unshortened). The text is passed raw: [SvgBuilder.text] and the attribute writer escape it.
 */
private fun SvgBuilder.linkActionShape(
    element: UmlActivityNode,
    w: Float,
    h: Float,
) {
    val band = UmlLinkActionGeometry.KEYWORD_BAND
    val attrs =
        mutableMapOf(
            "width" to fmt(w),
            "height" to fmt(h),
            "rx" to "12",
            "ry" to "12",
            "class" to "kuml-action",
            "data-kuml-action" to UmlLinkActionGeometry.dataAttribute(element.kind),
            "data-kuml-association" to UmlLinkActionGeometry.associationAttribute(element),
        )
    if (element.linkEnds.isNotEmpty()) attrs["data-kuml-link-ends"] = UmlLinkActionGeometry.linkEndsAttribute(element)
    tag(name = "rect", attrs = attrs)
    tag(
        name = "text",
        attrs =
            mapOf(
                "class" to "kuml-keyword",
                "x" to fmt(w / 2f),
                "y" to fmt(UmlLinkActionGeometry.KEYWORD_BASELINE),
                "text-anchor" to "middle",
            ),
    ) { text(UmlLinkActionGeometry.keyword(element.kind)) }
    val titles = UmlLinkActionGeometry.titleLines(node = element)
    val body = titles.drop(1)
    val rows = 1 + body.size
    val line = UmlLinkActionGeometry.EXTRA_LINE
    val firstBaseline = band + (h - band) / 2f + 5f - (rows - 1) * line / 2f
    tag(
        name = "text",
        attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(firstBaseline), "text-anchor" to "middle"),
    ) { text(titles.first()) }
    body.forEachIndexed { i, text ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt(w / 2f),
                    "y" to fmt(firstBaseline + (i + 1) * line),
                    "text-anchor" to "middle",
                ),
        ) { text(text) }
    }
    renderUmlActionPins(pins = element.pins.take(UmlPin.MAX_PER_ACTION), w = w, h = h)
}

/**
 * Wave 79: a send signal action (convex pentagon, tip on the right) or an accept event action (rectangle with a notch
 * on the left), UML 2.5.1 figure 16.35. The label is the display name; a signal that differs from the node's own name
 * follows as a second line. The geometry is shared with layout and Kuiver ([UmlEventActionGeometry]).
 */
private fun SvgBuilder.signalShape(
    element: UmlActivityNode,
    displayName: String,
    w: Float,
    h: Float,
) {
    val send = UmlEventActionGeometry.isSend(element.kind)
    val points = UmlEventActionGeometry.signalOutline(w = w, h = h, send = send).joinToString(" ") { "${fmt(it.x)},${fmt(it.y)}" }
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to points,
                "class" to "kuml-action",
                "data-kuml-action" to if (send) "send-signal" else "accept-event",
            ),
    )
    val lines = UmlEventActionGeometry.signalLines(node = element, displayName = displayName)
    val textX = UmlEventActionGeometry.signalTextCentre(w = w, send = send)
    val firstBaseline = h / 2f - lines.size * UmlEventActionGeometry.SIGNAL_LINE / 2f + 12f
    val nameLineCount = UmlEventActionGeometry.nameLineCount(displayName)
    lines.forEachIndexed { i, line ->
        // The name lines in title style, the signal lines after them in body style.
        val signalLine = i >= nameLineCount
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to if (signalLine) "kuml-body" else "kuml-title",
                    "x" to fmt(textX),
                    "y" to fmt(firstBaseline + i * UmlEventActionGeometry.SIGNAL_LINE),
                    "text-anchor" to "middle",
                ),
        ) { text(line) }
    }
}

/**
 * Wave 79: an accept time event action, an hourglass of two triangles centred at the top of the node, the name (if
 * any) and the time expression as 11 px label lines below it.
 */
private fun SvgBuilder.timeEventShape(
    element: UmlActivityNode,
    w: Float,
) {
    val (upper, lower) = UmlEventActionGeometry.hourglass(w)
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to upper.joinToString(" ") { "${fmt(it.x)},${fmt(it.y)}" },
                "class" to "kuml-class",
                "data-part" to "hourglass-top",
                "data-kuml-action" to "accept-time-event",
            ),
    )
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to lower.joinToString(" ") { "${fmt(it.x)},${fmt(it.y)}" },
                "class" to "kuml-class",
                "data-part" to "hourglass-bottom",
            ),
    )
    UmlEventActionGeometry.timeLines(element).forEachIndexed { i, line ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt(w / 2f),
                    "y" to fmt(UmlEventActionGeometry.timeBaseline(i)),
                    "text-anchor" to "middle",
                    "font-size" to fmt(UmlEventActionGeometry.TIME_FONT),
                ),
        ) { text(line) }
    }
}

/**
 * The centred name of an action, call behavior action or object node. With a [partitionLine] the line stands above
 * the name, in the style of a stereotype line; without one the output is the single title element as before.
 */
private fun SvgBuilder.activityTitle(
    title: String,
    partitionLine: String?,
    w: Float,
    h: Float,
) {
    if (partitionLine != null) {
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-stereotype kuml-partition-label",
                    "x" to fmt(w / 2f),
                    "y" to fmt(h / 2f - 4f),
                    "text-anchor" to "middle",
                ),
        ) { text(partitionLine) }
    }
    val titleY = if (partitionLine != null) h / 2f + 12f else h / 2f + 5f
    tag(
        name = "text",
        attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(titleY), "text-anchor" to "middle"),
    ) { text(title) }
}

/** Gap between a pin square and its label (UML-0074); layout reserves the same room. */
private const val UML_PIN_LABEL_GAP: Float = 4f

/** Width of the exception triangle next to an output pin, including its gap. */
private const val UML_PIN_EXCEPTION_ROOM: Float = 12f

/** The filled exception triangle (UML-0074 pins, UML-0076 parameter nodes), centred on [tx] and [cy]. */
private fun SvgBuilder.exceptionTriangle(
    tx: Float,
    cy: Float,
) {
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to "${fmt(tx - 3f)},${fmt(cy + 3f)} ${fmt(tx + 3f)},${fmt(cy + 3f)} ${fmt(tx)},${fmt(cy - 3f)}",
                "class" to "kuml-fork-bar kuml-uml-pin-exception",
            ),
    )
}

/**
 * Draws the pins of an action (UML-0074) inside the action group, so all coordinates are box-local: a square of
 * [UmlPin.SIZE] centred on the left edge for each input pin and on the right edge for each output pin, with the
 * label inside the box next to it (the layout reserves the width). An exception output pin gets a filled triangle
 * between square and label.
 */
private fun SvgBuilder.renderUmlActionPins(
    pins: List<UmlPin>,
    w: Float,
    h: Float,
    bottomReserve: Float = 0f,
    deciderPinIds: Set<String> = emptySet(),
) {
    if (pins.isEmpty()) return
    for (direction in UmlPinDirection.entries) {
        val placed = UmlPinLayout.sideCentres(capped = pins, direction = direction, w = w, h = h, bottomReserve = bottomReserve)
        if (placed.isEmpty()) continue
        val isInput = direction == UmlPinDirection.IN
        for ((pin, centre) in placed) {
            val (cx, cy) = centre
            if (pin.id in deciderPinIds) {
                // Wave D7: the decider pin of a clause or loop is a diamond.
                val d = UmlStructuredControlGeometry.DECIDER_PIN_SIZE / 2f
                tag(
                    name = "polygon",
                    attrs =
                        mapOf(
                            "id" to pin.id,
                            "points" to
                                "${fmt(cx)},${fmt(cy - d)} ${fmt(cx + d)},${fmt(cy)} ${fmt(cx)},${fmt(cy + d)} ${fmt(cx - d)},${fmt(cy)}",
                            "fill" to "#555555",
                            "stroke" to "#555555",
                            "class" to "kuml-action kuml-uml-pin kuml-decider-pin",
                            "data-pin-direction" to if (isInput) "in" else "out",
                        ),
                )
            } else {
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "id" to pin.id, // SvgBuilder escapes attribute values itself
                            "x" to fmt(cx - UmlPin.SIZE / 2f),
                            "y" to fmt(cy - UmlPin.SIZE / 2f),
                            "width" to fmt(UmlPin.SIZE),
                            "height" to fmt(UmlPin.SIZE),
                            "class" to "kuml-action kuml-uml-pin" + pinKindClass(pin),
                            "data-pin-direction" to if (isInput) "in" else "out",
                        ) + pinKindAttrs(pin),
                )
            }
            val inner = UmlPin.SIZE / 2f + UML_PIN_LABEL_GAP
            var labelX = if (isInput) cx + inner else cx - inner
            if (pin.isException && !isInput) {
                exceptionTriangle(tx = labelX - 3f, cy = cy)
                labelX -= UML_PIN_EXCEPTION_ROOM
            }
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-body kuml-uml-pin-label",
                        "x" to fmt(labelX),
                        "y" to fmt(cy + 4f),
                        "text-anchor" to if (isInput) "start" else "end",
                    ),
            ) {
                text(pin.displayLabel())
                // Wave D8: the full text of a value or action input pin as tooltip when the label is shortened.
                val full = pin.fullLabel()
                if ((pin.isValuePin || pin.isActionInputPin) && full != pin.displayLabel()) {
                    tag(name = "title", attrs = emptyMap()) { text(full) }
                }
            }
        }
    }
}

/** Extra CSS classes of a value pin or action input pin (wave D8). */
private fun pinKindClass(pin: UmlPin): String =
    when {
        pin.isValuePin -> " kuml-value-pin"
        pin.isActionInputPin -> " kuml-action-input-pin"
        else -> ""
    }

/** The `data-pin-kind` attribute of a value pin or action input pin (wave D8). */
private fun pinKindAttrs(pin: UmlPin): Map<String, String> =
    when {
        pin.isValuePin -> mapOf("data-pin-kind" to "value")
        pin.isActionInputPin -> mapOf("data-pin-kind" to "action-input")
        else -> emptyMap()
    }

internal fun renderUmlTimingLifeline(
    element: UmlTimingLifeline,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val labelW = 80f
    val padR = 16f // right padding so the step-line doesn't touch the frame border
    val plotX = labelW
    val plotW = w - labelW - padR
    val stateCount = element.states.size.coerceAtLeast(1)
    val axisH = 20f // reserved height at the bottom for the X (time) axis
    val rowH = (h - 20f - axisH) / stateCount
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-timing-frame"))

        // Y-axis: state labels
        for ((i, state) in element.states.withIndex()) {
            val cy = 20f + i * rowH + rowH / 2f + 4f
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(labelW - 4f), "y" to fmt(cy), "text-anchor" to "end"),
            ) { text(state) }
        }

        // Title
        tag(
            name = "text",
            attrs = mapOf("class" to "kuml-title", "x" to fmt(labelW / 2f), "y" to "14", "text-anchor" to "middle"),
        ) { text(element.name) }

        // Step-line through ticks + X-axis
        if (element.timeline.isNotEmpty()) {
            val stateIndex = element.states.withIndex().associate { (i, s) -> s to i }
            val maxT = (element.timeline.maxOf { it.t }).coerceAtLeast(1)
            val sx: (Int) -> Float = { t -> plotX + (t.toFloat() / maxT) * plotW }
            val sy: (String) -> Float = { state ->
                val idx = stateIndex[state] ?: 0
                20f + idx * rowH + rowH / 2f
            }
            val path = StringBuilder("M ")
            element.timeline.forEachIndexed { i, tick ->
                val px = sx(tick.t)
                val py = sy(tick.state)
                if (i == 0) {
                    path.append("${fmt(px)} ${fmt(py)}")
                } else {
                    val prev = element.timeline[i - 1]
                    path.append(" H ${fmt(px)} V ${fmt(py)}")
                    // suppress unused-variable false positive
                    @Suppress("UNUSED_VARIABLE")
                    val unused = prev
                }
            }
            tag(name = "path", attrs = mapOf("d" to path.toString(), "class" to "kuml-timing-line"))

            // X-axis: horizontal separator line + per-tick marks and labels
            val axisY = h - axisH
            tag(
                name = "line",
                attrs =
                    mapOf(
                        "x1" to fmt(plotX),
                        "y1" to fmt(axisY),
                        "x2" to fmt(w),
                        "y2" to fmt(axisY),
                        "class" to "kuml-edge",
                    ),
            )
            val tValues =
                element.timeline
                    .map { it.t }
                    .distinct()
                    .sorted()
            tValues.forEachIndexed { idx, t ->
                val px = sx(t)
                tag(
                    name = "line",
                    attrs =
                        mapOf(
                            "x1" to fmt(px),
                            "y1" to fmt(axisY),
                            "x2" to fmt(px),
                            "y2" to fmt(axisY + 4f),
                            "class" to "kuml-edge",
                        ),
                )
                // Shift anchor to "end" for the rightmost tick so label stays inside frame
                val anchor = if (idx == tValues.lastIndex) "end" else "middle"
                tag(
                    name = "text",
                    attrs =
                        mapOf(
                            "class" to "kuml-small",
                            "x" to fmt(px),
                            "y" to fmt(h - 4f),
                            "text-anchor" to anchor,
                        ),
                ) { text("$t") }
            }
        }
    }
}

internal fun renderUmlInteractionOverviewFrame(
    element: UmlInteractionOverviewFrame,
    layout: NodeLayout,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        when (element.kind) {
            UmlInteractionFrameKind.INTERACTION_REF -> {
                tag(
                    name = "rect",
                    attrs = mapOf("width" to fmt(w), "height" to fmt(h), "rx" to "6", "ry" to "6", "class" to "kuml-frame"),
                )
                tag(
                    name = "text",
                    attrs = mapOf("class" to "kuml-small", "x" to "8", "y" to "16"),
                ) { text("ref") }
                tag(
                    name = "text",
                    attrs = mapOf("class" to "kuml-title", "x" to fmt(w / 2f), "y" to fmt(h / 2f + 5f), "text-anchor" to "middle"),
                ) { text(element.name) }
            }
            UmlInteractionFrameKind.INITIAL ->
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "10", "class" to "kuml-pseudostate"),
                )
            UmlInteractionFrameKind.FINAL -> {
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "12", "class" to "kuml-final-outer"),
                )
                tag(
                    name = "circle",
                    attrs = mapOf("cx" to fmt(w / 2f), "cy" to fmt(h / 2f), "r" to "6", "class" to "kuml-pseudostate"),
                )
            }
            UmlInteractionFrameKind.DECISION, UmlInteractionFrameKind.MERGE ->
                tag(
                    name = "polygon",
                    attrs =
                        mapOf(
                            "points" to "${fmt(w / 2f)},0 ${fmt(w)},${fmt(h / 2f)} ${fmt(w / 2f)},${fmt(h)} 0,${fmt(h / 2f)}",
                            "class" to "kuml-decision",
                        ),
                )
        }
    }
}

private fun fmt(v: Float): String = fmt2(v)

/** The 3D cube of a node (also of a node instance): top, right side and front face, shared so both look the same. */
internal fun SvgBuilder.drawNodeBox(
    w: Float,
    h: Float,
    depth: Float,
) {
    // 3D cube illusion: a slanted parallelogram on top + right + front rectangle.
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to "0,$depth $depth,0 ${fmt(w)},0 ${fmt(w - depth)},$depth",
                "class" to "kuml-node-top",
            ),
    )
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to "${fmt(w - depth)},$depth ${fmt(w)},0 ${fmt(w)},${fmt(h - depth)} ${fmt(w - depth)},${fmt(h)}",
                "class" to "kuml-node-side",
            ),
    )
    tag(
        name = "rect",
        attrs =
            mapOf(
                "x" to "0",
                "y" to fmt(depth),
                "width" to fmt(w - depth),
                "height" to fmt(h - depth),
                "class" to "kuml-node",
            ),
    )
}

/** The dog-eared rectangle of an artifact (also of an artifact instance). */
internal fun SvgBuilder.drawArtifactBox(
    w: Float,
    h: Float,
    ear: Float,
) {
    // Rectangle with a dog-eared top-right corner.
    tag(
        name = "polygon",
        attrs =
            mapOf(
                "points" to "0,0 ${fmt(w - ear)},0 ${fmt(w)},$ear ${fmt(w)},${fmt(h)} 0,${fmt(h)}",
                "class" to "kuml-artifact",
            ),
    )
    tag(
        name = "polygon",
        attrs = mapOf("points" to "${fmt(w - ear)},0 ${fmt(w - ear)},$ear ${fmt(w)},$ear", "class" to "kuml-artifact-ear"),
    )
}
