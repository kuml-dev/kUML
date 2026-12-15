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
