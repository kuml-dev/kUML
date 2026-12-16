package dev.kuml.io.xmi

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

internal fun export(
    vararg elements: KumlElement,
    name: String = "m",
): OmgXmiResult = OmgXmiExporter().export(umlModel(diagram = KumlDiagram(name = "d", elements = elements.toList()), name = name))

internal fun umlModel(
    diagram: KumlDiagram,
    name: String = "m",
): KumlModel = KumlModel(root = diagram, language = ModelingLanguage.UML, level = ModelLevel.PIM, name = name)

/** Hardened parser: no DOCTYPE, no external entities. */
internal fun parse(xml: String): Document {
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = true
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    factory.isXIncludeAware = false
    factory.isExpandEntityReferences = false
    return factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
}

internal fun Document.allElements(): List<Element> {
    val nodes = getElementsByTagName("*")
    return (0 until nodes.length).map { nodes.item(it) as Element }
}

internal fun Element.childElements(tag: String? = null): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length)
        .mapNotNull { nodes.item(it) as? Element }
        .filter { tag == null || it.tagName == tag }
}

internal fun Element.child(tag: String): Element = childElements(tag).single()

internal fun Element.xmiId(): String = getAttributeNS(OmgXmi.XMI_NS, "id")

internal fun Element.xmiType(): String = getAttributeNS(OmgXmi.XMI_NS, "type")

internal fun Element.idref(): String = getAttributeNS(OmgXmi.XMI_NS, "idref")

internal fun Document.byName(
    xmiType: String,
    name: String,
): Element = allElements().single { it.xmiType() == xmiType && it.getAttribute("name") == name }

internal fun Document.ofType(xmiType: String): List<Element> = allElements().filter { it.xmiType() == xmiType }

/** Every `xmi:id` is unique, every `xmi:idref` resolves, every element but references has `xmi:type` and `xmi:id`. */
internal fun assertWellFormed(doc: Document) {
    val all = doc.allElements().filter { it !== doc.documentElement }
    val ids = all.map { it.xmiId() }.filter { it.isNotEmpty() }
    check(ids.size == ids.toSet().size) { "duplicate xmi:id: ${ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys}" }
    val known = ids.toSet()
    all.filter { it.idref().isNotEmpty() }.forEach { check(it.idref() in known) { "dangling idref ${it.idref()} in ${it.tagName}" } }
    all
        .filter { it.idref().isEmpty() && !it.hasAttribute("href") && it.childElements().isEmpty() && it.xmiType().isEmpty() }
        .filter { it.tagName != "body" && it.tagName != "language" }
        .forEach { check(it.xmiId().isNotEmpty() || it.xmiType().isNotEmpty()) { "untyped element ${it.tagName}" } }
    all
        .filter { it.idref().isEmpty() && !it.hasAttribute("href") && it.tagName != "body" && it.tagName != "language" }
        .forEach { check(it.xmiType().isNotEmpty() && it.xmiId().isNotEmpty()) { "element ${it.tagName} lacks xmi:type or xmi:id" } }
}

/** A concrete application for tests: the metamodel only has the interface. */
internal class RtApplied(
    override val stereotypeName: String,
    override val profileNamespace: String = "kuml.sql",
    override val tags: Map<String, dev.kuml.uml.TagValue> = emptyMap(),
) : dev.kuml.uml.AppliedStereotype

/** Export, import the export, export again. */
internal class RoundTrip(
    val first: OmgXmiResult,
    val imported: dev.kuml.io.xmi.reader.OmgXmiImportResult,
    val second: OmgXmiResult,
)

internal fun roundTrip(model: KumlModel): RoundTrip {
    val first = OmgXmiExporter().export(model)
    val imported =
        dev.kuml.io.xmi.reader
            .OmgXmiImporter()
            .import(ByteArrayInputStream(first.xml.toByteArray(Charsets.UTF_8)))
    val second = OmgXmiExporter().export(imported.model)
    return RoundTrip(first = first, imported = imported, second = second)
}

/** The element types the OMG import reads, plus the helper types the writer uses for them. */
internal val IMPORT_COVERED_TYPES =
    setOf(
        "uml:Model",
        "uml:Package",
        "uml:Class",
        "uml:Interface",
        "uml:DataType",
        "uml:Enumeration",
        "uml:EnumerationLiteral",
        "uml:PrimitiveType",
        "uml:Property",
        "uml:Operation",
        "uml:Parameter",
        "uml:Association",
        "uml:Generalization",
        "uml:InterfaceRealization",
        "uml:Dependency",
        "uml:Comment",
        "uml:Constraint",
        "uml:LiteralInteger",
        "uml:LiteralUnlimitedNatural",
        "uml:OpaqueExpression",
        "uml:Profile",
        "uml:Stereotype",
        "uml:Extension",
        "uml:ExtensionEnd",
        "uml:ProfileApplication",
        "uml:ElementImport",
    )

/**
 * The content of an export as comparable facts, without ids: element path (tag, type and name chain), attributes,
 * references as paths, stereotype applications. Only elements whose whole ancestor chain is of a covered type count, and
 * references only count if their target is covered too; comments the writer adds for reconstructed classes are skipped.
 */
internal fun canonicalFacts(
    xml: String,
    covered: Set<String> = IMPORT_COVERED_TYPES,
): Set<String> {
    val doc = parse(xml)
    val byId = doc.allElements().filter { it.xmiId().isNotEmpty() }.associateBy { it.xmiId() }

    fun chainCovered(e: Element): Boolean {
        var current: Element? = e
        while (current != null && current !== doc.documentElement) {
            val type = current.xmiType()
            // Stereotype applications have no type; they are checked through their base.
            if (type.isNotEmpty() && type !in covered) return false
            current = current.parentNode as? Element
        }
        return true
    }

    fun path(e: Element): String {
        val parts = ArrayList<String>()
        var current: Element? = e
        while (current != null && current !== doc.documentElement) {
            parts += "${current.tagName}:${current.xmiType()}:${current.getAttribute("name")}"
            current = current.parentNode as? Element
        }
        return parts.reversed().joinToString("/")
    }

    fun isMarker(e: Element) =
        e.xmiType() == "uml:Comment" &&
            e.childElements("body").any {
                it.textContent == OmgXmi.RECONSTRUCTED_NOTE ||
                    it.textContent == OmgXmi.RECONSTRUCTED_STEREOTYPE_NOTE
            }

    val facts = LinkedHashSet<String>()
    for (e in doc.allElements()) {
        if (e === doc.documentElement || e.idref().isNotEmpty() || e.xmiId().isEmpty()) continue
        if (!chainCovered(e) || isMarker(e)) continue
        val isApplication = e.xmiType().isEmpty()
        val attributes = (0 until e.attributes.length).map { e.attributes.item(it) }
        if (isApplication) {
            val base = attributes.single { it.nodeName.startsWith("base_") }
            val target = byId[base.nodeValue] ?: continue
            if (!chainCovered(target)) continue
        }
        val attributeText =
            attributes
                .filter { !it.nodeName.startsWith("xmi:") && !it.nodeName.startsWith("xmlns") }
                .joinToString(
                    ",",
                ) { "${it.nodeName}=${if (it.nodeName.startsWith("base_")) path(byId.getValue(it.nodeValue)) else it.nodeValue}" }
        facts += "${path(e)}|$attributeText"
        for (child in e.childElements()) {
            if (child.idref().isNotEmpty()) {
                val target = byId.getValue(child.idref())
                if (chainCovered(target) && !isMarker(target)) facts += "${path(e)}->${child.tagName}->${path(target)}"
            } else if (child.hasAttribute("href")) {
                facts += "${path(e)}->${child.tagName}->${child.getAttribute("href")}"
            } else if (child.xmiId().isEmpty() && child.xmiType().isEmpty()) {
                facts += "${path(e)}/${child.tagName}=${child.textContent}"
            }
        }
    }
    return facts
}
