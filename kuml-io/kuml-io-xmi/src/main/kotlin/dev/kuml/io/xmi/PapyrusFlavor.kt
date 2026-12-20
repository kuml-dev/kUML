package dev.kuml.io.xmi

/**
 * Turns the OMG document into the form Eclipse UML2 (and with it Papyrus) reads. Eclipse UML2 does not know the
 * UML 2.5.1 namespace, and it models some composite properties of the specification as plain references to an element
 * that another property owns. Rewrites the tree in place; must run before [XmiIdAssigner].
 */
internal object PapyrusFlavor {
    const val UML_NS = "http://www.eclipse.org/uml2/5.0.0/UML"
    private const val PRIMITIVE_TYPES = "pathmap://UML_LIBRARIES/UMLPrimitiveTypes.library.uml#"
    private const val UML_METAMODEL = "pathmap://UML_METAMODELS/UML.metamodel.uml"

    /** Containment feature of the specification to the Eclipse feature that owns the element instead. */
    private val OWNING_FEATURE =
        mapOf(
            "guard" to ("uml:Constraint" to "ownedRule"),
            "metaclassReference" to ("uml:ElementImport" to "elementImport"),
        )

    fun apply(root: XNode) {
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty()) {
            val node = pending.removeLast()
            val rewritten = node.children.flatMap { child -> rewrite(child) }
            node.children.clear()
            node.children.addAll(rewritten)
            rewritten.filterIsInstance<XChild.Element>().forEach { pending.addLast(it.node) }
        }
    }

    private fun rewrite(child: XChild): List<XChild> =
        when (child) {
            is XChild.Element -> owned(child)
            // `coveredBy` is the other end of `covered`; Eclipse adds it itself, writing both gives it two values.
            is XChild.Ref -> if (child.tag == "coveredBy") emptyList() else listOf(child)
            is XChild.Href -> listOf(child.copy(href = href(child.href)))
            is XChild.Text -> listOf(child)
        }

    private fun owned(child: XChild.Element): List<XChild> {
        val node = child.node
        val (xmiType, owningFeature) = OWNING_FEATURE[node.tag] ?: return listOf(child)
        // An activity edge guard is a value specification and stays where it is.
        if (node.xmiType != xmiType) return listOf(child)
        val feature = node.tag
        node.tag = owningFeature
        return listOf(child, XChild.Ref(tag = feature, target = node))
    }

    private fun href(href: String): String =
        when {
            href.startsWith(OmgXmi.PRIMITIVE_TYPES) -> PRIMITIVE_TYPES + href.removePrefix(OmgXmi.PRIMITIVE_TYPES)
            href.startsWith(OmgXmi.UML_METAMODEL) -> UML_METAMODEL + href.removePrefix(OmgXmi.UML_METAMODEL)
            else -> href
        }
}
