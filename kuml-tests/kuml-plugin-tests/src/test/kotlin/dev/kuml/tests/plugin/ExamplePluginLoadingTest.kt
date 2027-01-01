package dev.kuml.tests.plugin

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.codegen.reverse.ReverseRequest
import dev.kuml.codegen.reverse.ReverseResult
import dev.kuml.codegen.reverse.registry.ReverseEngineRegistry
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.loader.LoadedPlugin
import dev.kuml.plugin.loader.loader.PluginContributionKind
import dev.kuml.plugin.loader.loader.PluginContributions
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.loader.PluginUseResult
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.reverse.PluginReverseEngines
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.uml.UmlClass
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.zip.ZipFile

/**
 * Loads the real example plugin JARs through [PluginLoader.loadJar] (wave A1).
 *
 * The JARs are not on the test classpath (see build.gradle.kts), so every plugin class must come
 * from the plugin class loader. `loadJar` is used except where `load()` itself is under test; that case
 * redirects the user plugin directory so that `~/.kuml/plugins` is never scanned.
 * Several cases pin current behaviour that later plugin waves are expected to change.
 */
class ExamplePluginLoadingTest :
    FunSpec({
        val tempDirs = mutableListOf<File>()

        fun tempDir(): File = Files.createTempDirectory("kuml-plugin-test").toFile().also { tempDirs += it }

        fun resetRegistries() {
            PluginRegistry.all().forEach { PluginRegistry.unload(it.manifest.id) }
            ThemeRegistry.clear()
            LayoutEngineRegistry.clear()
            CodeGenRegistry.clear()
        }

        beforeEach { resetRegistries() }
        afterEach {
            resetRegistries()
            tempDirs.forEach { it.deleteRecursively() }
            tempDirs.clear()
        }

        val modules =
            listOf(
                "plugin-theme-pdv",
                "plugin-renderer-pdf",
                "plugin-layout-elk-bridge",
                "plugin-codegen-typescript",
                "plugin-codegen-cpp",
                "plugin-codegen-csharp",
                "plugin-reverse-typescript",
                "plugin-reverse-cpp",
                "plugin-reverse-csharp",
            )

        fun allJars(): List<File> =
            System
                .getProperty("kuml.test.examplePluginJars")
                .split(File.pathSeparator)
                .map { File(it) }

        fun jarOf(module: String): File = allJars().single { it.name.startsWith("$module-") }

        fun manifestIdOf(jar: File): String =
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry("kuml-plugin.json")
                PluginManifestParser.parse(zip.getInputStream(entry).bufferedReader().readText()).id
            }

        fun load(module: String): LoadedPlugin {
            val jar = jarOf(module)
            PluginLoader.loadJar(
                jar = jar,
                runtimeVersion = PluginVersion.parse(System.getProperty("kuml.test.runtimeVersion")),
                expectedSha256 = null,
            )
            return PluginRegistry.get(manifestIdOf(jar))!!
        }

        fun manifestOf(jar: File): PluginManifest =
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry("kuml-plugin.json")
                PluginManifestParser.parse(zip.getInputStream(entry).bufferedReader().readText())
            }

        fun orderClass() = UmlClass(id = "Order", name = "Order")

        fun orderDiagram() =
            KumlDiagram(
                name = "orders",
                type = DiagramType.CLASS,
                elements = listOf(orderClass()),
            )

        test("precondition: nine JARs exist and their classes are not on the test classpath") {
            allJars() shouldHaveSize 9
            modules.forEach { jarOf(it).isFile shouldBe true }
            listOf(
                "dev.kuml.plugin.examples.pdv.PdvThemePlugin",
                "dev.kuml.plugin.examples.pdf.PdfRendererPlugin",
            ).forEach { className ->
                shouldThrow<ClassNotFoundException> { Class.forName(className) }
            }
            // The host has PDFBox like the CLI does; the plugin has to use its own copy.
            Class.forName("org.apache.pdfbox.pdmodel.PDDocument")
        }

        test("all nine manifests declare exactly the current plugin API version and no kUML range") {
            modules.forEach { module ->
                val manifest = manifestOf(jarOf(module))
                manifest.pluginApiVersion shouldBe KumlPluginApi.VERSION
                manifest.kumlVersionRange.shouldBeNull()
            }
        }

        modules.forEach { module ->
            test("$module loads through PluginLoader with its own class loader") {
                val loaded = load(module)

                loaded.plugins shouldHaveSize 1
                val plugin: KumlPlugin = loaded.plugins.single()
                loaded.classLoader.shouldNotBeNull()
                plugin.javaClass.classLoader shouldBeSameInstanceAs loaded.classLoader

                when (
                    val category =
                        loaded.manifest.extensions
                            .single()
                            .category
                ) {
                    "theme" -> plugin.shouldBeInstanceOf<KumlThemePlugin>()
                    "renderer" -> plugin.shouldBeInstanceOf<KumlRendererPlugin>()
                    "layout" -> plugin.shouldBeInstanceOf<KumlLayoutPlugin>()
                    "codegen" -> plugin.shouldBeInstanceOf<KumlCodegenPlugin>()
                    "reverse" -> plugin.shouldBeInstanceOf<KumlReversePlugin>()
                    else -> error("unexpected category $category")
                }

                plugin.descriptor.id shouldBe loaded.manifest.id
                plugin.descriptor.version.toString() shouldBe loaded.manifest.version
            }
        }

        test("theme plugin registers its themes and they are used by the SVG renderer") {
            load("plugin-theme-pdv")

            ThemeRegistry.names() shouldContainExactly listOf("pdv-dark", "pdv-light")
            val theme = ThemeRegistry.get("pdv-light").shouldNotBeNull()

            val layout =
                ElkLayoutEngine().layout(
                    graph =
                        LayoutGraph(
                            nodes =
                                listOf(
                                    LayoutNode(id = NodeId("Order"), intrinsicSize = Size(width = 160f, height = 80f)),
                                ),
                            edges = emptyList(),
                        ),
                )
            val themed = KumlSvgRenderer.toSvg(diagram = orderDiagram(), layoutResult = layout, theme = theme)
            val unthemed = KumlSvgRenderer.toSvg(diagram = orderDiagram(), layoutResult = layout)

            val border = theme.colors.border.toHex()
            border shouldBe "#1D2968"
            themed.lowercase() shouldContain border.lowercase()
            unthemed.lowercase() shouldNotContain border.lowercase()
        }

        test("layout plugin registers the engine of its own bundle and lays out a graph") {
            val loaded = load("plugin-layout-elk-bridge")

            // The registered object is the host adapter; the plugin engine comes from the plugin class loader.
            val contributed = (loaded.plugins.single() as KumlLayoutPlugin).engines().single()
            contributed.javaClass.classLoader shouldBeSameInstanceAs loaded.classLoader
            contributed.javaClass.name shouldBe ElkLayoutEngine::class.java.name
            val engine = LayoutEngineRegistry.get("elk.layered").shouldNotBeNull()

            val a = NodeId("A")
            val b = NodeId("B")
            val result =
                engine.layout(
                    graph =
                        LayoutGraph(
                            nodes =
                                listOf(
                                    LayoutNode(id = a, intrinsicSize = Size(width = 100f, height = 60f)),
                                    LayoutNode(id = b, intrinsicSize = Size(width = 100f, height = 60f)),
                                ),
                            edges =
                                listOf(
                                    LayoutEdge(
                                        id = EdgeId("A-B"),
                                        source = EndpointRef(nodeId = a),
                                        target = EndpointRef(nodeId = b),
                                    ),
                                ),
                        ),
                )

            // A LayoutResult of the host: the model types are shared, only the engine is bundled.
            result.javaClass shouldBeSameInstanceAs LayoutResult::class.java
            result.nodes shouldContainKey a
            result.nodes shouldContainKey b
            overlaps(first = result.nodes.getValue(a).bounds, second = result.nodes.getValue(b).bounds) shouldBe false
        }

        listOf(
            Triple("plugin-codegen-typescript", "typescript", "ts"),
            Triple("plugin-codegen-cpp", "cpp", "hpp"),
            Triple("plugin-codegen-csharp", "csharp", "cs"),
        ).forEach { (module, generatorId, extension) ->
            test("$module registers generator '$generatorId' and writes .$extension files") {
                val loaded = load(module)

                val generator = CodeGenRegistry.get(generatorId).shouldNotBeNull()
                // The registered object is the host adapter; the plugin generator comes from the plugin class loader.
                val contributed = (loaded.plugins.single() as KumlCodegenPlugin).generators().single()
                contributed.javaClass.classLoader shouldBeSameInstanceAs loaded.classLoader

                val files = generator.generate(diagram = orderDiagram(), outputDir = tempDir(), options = emptyMap())

                val matching = files.filter { it.extension == extension }
                matching.shouldNotBeEmpty()
                matching.joinToString("\n") { it.readText() } shouldContain "class Order"
            }
        }

        test("a path traversal name from the TypeScript plugin is rejected and nothing is written outside") {
            load("plugin-codegen-typescript")
            val generator = CodeGenRegistry.get("typescript").shouldNotBeNull()
            val parent = tempDir()
            val outputDir = File(parent, "a/out")

            val failure =
                shouldThrow<CodeGenerationException> {
                    generator.generate(
                        diagram = KumlDiagram(name = "evil", elements = listOf(UmlClass(id = "evil", name = "../../evil"))),
                        outputDir = outputDir,
                        options = emptyMap(),
                    )
                }

            failure.message.shouldNotBeNull() shouldContain "evil"
            parent.walk().filter { it.isFile }.toList() shouldHaveSize 0
        }

        // Renderers are registered nowhere; `kuml render` gets one by output format from PluginContributions.
        test("renderer plugin is listed in PluginRegistry and renders with its bundled PDFBox") {
            val loaded = load("plugin-renderer-pdf")

            PluginRegistry.get(loaded.manifest.id).shouldNotBeNull()
            ThemeRegistry.names() shouldHaveSize 0
            LayoutEngineRegistry.ids() shouldHaveSize 0
            CodeGenRegistry.names() shouldHaveSize 0

            val renderer = loaded.plugins.single().shouldBeInstanceOf<KumlRendererPlugin>()
            renderer.renderCapabilities.canRender(diagramType = "uml-class", format = "pdf") shouldBe true

            val bytes =
                renderer.render(
                    model =
                        KumlModel(
                            root = orderClass(),
                            language = ModelingLanguage.UML,
                            level = ModelLevel.PIM,
                            name = "orders",
                        ),
                    format = "pdf",
                    options = emptyMap(),
                )

            bytes.decodeToString(0, 5) shouldBe "%PDF-"
            val bundled = loaded.classLoader.shouldNotBeNull().loadClass("org.apache.pdfbox.pdmodel.PDDocument")
            bundled.classLoader shouldBeSameInstanceAs loaded.classLoader
            bundled shouldNotBeSameInstanceAs Class.forName("org.apache.pdfbox.pdmodel.PDDocument")
        }

        test("the renderer of the built renderer plugin JAR is found by its format and renders") {
            val userDir = tempDir()
            val jar = jarOf("plugin-renderer-pdf")
            jar.copyTo(File(userDir, jar.name))
            PluginInstallStore(dir = userDir.toPath()).update { adopt(File(userDir, jar.name)) }
            PluginScanPath.overrideUserPluginDirForTest(userDir.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(File(userDir, "no-system").toPath())
            try {
                val found =
                    PluginContributions(runtimeVersion = PluginVersion.parse(System.getProperty("kuml.test.runtimeVersion")))
                        .renderer(format = "pdf", builtInFormats = setOf("svg", "png"))
                        .shouldBeInstanceOf<PluginUseResult.Renderer>()

                found.renderer.supports(DiagramType.CLASS) shouldBe true
                found.renderer.render(orderDiagram()).decodeToString(0, 5) shouldBe "%PDF-"
            } finally {
                PluginScanPath.clearTestOverride()
            }
        }

        // The loader registers reverse engines nowhere; `kuml reverse` gets one by id from PluginContributions.
        listOf(
            ReverseCase(
                module = "plugin-reverse-typescript",
                engineId = "typescript",
                fileName = "Order.ts",
                source = "export class Order { id: string; }\n",
            ),
            ReverseCase(
                module = "plugin-reverse-cpp",
                engineId = "cpp",
                fileName = "Order.cpp",
                source = "class Order {\npublic:\n    int id;\n};\n",
            ),
            ReverseCase(
                module = "plugin-reverse-csharp",
                engineId = "csharp",
                fileName = "Order.cs",
                source = "public class Order\n{\n    public int Id { get; set; }\n}\n",
            ),
        ).forEach { case ->
            test("${case.module} is not in ReverseEngineRegistry, its host engine analyses sources") {
                val loaded = load(case.module)

                PluginRegistry.get(loaded.manifest.id).shouldNotBeNull()
                ReverseEngineRegistry.byId(case.engineId).shouldBeNull()

                val sourceRoot = tempDir()
                File(sourceRoot, case.fileName).writeText(case.source)
                val contributed =
                    loaded.plugins
                        .single()
                        .shouldBeInstanceOf<KumlReversePlugin>()
                        .engines()
                        .single()
                contributed.javaClass.classLoader shouldBeSameInstanceAs loaded.classLoader
                val engine = PluginReverseEngines.of(loaded).single()
                engine.id shouldBe case.engineId

                val result = runBlocking { engine.analyze(ReverseRequest(sourceRoots = listOf(sourceRoot.toPath()))) }

                val success = result.shouldBeInstanceOf<ReverseResult.Success>()
                success.filesAnalysed shouldBe 1
                val diagram = success.model.root.shouldBeInstanceOf<KumlDiagram>()
                diagram.elements.filterIsInstance<UmlClass>().map { it.name } shouldContain "Order"
            }
        }

        test("the installed TypeScript plugin is found by its engine id") {
            val userDir = tempDir()
            val jar = jarOf("plugin-reverse-typescript")
            jar.copyTo(File(userDir, jar.name))
            PluginInstallStore(dir = userDir.toPath()).update { adopt(File(userDir, jar.name)) }
            PluginScanPath.overrideUserPluginDirForTest(userDir.toPath())
            PluginScanPath.overrideSystemPluginDirForTest(File(userDir, "no-system").toPath())
            try {
                val found =
                    PluginContributions(runtimeVersion = PluginVersion.parse(System.getProperty("kuml.test.runtimeVersion")))
                        .reverseEngine(id = "typescript", builtInIds = setOf("java", "kotlin"), timeout = Duration.ofSeconds(60))
                        .shouldBeInstanceOf<PluginUseResult.ReverseEngine>()
                val sourceRoot = tempDir()
                File(sourceRoot, "Order.ts").writeText("export class Order { id: string; }\n")

                val result = runBlocking { found.engine.analyze(ReverseRequest(sourceRoots = listOf(sourceRoot.toPath()))) }

                result.shouldBeInstanceOf<ReverseResult.Success>().filesAnalysed shouldBe 1
            } finally {
                PluginScanPath.clearTestOverride()
            }
        }

        test("the TypeScript engine never receives declaration files") {
            val loaded = load("plugin-reverse-typescript")
            val sourceRoot = tempDir()
            File(sourceRoot, "Order.ts").writeText("export class Order { id: string; }\n")
            File(sourceRoot, "types.d.ts").writeText("export interface Declared {}\n")

            val engine = PluginReverseEngines.of(loaded).single()
            val result = runBlocking { engine.analyze(ReverseRequest(sourceRoots = listOf(sourceRoot.toPath()))) }

            result.shouldBeInstanceOf<ReverseResult.Success>().filesAnalysed shouldBe 1
        }

        test("load() loads all nine JARs and reports a corrupt JAR and a copy") {
            val userDir = tempDir()
            val extraDir = tempDir()
            allJars().forEach { it.copyTo(File(extraDir, it.name)) }
            File(extraDir, "corrupt.jar").writeText("not a zip")
            jarOf("plugin-theme-pdv").copyTo(File(extraDir, "zz-copy.jar"))
            PluginScanPath.overrideUserPluginDirForTest(userDir.toPath())
            // load() only takes recorded JARs.
            PluginInstallStore(dir = extraDir.toPath()).update {
                extraDir.listFiles()!!.filter { it.extension == "jar" && it.name != "corrupt.jar" }.forEach { adopt(it) }
            }
            try {
                val report =
                    PluginLoader.load(
                        runtimeVersion = PluginVersion.parse(System.getProperty("kuml.test.runtimeVersion")),
                        extraPaths = listOf(extraDir.toPath()),
                    )

                // KUML_HOME may point to a real directory on a developer machine
                val failures = report.failures.filter { it.jar.parentFile.name == extraDir.name }
                failures.map { it.jar.name to it.reason } shouldContainExactly
                    listOf(
                        "corrupt.jar" to PluginLoadFailureReason.UNREADABLE_JAR,
                        "zz-copy.jar" to PluginLoadFailureReason.DUPLICATE_ID,
                    )
                val ids = allJars().map { manifestIdOf(it) }
                report.loaded.map { it.id }.filter { it in ids } shouldHaveSize 9
                // The ELK bridge claims the id of the built-in engine and does not replace it.
                report.conflicts.map { it.kind to it.name } shouldContain (PluginContributionKind.LAYOUT to "elk.layered")
            } finally {
                PluginScanPath.clearTestOverride()
            }
        }

        test("a theme and a generator of the examples are loaded on demand, the built-in engine stays") {
            val dir = tempDir()
            allJars().forEach { it.copyTo(File(dir, it.name)) }
            PluginInstallStore(dir = dir.toPath()).update {
                dir.listFiles()!!.filter { it.extension == "jar" }.forEach { adopt(it) }
            }
            ThemeRegistry.loadFromClasspath()
            LayoutEngineRegistry.loadFromClasspath()
            CodeGenRegistry.loadFromClasspath()
            val source =
                PluginContributions(
                    runtimeVersion = PluginVersion.parse(System.getProperty("kuml.test.runtimeVersion")),
                    dirs = listOf(dir.toPath()),
                )

            source.use(kind = PluginContributionKind.THEME, name = "pdv-light").shouldBeInstanceOf<PluginUseResult.Registered>()
            source.use(kind = PluginContributionKind.CODEGEN, name = "typescript").shouldBeInstanceOf<PluginUseResult.Registered>()
            source.use(kind = PluginContributionKind.LAYOUT, name = "elk.layered") shouldBe PluginUseResult.BuiltIn

            ThemeRegistry.get("pdv-light").shouldNotBeNull()
            CodeGenRegistry.get("typescript").shouldNotBeNull()
        }

        // Current behaviour: unload only removes the PluginRegistry entry; a later plugin wave changes this.
        test("unloading a plugin keeps its theme in ThemeRegistry") {
            val loaded = load("plugin-theme-pdv")

            PluginRegistry.unload(loaded.manifest.id) shouldBe true

            PluginRegistry.get(loaded.manifest.id).shouldBeNull()
            ThemeRegistry.get("pdv-light").shouldNotBeNull()
        }
    })

private data class ReverseCase(
    val module: String,
    val engineId: String,
    val fileName: String,
    val source: String,
)

private fun overlaps(
    first: Rect,
    second: Rect,
): Boolean =
    first.origin.x < second.origin.x + second.size.width &&
        second.origin.x < first.origin.x + first.size.width &&
        first.origin.y < second.origin.y + second.size.height &&
        second.origin.y < first.origin.y + first.size.height
