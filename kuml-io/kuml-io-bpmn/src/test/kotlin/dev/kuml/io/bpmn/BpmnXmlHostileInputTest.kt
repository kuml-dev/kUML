package dev.kuml.io.bpmn

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class BpmnXmlHostileInputTest :
    FunSpec({
        fun rejected(
            xml: String,
            limits: BpmnXmlReadLimits = BpmnXmlReadLimits(),
        ): String {
            val original = System.err
            val buffer = ByteArrayOutputStream()
            System.setErr(PrintStream(buffer, true, Charsets.UTF_8))
            val message =
                try {
                    shouldThrow<BpmnXmlImportException> {
                        BpmnXmlImporter(limits).importWithWarnings(xml.byteInputStream())
                    }.message!!
                } finally {
                    System.setErr(original)
                }
            buffer.toString(Charsets.UTF_8) shouldBe ""
            return message
        }

        val model = "http://www.omg.org/spec/BPMN/20100524/MODEL"

        test("DOCTYPE, external entities, billion laughs and external DTD are rejected") {
            rejected("""<!DOCTYPE d [<!ENTITY e SYSTEM "file:///etc/passwd">]><definitions xmlns="$model">&e;</definitions>""")
            rejected(
                """<!DOCTYPE d [<!ENTITY a "aaaaaaaaaa"><!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;">]>
                   <definitions xmlns="$model">&b;</definitions>""",
            )
            rejected("""<!DOCTYPE definitions SYSTEM "http://127.0.0.1:1/x.dtd"><definitions xmlns="$model"/>""")
            rejected("<definitions")
        }

        test("XInclude is not followed") {
            val xml =
                definitions(
                    """<process id="p" xmlns:xi="http://www.w3.org/2001/XInclude">
                       <textAnnotation id="n"><text><xi:include href="file:///etc/passwd" parse="text"/></text></textAnnotation></process>""",
                )
            BpmnXmlImporter()
                .import(xml)
                .processes
                .single()
                .textAnnotations
                .single()
                .note.body shouldBe ""
        }

        test("another root element or namespace is rejected") {
            rejected("<html/>") shouldContain "not a BPMN 2.0 document"
            rejected("<definitions/>") shouldContain "not a BPMN 2.0 document"
            rejected("""<definitions xmlns="urn:other"/>""") shouldContain "not a BPMN 2.0 document"
        }

        test("duplicate ids are rejected") {
            rejected(definitions("""<process id="p"><task id="a"/><task id="a"/></process>""")) shouldContain "duplicate id 'a'"
        }

        test("depth, element count, byte size, attributes and text limits") {
            val deep = "<subProcess>".repeat(200) + "</subProcess>".repeat(200)
            rejected(definitions("""<process id="p">$deep</process>""")) shouldContain "parser limit"
            val small = BpmnXmlReadLimits(maxElements = 3, maxDepth = 3)
            rejected(definitions("<process/><process/><process/>"), small)
            rejected(definitions("<process><task><incoming/></task></process>"), small)
            rejected(definitions("<process id=\"p\"/>"), BpmnXmlReadLimits(maxBytes = 20)) shouldContain "size limit"
            rejected(definitions("""<process a="1" b="2" c="3"/>"""), BpmnXmlReadLimits(maxAttributesPerElement = 2))
            rejected(definitions("""<process id="${"x".repeat(2000)}"/>""")) shouldContain "longer than"
            val text = rejected(definitions("""<process id="p"><documentation>${"secret".repeat(20_000)}</documentation></process>"""))
            text shouldContain "'p'"
            text shouldNotContain "secret"
        }

        test("the string variant has the same size limit") {
            shouldThrow<BpmnXmlImportException> {
                BpmnXmlImporter(BpmnXmlReadLimits(maxBytes = 10)).importWithWarnings(definitions(""))
            }
        }

        test("a model rule violation is an import exception") {
            rejected(
                definitions(
                    """<process id="p"><intermediateCatchEvent id="e"><terminateEventDefinition/></intermediateCatchEvent></process>""",
                ),
            ) shouldContain "model rule"
        }
    })
