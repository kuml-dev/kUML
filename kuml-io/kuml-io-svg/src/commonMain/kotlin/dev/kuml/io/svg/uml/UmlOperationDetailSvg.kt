package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.bridge.UmlOperationDetailGeometry
import dev.kuml.uml.UmlOperation

/** Looks up the detail lines of an operation (UML-0050); the default draws none. */
internal typealias OperationDetails = (UmlOperation) -> List<String>

internal val NO_OPERATION_DETAILS: OperationDetails = { emptyList() }

/**
 * Draws the detail lines of [op] under its signature (UML-0050), indented, in the muted small style, and returns the
 * new baseline. The line with the parameter sets carries the class `uml-operation-parameter-sets`, the one with the
 * methods `uml-operation-methods`; both carry `data-operation-id`.
 */
internal fun SvgBuilder.operationDetailLines(
    op: UmlOperation,
    lines: List<String>,
    x: Float,
    cy: Float,
): Float {
    var y = cy
    for (line in lines) {
        val kind = if (line.startsWith("{parameterSets:")) "uml-operation-parameter-sets" else "uml-operation-methods"
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-small $kind",
                    "data-operation-id" to
                        dev.kuml.io.svg
                            .xmlEscapeAttr(op.id),
                    "x" to fmt2(x + UmlOperationDetailGeometry.INDENT),
                    "y" to fmt2(y),
                ),
        ) { text(line) }
        y += UmlOperationDetailGeometry.LINE_H
    }
    return y
}
