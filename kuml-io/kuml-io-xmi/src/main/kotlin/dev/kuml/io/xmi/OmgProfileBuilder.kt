package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlStereotype

private const val RECONSTRUCTED_STEREOTYPE_NOTE = "Reconstructed by kUML from stereotype applications; not declared in the diagram."
private val METACLASS_NAME = Regex("[A-Za-z][A-Za-z0-9]{0,63}")
private const val URI_BASE = "http://kuml.dev/profiles/"

/** A stereotype application on a node of the model (UML 2.5.1 12.3.3.1: part 2 of the document). */
internal class PendingApplication(
    val node: XNode,
    val metaclass: String,
    val applied: AppliedStereotype,
    val label: String,
)

/** What the profile phase adds: profiles and profile applications (inside the model) and the applications (beside it). */
internal class OmgProfileResult(
    val modelChildren: List<XNode>,
    val applications: List<XNode>,
    val namespaces: List<Pair<String, String>>,
)

/**
 * Writes profiles (`uml:Profile`, `uml:Stereotype`, `uml:Extension`) and stereotype applications for the OMG dialect.
 *
 * The only definitions are the [UmlStereotype] elements of the diagram. A stereotype that is applied but not defined is
 * rebuilt from its applications (with a comment and a warning). Profile names are the namespaces of the applications;
 * namespace URIs are placeholders derived from the sanitised prefix.
 *
 * @param writeTag builds the `ownedAttribute` of a tag definition (the property mapping of [OmgModelBuilder]).
 * @param sanitize replaces characters XML cannot hold in a model string, warning with the given label.
 */
internal class OmgProfileBuilder(
    private val warnings: Warnings,
    private val modelName: String,
    private val writeTag: (UmlProperty, String) -> XNode,
    private val sanitize: (String, String) -> String,
) {
    private class Profile(
        val name: String,
        val prefix: String,
        val node: XNode,
    ) {
        val entries = LinkedHashMap<String, Entry>()
        val elementNames = HashSet<String>()
        val metaclassImports = LinkedHashSet<String>()
    }

    private class Entry(
        val rawName: String,
        val elementName: String,
        val profile: Profile,
        val metaclasses: List<String>,
        /** Raw tag name to the NCName written in the application. */
        val tags: LinkedHashMap<String, String>,
    )

    private val profiles = LinkedHashMap<String, Profile>()
    private val prefixes = HashSet<String>()
    private val entries = HashMap<String, Entry>()

    fun build(
        definitions: List<UmlStereotype>,
        pending: List<PendingApplication>,
    ): OmgProfileResult {
        val namespaceOf = namespaces(pending)
        definitions.forEach { define(definition = it, namespaceOf = namespaceOf) }
        reconstruct(pending = pending, namespaceOf = namespaceOf)
        val modelChildren = mutableListOf<XNode>()
        profiles.values.forEach { profile ->
            profile.metaclassImports.reversed().forEach { metaclass ->
                val import =
                    XNode(tag = "metaclassReference", xmiType = "uml:ElementImport", rawId = "${profile.node.rawId}::import.$metaclass")
                import.children += XChild.Href(tag = "importedElement", xmiType = "uml:Class", href = metaclassHref(metaclass))
                profile.node.children.add(0, XChild.Element(import))
            }
            modelChildren += profile.node
        }
        profiles.values.forEach { profile ->
            val application =
                XNode(tag = "profileApplication", xmiType = "uml:ProfileApplication", rawId = "${profile.node.rawId}::application")
            application.ref(tag = "appliedProfile", target = profile.node)
            modelChildren += application
        }
        val applications = applications(pending)
        return OmgProfileResult(
            modelChildren = modelChildren,
            applications = applications,
            namespaces = profiles.values.map { it.prefix to URI_BASE + it.prefix },
        )
    }

    /** The profile of a stereotype name: the namespace of its first application. */
    private fun namespaces(pending: List<PendingApplication>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val warned = HashSet<String>()
        for (p in pending) {
            val name = p.applied.stereotypeName
            val first = result.getOrPut(name) { p.applied.profileNamespace }
            if (first != p.applied.profileNamespace && warned.add(name)) {
                warnings.warn(
                    "stereotype '${warnings.safe(name)}' is applied with more than one profile namespace; " +
                        "it is written in profile '${warnings.safe(first)}'",
                )
            }
        }
        return result
    }

    private fun profileFor(name: String): Profile =
        profiles.getOrPut(name) {
            val prefix = XmlNames.unique(candidate = XmlNames.ncName(name), taken = prefixes)
            prefixes += prefix
            val node = XNode(tag = "packagedElement", xmiType = "uml:Profile", rawId = "profile.$prefix")
            if (name.isNotEmpty()) node.attributes += "name" to sanitize(name, "profile '${warnings.safe(name)}'")
            Profile(name = name, prefix = prefix, node = node)
        }

    private fun define(
        definition: UmlStereotype,
        namespaceOf: Map<String, String>,
    ) {
        val label = "stereotype '${warnings.safe(definition.name)}'"
        if (definition.name in entries) {
            warnings.warn("$label is defined more than once; only the first definition is written")
            return
        }
        val namespace =
            namespaceOf[definition.name] ?: modelName.also {
                warnings.warn("$label is not applied anywhere; its profile is named like the model ('${warnings.safe(modelName)}')")
            }
        val metaclasses = validMetaclasses(raw = definition.metaclasses, label = label)
        val tags = LinkedHashMap<String, String>()
        val taken = HashSet<String>()
        definition.tagDefinitions.forEach { tag ->
            if (tag.name !in tags) {
                tags[tag.name] = tagName(raw = tag.name, taken = taken, label = label)
            }
        }
        val entry = newEntry(rawName = definition.name, namespace = namespace, metaclasses = metaclasses, tags = tags, label = label)
        val stereotype = stereotypeNode(entry = entry, label = label, comment = null)
        definition.tagDefinitions.forEach { stereotype.add(writeTag(it, label)) }
        finish(entry = entry, stereotype = stereotype, label = label)
    }

    private fun reconstruct(
        pending: List<PendingApplication>,
        namespaceOf: Map<String, String>,
    ) {
        val byName = LinkedHashMap<String, MutableList<PendingApplication>>()
        pending.filter { it.applied.stereotypeName !in entries }.forEach {
            byName.getOrPut(it.applied.stereotypeName) { mutableListOf() } +=
                it
        }
        for ((name, applications) in byName) {
            val label = "stereotype '${warnings.safe(name)}'"
            val metaclasses = validMetaclasses(raw = applications.map { it.metaclass }, label = label)
            val tagTypes = LinkedHashMap<String, TagValue>()
            applications.forEach { a -> a.applied.tags.forEach { (tag, value) -> tagTypes.putIfAbsent(tag, value) } }
            val tags = LinkedHashMap<String, String>()
            val taken = HashSet<String>()
            tagTypes.keys.sorted().forEach { tags[it] = tagName(raw = it, taken = taken, label = label) }
            val entry =
                newEntry(rawName = name, namespace = namespaceOf.getValue(name), metaclasses = metaclasses, tags = tags, label = label)
            val stereotype = stereotypeNode(entry = entry, label = label, comment = RECONSTRUCTED_STEREOTYPE_NOTE)
            entry.tags.forEach { (raw, written) ->
                stereotype.add(
                    reconstructedTag(owner = stereotype, raw = raw, written = written, value = tagTypes.getValue(raw), label = label),
                )
            }
            finish(entry = entry, stereotype = stereotype, label = label)
            warnings.warn("$label is not defined in the diagram; reconstructed from its applications (tags typed from their values)")
        }
    }

    private fun newEntry(
        rawName: String,
        namespace: String,
        metaclasses: List<String>,
        tags: LinkedHashMap<String, String>,
        label: String,
    ): Entry {
        val profile = profileFor(namespace)
        val written = XmlNames.ncName(rawName)
        val elementName = XmlNames.unique(candidate = written, taken = profile.elementNames)
        if (elementName != rawName) warnings.warn("$label is written as '$elementName' in applications")
        profile.elementNames += elementName
        val entry = Entry(rawName = rawName, elementName = elementName, profile = profile, metaclasses = metaclasses, tags = tags)
        profile.entries[rawName] = entry
        entries[rawName] = entry
        return entry
    }

    private fun stereotypeNode(
        entry: Entry,
        label: String,
        comment: String?,
    ): XNode {
        val node =
            XNode(tag = "packagedElement", xmiType = "uml:Stereotype", rawId = "stereotype.${entry.profile.prefix}.${entry.elementName}")
        node.attributes += "name" to sanitize(entry.rawName, label)
        comment?.let {
            node.add(
                XNode(tag = "ownedComment", xmiType = "uml:Comment", rawId = "${node.rawId}::reconstructed").also { c ->
                    c.children += XChild.Text(tag = "body", value = it)
                },
            )
        }
        return node
    }

    /** Base properties and extensions of the stereotype, then the stereotype (and its extensions) go into the profile. */
    private fun finish(
        entry: Entry,
        stereotype: XNode,
        label: String,
    ) {
        val profile = entry.profile
        val safeName = sanitize(entry.rawName, label)
        val extensions = mutableListOf<XNode>()
        entry.metaclasses.forEachIndexed { index, metaclass ->
            profile.metaclassImports += metaclass
            val base = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = "${stereotype.rawId}::base_$metaclass")
            base.attributes += "name" to "base_$metaclass"
            base.children += XChild.Href(tag = "type", xmiType = "uml:Class", href = metaclassHref(metaclass))
            val extension =
                XNode(tag = "packagedElement", xmiType = "uml:Extension", rawId = "${stereotype.rawId}::extension.$metaclass")
            extension.attributes += "name" to "A_${metaclass}_$safeName"
            val end = XNode(tag = "ownedEnd", xmiType = "uml:ExtensionEnd", rawId = "${extension.rawId}::end")
            end.attributes += "name" to "extension_$safeName"
            end.attributes += "aggregation" to "composite"
            end.ref(tag = "type", target = stereotype)
            extension.ref(tag = "memberEnd", target = end)
            extension.ref(tag = "memberEnd", target = base)
            extension.add(end)
            base.ref(tag = "association", target = extension)
            // Base properties stand before the tag definitions, which the caller already added.
            stereotype.children.add(index, XChild.Element(base))
            extensions += extension
        }
        profile.node.add(stereotype)
        extensions.forEach(profile.node::add)
    }

    private fun reconstructedTag(
        owner: XNode,
        raw: String,
        written: String,
        value: TagValue,
        label: String,
    ): XNode {
        val node = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = "${owner.rawId}::tag.$written")
        node.attributes += "name" to sanitize(raw, label)
        val scalar = if (value is TagValue.ListVal) value.items.firstOrNull() else value
        val type =
            when (scalar) {
                is TagValue.IntVal, is TagValue.LongVal -> "Integer"
                is TagValue.DoubleVal -> "Real"
                is TagValue.BoolVal -> "Boolean"
                else -> "String"
            }
        node.children += XChild.Href(tag = "type", xmiType = "uml:PrimitiveType", href = OmgXmi.PRIMITIVE_TYPES + type)
        if (value is TagValue.ListVal) {
            node.add(
                XNode(tag = "lowerValue", xmiType = "uml:LiteralInteger", rawId = "${node.rawId}::lower").also {
                    it.attributes +=
                        "value" to "0"
                },
            )
            node.add(
                XNode(tag = "upperValue", xmiType = "uml:LiteralUnlimitedNatural", rawId = "${node.rawId}::upper").also {
                    it.attributes += "value" to "*"
                },
            )
        }
        return node
    }

    private fun applications(pending: List<PendingApplication>): List<XNode> {
        val result = mutableListOf<XNode>()
        val written = HashSet<Pair<XNode, String>>()
        for (p in pending) {
            val entry = entries[p.applied.stereotypeName] ?: continue
            val label = "stereotype '${warnings.safe(p.applied.stereotypeName)}' on ${p.label}"
            if (p.metaclass !in entry.metaclasses) {
                warnings.warn("$label is not written: it extends ${describe(entry.metaclasses)}, not ${p.metaclass}")
                continue
            }
            if (!written.add(p.node to p.applied.stereotypeName)) {
                warnings.warn("$label is applied more than once; only the first application is written")
                continue
            }
            val node =
                XNode(tag = "${entry.profile.prefix}:${entry.elementName}", xmiType = "", rawId = "application.${result.size + 1}")
            node.refAttributes += "base_${p.metaclass}" to p.node
            for (raw in p.applied.tags.keys
                .sorted()) {
                val name = entry.tags[raw]
                if (name == null) {
                    warnings.warn("tag '${warnings.safe(raw)}' of $label is not defined by the stereotype; left out")
                    continue
                }
                val value = p.applied.tags.getValue(raw)
                if (value is TagValue.ListVal) {
                    value.items.forEach { item ->
                        val text = scalar(item)
                        if (text == null) {
                            warnings.warn("tag '${warnings.safe(raw)}' of $label holds a nested list; the nested value is left out")
                        } else {
                            node.children += XChild.Text(tag = name, value = sanitize(text, label))
                        }
                    }
                } else {
                    node.attributes += name to sanitize(scalar(value).orEmpty(), label)
                }
            }
            result += node
        }
        return result
    }

    private fun scalar(value: TagValue): String? =
        when (value) {
            is TagValue.StringVal -> value.v
            is TagValue.IntVal -> value.v.toString()
            is TagValue.LongVal -> value.v.toString()
            is TagValue.DoubleVal -> value.v.toString()
            is TagValue.BoolVal -> value.v.toString()
            is TagValue.EnumVal -> value.valueName
            is TagValue.ListVal -> null
        }

    private fun tagName(
        raw: String,
        taken: MutableSet<String>,
        label: String,
    ): String {
        var candidate = XmlNames.ncName(raw)
        if (candidate.startsWith("base_")) candidate = "t_$candidate"
        val unique = XmlNames.unique(candidate = candidate, taken = taken)
        taken += unique
        if (unique != raw) warnings.warn("tag '${warnings.safe(raw)}' of $label is written as '$unique'")
        return unique
    }

    private fun validMetaclasses(
        raw: List<String>,
        label: String,
    ): List<String> {
        val result = LinkedHashSet<String>()
        raw.forEach {
            if (METACLASS_NAME.matches(it)) {
                result += it
            } else {
                warnings.warn("metaclass '${warnings.safe(it)}' of $label is not a valid name; left out")
            }
        }
        return result.toList()
    }

    private fun describe(metaclasses: List<String>): String =
        if (metaclasses.isEmpty()) "no metaclass" else metaclasses.joinToString(", ") { it }

    private fun metaclassHref(metaclass: String): String = "${OmgXmi.UML_METAMODEL}#$metaclass"
}
