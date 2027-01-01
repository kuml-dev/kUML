package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.FormatResolver
import dev.kuml.cli.KumlCli
import dev.kuml.cli.exitCodeFor
import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files

private class Result(
    val code: Int,
    val err: String,
)

class InstalledPluginsRendererTest :
    FunSpec({
        lateinit var root: File
        lateinit var plugins: File
        lateinit var work: File
        val windows = System.getProperty("os.name").startsWith("Windows")

        fun reset() {
            PluginRegistry.clearForTest()
            ThemeRegistry.clear()
            LayoutEngineRegistry.clear()
            CodeGenRegistry.clear()
        }

        beforeEach {
            reset()
            root = Files.createTempDirectory("kuml-plugin-renderer-").toFile()
            plugins = File(root, "plugins").apply { mkdirs() }
            work = File(root, "work").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(plugins.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(File(root, "system").toPath())
        }
        afterEach {
            PluginScanPath.clearTestOverride()
            reset()
            root.deleteRecursively()
        }

        fun install(
            id: String = "r",
            implementation: String = "UseRendererPlugin",
            record: Boolean = true,
            apiVersion: String = "1.0",
        ): File =
            installUsePlugin(
                dir = plugins,
                id = id,
                category = "renderer",
                implementation = implementation,
                record = record,
                apiVersion = apiVersion,
            )

        fun script(
            name: String,
            content: String,
        ) = File(work, name).apply { writeText(content) }

        fun uml() = script(name = "uml.kuml.kts", content = "classDiagram(name = \"T\") {\n    classOf(name = \"Order\")\n}\n")

        /** Runs the command line as `main` does, so that the exit code is the documented one. */
        fun kuml(vararg args: String): Result {
            val err = ByteArrayOutputStream()
            val previous = System.err
            System.setErr(PrintStream(err, true))
            var usage = ""
            val code =
                try {
                    val cli = KumlCli()
                    try {
                        cli.parse(args.toList())
                        0
                    } catch (e: CliktError) {
                        usage = cli.getFormattedHelp(e).orEmpty()
                        exitCodeFor(e)
                    }
                } finally {
                    System.setErr(previous)
                }
            return Result(code = code, err = err.toString() + usage)
        }

        fun render(
            input: File,
            vararg extra: String,
        ) = kuml("render", input.absolutePath, *extra)

        test("a plugin format renders to -o, and to the script name with the format as extension without -o") {
            install()
            val out = File(work, "sub/x.bin")

            render(uml(), "-f", "use-txt", "-o", out.absolutePath).code shouldBe 0
            out.readText() shouldBe "plugin T"

            render(uml(), "-f", "use-txt").code shouldBe 0
            File(work, "uml.use-txt").readText() shouldBe "plugin T"
        }

        test("the suffix of -o never selects a plugin") {
            install()
            val before = canaryRuns()
            val out = File(work, "x.use-txt")

            render(uml(), "-o", out.absolutePath).code shouldBe 0

            out.readText() shouldContain "<svg"
            canaryRuns() shouldBe before
        }

        test("a plugin cannot take a built-in format and none of its code runs; reload reports every format") {
            val input = uml()
            val out = File(work, "out.svg")
            render(input, "-o", out.absolutePath).code shouldBe 0
            val without = out.readBytes()
            reset()
            install(id = "a", implementation = "UseBuiltInFormatsRendererPlugin")
            val before = canaryRuns()

            render(input, "-f", "svg", "-o", out.absolutePath).code shouldBe 0

            out.readBytes().contentEquals(without) shouldBe true
            canaryRuns() shouldBe before
            val reload = KumlCli().test(listOf("plugin", "reload"))
            reload.statusCode shouldBe 0
            FormatResolver.BUILT_IN_FORMATS.forEach {
                reload.output shouldContain "Not registered: renderer '$it' of plugin 'a', the name is taken."
            }
        }

        test("a missing or unusable plugin is an unknown format with the reason, normal rendering still works") {
            val input = uml()

            fun unknown(reason: String) {
                val run = render(input, "-f", "use-txt")
                run.code shouldBe ExitCodes.SCRIPT_ERROR
                run.err shouldContain "Unknown output format: 'use-txt'. Built-in formats: svg, png"
                run.err shouldContain reason
                run.err shouldNotContain root.name
                render(input, "-o", File(work, "ok.svg").absolutePath).code shouldBe 0
                reset()
                plugins.listFiles()!!.forEach { it.deleteRecursively() }
            }

            unknown("From plugins: [].")
            install(record = false)
            unknown("r.jar: ")
            val jar = install()
            jar.appendBytes(byteArrayOf(0))
            unknown("r.jar: ")
            File(plugins, "broken.jar").writeText("nope")
            unknown("broken.jar: ")
            install(apiVersion = "99.0")
            unknown("r.jar: ")
        }

        test("two plugins with the same format are ambiguous") {
            install(id = "b")
            install(id = "a")

            val run = render(uml(), "-f", "use-txt")

            run.code shouldBe ExitCodes.SCRIPT_ERROR
            run.err shouldContain "Output format 'use-txt' is provided by several plugins: a, b."
        }

        test("a failing or silent plugin writes nothing and keeps an existing file") {
            install()
            val out = File(work, "out.bin").apply { writeText("old") }

            listOf(
                "use-throw" to "Renderer for format 'use-throw' failed (java.lang.IllegalArgumentException)",
                "use-empty" to "Renderer for format 'use-empty' returned no data",
            ).forEach { (format, message) ->
                val run = render(uml(), "-f", format, "-o", out.absolutePath)

                run.code shouldBe ExitCodes.SCRIPT_ERROR
                run.err shouldContain message
                run.err shouldNotContain "secret-text"
                run.err shouldNotContain "\u001b"
                out.readText() shouldBe "old"
                render(uml(), "-f", format).code shouldBe ExitCodes.SCRIPT_ERROR
                File(work, "uml.$format").exists() shouldBe false
            }
        }

        test("only UML diagrams of a declared type are rendered") {
            install()
            val state =
                script(
                    name = "state.kuml.kts",
                    content = "stateDiagram(name = \"S\") {\n    initialState()\n}\n",
                )

            listOf(File("src/test/resources/minimal-c4.kuml.kts"), File("src/test/resources/erm/valid-ecommerce.kuml.kts"))
                .forEach {
                    val run = render(it, "-f", "use-txt", "-o", File(work, "n.bin").absolutePath)
                    run.code shouldBe ExitCodes.SCRIPT_ERROR
                    run.err shouldContain "Installed renderer plugins render UML diagrams only"
                }
            val run = render(state, "-f", "use-txt")
            run.code shouldBe ExitCodes.SCRIPT_ERROR
            run.err shouldContain "The renderer for format 'use-txt' does not support uml-state diagrams. It declares: [uml-class]"
            File(work, "n.bin").exists() shouldBe false
        }

        test("an option without effect is a usage error, an unknown format is reported first") {
            install()
            val trace = script(name = "trace.json", content = "{}")

            listOf(
                listOf("--layout", "elk"),
                listOf("--notation", "martin"),
                listOf("--watermark"),
                listOf("--animated"),
                listOf("--trace", trace.absolutePath),
                listOf("--speed", "2"),
                listOf("--latex-standalone"),
                listOf("--latex-frame"),
                listOf("--theme", "plain"),
                listOf("--screen", "s"),
                listOf("--variant", "v"),
                listOf("--text-scale", "100"),
            ).forEach { option ->
                val run = render(uml(), "-f", "use-txt", *option.toTypedArray())

                run.code shouldBe ExitCodes.USAGE
                run.err shouldContain "${option.first()} does not apply to the plugin format 'use-txt'"
            }
            File(work, "uml.use-txt").exists() shouldBe false

            val typo = render(uml(), "-f", "svgg", "--theme", "plain")
            typo.code shouldBe ExitCodes.SCRIPT_ERROR
            typo.err shouldContain "Unknown output format: 'svgg'"
        }

        test("a link or a directory as target is not written").config(enabled = !windows) {
            install()
            val target = File(work, "target.txt").apply { writeText("keep") }
            val link = File(work, "link.bin")
            Files.createSymbolicLink(link.toPath(), target.toPath())
            val missing = File(work, "missing.txt")
            val dangling = File(work, "dangling.bin")
            Files.createSymbolicLink(dangling.toPath(), missing.toPath())
            val directory = File(work, "dir.bin").apply { mkdirs() }

            listOf(link, dangling, directory).forEach { out ->
                render(uml(), "-f", "use-txt", "-o", out.absolutePath).code shouldBe ExitCodes.IO_ERROR
            }

            target.readText() shouldBe "keep"
            missing.exists() shouldBe false
        }

        test("the input script is never overwritten") {
            install()
            val content = "classDiagram(name = \"T\") {\n    classOf(name = \"Order\")\n}\n"
            val input = script(name = "x.kts", content = content)

            val run = render(input, "-f", "kts")

            run.code shouldBe ExitCodes.IO_ERROR
            run.err shouldContain "the input script"
            input.readText() shouldBe content
        }

        test("a string that cannot be a format name runs no plugin code and is sanitised") {
            install()
            val before = canaryRuns()

            listOf("\u001b[2J", "../x", "USE-TXT").forEach { format ->
                val run = render(uml(), "-f", format)

                run.code shouldBe ExitCodes.SCRIPT_ERROR
                run.err shouldContain "Unknown output format"
                run.err shouldNotContain "\u001b"
            }

            canaryRuns() shouldBe before
        }

        test("a theme from the config file is only a note") {
            install()
            val config = script(name = "kuml.config.kts", content = "kumlConfig { render { themes { default = \"plain\" } } }\n")

            val run = render(uml(), "-f", "use-txt", "--config", config.absolutePath)

            run.code shouldBe 0
            run.err shouldContain "note: config theme 'plain' does not apply to the plugin format 'use-txt'"
        }

        test("the help of render names the formats and renderer plugins") {
            val help = KumlCli().test(listOf("render", "--help")).output

            help shouldContain "svg|png|latex|tex|apng|webp|mp4"
            help shouldContain "renderer plugin"
        }
    })
