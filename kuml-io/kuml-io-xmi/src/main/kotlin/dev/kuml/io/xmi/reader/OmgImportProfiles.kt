package dev.kuml.io.xmi.reader

import dev.kuml.io.xmi.OmgXmi
import dev.kuml.io.xmi.Warnings
import dev.kuml.io.xmi.XmlNames
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.Visibility

private const val PROFILE_URI_BASE = "http://kuml.dev/profiles/"

private class ImportedApplied(
    override val profileNamespace: String,
    override val stereotypeName: String,
    override val tags: Map<String, TagValue>,
) : AppliedStereotype

/**
 * Profiles and stereotype applications. A profile has no kUML structure of its own: its stereotypes become
 * [UmlStereotype] definitions, `uml:Extension`, `profileApplication` and metaclass imports are rebuilt by the writer
 * and skipped here. A stereotype the writer reconstructed from applications is only used to read the applications.
 */
internal class OmgImportProfiles(
    private val index: OmgImportIndex,
    private val warnings: Warnings,
) {
    private class StDef(
        val element: XElement,
        val profile: Prof,
        val name: String,
        val metaclasses: List<String>,
        val tags: List<XElement>,
        val reconstructed: Boolean,
    ) {
        /** Tag definitions by every name a writer may have used; the first definition wins, as a linear scan would. */
        val tagIndex: Map<String, XElement> by lazy {
            val map = HashMap<String, XElement>()
            for (tag in tags) {
                val name = tag.attr(localName = "name").orEmpty()
                val nc = XmlNames.ncName(name)
                map.putIfAbsent(name, tag)
                map.putIfAbsent(nc, tag)
                map.putIfAbsent("t_$nc", tag)
            }
            map
        }
    }

    private class Prof(
        val element: XElement,
        val name: String,
    ) {
        val stereotypes = ArrayList<StDef>()

        /** First stereotype per matching name (plain or NCName form). */
        val byName = HashMap<String, StDef>()
    }

    private val profiles = ArrayList<Prof>()
    private val byUri = HashMap<String, Prof>()
    private val byProfileId = HashMap<String, Prof>()
    private val allStereotypes = ArrayList<StDef>()

    /** Stereotypes per matching name (plain or NCName form), each stereotype at most once per key. */
    private val globalByName = HashMap<String, MutableList<StDef>>()
    private val appliedCache = HashMap<String, List<AppliedStereotype>>()
    private val consumed = HashSet<String>()
    private var loaded = false

    private fun load() {
        if (loaded) return
        loaded = true
        for (element in index.profileElements) {
            val name = element.attr(localName = "name").orEmpty()
            val profile = Prof(element = element, name = name)
            profiles += profile
            element.attr(localName = "URI")?.let { byUri.putIfAbsent(it, profile) }
            element.xmiAttr("id")?.let { byProfileId.putIfAbsent(it, profile) }
            for (child in element.children) {
                if (child.localName == "packagedElement" && child.xmiType?.localName == "Stereotype") {
                    profile.stereotypes += stereotypeOf(element = child, profile = profile).also { allStereotypes += it }
                }
            }
        }
        for (definition in allStereotypes) {
            val keys = setOf(definition.name, XmlNames.ncName(definition.name))
            for (key in keys) {
                globalByName.getOrPut(key) { ArrayList(1) } += definition
                definition.profile.byName.putIfAbsent(key, definition)
            }
        }
    }

    private fun stereotypeOf(
        element: XElement,
        profile: Prof,
    ): StDef {
        val metaclasses = ArrayList<String>()
        val tags = ArrayList<XElement>()
        var reconstructed = false
        for (child in element.children) {
            when {
                child.nsUri.isNotEmpty() || child.localName == "packagedElement" -> Unit
                child.localName == "ownedAttribute" -> {
                    val name = child.attr(localName = "name").orEmpty()
                    if (name.startsWith("base_") && name.length > "base_".length) {
                        metaclasses += name.removePrefix("base_")
                    } else {
                        tags += child
                    }
                }
                child.localName == "ownedComment" ->
                    if (child.childNamed("body")?.text?.toString() == OmgXmi.RECONSTRUCTED_STEREOTYPE_NOTE) reconstructed = true
                else -> warnings.leftOut(warnings.safe(child.xmiType?.let { "uml:${it.localName}" } ?: child.localName))
            }
        }
        return StDef(
            element = element,
            profile = profile,
            name = element.attr(localName = "name").orEmpty(),
            metaclasses = metaclasses.distinct(),
            tags = tags,
            reconstructed = reconstructed,
        )
    }

    /** The stereotype definitions of the model; [mapTag] maps a tag definition to a [UmlProperty]. */
    fun definitions(
        idOf: (XElement) -> String,
        mapTag: (XElement, String) -> UmlProperty,
    ): List<UmlStereotype> {
        load()
        val result = ArrayList<UmlStereotype>()
        for (stereotype in allStereotypes) {
            if (stereotype.reconstructed) {
                warnings.warn(
                    "stereotype '${warnings.safe(stereotype.name)}' was reconstructed by the writer from applications; " +
                        "no definition is imported",
                )
                continue
            }
            val id = idOf(stereotype.element)
            result +=
                UmlStereotype(
                    id = id,
                    name = stereotype.name,
                    visibility = Visibility.UNSPECIFIED,
                    metaclasses = stereotype.metaclasses,
                    tagDefinitions = stereotype.tags.map { mapTag(it, id) },
                )
        }
        return result
    }

    /** The applications whose `base_*` attribute names [baseId]. */
    fun appliedFor(baseId: String?): List<AppliedStereotype> {
        if (baseId == null) return emptyList()
        val apps = index.applicationsByBase[baseId] ?: return emptyList()
        load()
        consumed += baseId
        return appliedCache.getOrPut(baseId) { apps.map { resolve(it) } }
    }

    private fun resolve(app: XElement): AppliedStereotype {
        val profile =
            byUri[app.nsUri]
                ?: if (app.nsUri.startsWith(PROFILE_URI_BASE)) byProfileId["profile." + app.nsUri.removePrefix(PROFILE_URI_BASE)] else null
        val definition =
            profile?.byName?.get(app.localName) ?: uniqueByName(app.localName)
        if (definition == null) {
            warnings.warn(
                "stereotype '${warnings.safe(app.localName)}' is not defined by any profile of the document; applied by name only",
            )
        }
        val raw = definition?.name ?: app.localName
        return ImportedApplied(
            profileNamespace = (definition?.profile ?: profile)?.name.orEmpty(),
            stereotypeName = raw,
            tags = tagsOf(app = app, definition = definition),
        )
    }

    private fun uniqueByName(local: String): StDef? = globalByName[local]?.singleOrNull()

    private fun tagsOf(
        app: XElement,
        definition: StDef?,
    ): Map<String, TagValue> {
        val result = LinkedHashMap<String, TagValue>()
        for (attribute in app.attributes) {
            if (attribute.nsUri.isNotEmpty() || attribute.localName.startsWith("base_")) continue
            val tag = tagDefinition(definition = definition, written = attribute.localName)
            result[tag?.attr(localName = "name") ?: attribute.localName] = scalar(text = attribute.value, type = typeName(tag))
        }
        val grouped = LinkedHashMap<String, MutableList<XElement>>()
        for (child in app.children) if (child.nsUri.isEmpty()) grouped.getOrPut(child.localName) { ArrayList() } += child
        for ((local, items) in grouped) {
            val tag = tagDefinition(definition = definition, written = local)
            val type = typeName(tag)
            result[tag?.attr(localName = "name") ?: local] =
                TagValue.ListVal(items.map { scalar(text = it.text?.toString().orEmpty(), type = type) })
        }
        return result
    }

    private fun tagDefinition(
        definition: StDef?,
        written: String,
    ): XElement? = definition?.tagIndex?.get(written)

    private fun typeName(tag: XElement?): String {
        if (tag == null) return ""
        return when (val ref = index.ref(owner = tag, feature = "type") { "tag definition" }) {
            is Ref.Primitive -> ref.name
            is Ref.Id -> ref.element.attr(localName = "name").orEmpty()
            else -> ""
        }
    }

    private fun scalar(
        text: String,
        type: String,
    ): TagValue =
        when (type) {
            "Integer", "Int", "int", "integer", "Long", "long", "UnlimitedNatural" ->
                text.toIntOrNull()?.let { TagValue.IntVal(it) } ?: text.toLongOrNull()?.let { TagValue.LongVal(it) }
                    ?: TagValue.StringVal(text)
            "Real", "Double", "double", "Float", "float" ->
                text.toDoubleOrNull()?.let { TagValue.DoubleVal(it) }
                    ?: TagValue.StringVal(text)
            "Boolean", "boolean", "bool" ->
                when (text) {
                    "true" -> TagValue.BoolVal(true)
                    "false" -> TagValue.BoolVal(false)
                    else -> TagValue.StringVal(text)
                }
            else -> TagValue.StringVal(text)
        }

    /** Applications whose base element was not imported. */
    fun reportUnconsumed() {
        for ((baseId, apps) in index.applicationsByBase) {
            if (baseId in consumed) continue
            for (app in apps) {
                warnings.warn(
                    "stereotype application '${warnings.safe(app.localName)}' is not imported: its base element " +
                        "'${warnings.safe(baseId)}' is not an imported element",
                )
            }
        }
    }
}
