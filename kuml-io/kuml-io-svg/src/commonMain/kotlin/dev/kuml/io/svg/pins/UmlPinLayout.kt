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
     * [UmlPin.MAX_PER_ACTION]. [bottomReserve] is a strip at the bottom that the pins avoid (call behavior actions,
     * UML-0089); the pins are spread over the height without it.
     */
    fun sideCentres(
        capped: List<UmlPin>,
        direction: UmlPinDirection,
        w: Float,
        h: Float,
        bottomReserve: Float = 0f,
    ): List<Pair<UmlPin, Pair<Float, Float>>> {
        val onSide = capped.filter { it.direction == direction }
        if (onSide.isEmpty()) return emptyList()
        val centres =
            PinGeometry.centres(
                count = onSide.size,
                face = if (direction == UmlPinDirection.IN) PinFace.LEFT else PinFace.RIGHT,
                w = w,
                h = maxOf(h - bottomReserve, 0f),
                pad = UmlPin.EDGE_PAD,
            )
        return onSide.zip(centres)
    }
}
