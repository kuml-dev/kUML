package dev.kuml.io.svg

import dev.kuml.blueprint.dsl.blueprint
import dev.kuml.blueprint.model.BlueprintDiagramFull
import dev.kuml.blueprint.model.JourneyDiagram
import dev.kuml.blueprint.model.Sentiment
import dev.kuml.bpmn.model.BpmnChoreography
import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnConversation
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.c4.model.C4Model
import dev.kuml.c4.model.SystemContextDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.erm.model.ErmNotation
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.dsl.sysml2Model
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlStateMachine
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Element
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private const val NAME = "Order & <Billing>"

private val emptyLayout =
    LayoutResult(
        engineId = LayoutEngineId("test"),
        seed = 1L,
        canvas = Size(width = 300f, height = 200f),
        nodes = emptyMap(),
        edges = emptyMap(),
        groups = emptyMap(),
    )

private fun parse(svg: String): Element {
    val factory = DocumentBuilderFactory.newInstance()
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    return factory
        .newDocumentBuilder()
        .parse(svg.byteInputStream())
        .documentElement
}

private fun Element.childElements(): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

private fun checkRoot(
    svg: String,
    expectedTitle: String,
) {
    val root = parse(svg = svg)
    root.tagName shouldBe "svg"
    root.getAttribute("role") shouldBe "img"
    root.hasAttribute("id") shouldBe false
    root.hasAttribute("aria-labelledby") shouldBe false
    val children = root.childElements()
    children.count { it.tagName == "title" } shouldBe 1
    val title = children.first()
    title.tagName shouldBe "title"
    title.textContent shouldBe expectedTitle
    title.attributes.length shouldBe 0
}

/** One renderer call per diagram family and empty fallback; the argument is the diagram name. */
private fun families(options: SvgRenderOptions): Map<String, (String) -> String> {
    val theme = PlainTheme()

    fun uml(
        name: String,
        type: DiagramType,
        vararg elements: dev.kuml.core.model.KumlElement,
    ) = KumlSvgRenderer.toSvg(
        diagram = KumlDiagram(name = name, type = type, elements = elements.toList()),
        layoutResult = emptyLayout,
        theme = theme,
        options = options,
    )

    fun sysml() =
        sysml2Model(name = "M") {
            partDef(name = "Vehicle")
        }

    fun blueprintModel() =
        blueprint(name = "Service") {
            phase(name = "Antrag") { customer(name = "Füllt Formular", sentiment = Sentiment.NEUTRAL) }
        }

    fun erm(
        name: String,
        notation: ErmNotation,
    ) = KumlSvgRenderer.toSvg(
        model = ErmModel(name = "M"),
        diagram = ErmDiagram(name = name, notation = notation),
        layoutResult = emptyLayout,
        theme = theme,
        options = options,
    )

    return buildMap {
        put("uml-class") { uml(it, DiagramType.CLASS, UmlClass(id = "c", name = "Order")) }
        put("uml-sequence") { uml(it, DiagramType.SEQUENCE, UmlInteraction(id = "i", name = "I")) }
        put("uml-sequence-empty") { uml(it, DiagramType.SEQUENCE) }
        put("uml-state") { uml(it, DiagramType.STATE, UmlStateMachine(id = "s", name = "S")) }
        put("uml-state-empty") { uml(it, DiagramType.STATE) }
        put("c4") {
            KumlSvgRenderer.toSvg(
                diagram = SystemContextDiagram(id = "d", name = it),
                model = C4Model(id = "m", name = "M"),
                layoutResult = emptyLayout,
                theme = theme,
                options = options,
            )
        }
        put("sysml2-bdd") {
            KumlSvgRenderer.toSvg(
                model = sysml(),
                diagram = BdDiagram(name = it),
                layoutResult = emptyLayout,
                theme = theme,
                options = options,
            )
        }
        put("sysml2-ibd") {
            val model = sysml()
            KumlSvgRenderer.toSvg(
                model = model,
                diagram = IbdDiagram(name = it, ownerId = model.definitions.single().id),
                layoutResult = emptyLayout,
                theme = theme,
                options = options,
            )
        }
        put("sysml2-act") {
            KumlSvgRenderer.toSvg(
                model = sysml(),
                diagram = ActDiagram(name = it),
                layoutResult = emptyLayout,
                theme = theme,
                options = options,
            )
        }
        put("sysml2-seq") {
            KumlSvgRenderer.toSvg(
                model = sysml(),
                diagram = SeqDiagram(name = it),
                layoutResult = emptyLayout,
                theme = theme,
                options = options,
            )
        }
        put("bpmn-process") { uml(it, DiagramType.BPMN_PROCESS) }
        for (missing in listOf(false, true)) {
            val suffix = if (missing) "-empty" else ""
            val id = if (missing) "nope" else "x"
            put("bpmn-collaboration$suffix") {
                KumlSvgRenderer.toSvg(
                    model = BpmnModel(name = "M", collaborations = listOf(BpmnCollaboration(id = "x"))),
                    diagram = CollaborationDiagram(name = it, collaborationId = id),
                    layoutResult = emptyLayout,
                    theme = theme,
                    options = options,
                )
            }
            put("bpmn-choreography$suffix") {
                KumlSvgRenderer.toSvg(
                    model = BpmnModel(name = "M", choreographies = listOf(BpmnChoreography(id = "x"))),
                    diagram = ChoreographyDiagram(name = it, choreographyId = id),
                    layoutResult = emptyLayout,
                    theme = theme,
                    options = options,
                )
            }
            put("bpmn-conversation$suffix") {
                KumlSvgRenderer.toSvg(
                    model = BpmnModel(name = "M", conversations = listOf(BpmnConversation(id = "x"))),
                    diagram = ConversationDiagram(name = it, conversationId = id),
                    layoutResult = emptyLayout,
                    theme = theme,
                    options = options,
                )
            }
        }
        for (notation in ErmNotation.entries) {
            put("erm-$notation") { erm(it, notation) }
        }
        // Blueprint has no SvgRenderOptions: it always writes compact output.
        put("journey") {
            KumlSvgRenderer.toSvg(model = blueprintModel(), diagram = JourneyDiagram(name = it), theme = theme)
        }
        put("blueprint") {
            KumlSvgRenderer.toSvg(model = blueprintModel(), diagram = BlueprintDiagramFull(name = it), theme = theme)
        }
    }
}

class SvgRootAccessibilityTest :
    FunSpec({

        for (pretty in listOf(true, false)) {
            for ((family, render) in families(options = SvgRenderOptions(prettyPrint = pretty))) {
                test("$family has role=img and a first-child title (prettyPrint=$pretty)") {
                    checkRoot(svg = render(NAME), expectedTitle = NAME)
                }
            }
        }

        test("a blank diagram name falls back to the default title") {
            val render = families(options = SvgRenderOptions())
            checkRoot(svg = render.getValue("uml-class")("   "), expectedTitle = "kUML diagram")
        }

        test("the title alone draws no diagram frame on a UML state diagram") {
            families(options = SvgRenderOptions()).getValue("uml-state")(NAME) shouldNotContain "kuml-diagram-frame"
        }

        test("a hostile diagram name stays text through the whole pipeline") {
            val hostile = "</title><script>alert(1)</script>\"><img src=x onerror=alert(2)>]]>"
            val render = families(options = SvgRenderOptions())
            for (family in listOf("uml-class", "blueprint")) {
                val svg = render.getValue(family)(hostile)
                checkRoot(svg = svg, expectedTitle = hostile)
                val root = parse(svg = svg)
                root.getElementsByTagName("script").length shouldBe 0
                root.getElementsByTagName("img").length shouldBe 0
            }
        }

        test("IbdViewBox reads font sizes from <style> only, not from the title") {
            val svg =
                """<svg viewBox="0 0 100 100"><title>.kuml-small { font-size: 9000px }</title>""" +
                    """<defs><style>.kuml-small { font-size: 9px; }</style></defs>""" +
                    """<text class="kuml-small" x="0" y="20">label</text></svg>"""
            IbdViewBox
                .textBoxes(svg = svg)
                .single()
                .rect.size.height shouldBe 1.2f * 9f
        }
    })
