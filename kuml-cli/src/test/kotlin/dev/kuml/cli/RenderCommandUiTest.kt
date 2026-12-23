package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/** ADR-0019 wave 1d-3a: `kuml render` and `kuml dump-json` for UI wireframe scripts. Skeleton checks only. */
class RenderCommandUiTest :
    FunSpec({
        fun fixture(name: String): String = File("src/test/resources/ui/$name.kuml.kts").absolutePath

        class Result(
            val statusCode: Int,
            val stdout: String,
            val stderr: String,
        )

        // The pipeline writes diagnostics with System.err, which clikt's test harness does not capture.
        fun render(vararg args: String): Result {
            val original = System.err
            val buffer = java.io.ByteArrayOutputStream()
            System.setErr(java.io.PrintStream(buffer, true, Charsets.UTF_8))
            try {
                val r = KumlCli().test(listOf("render") + args)
                return Result(r.statusCode, r.stdout, buffer.toString(Charsets.UTF_8) + r.stderr)
            } finally {
                System.setErr(original)
            }
        }

        fun tmp(): File = Files.createTempDirectory("kuml-ui-render").toFile()

        test("single plain screen is written to the exact -o path").config(timeout = kotlin.time.Duration.parse("60s")) {
            val out = File(tmp(), "login.svg")
            val r = render(fixture("valid-login"), "-o", out.absolutePath)
            r.statusCode shouldBe 0
            r.stdout shouldContain "Wrote ${out.absolutePath}"
            out.readText() shouldContain "<svg"
        }

        test("several images: stem plus suffix, one stdout line each") {
            val dir = tmp()
            val r = render(fixture("multi-screen"), "-o", File(dir, "konto.svg").absolutePath)
            r.statusCode shouldBe 0
            dir.list()!!.toList().shouldContainExactlyInAnyOrder(
                "konto.anmelden.svg",
                "konto.anmelden+fehler.svg",
                "konto.anmelden+hilfe-offen.svg",
                "konto.anmelden@hilfe.svg",
                "konto.start.svg",
            )
            r.stdout.lines().count { it.startsWith("Wrote ") } shouldBe 5
        }

        test("-o that is a directory uses the script name as stem") {
            val dir = tmp()
            val r = render(fixture("multi-screen"), "-o", dir.absolutePath)
            r.statusCode shouldBe 0
            dir.list()!!.toList().contains("multi-screen.start.svg") shouldBe true
        }

        test("--screen writes exactly -o and notes go to stderr") {
            val out = File(tmp(), "a.svg")
            val r = render(fixture("multi-screen"), "--screen", "anmelden", "--variant", "Fehler", "-o", out.absolutePath)
            r.statusCode shouldBe 0
            out.readText() shouldContain "Kein Konto"
            r.stderr shouldContain "Not shown"
        }

        test("unknown screen and unknown variant fail with the script exit code and write nothing") {
            val dir = tmp()
            val a = render(fixture("multi-screen"), "--screen", "anmelde", "-o", File(dir, "x.svg").absolutePath)
            a.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            a.stderr shouldContain "did you mean 'anmelden'"
            val b = render(fixture("multi-screen"), "--screen", "anmelden", "--variant", "Fehle", "-o", File(dir, "x.svg").absolutePath)
            b.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            b.stderr shouldContain "Unknown variant"
            dir.list()!!.size shouldBe 0
        }

        test("a validation error writes no file") {
            val dir = tmp()
            val r = render(fixture("invalid-collection"), "-o", File(dir, "x.svg").absolutePath)
            r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            r.stderr shouldContain "UI-VOC-001"
            dir.list()!!.size shouldBe 0
        }

        test("warnings are printed but the file is written") {
            val out = File(tmp(), "w.svg")
            val r = render(fixture("warnings-only"), "-o", out.absolutePath)
            r.statusCode shouldBe 0
            r.stderr shouldContain "UI-VOC-011"
            out.exists() shouldBe true
        }

        test("png has the requested width").config(timeout = kotlin.time.Duration.parse("120s")) {
            val out = File(tmp(), "p.png")
            val r = render(fixture("valid-login"), "-f", "png", "-w", "640", "-o", out.absolutePath)
            r.statusCode shouldBe 0
            out.readBytes().size shouldBeGreaterThan 100
            ImageIO.read(out).width shouldBe 640
        }

        test("formats that cannot hold a wireframe are refused") {
            for (f in listOf("latex", "tex")) {
                val r = render(fixture("valid-login"), "-f", f, "-o", File(tmp(), "x.$f").absolutePath)
                r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                r.stderr shouldContain "UI diagrams support svg and png"
            }
            val a = render(fixture("valid-login"), "-f", "apng", "--animated", "-o", File(tmp(), "x.apng").absolutePath)
            a.statusCode shouldBe ExitCodes.SCRIPT_ERROR
        }

        test("options that do not apply are refused loudly") {
            for (extra in listOf(listOf("--layout", "grid"), listOf("--watermark"), listOf("--animated"), listOf("--notation", "chen"))) {
                val r = render(fixture("valid-login"), *extra.toTypedArray(), "-o", File(tmp(), "x.svg").absolutePath)
                r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
                r.stderr shouldContain extra[0]
            }
            val t = render(fixture("valid-login"), "--theme", "plain", "-o", File(tmp(), "x.svg").absolutePath)
            t.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            t.stderr shouldContain "theme 'wireframe' only"
        }

        test("--theme wireframe is accepted") {
            val r = render(fixture("valid-login"), "--theme", "wireframe", "-o", File(tmp(), "x.svg").absolutePath)
            r.statusCode shouldBe 0
        }

        test("--text-scale out of range fails, in range works") {
            val bad = render(fixture("valid-login"), "--text-scale", "500", "-o", File(tmp(), "x.svg").absolutePath)
            bad.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            bad.stderr shouldContain "between 50 and 400"
            val ok = render(fixture("valid-login"), "--screen", "sign-in", "--text-scale", "150", "-o", File(tmp(), "y.svg").absolutePath)
            ok.statusCode shouldBe 0
        }

        test("--screen on a UML script is an error and writes nothing") {
            val dir = tmp()
            val r = render(File("src/test/resources/minimal.kuml.kts").absolutePath, "--screen", "x", "-o", File(dir, "m.svg").absolutePath)
            r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            r.stderr shouldContain "apply to UI diagrams only"
            dir.list()!!.size shouldBe 0
        }

        test("dump-json writes the UI model as JSON") {
            val dir = tmp()
            val r =
                KumlCli().test(
                    listOf(
                        "dump-json",
                        fixture("valid-login"),
                        "--model-out",
                        File(dir, "m.json").absolutePath,
                        "--diagram-out",
                        File(dir, "d.json").absolutePath,
                        "--layout-out",
                        File(dir, "l.json").absolutePath,
                    ),
                )
            r.statusCode shouldBe 0
            File(dir, "m.json").readText() shouldStartWith "{"
            dev.kuml.ui.UiJson
                .decode(File(dir, "m.json").readText())
                .name shouldBe "Support"
        }

        test("a model without screens fails and writes nothing") {
            val dir = tmp()
            val r = render(fixture("empty"), "-o", File(dir, "empty.svg").absolutePath)
            r.statusCode shouldBe ExitCodes.SCRIPT_ERROR
            r.stderr shouldContain "has no screens"
            dir.list()!!.size shouldBe 0
        }
    })
