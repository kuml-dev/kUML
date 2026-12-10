package dev.kuml.io.svg.pins

/** The side of a box a pin sits on; used by [PinGeometry], independent of SysML 2 or UML pin types. */
internal enum class PinFace { LEFT, RIGHT, TOP, BOTTOM }

/** Pin-square positions shared by the SysML 2 action pins and the UML action pins (UML-0074). */
internal object PinGeometry {
    /**
     * Local (node-relative) centres of [count] pin squares on [face] of a [w] x [h] box. Left and right pins are
     * spread along the height, top and bottom pins along the width, between [pad] and the far end minus [pad]; one
     * pin sits in the middle.
     */
    fun centres(
        count: Int,
        face: PinFace,
        w: Float,
        h: Float,
        pad: Float,
    ): List<Pair<Float, Float>> {
        val vertical = face == PinFace.LEFT || face == PinFace.RIGHT
        val length = if (vertical) h else w
        val usable = length - 2f * pad
        val step = if (count <= 1) 0f else usable / (count - 1)
        return (0 until count).map { i ->
            val along = if (count == 1) length / 2f else pad + step * i
            when (face) {
                PinFace.LEFT -> 0f to along
                PinFace.RIGHT -> w to along
                PinFace.TOP -> along to 0f
                PinFace.BOTTOM -> along to h
            }
        }
    }
}
