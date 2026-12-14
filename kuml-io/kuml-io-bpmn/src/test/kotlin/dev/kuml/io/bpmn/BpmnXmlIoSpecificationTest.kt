package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataOutput
import dev.kuml.bpmn.model.BpmnInputOutputSpecification
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.DataAssociation
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0088: ioSpecification and the standard form of data associations at tasks. */
class BpmnXmlIoSpecificationTest :
    FunSpec({
        fun model(process: BpmnProcess) = BpmnModel(name = "M", processes = listOf(process))

        val io =
            BpmnInputOutputSpecification(
                dataInputs = listOf(BpmnDataInput(id = "p_in", name = "order", collection = true)),
                dataOutputs = listOf(BpmnDataOutput(id = "p_out", name = "receipt")),
            )
        val base =
            BpmnProcess(
                id = "p",
                name = "P",
                flowNodes = listOf(BpmnTask(id = "t", name = "Work"), BpmnCallActivity(id = "c", name = "Call", calledElement = "x")),
                dataAssociations =
                    listOf(
                        DataAssociation(id = "a1", sourceRef = "p_in", targetRef = "t"),
                        DataAssociation(id = "a2", sourceRef = "t", targetRef = "p_out"),
                        DataAssociation(id = "a3", sourceRef = "p_in", targetRef = "c"),
                    ),
                ioSpecification = io,
            )

        test("export writes ioSpecification with input and output sets before the flow nodes") {
            val xml = BpmnXmlExporter().export(model(base))
            xml shouldContain """<ioSpecification id="p_io">"""
            xml shouldContain """<dataInput id="p_in" name="order" isCollection="true"/>"""
            xml shouldContain """<dataOutput id="p_out" name="receipt"/>"""
            xml shouldContain "<dataInputRefs>p_in</dataInputRefs>"
            xml shouldContain "<dataOutputRefs>p_out</dataOutputRefs>"
            (xml.indexOf("<ioSpecification id=\"p_io\">") < xml.indexOf("<task id=\"t\"")) shouldBe true
        }

        test("export writes task associations in the standard form with child elements and a local ioSpecification") {
            val xml = BpmnXmlExporter().export(model(base))
            val task = xml.substringAfter("<task id=\"t\"").substringBefore("</task>")
            task shouldContain """<ioSpecification id="t_io">"""
            task shouldContain """<dataInput id="a1_in"/>"""
            task shouldContain """<dataOutput id="a2_out"/>"""
            task shouldContain """<dataInputAssociation id="a1">"""
            task shouldContain "<sourceRef>p_in</sourceRef>"
            task shouldContain "<targetRef>a1_in</targetRef>"
            task shouldContain """<dataOutputAssociation id="a2">"""
            task shouldContain "<sourceRef>a2_out</sourceRef>"
            task shouldContain "<targetRef>p_out</targetRef>"
            // XSD order: ioSpecification, dataInputAssociation, dataOutputAssociation
            (task.indexOf("<ioSpecification") < task.indexOf("<dataInputAssociation")) shouldBe true
            (task.indexOf("<dataInputAssociation") < task.indexOf("<dataOutputAssociation")) shouldBe true
            xml.substringAfter("<callActivity").substringBefore("</callActivity>") shouldContain """<dataInputAssociation id="a3">"""
            xml shouldNotContain "<dataAssociation"
        }

        test("an association without a task endpoint stays a process child") {
            val process =
                BpmnProcess(
                    id = "p",
                    dataObjects = listOf(BpmnDataObject(id = "d1"), BpmnDataObject(id = "d2")),
                    dataAssociations = listOf(DataAssociation(id = "x", sourceRef = "d1", targetRef = "d2")),
                )
            val xml = BpmnXmlExporter().export(model(process))
            xml shouldContain """<dataAssociation id="x" sourceRef="d1" targetRef="d2"/>"""
            BpmnXmlImporter()
                .import(xml)
                .processes
                .single()
                .dataAssociations
                .single() shouldBe process.dataAssociations.single()
        }

        test("a process without ioSpecification and associations exports as before") {
            val xml = BpmnXmlExporter().export(model(BpmnProcess(id = "p", flowNodes = listOf(BpmnTask(id = "t", name = "T")))))
            xml shouldContain "  <process id=\"p\">\n    <task id=\"t\" name=\"T\"/>\n  </process>\n"
            xml shouldNotContain "ioSpecification"
        }

        test("round trip keeps ioSpecification and the associations") {
            val imported = BpmnXmlImporter().import(BpmnXmlExporter().export(model(base))).processes.single()
            imported.ioSpecification shouldBe io
            imported.dataAssociations.map { Triple(it.id, it.sourceRef, it.targetRef) }.toSet() shouldBe
                setOf(Triple("a1", "p_in", "t"), Triple("a2", "t", "p_out"), Triple("a3", "p_in", "c"))
        }

        test("hostile names and ids are escaped and survive the round trip") {
            val evil = "a\"<b>&c"
            val process =
                BpmnProcess(
                    id = "p",
                    flowNodes = listOf(BpmnTask(id = "t")),
                    dataAssociations = listOf(DataAssociation(id = "x\"y", sourceRef = "in<1>", targetRef = "t")),
                    ioSpecification =
                        BpmnInputOutputSpecification(dataInputs = listOf(BpmnDataInput(id = "in<1>", name = evil))),
                )
            val xml = BpmnXmlExporter().export(model(process))
            xml shouldNotContain evil
            val imported = BpmnXmlImporter().import(xml).processes.single()
            imported.ioSpecification!!
                .dataInputs
                .single()
                .name shouldBe evil
            imported.dataAssociations.single().id shouldBe "x\"y"
            imported.dataAssociations.single().sourceRef shouldBe "in<1>"
        }

        test("import reads the standard form, several sources, output associations and the old attribute form") {
            val xml =
                """
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" name="M">
                  <process id="p">
                    <task id="t">
                      <dataInputAssociation id="i1"><sourceRef>d1</sourceRef><sourceRef>d2</sourceRef><targetRef>loc</targetRef></dataInputAssociation>
                      <dataInputAssociation id="i2"/>
                      <dataOutputAssociation id="o1"><sourceRef>loc</sourceRef><targetRef>d3</targetRef></dataOutputAssociation>
                      <dataOutputAssociation id="o2"><sourceRef>loc</sourceRef></dataOutputAssociation>
                      <dataInputAssociation id="i3" sourceRef="d4" targetRef="loc"/>
                    </task>
                    <dataInputAssociation id="old" sourceRef="s" targetRef="t"/>
                  </process>
                </definitions>
                """.trimIndent()
            val process = BpmnXmlImporter().import(xml).processes.single()
            process.dataAssociations.map { Triple(it.id, it.sourceRef, it.targetRef) } shouldBe
                listOf(
                    Triple("i1", "d1", "t"),
                    Triple("i1_2", "d2", "t"),
                    Triple("o1", "t", "d3"),
                    Triple("i3", "d4", "t"),
                    Triple("old", "s", "t"),
                )
        }

        test("import reads associations of a task inside a sub-process") {
            val xml =
                """
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" name="M">
                  <process id="p">
                    <subProcess id="sp">
                      <task id="t"><dataInputAssociation id="i"><sourceRef>d</sourceRef><targetRef>l</targetRef></dataInputAssociation></task>
                    </subProcess>
                  </process>
                </definitions>
                """.trimIndent()
            val sp =
                BpmnXmlImporter()
                    .import(xml)
                    .processes
                    .single()
                    .flowNodes
                    .single() as dev.kuml.bpmn.model.BpmnSubProcess
            sp.innerDataAssociations.single().sourceRef shouldBe "d"
            sp.innerDataAssociations.single().targetRef shouldBe "t"
        }

        test("associations of a sub-process and of its content are written into the activity and read back") {
            val process =
                dev.kuml.bpmn.model.BpmnProcess(
                    id = "p",
                    flowNodes =
                        listOf(
                            dev.kuml.bpmn.model.BpmnSubProcess(
                                id = "sp",
                                expanded = true,
                                flowElements = listOf("t"),
                                flowElementNodes =
                                    listOf(
                                        dev.kuml.bpmn.model
                                            .BpmnTask(id = "t"),
                                    ),
                            ),
                        ),
                    dataAssociations =
                        listOf(
                            dev.kuml.bpmn.model
                                .DataAssociation(id = "i", sourceRef = "d", targetRef = "sp"),
                            dev.kuml.bpmn.model
                                .DataAssociation(id = "o", sourceRef = "t", targetRef = "r"),
                        ),
                )
            val xml = BpmnXmlExporter().export(model(process))
            xml shouldNotContain "<dataAssociation "
            // the sub-process' own association precedes its content, the inner one sits in the task
            (xml.indexOf("<dataInputAssociation") < xml.indexOf("<task ")) shouldBe true
            xml.substringAfter("<task ").substringBefore("</task>") shouldContain "<dataOutputAssociation"

            val imported =
                BpmnXmlImporter()
                    .import(xml)
                    .processes
                    .single()
            imported.dataAssociations.single().targetRef shouldBe "sp"
            val sp = imported.flowNodes.single() as dev.kuml.bpmn.model.BpmnSubProcess
            sp.innerDataAssociations.single().sourceRef shouldBe "t"
        }

        test("import refuses more than the entry limit and still reads the limit") {
            fun xml(n: Int) =
                buildString {
                    append("""<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"><process id="p"><ioSpecification id="io">""")
                    repeat(n) { append("""<dataInput id="i$it"/>""") }
                    append("</ioSpecification></process></definitions>")
                }
            BpmnXmlImporter()
                .import(xml(1000))
                .processes
                .single()
                .ioSpecification!!
                .dataInputs.size shouldBe 1000
            shouldThrow<IllegalArgumentException> { BpmnXmlImporter().import(xml(1001)) }
        }

        test("a doctype is still refused") {
            shouldThrow<Exception> {
                BpmnXmlImporter().import("""<!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><definitions>&e;</definitions>""")
            }
        }
    })
