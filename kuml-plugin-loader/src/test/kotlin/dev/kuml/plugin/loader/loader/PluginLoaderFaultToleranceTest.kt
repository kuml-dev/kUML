package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.reverse.registry.ReverseEngineRegistry
import dev.kuml.core.model.KumlDiagram
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.reverse.PluginReverseEngines
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.support.HiddenHostBase
import dev.kuml.plugin.loader.support.adoptAll
import dev.kuml.plugin.loader.support.compileFixture
import dev.kuml.plugin.loader.support.manifestJar
import dev.kuml.plugin.loader.support.manifestJson
import dev.kuml.plugin.loader.support.writeJar
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

private const val PKG = "dev.kuml.plugin.loader.loader."

class PluginLoaderFaultToleranceTest :
    FunSpec({
        val runtime = PluginVersion(major = 3, minor = 0, patch = 28)
        lateinit var root: File
        lateinit var dir: File

        beforeEach {
            CodeGenRegistry.clear()
            PluginRegistry.clearForTest()
            root = Files.createTempDirectory("kuml-fault-test").toFile()
            dir = File(root, "extra").apply { mkdirs() }
            PluginScanPath.overrideUserPluginDirForTest(File(root, "user").apply { mkdirs() }.toPath())
        }
        afterEach {
            CodeGenRegistry.clear()
            PluginScanPath.clearTestOverride()
            PluginRegistry.clearForTest()
            root.deleteRecursively()
        }

        fun good(
            fileName: String = "zz-good.jar",
            id: String = "good",
            target: File = dir,
        ) = manifestJar(dir = target, fileName = fileName, manifest = manifestJson(id = id, "${PKG}GoodPlugin"))

        // Only failures of the test directories; KUML_HOME may point somewhere on a developer machine.
        fun load(vararg extra: File = arrayOf(dir)): PluginLoadReport {
            // The tests are about loading; every JAR with a readable manifest is recorded first.
            (extra.toList() + File(root, "user")).distinct().forEach { adoptAll(it) }
            val report = PluginLoader.load(runtimeVersion = runtime, extraPaths = extra.map { it.toPath() })
            return PluginLoadReport(
                loaded = report.loaded,
                failures = report.failures.filter { it.jar.canonicalFile.startsWith(root.canonicalFile) },
            )
        }

        fun loadSingleBad(jar: File): PluginLoadFailure {
            good()
            val report = load()
            report.loaded.map { it.id } shouldContain "good"
            PluginRegistry.get("good").shouldNotBeNull()
            return report.failures.single().also { it.jar.name shouldBe jar.name }
        }

        fun badClass(vararg names: String): PluginLoadFailure =
            loadSingleBad(
                manifestJar(dir = dir, fileName = "bad.jar", manifest = manifestJson(id = "bad", *names.map { PKG + it }.toTypedArray())),
            )

        fun badManifest(manifest: String): PluginLoadFailure =
            loadSingleBad(manifestJar(dir = dir, fileName = "bad.jar", manifest = manifest))

        test("random bytes, an empty file and a truncated ZIP are UNREADABLE_JAR") {
            val valid = good("source.jar", target = root).readBytes()
            File(dir, "a.jar").writeBytes(Random(1).nextBytes(512))
            File(dir, "b.jar").writeBytes(ByteArray(0))
            File(dir, "c.jar").writeBytes(valid.copyOf(valid.size / 2))
            good()

            val report = load()

            report.loaded.map { it.id } shouldContain "good"
            report.failures.map { it.jar.name to it.reason } shouldBe
                listOf("a.jar", "b.jar", "c.jar").map { it to PluginLoadFailureReason.UNREADABLE_JAR }
            report.failures.forEach { it.message shouldNotContain root.name }
        }

        test("a JAR without a manifest is MISSING_MANIFEST") {
            val jar = writeJar(file = File(dir, "bad.jar"), entries = mapOf("x.txt" to ByteArray(1)))
            loadSingleBad(jar).reason shouldBe PluginLoadFailureReason.MISSING_MANIFEST
        }

        test("an invalid manifest is INVALID_MANIFEST") {
            badManifest("not json").reason shouldBe PluginLoadFailureReason.INVALID_MANIFEST
        }

        test("a manifest larger than 1 MiB is INVALID_MANIFEST") {
            val failure = badManifest(manifestJson(id = "big", "x") + " ".repeat(1024 * 1024))
            failure.reason shouldBe PluginLoadFailureReason.INVALID_MANIFEST
            failure.message shouldContain "1 MiB"
            shouldThrow<dev.kuml.plugin.loader.error.ManifestParseException> {
                PluginLoader.loadJar(jar = failure.jar, runtimeVersion = runtime, expectedSha256 = null)
            }
        }

        test("a deeply nested unknown JSON field does not crash the parser") {
            val depth = 400_000
            val nested = "[".repeat(depth) + "]".repeat(depth)
            val manifest = manifestJson(id = "nested", "${PKG}GoodPlugin").dropLast(1) + ""","unknown":$nested}"""
            manifestJar(dir = dir, fileName = "nested.jar", manifest = manifest)
            good()

            val report = load()

            report.loaded.map { it.id } shouldContain "good"
            report.failures.filter { it.reason != PluginLoadFailureReason.INVALID_MANIFEST }.shouldBeEmpty()
        }

        test("a missing class is CLASS_NOT_LOADABLE") {
            val failure = badClass("DoesNotExist")
            failure.reason shouldBe PluginLoadFailureReason.CLASS_NOT_LOADABLE
            failure.message shouldContain "DoesNotExist"
        }

        val prelude =
            """
            package a2fixture;
            import dev.kuml.plugin.api.core.KumlPlugin;
            import dev.kuml.plugin.api.core.PluginDescriptor;
            """.trimIndent()

        fun compiledJar(
            sources: Map<String, String>,
            keep: String,
            extraClasspath: List<Class<*>> = emptyList(),
        ): File {
            val entries =
                compileFixture(
                    workDir = File(root, "compile").apply { mkdirs() },
                    sources = sources,
                    keep = listOf(keep),
                    classpath = listOf(KumlPlugin::class.java, PluginDescriptor::class.java) + extraClasspath,
                )
            val manifest = manifestJson(id = "bad", "a2fixture.$keep")
            return writeJar(file = File(dir, "bad.jar"), entries = entries + ("kuml-plugin.json" to manifest.toByteArray()))
        }

        test("a missing superclass is CLASS_NOT_LOADABLE and names the class") {
            val jar =
                compiledJar(
                    sources =
                        mapOf(
                            "MissingBase" to
                                "$prelude\npublic abstract class MissingBase implements KumlPlugin {}",
                            "Child" to
                                "$prelude\npublic class Child extends MissingBase " +
                                "{ public PluginDescriptor getDescriptor() { return null; } }",
                        ),
                    keep = "Child",
                )
            val failure = loadSingleBad(jar)
            failure.reason shouldBe PluginLoadFailureReason.CLASS_NOT_LOADABLE
            failure.message shouldContain "a2fixture/MissingBase"
            failure.message shouldNotContain "exists in the host"
        }

        fun hiddenJar(
            body: String,
            name: String = "Probe",
            header: String = "public class $name implements KumlPlugin",
        ): File =
            compiledJar(
                sources =
                    mapOf(
                        name to
                            "$prelude\n$header { $body public PluginDescriptor getDescriptor() { return null; } }",
                    ),
                keep = name,
                extraClasspath = listOf(HiddenHostBase::class.java, KumlThemePlugin::class.java, KumlTheme::class.java, Json::class.java),
            )

        fun assertHidden(
            jar: File,
            reason: PluginLoadFailureReason,
            hidden: String,
        ): PluginLoadFailure {
            val failure = loadSingleBad(jar)
            failure.reason shouldBe reason
            failure.message shouldContain "class $hidden exists in the host but is not visible to plugins"
            return failure
        }

        val hiddenBase = "dev.kuml.plugin.loader.support.HiddenHostBase"

        test("a hidden host class as superclass is CLASS_NOT_LOADABLE with a hint") {
            val jar = hiddenJar(body = "", header = "public class Probe extends $hiddenBase implements KumlPlugin")
            assertHidden(jar = jar, reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE, hidden = hiddenBase)
                .message shouldNotContain "bundle the library"
        }

        test("a hidden host class in the constructor is CLASS_NOT_LOADABLE with a hint") {
            val jar = hiddenJar(body = "public Probe() { new $hiddenBase(); }")
            assertHidden(jar = jar, reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE, hidden = hiddenBase)
        }

        test("Class.forName of a hidden host class is CLASS_NOT_LOADABLE with a hint") {
            val jar = hiddenJar(body = "public Probe() throws Exception { Class.forName(\"$hiddenBase\"); }")
            assertHidden(jar = jar, reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE, hidden = hiddenBase)
        }

        test("a hidden library class says to bundle the library") {
            val json = "kotlinx.serialization.json.Json"
            val jar = hiddenJar(body = "public Probe() throws Exception { Class.forName(\"$json\"); }")
            assertHidden(jar = jar, reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE, hidden = json)
                .message shouldContain "bundle the library in the plugin JAR"
        }

        test("a hidden host class in themes() is REGISTRATION_FAILED with a hint") {
            val jar =
                hiddenJar(
                    header = "public class Probe implements dev.kuml.plugin.api.theme.KumlThemePlugin",
                    body =
                        "public java.util.List<dev.kuml.renderer.theme.core.KumlTheme> themes() " +
                            "{ new $hiddenBase(); return null; }",
                )
            assertHidden(jar = jar, reason = PluginLoadFailureReason.REGISTRATION_FAILED, hidden = hiddenBase)
        }

        test("the text of a ClassNotFoundException thrown by a plugin is not part of the message") {
            val jar =
                hiddenJar(body = "public Probe() throws Exception { throw new ClassNotFoundException((char) 27 + \"[2Jsecret\"); }")
            val failure = loadSingleBad(jar)
            failure.message shouldNotContain "secret"
            failure.message shouldNotContain "\u001b"
        }

        test("the context class loader is the plugin loader while plugin code is loaded and restored afterwards") {
            val before = Thread.currentThread().contextClassLoader
            val check =
                "if (Thread.currentThread().getContextClassLoader() != getClass().getClassLoader()) " +
                    "throw new IllegalStateException();"
            val jar =
                hiddenJar(
                    header = "public class Probe implements dev.kuml.plugin.api.theme.KumlThemePlugin",
                    body =
                        "static { if (!(Thread.currentThread().getContextClassLoader() " +
                            "instanceof ClassLoader) || !Thread.currentThread().getContextClassLoader().getClass().getName()" +
                            ".endsWith(\".PluginClassLoader\")) throw new IllegalStateException(); } " +
                            "public Probe() { $check } " +
                            "public java.util.List<dev.kuml.renderer.theme.core.KumlTheme> themes() " +
                            "{ $check return java.util.List.of(); }",
                )
            load().failures.shouldBeEmpty()
            PluginRegistry.get("bad").shouldNotBeNull()
            jar.name shouldBe "bad.jar"
            Thread.currentThread().contextClassLoader shouldBeSameInstanceAs before
        }

        test("the context class loader is restored after a failure") {
            val before = Thread.currentThread().contextClassLoader
            loadSingleBad(hiddenJar(body = "public Probe() { new $hiddenBase(); }"))
            Thread.currentThread().contextClassLoader shouldBeSameInstanceAs before
        }

        test("a class missing in the constructor is CLASS_NOT_LOADABLE and names the class") {
            val jar =
                compiledJar(
                    sources =
                        mapOf(
                            "Helper" to "$prelude\npublic class Helper {}",
                            "UsesHelper" to
                                "$prelude\npublic class UsesHelper implements KumlPlugin " +
                                "{ public UsesHelper() { new Helper(); } " +
                                "public PluginDescriptor getDescriptor() { return null; } }",
                        ),
                    keep = "UsesHelper",
                )
            val failure = loadSingleBad(jar)
            failure.reason shouldBe PluginLoadFailureReason.CLASS_NOT_LOADABLE
            failure.message shouldContain "a2fixture/Helper"
        }

        test("a throwing constructor is INSTANTIATION_FAILED") {
            badClass("ThrowingConstructorPlugin").reason shouldBe PluginLoadFailureReason.INSTANTIATION_FAILED
        }

        test("a throwing static initializer is INSTANTIATION_FAILED") {
            badClass("StaticInitExceptionPlugin").reason shouldBe PluginLoadFailureReason.INSTANTIATION_FAILED
        }

        test("the text of a plugin exception is not part of the message") {
            val failure = badClass("EscapeMessagePlugin")
            failure.message shouldNotContain "secret-text"
            failure.message shouldNotContain "\u001b"
        }

        test("an exception with a throwing getMessage is reported") {
            badClass("HostileExceptionPlugin").reason shouldBe PluginLoadFailureReason.INSTANTIATION_FAILED
        }

        test("a class that is not a KumlPlugin is reported") {
            badClass("NotAPlugin").message shouldContain "does not implement KumlPlugin"
        }

        test("a failing contribution registers nothing of the plugin") {
            val failure = badClass("FixtureThemePlugin", "ThrowingThemesPlugin")
            failure.reason shouldBe PluginLoadFailureReason.REGISTRATION_FAILED
            ThemeRegistry.names() shouldNotContain FIXTURE_THEME
            PluginRegistry.get("bad").shouldBeNull()
        }

        test("a codegen plugin is registered and the host writes its files") {
            manifestJar(dir = dir, fileName = "gen.jar", manifest = manifestJson(id = "gen", "${PKG}FixtureCodegenPlugin"))
            load().failures.shouldBeEmpty()

            val out = File(root, "generated")
            val files =
                CodeGenRegistry
                    .get(FIXTURE_GENERATOR)
                    .shouldNotBeNull()
                    .generate(diagram = KumlDiagram(name = "orders"), outputDir = out, options = emptyMap())

            files shouldBe listOf(File(out, "out/orders.txt"))
            files.single().readText() shouldBe "generated"
        }

        test("a codegen plugin built for the previous SPI is REGISTRATION_FAILED with a readable message") {
            val failure = badClass("LegacyCodegenPlugin")

            failure.reason shouldBe PluginLoadFailureReason.REGISTRATION_FAILED
            failure.message shouldContain "older codegen plugin API"
            failure.message shouldContain "dev.kuml.codegen.api.KumlCodeGenerator"
            failure.message shouldNotContain "ClassCastException"
            CodeGenRegistry.names().shouldBeEmpty()
            PluginRegistry.get("bad").shouldBeNull()
        }

        listOf("WrongElementCodegenPlugin" to "codegen", "WrongElementReversePlugin" to "reverse").forEach { (name, kind) ->
            test("a $kind contribution of a wrong type is reported with the old message") {
                val failure = badClass(name)

                failure.reason shouldBe PluginLoadFailureReason.REGISTRATION_FAILED
                failure.message shouldContain "older $kind plugin API"
                failure.message shouldNotContain "exists in the host"
            }
        }

        test("a reverse plugin loads and is registered in no engine registry") {
            manifestJar(dir = dir, fileName = "rev.jar", manifest = manifestJson(id = "rev", "${PKG}FixtureReversePlugin"))
            load().failures.shouldBeEmpty()

            ReverseEngineRegistry.byId(FIXTURE_REVERSE).shouldBeNull()
            PluginReverseEngines.of(PluginRegistry.get("rev").shouldNotBeNull()).map { it.id } shouldBe listOf(FIXTURE_REVERSE)
        }

        test("a reverse plugin built for the previous SPI is REGISTRATION_FAILED with a readable message") {
            val failure = badClass("LegacyReversePlugin")

            failure.reason shouldBe PluginLoadFailureReason.REGISTRATION_FAILED
            failure.message shouldContain "older reverse plugin API"
            failure.message shouldNotContain "ClassCastException"
            PluginRegistry.get("bad").shouldBeNull()
        }

        test("a reverse engine without include globs is REGISTRATION_FAILED") {
            val failure = badClass("NoGlobReversePlugin")

            failure.reason shouldBe PluginLoadFailureReason.REGISTRATION_FAILED
            failure.message shouldContain "no include globs"
        }

        listOf("OomConstructorPlugin" to "fixture-oom-constructor", "OomStaticInitPlugin" to "fixture-oom-static")
            .forEach { (name, text) ->
                test("OutOfMemoryError of $name propagates from load()") {
                    manifestJar(dir = dir, fileName = "oom.jar", manifest = manifestJson(id = "oom", PKG + name))
                    shouldThrow<OutOfMemoryError> { load() }.message shouldBe text
                }
            }

        test("OutOfMemoryError propagates from loadJar()") {
            listOf(
                "OomConstructorPlugin" to "fixture-oom-constructor",
                "OomStaticInitForLoadJarPlugin" to "fixture-oom-static-jar",
            ).forEach { (name, text) ->
                val jar = manifestJar(dir = dir, fileName = "$name.jar", manifest = manifestJson(id = "oom", PKG + name))
                shouldThrow<OutOfMemoryError> {
                    PluginLoader.loadJar(
                        jar = jar,
                        runtimeVersion = runtime,
                        expectedSha256 = null,
                    )
                }.message shouldBe
                    text
            }
        }

        test("an incompatible version is reported and the others load") {
            val jar =
                manifestJar(
                    dir = dir,
                    fileName = "bad.jar",
                    manifest = manifestJson(id = "old", "${PKG}GoodPlugin", versionRange = ">=1.0.0, <2.0.0"),
                )
            loadSingleBad(jar).reason shouldBe PluginLoadFailureReason.INCOMPATIBLE_VERSION
        }

        listOf(null, "2.0", "1.1", "0.9").forEach { declared ->
            test("plugin API version $declared is INCOMPATIBLE_VERSION, is never instantiated and the others load") {
                val jar =
                    manifestJar(
                        dir = dir,
                        fileName = "bad.jar",
                        manifest = manifestJson(id = "api", "${PKG}CountingPlugin", apiVersion = declared),
                    )
                val before = countingRuns()
                val failure = loadSingleBad(jar)
                failure.reason shouldBe PluginLoadFailureReason.INCOMPATIBLE_VERSION
                failure.message shouldContain "this kUML supports 1.0"
                shouldThrow<VersionMismatchException> {
                    PluginLoader.loadJar(jar = jar, runtimeVersion = runtime, expectedSha256 = null)
                }.pluginId shouldBe "api"
                countingRuns() shouldBe before
            }
        }

        test("an incompatible duplicate winner falls back to the next candidate") {
            manifestJar(
                dir = dir,
                fileName = "a.jar",
                manifest = manifestJson(id = "dup", "${PKG}CountingPlugin", apiVersion = null),
            )
            good("b.jar", id = "dup")
            val before = countingRuns()

            val report = load()

            report.loaded.map { it.id } shouldContain "dup"
            report.failures.map { it.jar.name to it.reason } shouldBe
                listOf("a.jar" to PluginLoadFailureReason.INCOMPATIBLE_VERSION)
            countingRuns() shouldBe before
        }

        test("duplicate id in one directory: the first file name wins, repeatably, the other is not instantiated") {
            manifestJar(dir = dir, fileName = "a.jar", manifest = manifestJson(id = "dup", "${PKG}GoodPlugin"))
            manifestJar(dir = dir, fileName = "b.jar", manifest = manifestJson(id = "dup", "${PKG}CountingPlugin"))
            val before = countingRuns()
            repeat(2) {
                val report = load()
                report.failures.map { it.jar.name to it.reason } shouldBe
                    listOf("b.jar" to PluginLoadFailureReason.DUPLICATE_ID)
                report.failures.single().message shouldContain "a.jar"
            }
            countingRuns() shouldBe before
        }

        test("duplicate id in two directories: the later directory wins") {
            val other = File(root, "later").apply { mkdirs() }
            good("a.jar", id = "dup")
            good("b.jar", id = "dup", target = other)

            val report = load(dir, other)

            report.failures.map { it.jar.parentFile.name to it.reason } shouldBe
                listOf("extra" to PluginLoadFailureReason.DUPLICATE_ID)
        }

        test("duplicate id with a defective winner falls back to the next candidate") {
            manifestJar(dir = dir, fileName = "a.jar", manifest = manifestJson(id = "dup", "${PKG}ThrowingConstructorPlugin"))
            good("b.jar", id = "dup")

            val report = load()

            report.loaded.map { it.id } shouldContain "dup"
            report.failures.map { it.jar.name to it.reason } shouldBe
                listOf("a.jar" to PluginLoadFailureReason.INSTANTIATION_FAILED)
        }

        test("the same directory twice, also through a symlink, yields no duplicates") {
            good()
            val link = File(root, "link").toPath()
            val linked = runCatching { Files.createSymbolicLink(link, dir.toPath()) }.isSuccess
            val dirs = listOfNotNull(dir, dir, link.toFile().takeIf { linked })

            val report = load(*dirs.toTypedArray())

            report.failures.shouldBeEmpty()
        }

        fun rangedJar(range: String) =
            manifestJar(
                dir = dir,
                fileName = "ranged.jar",
                manifest = manifestJson(id = "ranged", "${PKG}GoodPlugin", versionRange = range),
            )

        test("an invalid version range is INVALID_MANIFEST and loadJar throws") {
            val failure = loadSingleBad(rangedJar(">=3.x"))
            failure.reason shouldBe PluginLoadFailureReason.INVALID_MANIFEST
            shouldThrow<dev.kuml.plugin.loader.error.ManifestParseException> {
                PluginLoader.loadJar(jar = failure.jar, runtimeVersion = runtime, expectedSha256 = null)
            }
        }

        test("a half-open range loads inside it") {
            rangedJar("[1.0,4.0)")
            load().loaded.map { it.id } shouldContain "ranged"
        }

        test("a half-open range is INCOMPATIBLE_VERSION at its exclusive bound") {
            rangedJar("[1.0,4.0)")
            val report =
                PluginLoader.load(
                    runtimeVersion = PluginVersion(major = 4, minor = 0, patch = 0),
                    extraPaths = listOf(dir.toPath()),
                )
            report.failures.single { it.jar.name == "ranged.jar" }.reason shouldBe PluginLoadFailureReason.INCOMPATIBLE_VERSION
        }
    })
