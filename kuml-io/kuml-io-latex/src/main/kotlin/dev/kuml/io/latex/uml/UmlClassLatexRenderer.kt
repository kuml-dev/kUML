package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.escapeNoteText
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlOperationDetailGeometry
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.displayLine
import dev.kuml.uml.displayText
import dev.kuml.uml.headerText
import dev.kuml.uml.inheritedLine
import dev.kuml.uml.partLabel

/**
 * Emits the TikZ source for a single UML classifier — the three-compartment
 * class box that everyone recognises from textbooks: stereotype + name on
 * top, attributes in the middle, operations at the bottom.
 *
 * Layout-faithful: the outer rectangle lands at exactly the bounds the
 * layout engine produced (scaled). The internal compartment heights are
 * derived from the content — three equal thirds for full classes, halves
 * for interfaces with no attributes, etc. The MVP doesn't measure text,
 * so very long member names may overflow the box; that's a known
 * limitation, fixed in V2.x with a TeX-side `minimum width=…` hint.
 *
 * The layout's TOP-LEFT origin is the anchor point — we emit
 * `\node[anchor=north west]` so TikZ places the box at the same pixel
 * coords the SVG renderer uses.
 */
internal object UmlClassLatexRenderer {
    fun render(
        classifier: UmlClassifier,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        showVisibility: Boolean = true,
        inherited: UmlInheritedMembers? = null,
        operationDetails: (UmlOperation) -> List<String> = { emptyList() },
    ) {
        when (classifier) {
            is UmlClass ->
                renderClass(
                    cls = classifier,
                    nodeId = nodeId,
                    layout = layout,
                    options = options,
                    out = out,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlDataType ->
                renderDataType(
                    dataType = classifier,
                    nodeId = nodeId,
                    layout = layout,
                    options = options,
                    out = out,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlInterface ->
                renderInterface(
                    iface = classifier,
                    nodeId = nodeId,
                    layout = layout,
                    options = options,
                    out = out,
                    showVisibility = showVisibility,
                    inherited = inherited,
                    operationDetails = operationDetails,
                )
            is UmlEnumeration -> renderEnum(enum = classifier, nodeId = nodeId, layout = layout, options = options, out = out)
            else -> renderFallback(nodeId = nodeId, layout = layout, options = options, out = out, label = classifier.name)
        }
    }

    /** Empty rectangle with a single centred label — used for unsupported types. */
    fun renderFallback(
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        label: String,
    ) {
        val (x, y) = topLeft(layout)
        val w = layout.bounds.size.width
        val h = layout.bounds.size.height
        with(out) {
            appendLine(
                "${options.indent}\\node[kuml-class, anchor=north west, " +
                    "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                    "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
            )
            appendLine(
                "${options.indent}\\node[kuml-classname] at (${tikzId(nodeId)}.center) {${escapeLatex(label)}};",
            )
        }
    }

    /**
     * Wave 58: the box of [renderFallback] with the line of the further partitions above the name. Both texts are
     * control-stripped and escaped here.
     */
    fun renderActivityBox(
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        label: String,
        partitionLine: String,
    ) {
        val (x, y) = topLeft(layout)
        out.appendLine(
            "${options.indent}\\node[kuml-class, anchor=north west, " +
                "minimum width=${fmtCoord(layout.bounds.size.width)}pt, minimum height=${fmtCoord(layout.bounds.size.height)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
        )
        out.appendLine(
            "${options.indent}\\node[kuml-stereotype] at ([yshift=7pt]${tikzId(nodeId)}.center) " +
                "{${escapeLatex(stripControl(partitionLine))}};",
        )
        out.appendLine(
            "${options.indent}\\node[kuml-classname] at ([yshift=-7pt]${tikzId(nodeId)}.center) {${escapeLatex(stripControl(label))}};",
        )
    }

    /**
     * UML-0073: an instance specification is a box with the underlined header `name : Classifier`, `: Classifier` when
     * anonymous and `name` alone without a classifier name. Slots are not drawn (known limit).
     */
    fun renderInstance(
        instance: UmlInstanceSpecification,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val (x, y) = topLeft(layout)
        val w = layout.bounds.size.width
        val h = layout.bounds.size.height
        val header = instance.headerText
        out.appendLine(
            "${options.indent}\\node[kuml-class, anchor=north west, " +
                "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
        )
        out.appendLine(
            "${options.indent}\\node[kuml-classname] at (${tikzId(nodeId)}.center) " +
                "{\\underline{${escapeLatex(stripControl(header))}}};",
        )
    }

    /** UML-0016: the `^` lines of the inherited attributes of [id]; empty when [inherited] is `null` (switch off). */
    private fun inheritedAttributeLines(
        inherited: UmlInheritedMembers?,
        id: String,
        showVisibility: Boolean,
    ): List<String> = inherited?.attributesOf(id).orEmpty().map { inheritedLine(it.property.displayLine(showVisibility = showVisibility)) }

    /** UML-0016: the `^` lines of the inherited operations of [id]; empty when [inherited] is `null` (switch off). */
    private fun inheritedOperationLines(
        inherited: UmlInheritedMembers?,
        id: String,
        showVisibility: Boolean,
    ): List<String> = inherited?.operationsOf(id).orEmpty().map { inheritedLine(it.operation.displayLine(showVisibility = showVisibility)) }

    /** The operation compartment: the signatures, the UML-0050 detail lines under them, then the inherited lines. */
    private class OperationLines(
        val lines: List<String>,
        val detailIndexes: Set<Int>,
    )

    private fun operationLines(
        operations: List<UmlOperation>,
        showVisibility: Boolean,
        operationDetails: (UmlOperation) -> List<String>,
        inheritedLines: List<String>,
    ): OperationLines {
        val lines = mutableListOf<String>()
        val details = mutableSetOf<Int>()
        for (op in operations) {
            lines += op.displayLine(showVisibility = showVisibility)
            for (detail in operationDetails(op)) {
                details += lines.size
                lines += detail
            }
        }
        lines += inheritedLines
        return OperationLines(lines = lines, detailIndexes = details)
    }

    private fun renderClass(
        cls: UmlClass,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        showVisibility: Boolean,
        inherited: UmlInheritedMembers?,
        operationDetails: (UmlOperation) -> List<String>,
    ) {
        val attrLines =
            cls.attributes.map { it.displayLine(showVisibility = showVisibility) } +
                inheritedAttributeLines(inherited = inherited, id = cls.id, showVisibility = showVisibility)
        val ops =
            operationLines(
                operations = cls.operations,
                showVisibility = showVisibility,
                operationDetails = operationDetails,
                inheritedLines = inheritedOperationLines(inherited = inherited, id = cls.id, showVisibility = showVisibility),
            )
        val opLines = ops.lines
        val hasAttrs = attrLines.isNotEmpty()
        val hasOps = opLines.isNotEmpty()
        renderCompartmented(
            nodeId = nodeId,
            layout = layout,
            options = options,
            out = out,
            stereotypes = cls.stereotypes,
            headerName = cls.name,
            headerIsAbstract = cls.isAbstract,
            attributes = attrLines,
            operations = opLines,
            operationDetailIndexes = ops.detailIndexes,
            showAttributesCompartment = hasAttrs,
            showOperationsCompartment = hasOps,
            parts = cls.parts,
        )
        if (cls.templateParameters.isNotEmpty()) {
            appendTemplateBox(params = cls.templateParameters, nodeId = nodeId, options = options, out = out)
        }
    }

    /** UML-0003, UML-0040: the dashed parameter box on the top right corner of a template class, interface or enumeration. */
    private fun appendTemplateBox(
        params: List<UmlTemplateParameter>,
        nodeId: NodeId,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val shift = fmtCoord(UmlTemplateGeometry.TEMPLATE_OUT)
        val lines = params.joinToString("\\\\") { escapeLatex(stripControl(it.displayText())) }
        out.appendLine(
            "${options.indent}\\node[draw, dashed, fill=white, anchor=north east, align=left, inner sep=3pt, " +
                "font=\\sffamily\\footnotesize] at ([xshift=${shift}pt,yshift=${shift}pt]${tikzId(nodeId)}.north east) {$lines};",
        )
    }

    private fun renderDataType(
        dataType: UmlDataType,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        showVisibility: Boolean,
        inherited: UmlInheritedMembers?,
        operationDetails: (UmlOperation) -> List<String>,
    ) {
        val dataTypeAttrs =
            dataType.attributes.map { it.displayLine(showVisibility = showVisibility) } +
                inheritedAttributeLines(inherited = inherited, id = dataType.id, showVisibility = showVisibility)
        val dataTypeOpLines =
            operationLines(
                operations = dataType.operations,
                showVisibility = showVisibility,
                operationDetails = operationDetails,
                inheritedLines = inheritedOperationLines(inherited = inherited, id = dataType.id, showVisibility = showVisibility),
            )
        val dataTypeOps = dataTypeOpLines.lines
        renderCompartmented(
            nodeId = nodeId,
            layout = layout,
            options = options,
            out = out,
            stereotypes = listOf("dataType") + dataType.stereotypes,
            headerName = dataType.name,
            headerIsAbstract = dataType.isAbstract,
            attributes = dataTypeAttrs,
            operations = dataTypeOps,
            operationDetailIndexes = dataTypeOpLines.detailIndexes,
            showAttributesCompartment = dataTypeAttrs.isNotEmpty(),
            showOperationsCompartment = dataTypeOps.isNotEmpty(),
        )
        if (dataType.templateParameters.isNotEmpty()) {
            appendTemplateBox(params = dataType.templateParameters, nodeId = nodeId, options = options, out = out)
        }
    }

    private fun renderInterface(
        iface: UmlInterface,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        showVisibility: Boolean,
        inherited: UmlInheritedMembers?,
        operationDetails: (UmlOperation) -> List<String>,
    ) {
        val ifaceAttrs =
            iface.attributes.map { it.displayLine(showVisibility = showVisibility) } +
                inheritedAttributeLines(inherited = inherited, id = iface.id, showVisibility = showVisibility)
        val ifaceOpLines =
            operationLines(
                operations = iface.operations,
                showVisibility = showVisibility,
                operationDetails = operationDetails,
                inheritedLines = inheritedOperationLines(inherited = inherited, id = iface.id, showVisibility = showVisibility),
            )
        val ifaceOps = ifaceOpLines.lines
        renderCompartmented(
            nodeId = nodeId,
            layout = layout,
            options = options,
            out = out,
            stereotypes = listOf("interface") + iface.stereotypes,
            headerName = iface.name,
            headerIsAbstract = iface.isAbstract,
            attributes = ifaceAttrs,
            operations = ifaceOps,
            operationDetailIndexes = ifaceOpLines.detailIndexes,
            showAttributesCompartment = ifaceAttrs.isNotEmpty(),
            showOperationsCompartment = ifaceOps.isNotEmpty(),
        )
        if (iface.templateParameters.isNotEmpty()) {
            appendTemplateBox(params = iface.templateParameters, nodeId = nodeId, options = options, out = out)
        }
    }

    private fun renderEnum(
        enum: UmlEnumeration,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        renderCompartmented(
            nodeId = nodeId,
            layout = layout,
            options = options,
            out = out,
            stereotypes = listOf("enumeration") + enum.stereotypes,
            headerName = enum.name,
            headerIsAbstract = enum.isAbstract,
            attributes = enum.literals.map { it.name },
            operations = emptyList(),
            showAttributesCompartment = enum.literals.isNotEmpty(),
            showOperationsCompartment = false,
        )
        if (enum.templateParameters.isNotEmpty()) {
            appendTemplateBox(params = enum.templateParameters, nodeId = nodeId, options = options, out = out)
        }
    }

    /**
     * Generic compartmented classifier emitter — drives all three classifier
     * variants. The compartment count adapts: 1 (header only), 2 (header +
     * one body), or 3 (full UML class box).
     */
    @Suppress("LongParameterList")
    private fun renderCompartmented(
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        stereotypes: List<String>,
        headerName: String,
        headerIsAbstract: Boolean,
        attributes: List<String>,
        operations: List<String>,
        showAttributesCompartment: Boolean,
        showOperationsCompartment: Boolean,
        parts: List<UmlPart> = emptyList(),
        operationDetailIndexes: Set<Int> = emptySet(),
    ) {
        val (x, y) = topLeft(layout)
        val w = layout.bounds.size.width
        val h = layout.bounds.size.height
        val nodeName = tikzId(nodeId)

        // Outer frame. Layout Y points DOWN; TikZ Y points UP. We negate Y
        // on emission so the box anchors at the same visual top-left.
        with(out) {
            appendLine(
                "${options.indent}\\node[kuml-class, anchor=north west, " +
                    "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                    "($nodeName) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
            )
        }

        // Compartment heights — proportional, sums to h.
        val compartments = mutableListOf<Float>()
        compartments += HEADER_RATIO
        if (showAttributesCompartment) compartments += ATTR_RATIO
        if (showOperationsCompartment) compartments += OP_RATIO
        val total = compartments.sum()
        // UML-0069: the parts compartment sits at the bottom of the box with the measures the layout reserved for it
        // (the size provider's PART_* constants); the other compartments share what is left. The box is never grown.
        val partsH = if (parts.isEmpty()) 0f else partsCompartmentHeight(parts.size)
        val bodyH = if (parts.isEmpty()) h else maxOf(h - partsH, MIN_BODY_H_WITH_PARTS)
        val heights = compartments.map { bodyH * (it / total) }

        // Track running top-y in TikZ coords (y points DOWN in layout, so we
        // subtract going down the box).
        var cursorY = y
        val nameLine = formatClassHeader(stereotypes = stereotypes, name = headerName)

        // Header compartment.
        val headerH = heights[0]
        appendCompartmentLabel(
            out = out,
            options = options,
            cx = x + w / 2f,
            cyTop = cursorY,
            height = headerH,
            text = nameLine,
            style = if (headerIsAbstract) "kuml-classname-abstract" else "kuml-classname",
        )
        cursorY += headerH

        // Divider after header (if there's a body).
        var heightIdx = 1
        if (showAttributesCompartment) {
            appendDivider(out = out, options = options, x = x, y = cursorY, w = w)
            val ch = heights[heightIdx++]
            appendCompartmentText(out = out, options = options, x = x, yTop = cursorY, w = w, h = ch, lines = attributes)
            cursorY += ch
        }
        if (showOperationsCompartment) {
            appendDivider(out = out, options = options, x = x, y = cursorY, w = w)
            val ch = heights[heightIdx]
            appendCompartmentText(
                out = out,
                options = options,
                x = x,
                yTop = cursorY,
                w = w,
                h = ch,
                lines = operations,
                detailIndexes = operationDetailIndexes,
            )
        }
        if (parts.isNotEmpty()) {
            appendParts(out = out, options = options, x = x, yDivider = y + h - partsH, w = w, parts = parts)
        }
    }

    /** Height of the parts compartment for [count] parts, as reserved by the layout's size provider. */
    internal fun partsCompartmentHeight(count: Int): Float =
        UmlContentSizeProvider.PART_TOP_GAP + count * UmlContentSizeProvider.PART_H +
            (count - 1) * UmlContentSizeProvider.PART_GAP + UmlContentSizeProvider.PART_BOTTOM_PAD

    /**
     * UML-0069: the divider and one box per part, stacked. Each box is as wide as the class minus the side padding and
     * carries `name : Type [multiplicity]` (the label shared with the SVG renderer). Known limits: a label wider than
     * the box overflows it, row layouts and the connectors between parts are not drawn.
     */
    private fun appendParts(
        out: StringBuilder,
        options: LatexRenderOptions,
        x: Float,
        yDivider: Float,
        w: Float,
        parts: List<UmlPart>,
    ) {
        appendDivider(out = out, options = options, x = x, y = yDivider, w = w)
        val boxW = maxOf(w - 2 * UmlContentSizeProvider.PART_SIDE_PAD, 0f)
        var top = yDivider + UmlContentSizeProvider.PART_TOP_GAP
        for (part in parts) {
            out.appendLine(
                "${options.indent}\\node[draw, line width=0.6pt, anchor=north west, inner sep=0pt, " +
                    "minimum width=${fmtCoord(boxW)}pt, minimum height=${fmtCoord(UmlContentSizeProvider.PART_H)}pt, " +
                    "font=\\sffamily\\footnotesize] " +
                    "at (${fmtCoord(x + UmlContentSizeProvider.PART_SIDE_PAD)}pt, ${fmtCoord(-top)}pt) " +
                    "{${escapeLatex(stripControl(partLabel(part)))}};",
            )
            top += UmlContentSizeProvider.PART_H + UmlContentSizeProvider.PART_GAP
        }
    }

    // ─── Compartment helpers ─────────────────────────────────────────────────

    private fun appendCompartmentLabel(
        out: StringBuilder,
        options: LatexRenderOptions,
        cx: Float,
        cyTop: Float,
        height: Float,
        text: String,
        style: String,
    ) {
        // Centre the label inside the compartment band.
        val cy = cyTop + height / 2f
        out.appendLine(
            "${options.indent}\\node[$style, anchor=center] at " +
                "(${fmtCoord(cx)}pt, ${fmtCoord(-cy)}pt) {$text};",
        )
    }

    private fun appendCompartmentText(
        out: StringBuilder,
        options: LatexRenderOptions,
        x: Float,
        yTop: Float,
        w: Float,
        h: Float,
        lines: List<String>,
        detailIndexes: Set<Int> = emptySet(),
    ) {
        if (lines.isEmpty()) return
        // Stack lines top-to-bottom with vertical centring inside the band.
        val lineHeight = h / (lines.size + 1).coerceAtLeast(2)
        for ((i, line) in lines.withIndex()) {
            val ly = yTop + lineHeight * (i + 1)
            if (i in detailIndexes) {
                // UML-0050: indented, smaller and muted; `{`, `}` and `|` of the text are escaped.
                out.appendLine(
                    "${options.indent}\\node[kuml-feature, anchor=west, font=\\sffamily\\scriptsize, text=black!60] at " +
                        "(${fmtCoord(x + INNER_PAD + UmlOperationDetailGeometry.INDENT)}pt, ${fmtCoord(-ly)}pt) " +
                        "{${escapeNoteText(line).replace("|", "\\textbar{}")}};",
                )
                continue
            }
            out.appendLine(
                "${options.indent}\\node[kuml-feature, anchor=west] at " +
                    "(${fmtCoord(x + INNER_PAD)}pt, ${fmtCoord(-ly)}pt) {${escapeLatex(line)}};",
            )
        }
        // (Width `w` is currently used only by the frame; kept on the
        // signature so the geometry stays explicit and refactors are local.)
        @Suppress("UNUSED_PARAMETER")
        val ignored = w
    }

    private fun appendDivider(
        out: StringBuilder,
        options: LatexRenderOptions,
        x: Float,
        y: Float,
        w: Float,
    ) {
        out.appendLine(
            "${options.indent}\\draw[line width=0.4pt] " +
                "(${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) -- " +
                "(${fmtCoord(x + w)}pt, ${fmtCoord(-y)}pt);",
        )
    }

    // ─── Member formatting ───────────────────────────────────────────────────

    private fun formatClassHeader(
        stereotypes: List<String>,
        name: String,
    ): String {
        // Stereotypes go on a single line above the name, both inside one
        // `\node` so vertical centring is one anchor instead of two.
        val name0 = escapeLatex(name)
        if (stereotypes.isEmpty()) return name0
        val stereo =
            stereotypes.joinToString(" ") {
                "\\guillemotleft{}${escapeLatex(it)}\\guillemotright{}"
            }
        return "\\begin{tabular}{c}\\textit{\\small $stereo}\\\\\\textbf{$name0}\\end{tabular}"
    }

    // ─── Coordinate helpers ──────────────────────────────────────────────────

    private fun topLeft(layout: NodeLayout): Pair<Float, Float> {
        // Layout origin is top-left of the bounds box. TikZ Y points up, so
        // we render at (x, -y) when emitting — but we return the layout-space
        // origin here so the rest of the code can do arithmetic in layout coords.
        return layout.bounds.origin.x to layout.bounds.origin.y
    }

    private const val MIN_BODY_H_WITH_PARTS: Float = 30f
    private const val INNER_PAD: Float = 6f
    private const val HEADER_RATIO: Float = 1.0f
    private const val ATTR_RATIO: Float = 1.0f
    private const val OP_RATIO: Float = 1.0f
}
