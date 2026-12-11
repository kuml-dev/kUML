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
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.File

/** UML-0079: an activity with its parameters and activity parameter nodes travels through XMI (UML-0080: nothing else of it). */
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

        test("the partial-export comment exists exactly when other nodes or edges exist") {
            val action = UmlActivityNode(id = "a", name = "A", kind = UmlActivityNodeKind.ACTION)
            val edge = UmlActivityEdge(id = "e", sourceId = "node-in", targetId = "a")
            roundTrip(modelOf(four, pnode("in", "x"))).first shouldNotContain ACTIVITY_PARTIAL_COMMENT
            roundTrip(modelOf(four, pnode("in", "x"), action)).first shouldContain ACTIVITY_PARTIAL_COMMENT
            roundTrip(modelOf(four, pnode("in", "x"), action, edge)).first shouldContain ACTIVITY_PARTIAL_COMMENT
        }

        test("a pure parameter activity export raises no dropped-elements warning") {
            val exporter = XmiExporter()
            val file = File.createTempFile("kuml-wave39-warn-", ".xmi")
            file.deleteOnExit()
            exporter.export(model = modelOf(four, pnode("in", "x"), pnode("ret", "r")), outputFile = file)
            exporter.warnings.filter { it.contains("does not cover") } shouldBe emptyList()
        }

        test("only the omitted nodes and edges are reported as dropped") {
            val action = UmlActivityNode(id = "a", name = "A", kind = UmlActivityNodeKind.ACTION)
            val edge = UmlActivityEdge(id = "e", sourceId = "node-in", targetId = "a")
            val exporter = XmiExporter()
            val file = File.createTempFile("kuml-wave39-warn2-", ".xmi")
            file.deleteOnExit()
            exporter.export(model = modelOf(four, pnode("in", "x"), action, edge), outputFile = file)
            val warning = exporter.warnings.single { it.contains("does not cover") }
            warning shouldContain "2 element(s)"
            warning shouldContain "1 x UmlActivityNode"
            warning shouldContain "1 x UmlActivityEdge"
            warning shouldNotContain "UmlActivity,"
        }

        test("the marker comment and the other nodes do not come back as elements") {
            val action = UmlActivityNode(id = "a", name = "A", kind = UmlActivityNodeKind.ACTION)
            val (_, back) = roundTrip(modelOf(four, pnode("in", "x"), action))
            back.elements.filterIsInstance<UmlComment>() shouldHaveSize 0
            back.elements
                .filterIsInstance<UmlActivityNode>()
                .map { it.kind }
                .toSet() shouldBe
                setOf(UmlActivityNodeKind.ACTIVITY_PARAMETER)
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
            xmi shouldNotContain ACTIVITY_PARTIAL_COMMENT
            back.type shouldBe DiagramType.CLASS
            back.elements.filterIsInstance<UmlActivity>() shouldHaveSize 0
        }
    })
