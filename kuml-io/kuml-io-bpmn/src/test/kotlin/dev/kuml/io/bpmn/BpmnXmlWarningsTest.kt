package dev.kuml.io.bpmn

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class BpmnXmlWarningsTest :
    FunSpec({
        test("every unsupported construct is named") {
            val xml =
                """<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:x="urn:x"
                     xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI">
                     <message id="m"/><signal id="sg"/><error id="er"/><choreography id="ch"/><x:thing/>
                     <process id="p" isExecutable="true"><documentation>d</documentation><extensionElements/>
                       <adHocSubProcess id="ad"><task id="t0"/></adHocSubProcess>
                       <startEvent id="s"><timerEventDefinition><timeDuration>PT1H</timeDuration></timerEventDefinition></startEvent>
                       <intermediateCatchEvent id="i"><messageEventDefinition messageRef="m"/><signalEventDefinition/></intermediateCatchEvent>
                       <task id="t" x:assignee="bob"/>
                     </process>
                     <bpmndi:BPMNDiagram id="d"/>
                   </definitions>"""
            val text =
                BpmnXmlImporter()
                    .importWithWarnings(xml)
                    .warnings
                    .joinToString("\n")
            listOf(
                "'message'",
                "'signal'",
                "'error'",
                "'choreography'",
                "element(s) of another namespace",
                "attribute(s) of another namespace",
                "'process@isExecutable'",
                "'documentation'",
                "'extensionElements'",
                "ad-hoc sub-process",
                "'timeDuration'",
                "'messageEventDefinition@messageRef'",
                "several definitions",
                "diagram interchange",
            ).forEach { text shouldContain it }
        }

        test("control characters from the document never reach a warning") {
            val xml =
                definitions(
                    """<process id="p&#x9b;&#x202E;"><laneSet><lane id="l"/></laneSet><task id="t"/></process>""",
                )
            val warnings = BpmnXmlImporter().importWithWarnings(xml).warnings
            warnings.any { "lanes of process" in it } shouldBe true
            warnings.joinToString().any { Character.isISOControl(it) || it == '‮' } shouldBe false
        }

        test("warnings are capped") {
            val many = (1..500).joinToString("") { "<unknown$it/>" }
            BpmnXmlImporter().importWithWarnings(definitions("""<process id="p">$many</process>""")).warnings shouldHaveSize 41
        }

        test("a lossless document has no import warning") {
            BpmnXmlImporter()
                .importWithWarnings(BpmnXmlExporter().export(fullModel()))
                .warnings shouldBe emptyList()
        }
    })
