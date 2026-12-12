package dev.kuml.bpmn

import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataOutput
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnProcess
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0088: ioSpecification of a process and the DSL for data inputs and outputs. */
class BpmnIoSpecificationTest :
    FunSpec({
        test("a process has no ioSpecification by default") {
            BpmnProcess(id = "p").ioSpecification.shouldBeNull()
        }

        test("the DSL declares data inputs and outputs with deterministic ids and associations may use them") {
            val model =
                bpmnModel(name = "M") {
                    process(id = "p", name = "P") {
                        val t = task(name = "Work")
                        val i = dataInput(name = "order", collection = true)
                        val o = dataOutput(name = "receipt")
                        dataAssociation(from = i, to = t)
                        dataAssociation(from = t, to = o)
                    }
                }
            val process = model.processes.single()
            val io = process.ioSpecification!!
            io.dataInputs shouldBe listOf(BpmnDataInput(id = "p_in_1", name = "order", collection = true))
            io.dataOutputs shouldBe listOf(BpmnDataOutput(id = "p_out_2", name = "receipt"))
            process.dataAssociations.size shouldBe 2
            process.elementById("p_in_1") shouldBe io.dataInputs.single()
            process.elementById("p_out_2") shouldBe io.dataOutputs.single()
            model.elementById("p_in_1") shouldBe io.dataInputs.single()
        }

        test("a process without data inputs and outputs keeps a null ioSpecification and the old JSON") {
            val model = bpmnModel(name = "M") { process(id = "p") { task(name = "T") } }
            model.processes
                .single()
                .ioSpecification
                .shouldBeNull()
            val json = Json.encodeToString(model)
            json shouldNotContain "ioSpecification"
            Json.decodeFromString<BpmnModel>(json) shouldBe model
        }

        test("a process with ioSpecification survives JSON") {
            val model = bpmnModel(name = "M") { process(id = "p") { dataInput(name = "x") } }
            val json = Json.encodeToString(model)
            Json.decodeFromString<BpmnModel>(json) shouldBe model
        }
    })
