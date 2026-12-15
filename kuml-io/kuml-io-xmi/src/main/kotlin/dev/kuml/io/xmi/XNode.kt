package dev.kuml.io.xmi

/** Intermediate XML element. References point to nodes, so they resolve by construction. */
internal class XNode(
    val tag: String,
    xmiType: String,
    val rawId: String,
) {
    /** Only the builder changes it, before the tree is handed to the id assigner. */
    var xmiType: String = xmiType
        internal set

    /** Assigned by [XmiIdAssigner]. */
    var xmiId: String = ""

    /** Attributes besides `xmi:type` and `xmi:id`, in insertion order. Values are raw (the emitter escapes). */
    val attributes: MutableList<Pair<String, String>> = mutableListOf()
    val children: MutableList<XChild> = mutableListOf()

    fun add(node: XNode) {
        children += XChild.Element(node)
    }

    fun ref(
        tag: String,
        target: XNode,
    ) {
        children += XChild.Ref(tag = tag, target = target)
    }
}

internal sealed interface XChild {
    data class Element(
        val node: XNode,
    ) : XChild

    /** `<tag xmi:idref="…"/>` */
    class Ref(
        val tag: String,
        val target: XNode,
    ) : XChild

    /** A reference to an element of another document. */
    data class Href(
        val tag: String,
        val xmiType: String,
        val href: String,
    ) : XChild

    /** `<tag>value</tag>` */
    data class Text(
        val tag: String,
        val value: String,
    ) : XChild
}
