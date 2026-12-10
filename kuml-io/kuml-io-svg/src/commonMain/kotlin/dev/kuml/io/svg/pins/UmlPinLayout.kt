package dev.kuml.io.svg.pins

import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * Box-local pin-square centres of UML action pins (UML-0074). Shared by the pin drawing in the node renderer and by the
 * edge-to-pin binding (UML-0075), so both always agree on where a pin sits.
 */
internal object UmlPinLayout {
    /**
     * The pins of [capped] with direction [direction] and, in the same order, their box-local centres on a [w] x [h]
     * box: input pins on the left side, output pins on the right side. [capped] must already be cut to
     * [UmlPin.MAX_PER_ACTION].
     */
    fun sideCentres(
        capped: List<UmlPin>,
        direction: UmlPinDirection,
        w: Float,
        h: Float,
    ): List<Pair<UmlPin, Pair<Float, Float>>> {
        val onSide = capped.filter { it.direction == direction }
        if (onSide.isEmpty()) return emptyList()
        val centres =
            PinGeometry.centres(
                count = onSide.size,
                face = if (direction == UmlPinDirection.IN) PinFace.LEFT else PinFace.RIGHT,
                w = w,
                h = h,
                pad = UmlPin.EDGE_PAD,
            )
        return onSide.zip(centres)
    }
}
