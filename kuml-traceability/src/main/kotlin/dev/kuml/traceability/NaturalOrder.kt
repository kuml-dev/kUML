package dev.kuml.traceability

/** Locale-independent order in which digit runs compare by value: `R-2` before `R-10`. */
internal object NaturalOrder : Comparator<String> {
    override fun compare(
        a: String,
        b: String,
    ): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val digitsA = a[i] in '0'..'9'
            val digitsB = b[j] in '0'..'9'
            if (digitsA && digitsB) {
                val endA = digitEnd(text = a, from = i)
                val endB = digitEnd(text = b, from = j)
                val numberA = a.substring(i, endA).trimStart('0')
                val numberB = b.substring(j, endB).trimStart('0')
                if (numberA.length != numberB.length) return numberA.length.compareTo(numberB.length)
                val byValue = numberA.compareTo(numberB)
                if (byValue != 0) return byValue
                i = endA
                j = endB
            } else {
                if (a[i] != b[j]) return a[i].compareTo(b[j])
                i++
                j++
            }
        }
        val byRest = (a.length - i).compareTo(b.length - j)
        // `R-1` and `R-01` are equal by value: fall back to the plain order so the result stays total.
        return if (byRest != 0) byRest else a.compareTo(b)
    }

    private fun digitEnd(
        text: String,
        from: Int,
    ): Int {
        var end = from
        while (end < text.length && text[end] in '0'..'9') end++
        return end
    }
}
