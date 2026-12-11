package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0079: an activity with its parameters and activity parameter nodes travels through XMI (nodes and edges: ActivityNodesXmiRoundtripTest). */
class ActivityParameterXmiRoundtripTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.ACTIVITY, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun param(
            name: String,
            dir: ParameterDirection,
            type: String = "Int",
        ) = UmlParameter(id = "act.$name", name = name, type = UmlTypeRef(name = type), direction = dir)

        fun pnode(
            name: String,
            parameterName: String,
        ) = UmlActivityNode(
            id = "node-$name",
            name = name,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = "act.$parameterName",
        )

        fun roundTrip(model: KumlModel): Pair<String, KumlDiagram> {
            val file = File.createTempFile("kuml-wave39-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to XmiImporter().import(file).root as KumlDiagram
        }

        val four =
            UmlActivity(
                id = "act",
                name = "Process",
                parameters =
                    listOf(
                        param("x", ParameterDirection.IN),
                        param("y", ParameterDirection.INOUT, type = "Mystery"),
                        param("z", ParameterDirection.OUT, type = "String"),
                        param("r", ParameterDirection.RETURN),
                    ),
            )

        test("an activity with parameters in all four directions and two parameter nodes round-trips") {
            val (xmi, back) =
                roundTrip(modelOf(four, pnode("in", "x"), pnode("ret", "r")))
            xmi shouldContain "uml:Activity"
            xmi shouldContain "uml:ActivityParameterNode"
            back.type shouldBe DiagramType.ACTIVITY
            val activity = back.elements.filterIsInstance<UmlActivity>().single()
            activity.id shouldBe "act"
            activity.name shouldBe "Process"
            activity.parameters.map { Triple(it.id, it.direction, it.type.name) } shouldBe
                four.parameters.map { Triple(it.id, it.direction, it.type.name) }
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { Triple(it.id, it.kind, it.parameterId) } shouldBe
                listOf(
                    Triple("node-in", UmlActivityNodeKind.ACTIVITY_PARAMETER, "act.x"),
                    Triple("node-ret", UmlActivityNodeKind.ACTIVITY_PARAMETER, "act.r"),
                )
            back.elements.filterIsInstance<UmlClass>() shouldHaveSize 0
        }

        test("a parameter whose type does not resolve is exported without a type and survives the round trip by name") {
            val (xmi, back) = roundTrip(modelOf(four))
            xmi shouldContain "kuml:type=Mystery"
            back.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .parameters
                .first { it.name == "y" }
                .type.name shouldBe "Mystery"
        }

        test("a parameter node naming an unknown parameter is left out of the export") {
            val orphan = UmlActivityNode(id = "o", name = "o", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "nope")
            val (xmi, back) = roundTrip(modelOf(four, orphan))
            back.elements.filterIsInstance<UmlActivityNode>() shouldHaveSize 0
            xmi shouldNotContain "uml:ActivityParameterNode"
        }

        test("an activity with nodes and edges carries no partial-export marker any more") {
            val action = UmlActivityNode(id = "a", name = "A", kind = UmlActivityNodeKind.ACTION)
            val edge = UmlActivityEdge(id = "e", sourceId = "node-in", targetId = "a")
            roundTrip(modelOf(four, pnode("in", "x"), action, edge)).first shouldNotContain "UML-0080"
        }

        test("a pure parameter activity export raises no dropped-elements warning") {
            val exporter = XmiExporter()
            val file = File.createTempFile("kuml-wave39-warn-", ".xmi")
            file.deleteOnExit()
            exporter.export(model = modelOf(four, pnode("in", "x"), pnode("ret", "r")), outputFile = file)
            exporter.warnings.filter { it.contains("does not cover") } shouldBe emptyList()
        }

        test("a Welle-39 file with the old partial-export comment is still read") {
            val file = File.createTempFile("kuml-wave39-old-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = modelOf(four, pnode("in", "x")), outputFile = file)
            file.writeText(
                file.readText().replace(
                    "</packagedElement>",
                    "<ownedComment xmi:id=\"oc\" body=\"kUML: activity nodes and edges other than ActivityParameterNode are not exported (UML-0080)\"/></packagedElement>",
                ),
            )
            val back = XmiImporter().import(file).root as KumlDiagram
            back.elements.filterIsInstance<UmlActivity>() shouldHaveSize 1
            back.elements.filterIsInstance<UmlActivityNode>() shouldHaveSize 1
        }

        test("more than MAX_PARAMETERS parameters are capped on export") {
            val many =
                UmlActivity(
                    id = "act",
                    name = "Many",
                    parameters = (1..(UmlActivity.MAX_PARAMETERS + 8)).map { param("p$it", ParameterDirection.IN) },
                )
            val (_, back) = roundTrip(modelOf(many))
            back.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .parameters shouldHaveSize UmlActivity.MAX_PARAMETERS
        }

        test("a foreign XMI with more than MAX_PARAMETERS parameters is capped on import") {
            val many =
                UmlActivity(
                    id = "act",
                    name = "Many",
                    parameters = (1..UmlActivity.MAX_PARAMETERS).map { param("p$it", ParameterDirection.IN) },
                )
            val file = File.createTempFile("kuml-wave39-many-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = modelOf(many), outputFile = file)
            // Hand-extend the file: 20 more parameters named q1..q20, after the exporter's own.
            val extra = (1..20).joinToString("") { "<ownedParameter xmi:id=\"q$it\" name=\"q$it\"/>" }
            file.writeText(file.readText().replace("</packagedElement>", "$extra</packagedElement>"))
            val back = XmiImporter().import(file).root as KumlDiagram
            back.elements
                .filterIsInstance<UmlActivity>()
                .single()
                .parameters shouldHaveSize UmlActivity.MAX_PARAMETERS
        }

        test("a model without an activity exports and imports as before") {
            val cls = UmlClass(id = "C", name = "C")
            val model =
                KumlModel(
                    root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = listOf(cls)),
                    language = ModelingLanguage.UML,
                    level = ModelLevel.PIM,
                    name = "m",
                )
            val (xmi, back) = roundTrip(model)
            val dump = System.getenv("KUML_DUMP_GOLDEN")
            if (dump != null) File(dump, "no-activity.xmi").writeText(xmi)
            val golden =
                checkNotNull(this::class.java.classLoader.getResourceAsStream("golden/activity/no-activity.xmi")) { "missing golden" }
                    .readBytes()
                    .toString(Charsets.UTF_8)
            xmi shouldBe golden
            xmi shouldNotContain "uml:Activity"
            back.type shouldBe DiagramType.CLASS
            back.elements.filterIsInstance<UmlActivity>() shouldHaveSize 0
        }

        test("UML-0078: an INOUT pair keeps its roles; without edges the document order decides; a legacy node keeps null") {
            val inout = param("y", ParameterDirection.INOUT)
            val act = UmlActivity(id = "act", name = "Process", parameters = listOf(inout))
            val a = pnode("a", "y").copy(parameterRole = UmlParameterNodeRole.INPUT)
            val b = pnode("b", "y").copy(parameterRole = UmlParameterNodeRole.OUTPUT)
            val (_, back) = roundTrip(modelOf(act, a, b))
            back.elements.filterIsInstance<UmlActivityNode>().map { it.parameterRole } shouldBe
                listOf(UmlParameterNodeRole.INPUT, UmlParameterNodeRole.OUTPUT)
            val (_, legacy) = roundTrip(modelOf(act, pnode("old", "y")))
            legacy.elements
                .filterIsInstance<UmlActivityNode>()
                .single()
                .parameterRole shouldBe null
        }

        test("UML-0078: edge directions decide the roles on import, even against the document order") {
            val act = UmlActivity(id = "act", name = "Process", parameters = listOf(param("y", ParameterDirection.INOUT)))
            val action = UmlActivityNode(id = "act1", name = "Act", kind = UmlActivityNodeKind.ACTION)
            val first = pnode("first", "y")
            val second = pnode("second", "y")
            val edges =
                listOf(
                    UmlActivityEdge(id = "e1", sourceId = action.id, targetId = first.id, isObjectFlow = true),
                    UmlActivityEdge(id = "e2", sourceId = second.id, targetId = action.id, isObjectFlow = true),
                )
            val (_, back) = roundTrip(modelOf(act, action, first, second, *edges.toTypedArray()))
            val roles =
                back.elements.filterIsInstance<UmlActivityNode>().filter { it.parameterId != null }.associate {
                    it.id to
                        it.parameterRole
                }
            roles["node-first"] shouldBe UmlParameterNodeRole.OUTPUT
            roles["node-second"] shouldBe UmlParameterNodeRole.INPUT
        }

        test("UML-0078: a third node for the same INOUT parameter gets no role and does not crash; IN nodes keep null") {
            val act =
                UmlActivity(
                    id = "act",
                    name = "Process",
                    parameters = listOf(param("y", ParameterDirection.INOUT), param("x", ParameterDirection.IN)),
                )
            val (_, back) = roundTrip(modelOf(act, pnode("a", "y"), pnode("b", "y"), pnode("c", "y"), pnode("d", "x")))
            val nodes = back.elements.filterIsInstance<UmlActivityNode>()
            nodes.map { it.parameterRole } shouldBe listOf(UmlParameterNodeRole.INPUT, UmlParameterNodeRole.OUTPUT, null, null)
        }
    })
