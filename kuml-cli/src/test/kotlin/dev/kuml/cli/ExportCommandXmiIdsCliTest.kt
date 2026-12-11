package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

class ExportCommandXmiIdsCliTest :
    FunSpec({
        val emfAvailable =
            try {
                Class.forName("dev.kuml.io.emf.XmiExporter")
                true
            } catch (_: ClassNotFoundException) {
                false
            }

        fun script(dir: java.io.File) =
            dir.resolve("m.kuml.kts").apply {
                writeText(
                    """
                    classDiagram("Test") {
                        classOf("Foo") { attribute("bar", "String") }
                    }
                    """.trimIndent(),
                )
            }

        test("--xmi-ids writes an xmi:id on the attribute") {
            if (!emfAvailable) return@test
            val dir = Files.createTempDirectory("kuml-xmi-ids-").toFile()
            val out = dir.resolve("o.xmi")
            val r = KumlCli().test(listOf("export", "--format", "xmi", "--xmi-ids", script(dir).absolutePath, "-o", out.absolutePath))
            r.statusCode shouldBe 0
            Regex("<ownedAttribute[^>]*xmi:id=").containsMatchIn(out.readText()) shouldBe true
        }

        test("--xmi-ids without --format xmi is a usage error") {
            val dir = Files.createTempDirectory("kuml-xmi-ids-err-").toFile()
            val r = KumlCli().test(listOf("export", "--format", "arxml", "--xmi-ids", script(dir).absolutePath))
            r.statusCode shouldBe ExitCodes.USAGE
        }

        test("help lists --xmi-ids") {
            KumlCli().test(listOf("export", "--help")).output shouldContain "--xmi-ids"
        }
    })
