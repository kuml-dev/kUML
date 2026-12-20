package dev.kuml.io.xmi

/**
 * Writes the XMI document. Tag and attribute names are constants of this module; user data only ever appears as
 * escaped attribute values or element text. There is never a DOCTYPE, an entity or a CDATA section.
 */
internal object XmlEmitter {
    fun emit(
        document: OmgDocument,
        umlNamespace: String,
    ): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<xmi:XMI xmlns:xmi=\"").append(OmgXmi.XMI_NS)
        out.append("\" xmlns:uml=\"").append(umlNamespace)
        // Prefixes are sanitised NCNames (see XmlNames), URIs are derived from them: no raw model text in the head.
        for ((prefix, uri) in document.namespaces) {
            out
                .append("\" xmlns:")
                .append(prefix)
                .append("=\"")
                .append(XmlEscaping.attr(uri))
        }
        out.append("\">\n")
        element(out = out, node = document.model, depth = 1)
        document.applications.forEach { element(out = out, node = it, depth = 1) }
        out.append("</xmi:XMI>\n")
        return out.toString()
    }

    private fun element(
        out: StringBuilder,
        node: XNode,
        depth: Int,
    ) {
        indent(out = out, depth = depth)
        out.append('<').append(node.tag)
        if (node.xmiType.isNotEmpty()) attribute(out = out, name = "xmi:type", value = node.xmiType)
        attribute(out = out, name = "xmi:id", value = node.xmiId)
        for ((name, target) in node.refAttributes) attribute(out = out, name = name, value = target.xmiId)
        for ((name, value) in node.attributes) attribute(out = out, name = name, value = value)
        if (node.children.isEmpty()) {
            out.append("/>\n")
            return
        }
        out.append(">\n")
        for (child in node.children) child(out = out, child = child, depth = depth + 1)
        indent(out = out, depth = depth)
        out.append("</").append(node.tag).append(">\n")
    }

    private fun child(
        out: StringBuilder,
        child: XChild,
        depth: Int,
    ) {
        when (child) {
            is XChild.Element -> element(out = out, node = child.node, depth = depth)
            is XChild.Ref -> {
                indent(out = out, depth = depth)
                out.append('<').append(child.tag)
                attribute(out = out, name = "xmi:idref", value = child.target.xmiId)
                out.append("/>\n")
            }
            is XChild.Href -> {
                indent(out = out, depth = depth)
                out.append('<').append(child.tag)
                attribute(out = out, name = "xmi:type", value = child.xmiType)
                attribute(out = out, name = "href", value = child.href)
                out.append("/>\n")
            }
            is XChild.Text -> {
                indent(out = out, depth = depth)
                out.append('<').append(child.tag).append('>')
                out.append(XmlEscaping.text(child.value))
                out.append("</").append(child.tag).append(">\n")
            }
        }
    }

    private fun attribute(
        out: StringBuilder,
        name: String,
        value: String,
    ) {
        out
            .append(' ')
            .append(name)
            .append("=\"")
            .append(XmlEscaping.attr(value))
            .append('"')
    }

    private fun indent(
        out: StringBuilder,
        depth: Int,
    ) {
        repeat(depth) { out.append("  ") }
    }
}
