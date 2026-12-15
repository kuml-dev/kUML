package dev.kuml.io.xmi

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Byte-identity guard: the output for supported elements must not change when the export grows. */
class OmgXmiGoldenTest :
    FunSpec({
        test("the order domain sample is written exactly as before") {
            val xml = OmgXmiExporter().export(umlModel(diagram = sample(), name = "orders")).xml
            val golden = checkNotNull(javaClass.getResourceAsStream("/omg-order-domain.xml")).readBytes().toString(Charsets.UTF_8)
            xml.replace("\r\n", "\n") shouldBe golden.replace("\r\n", "\n")
        }
    })
