package dev.kuml.io.xmi.reader

import dev.kuml.io.xmi.OmgXmi
import dev.kuml.io.xmi.Warnings

/** What a reference points to. References are resolved one step; nothing is ever loaded. */
internal sealed interface Ref {
    class Id(
        val id: String,
        val element: XElement,
    ) : Ref

    class Primitive(
        val name: String,
    ) : Ref

    class Metaclass(
        val name: String,
    ) : Ref

    data object External : Ref

    class Dangling(
        val id: String,
    ) : Ref
}

/**
 * Phase 1: ids, association member ends and stereotype applications. One iterative pass over the tree.
 * Reference syntaxes: `<f xmi:idref="x"/>`, `f="x y"`, `<f href="#x"/>`, `<f href="…PrimitiveTypes.xmi#String"/>`,
 * `<f href="…UML.xmi#Class"/>`. Any other `href` is not followed.
 */
internal class OmgImportIndex(
    private val limits: OmgXmiReadLimits,
    private val warnings: Warnings,
) {
    val byId = HashMap<String, XElement>()
    val memberEndIds = HashSet<String>()
    val profileElements = ArrayList<XElement>()

    /** Stereotype applications (elements of other namespaces beside the model) by the id their `base_*` attribute names. */
    val applicationsByBase = HashMap<String, MutableList<XElement>>()
    val applications = ArrayList<XElement>()
    private var referencesLeft = limits.maxReferences.toLong()

    private fun spend(count: Int = 1) {
        referencesLeft -= count
        if (referencesLeft < 0) throw OmgXmiImportException(message = "more than ${limits.maxReferences} references in the document")
    }

    fun build(
        root: XElement,
        applicationParent: XElement?,
    ) {
        val pending = ArrayDeque<XElement>()
        pending.addLast(root)
        while (pending.isNotEmpty()) {
            val element = pending.removeLast()
            val id = element.xmiAttr("id")
            if (id != null) {
                if (id.length > limits.maxIdLength) {
                    throw OmgXmiImportException(message = "xmi:id longer than ${limits.maxIdLength} characters at line ${element.line}")
                }
                if (byId.putIfAbsent(id, element) != null) {
                    warnings.warn("duplicate xmi:id '${warnings.safe(id)}' (line ${element.line}): references go to the first element")
                }
            }
            val type = element.xmiType
            if (type != null && type.nsUri == OmgXmi.UML_NS) {
                if (type.localName == "Association" || type.localName == "AssociationClass") collectMemberEnds(element)
                if (type.localName == "Profile") profileElements += element
            }
            for (i in element.children.indices.reversed()) pending.addLast(element.children[i])
        }
        if (applicationParent != null) {
            for (child in applicationParent.children) {
                val foreign = child.nsUri.isNotEmpty() && child.nsUri != OmgXmi.UML_NS && !child.nsUri.startsWith(XElement.XMI_NS_PREFIX)
                val base = child.attributes.filter { it.nsUri.isEmpty() && it.localName.startsWith("base_") }
                if (foreign && base.isNotEmpty()) {
                    applications += child
                    if (base.size >
                        1
                    ) {
                        warnings.warn(
                            "stereotype application '${warnings.safe(child.localName)}' has several base elements; the first is used",
                        )
                    }
                    applicationsByBase.getOrPut(base.first().value) { ArrayList() } += child
                }
            }
        }
    }

    private fun collectMemberEnds(association: XElement) {
        for (child in association.children) {
            if (child.localName != "memberEnd" || child.nsUri.isNotEmpty()) continue
            spend()
            child.xmiAttr("idref")?.let { memberEndIds += it.trim() }
            child.attr(localName = "href")?.takeIf { it.startsWith("#") }?.let { memberEndIds += it.substring(1).trim() }
        }
        association
            .attr(localName = "memberEnd")
            ?.splitToSequence(WHITESPACE)
            ?.filter { it.isNotEmpty() }
            ?.forEach {
                spend()
                memberEndIds += it
            }
    }

    private fun checkRefCount(
        count: Int,
        feature: String,
    ) {
        if (count > limits.maxReferencesPerFeature) {
            throw OmgXmiImportException(message = "more than ${limits.maxReferencesPerFeature} references in $feature")
        }
    }

    /** All references of [feature] on [owner], in document order (child elements first, then the attribute form). */
    fun refs(
        owner: XElement,
        feature: String,
        label: () -> String,
    ): List<Ref> {
        val result = ArrayList<Ref>()
        for (child in owner.children) {
            if (child.localName != feature || child.nsUri.isNotEmpty()) continue
            spend()
            val idref = child.xmiAttr("idref")
            val href = child.attr(localName = "href")
            when {
                idref != null -> result += resolve(id = idref.trim(), feature = feature, label = label)
                href != null -> result += resolveHref(href = href, feature = feature, label = label)
            }
        }
        checkRefCount(count = result.size, feature = feature)
        owner.attr(localName = feature)?.let { value ->
            for (id in value.splitToSequence(WHITESPACE).filter { it.isNotEmpty() }) {
                checkRefCount(count = result.size + 1, feature = feature)
                spend()
                result += resolve(id = id, feature = feature, label = label)
            }
        }
        return result
    }

    fun ref(
        owner: XElement,
        feature: String,
        label: () -> String,
    ): Ref? = refs(owner = owner, feature = feature, label = label).firstOrNull()

    private fun resolve(
        id: String,
        feature: String,
        label: () -> String,
    ): Ref {
        if (id.length > limits.maxIdLength) throw OmgXmiImportException(message = "reference longer than ${limits.maxIdLength} characters")
        val target = byId[id]
        if (target != null) return Ref.Id(id = id, element = target)
        warnings.warn("${label()}: reference '$feature' to '${warnings.safe(id)}' does not resolve")
        return Ref.Dangling(id)
    }

    private fun resolveHref(
        href: String,
        feature: String,
        label: () -> String,
    ): Ref {
        if (href.startsWith("#")) return resolve(id = href.substring(1), feature = feature, label = label)
        val hash = href.indexOf('#')
        if (hash > 0) {
            val base = href.substring(0, hash)
            val fragment = href.substring(hash + 1)
            if (fragment.isNotEmpty() && fragment.length <= MAX_FRAGMENT) {
                if (base.endsWith("PrimitiveTypes.xmi")) return Ref.Primitive(fragment)
                if (base.endsWith("UML.xmi")) return Ref.Metaclass(fragment)
            }
        }
        warnings.warn("${label()}: external reference '${warnings.safe(href)}' not followed")
        return Ref.External
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val MAX_FRAGMENT = 128
    }
}
