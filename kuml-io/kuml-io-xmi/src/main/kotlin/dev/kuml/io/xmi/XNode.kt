package dev.kuml.io.xmi

/**
 * Intermediate XML element. References point to nodes, so they resolve by construction.
 * An empty [xmiType] writes no `xmi:type` (a stereotype application has none).
 */
internal class XNode(
    tag: String,
    xmiType: String,
    val rawId: String,
) {
    /** Only the builder changes it (an inner activity moves from `packagedElement` to `ownedBehavior`), before the id assigner. */
    var tag: String = tag
        internal set

    /** Only the builder changes it, before the tree is handed to the id assigner. */
    var xmiType: String = xmiType
        internal set

    /** Assigned by [XmiIdAssigner]. */
    var xmiId: String = ""

    /** Attributes besides `xmi:type` and `xmi:id`, in insertion order. Values are raw (the emitter escapes). */
    val attributes: MutableList<Pair<String, String>> = mutableListOf()

    /**
     * Attributes whose value is the `xmi:id` of another node (stereotype applications: `base_Class="…"`).
     * Written before [attributes]. Names are constants or sanitised NCNames, never raw model text.
     */
    val refAttributes: MutableList<Pair<String, XNode>> = mutableListOf()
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
