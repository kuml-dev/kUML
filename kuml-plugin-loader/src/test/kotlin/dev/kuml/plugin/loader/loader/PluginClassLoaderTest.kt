package dev.kuml.plugin.loader.loader

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.Rect
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.loader.support.compileFixture
import dev.kuml.plugin.loader.support.writeJar
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlClass
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.util.ServiceLoader

class PluginClassLoaderTest :
    FunSpec({

        fun loaderOf(jar: File) = PluginClassLoader(snapshot = PluginJarSnapshot.read(jar = jar))

        test("a JAR that does not exist is refused when it is read") {
            val nonExistent = File(System.getProperty("java.io.tmpdir"), "no-such-plugin-${System.nanoTime()}.jar")
            shouldThrow<IOException> { PluginJarSnapshot.read(jar = nonExistent) }
        }

        test("the loader is parallel capable and finds nothing after close") {
            val dir = Files.createTempDirectory("kuml-classloader-test").toFile()
            try {
                val jar = writeJar(file = File(dir, "plugin.jar"), entries = mapOf("a/b c#?.txt" to "x".toByteArray()))
                val loader = loaderOf(jar)
                loader.isRegisteredAsParallelCapable shouldBe true
                val url = loader.getResource("a/b c#?.txt").shouldNotBeNull()
                url.protocol shouldBe "kuml-plugin"
                url.openStream().use { it.readBytes() } shouldBe "x".toByteArray()
                loader.getResource("http://example.invalid/x").shouldBeNull()
                loader.close()
                loader.getResource("a/b c#?.txt").shouldBeNull()
                shouldThrow<FileNotFoundException> { url.openStream() }
                shouldThrow<ClassNotFoundException> { loader.loadClass("a.B") }
            } finally {
                dir.deleteRecursively()
            }
        }

        fun withLoader(
            entries: Map<String, ByteArray> = emptyMap(),
            block: (PluginClassLoader) -> Unit,
        ) {
            val dir = Files.createTempDirectory("kuml-classloader-test").toFile()
            try {
                val jar = writeJar(file = File(dir, "plugin.jar"), entries = entries)
                loaderOf(jar).use(block)
            } finally {
                dir.deleteRecursively()
            }
        }

        test("visible types are the classes of the host, also nested ones") {
            withLoader { loader ->
                listOf(
                    KumlPlugin::class.java,
                    LayoutGraph::class.java,
                    EdgeRoute.Direct::class.java,
                    UmlClass::class.java,
                    KumlTheme::class.java,
                    Pair::class.java,
                ).forEach { loader.loadClass(it.name) shouldBeSameInstanceAs it }
            }
        }

        test("hidden host classes are not found and are recognised as hidden") {
            withLoader { loader ->
                listOf(
                    "dev.kuml.layout.LayoutEngineRegistry",
                    "dev.kuml.layout.LayoutGraphKt",
                    "dev.kuml.renderer.theme.core.ThemeRegistry",
                    "kotlinx.serialization.KSerializer",
                ).forEach { name ->
                    Class.forName(name)
                    shouldThrow<ClassNotFoundException> { loader.loadClass(name) }
                    loader.hidesHostClass(name) shouldBe true
                }
            }
        }

        test("only existing hidden host classes are recognised as hidden") {
            withLoader { loader ->
                listOf(
                    "java.lang.String",
                    "kotlin.Pair",
                    "dev.kuml.uml.UmlClass",
                    "dev.kuml.DoesNotExist",
                    "not a name",
                    "[Ldev.kuml.layout.LayoutEngineRegistry;",
                    "dev..kuml",
                    "a".repeat(600),
                ).forEach { loader.hidesHostClass(it) shouldBe false }
            }
        }

        test("the JDK is visible") {
            withLoader { loader ->
                listOf("java.lang.String", "java.sql.Connection", "javax.xml.parsers.DocumentBuilderFactory", "javax.tools.ToolProvider")
                    .forEach { loader.loadClass(it) }
            }
        }

        test("only class files of visible host classes are resources") {
            val host = KumlPlugin::class.java.classLoader
            val service = "META-INF/services/dev.kuml.renderer.theme.core.KumlThemeProvider"
            val hidden =
                listOf(
                    "dev/kuml/layout/LayoutEngineRegistry.class",
                    service,
                    "kuml-plugin.schema.json",
                    "kotlin/../dev/kuml/layout/LayoutEngineRegistry.class",
                )
            host.getResource(service).shouldNotBeNull()
            host.getResource("kuml-plugin.schema.json").shouldNotBeNull()
            withLoader { loader ->
                hidden.forEach { path ->
                    loader.getResource(path).shouldBeNull()
                    loader.getResources(path).toList().shouldBeEmpty()
                    loader.getResourceAsStream(path).shouldBeNull()
                }
                loader.getResource("dev/kuml/uml/UmlClass.class").shouldNotBeNull()
                loader.getResources("dev/kuml/uml/UmlClass.class").toList().shouldNotBeEmpty()
                loader.getResource("java/lang/String.class").shouldNotBeNull()
            }
        }

        test("a service of the plugin JAR is found, host providers are not") {
            val work = Files.createTempDirectory("kuml-classloader-compile").toFile()
            try {
                val entries =
                    compileFixture(
                        workDir = work,
                        sources =
                            mapOf(
                                "Svc" to "package a2fixture; public interface Svc {}",
                                "SvcImpl" to "package a2fixture; public class SvcImpl implements Svc {}",
                            ),
                        keep = listOf("Svc", "SvcImpl"),
                        classpath = listOf(KumlPlugin::class.java),
                    )
                val registration = "META-INF/services/a2fixture.Svc" to "a2fixture.SvcImpl".toByteArray()
                withLoader(entries = entries + registration) { loader ->
                    val service = loader.loadClass("a2fixture.Svc")
                    ServiceLoader.load(service, loader).map { it.javaClass.name } shouldBe listOf("a2fixture.SvcImpl")
                    loader.getResources("META-INF/services/dev.kuml.renderer.theme.core.KumlThemeProvider").toList().shouldBeEmpty()
                }
            } finally {
                work.deleteRecursively()
            }
        }

        test("the JAR wins for a hidden class name, the host for a visible one") {
            val work = Files.createTempDirectory("kuml-classloader-compile").toFile()
            try {
                val hidden =
                    compileFixture(
                        workDir = File(work, "hidden").apply { mkdirs() },
                        sources = mapOf("ThemeRegistry" to "package dev.kuml.renderer.theme.core; public class ThemeRegistry {}"),
                        keep = listOf("ThemeRegistry"),
                        classpath = listOf(KumlPlugin::class.java),
                        packageName = "dev.kuml.renderer.theme.core",
                    )
                val visible =
                    compileFixture(
                        workDir = File(work, "visible").apply { mkdirs() },
                        sources = mapOf("Rect" to "package dev.kuml.layout; public class Rect {}"),
                        keep = listOf("Rect"),
                        classpath = listOf(KumlPlugin::class.java),
                        packageName = "dev.kuml.layout",
                    )
                withLoader(entries = hidden + visible) { loader ->
                    loader.loadClass("dev.kuml.renderer.theme.core.ThemeRegistry").classLoader shouldBeSameInstanceAs loader
                    loader.loadClass("dev.kuml.layout.Rect") shouldBeSameInstanceAs Rect::class.java
                }
            } finally {
                work.deleteRecursively()
            }
        }

        test("two separate loaders have independent class loading (isolation)") {
            withLoader { first ->
                withLoader { second -> first shouldNotBe second }
            }
        }

        test("close on a loader does not throw") {
            withLoader { loader -> shouldNotThrowAny { loader.close() } }
        }
    })
