package dev.kuml.io.xmi.reader

/** A qualified name: namespace URI (empty for none) and local name. */
internal data class XQName(
    val nsUri: String,
    val localName: String,
)

internal class XAttr(
    val nsUri: String,
    val localName: String,
    val value: String,
)

/** A parsed element. Plain data: the parser builds the tree iteratively, nothing resolves references. */
internal class XElement(
    val nsUri: String,
    val localName: String,
    val attributes: List<XAttr>,
    /** `xmi:type`, resolved with the namespace context of the element (prefixes are arbitrary). */
    val xmiType: XQName?,
    val line: Int,
    val parent: XElement?,
) {
    val children = ArrayList<XElement>()
    var text: StringBuilder? = null

    fun attr(
        localName: String,
        nsUri: String = "",
    ): String? = attributes.firstOrNull { it.localName == localName && it.nsUri == nsUri }?.value

    /** `xmi:id`, `xmi:idref` and the like: any XMI namespace version. */
    fun xmiAttr(localName: String): String? =
        attributes.firstOrNull { it.localName == localName && it.nsUri.startsWith(XMI_NS_PREFIX) }?.value

    fun textValue(): String? = text?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    fun childrenNamed(localName: String): List<XElement> = children.filter { it.localName == localName && it.nsUri.isEmpty() }

    fun childNamed(localName: String): XElement? = children.firstOrNull { it.localName == localName && it.nsUri.isEmpty() }

    companion object {
        const val XMI_NS_PREFIX = "http://www.omg.org/spec/XMI/"
    }
}
