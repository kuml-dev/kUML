package dev.kuml.cli.plugin

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlCli
import dev.kuml.cli.RenderPipeline
import dev.kuml.cli.ScriptEvaluationException
import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private class Run(
    val code: Int,
    val out: String,
)

class InstalledPluginsRenderGenerateTest :
    FunSpec({
        lateinit var root: File
        lateinit var plugins: File
        lateinit var work: File

        fun reset() {
            PluginRegistry.clearForTest()
            ThemeRegistry.clear()
            LayoutEngineRegistry.clear()
            CodeGenRegistry.clear()
        }

        beforeEach {
            reset()
            root = Files.createTempDirectory("kuml-plugin-use-").toFile()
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

        fun classEntries(): Map<String, ByteArray> {
            val dir =
                File(
                    UsePlugin::class.java.protectionDomain.codeSource.location
                        .toURI(),
                )
            val path = UsePlugin::class.java.packageName.replace('.', '/')
            return File(dir, path)
                .listFiles()!!
                .filter { it.name.startsWith("Use") || it.name.startsWith("CanaryPluginKt") || it.name.startsWith("PluginUseFixtures") }
                .associate { "$path/${it.name}" to it.readBytes() }
        }

        fun install(
            id: String,
            category: String,
            implementation: String,
            record: Boolean = true,
        ): File {
            val file = File(plugins, "$id.jar")
            ZipOutputStream(file.outputStream()).use { zip ->
                classEntries().forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("kuml-plugin.json"))
                zip.write(
                    (
                        """{"schemaVersion":1,"id":"$id","name":"P","version":"1.0.0","pluginApiVersion":"1.0",""" +
                            """"extensions":[{"category":"$category","implementation":"dev.kuml.cli.plugin.$implementation",""" +
                            """"id":"e"}]}"""
                    ).toByteArray(),
                )
                zip.closeEntry()
            }
            if (record) adoptAll(plugins)
            return file
        }

        fun script(
            name: String,
            content: String,
        ) = File(work, name).apply { writeText(content) }

        fun uml(engine: String? = null) =
            script(
                name = "uml.kuml.kts",
                content =
                    "classDiagram(name = \"T\") {\n" +
                        engine?.let { "    layoutEngine = \"$it\"\n" }.orEmpty() +
                        "    classOf(name = \"Order\")\n    classOf(name = \"Customer\")\n}\n",
            )

        fun erm() = File("src/test/resources/erm/valid-ecommerce.kuml.kts")

        fun c4() = File("src/test/resources/minimal-c4.kuml.kts")

        /** `render` and `generate` print errors to System.err, clikt's echo goes to the result. */
        fun kuml(vararg args: String): Run {
            val err = ByteArrayOutputStream()
            val previous = System.err
            System.setErr(PrintStream(err, true))
            val result =
                try {
                    KumlCli().test(args.toList())
                } finally {
                    System.setErr(previous)
                }
            return Run(code = result.statusCode, out = result.output + err.toString())
        }

        fun render(
            input: File,
            vararg extra: String,
        ): Pair<Run, String> {
            val output = File(work, "out.svg").apply { delete() }
            val run = kuml("render", input.absolutePath, "-o", output.absolutePath, *extra)
            return run to if (output.isFile) output.readText() else ""
        }

        fun generate(
            input: File,
            generator: String,
        ) = kuml("generate", "-i", input.absolutePath, "-o", File(work, "gen").absolutePath, "--plugin", generator)

        test("render uses the theme of an installed plugin, from the option and from the config") {
            install(id = "t", category = "theme", implementation = "UseThemePlugin")

            val (run, svg) = render(uml(), "--theme", "use-theme")
            run.code shouldBe 0
            svg.uppercase() shouldContain "#ABCDEF"

            val config = script(name = "kuml.config.kts", content = "kumlConfig { render { themes { default = \"use-theme\" } } }\n")
            val (configRun, configSvg) = render(uml(), "--config", config.absolutePath)
            configRun.code shouldBe 0
            configSvg.uppercase() shouldContain "#ABCDEF"
        }

        test("render uses the layout engine of an installed plugin, from the option, the diagram and for ERM") {
            install(id = "l", category = "layout", implementation = "UseLayoutPlugin")

            val (option, optionSvg) = render(uml(), "--layout", "use.row")
            option.out shouldNotContain "Unknown"
            option.code shouldBe 0
            optionSvg shouldContain "translate(1250,"

            val (metadata, metadataSvg) = render(uml(engine = "use.row"))
            metadata.code shouldBe 0
            metadataSvg shouldContain "translate(1250,"

            val (ermRun, ermSvg) = render(erm(), "--layout", "use.row")
            ermRun.code shouldBe 0
            ermSvg shouldContain "translate(1250,"
        }

        test("a plugin engine with an incomplete result fails the render as a script error") {
            install(id = "l", category = "layout", implementation = "UseNoEdgesLayoutPlugin")

            val (run, svg) = render(erm(), "--layout", "use.noedges")

            run.code shouldBe ExitCodes.SCRIPT_ERROR
            run.out shouldContain "Layout engine 'use.noedges' returned no route for an edge"
            run.out shouldNotContain "I/O error"
            svg shouldBe ""
        }

        test("generate reports a target outside the output directory, for one and for several scripts").config(
            enabled = !System.getProperty("os.name").startsWith("Windows"),
        ) {
            val outside = File(root, "outside.sql")
            val gen = File(work, "gen").apply { mkdirs() }
            Files.createSymbolicLink(File(gen, "schema.sql").toPath(), outside.toPath())
            val second = script(name = "b.kuml.kts", content = "classDiagram(name = \"B\") {\n    classOf(name = \"Item\")\n}\n")

            val single = generate(uml(), "sql")
            val multi = kuml("generate", "-i", uml().absolutePath, "-i", second.absolutePath, "-o", gen.absolutePath, "--plugin", "sql")

            listOf(single, multi).forEach { run ->
                run.code shouldBe ExitCodes.SCRIPT_ERROR
                run.out shouldContain "Code generation error: Generated path"
            }
            outside.exists() shouldBe false
        }

        test("plugin reload reports a name that is already taken") {
            install(id = "a", category = "theme", implementation = "UseThemePlugin")
            install(id = "b", category = "theme", implementation = "UseThemePlugin")

            val run = kuml("plugin", "reload")

            run.code shouldBe 0
            run.out shouldContain "Not registered: theme 'use-theme' of plugin 'b', the name is taken."
        }

        test("a plugin engine for a C4 diagram is an error, not silently ignored") {
            install(id = "l", category = "layout", implementation = "UseLayoutPlugin")

            val (run, _) = render(c4(), "--layout", "use.row")

            run.code shouldBe ExitCodes.SCRIPT_ERROR
            run.out shouldContain "--layout applies to UML and ERM diagrams only"
        }

        test("generate uses the generator of an installed plugin, for UML only") {
            install(id = "g", category = "codegen", implementation = "UseCodegenPlugin")

            val run = generate(uml(), "use-gen")
            run.code shouldBe 0
            File(work, "gen/use/out.txt").readText() shouldBe "from plugin"

            val ermRun = generate(erm(), "use-gen")
            ermRun.code shouldBe ExitCodes.SCRIPT_ERROR
            ermRun.out shouldContain "Installed plugins generate from UML class diagrams only."
        }

        test("a plugin cannot replace a built-in and none of its code runs") {
            val (_, svg) = render(uml())
            generate(uml(), "kotlin").code shouldBe 0
            val generated =
                File(work, "gen")
                    .walk()
                    .filter { it.isFile }
                    .map { it.name to it.readText() }
                    .toList()
            File(work, "gen").deleteRecursively()
            reset()
            install(id = "t", category = "theme", implementation = "UseBuiltInNameThemePlugin")
            install(id = "l", category = "layout", implementation = "UseBuiltInNameLayoutPlugin")
            install(id = "g", category = "codegen", implementation = "UseBuiltInNameCodegenPlugin")
            val before = canaryRuns()

            val (run, withPlugins) = render(uml(), "--theme", "kuml", "--layout", "elk")
            run.code shouldBe 0
            withPlugins shouldBe svg
            generate(uml(), "kotlin").code shouldBe 0
            File(work, "gen")
                .walk()
                .filter { it.isFile }
                .map { it.name to it.readText() }
                .toList() shouldBe generated

            canaryRuns() shouldBe before
        }

        test("an unrecorded, changed or broken plugin does not disturb a normal run, and is explained when requested") {
            install(id = "u", category = "theme", implementation = "UseThemePlugin", record = false)
            render(uml()).first.code shouldBe 0

            val (unrecorded, _) = render(uml(), "--theme", "use-theme")
            unrecorded.code shouldBe ExitCodes.SCRIPT_ERROR
            unrecorded.out shouldContain "Unknown theme: 'use-theme'"
            unrecorded.out shouldContain "u.jar: not installed with 'kuml plugin install'"
            unrecorded.out shouldNotContain root.name

            File(plugins, "u.jar").delete()
            val changed = install(id = "c", category = "theme", implementation = "UseThemePlugin")
            changed.appendBytes(ByteArray(1))
            File(plugins, "corrupt.jar").writeText("nope")
            render(uml()).first.code shouldBe 0

            val (modified, _) = render(uml(), "--theme", "use-theme")
            modified.code shouldBe ExitCodes.SCRIPT_ERROR
            modified.out shouldContain "c.jar: differs from the installed file"
            modified.out shouldContain "corrupt.jar:"
            modified.out shouldNotContain root.name
        }

        test("two plugins with the same theme name are an error") {
            install(id = "a", category = "theme", implementation = "UseThemePlugin")
            install(id = "b", category = "theme", implementation = "UseThemePlugin")

            val (run, _) = render(uml(), "--theme", "use-theme")

            run.code shouldBe ExitCodes.SCRIPT_ERROR
            run.out shouldContain "Theme 'use-theme' is provided by several plugins: a, b. Remove one of them."
        }

        test("the render pipeline without a plugin source never loads plugins") {
            install(id = "t", category = "theme", implementation = "UseThemePlugin")
            val before = canaryRuns()

            shouldThrow<ScriptEvaluationException> {
                RenderPipeline.run(
                    input = uml(),
                    output = File(work, "p.svg").toPath(),
                    format = "svg",
                    width = 800,
                    themeName = "use-theme",
                )
            }

            canaryRuns() shouldBe before
        }
    })
