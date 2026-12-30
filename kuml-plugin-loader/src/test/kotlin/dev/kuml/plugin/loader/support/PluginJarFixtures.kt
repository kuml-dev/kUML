package dev.kuml.plugin.loader.support

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.loader.FixturePlugin
import dev.kuml.plugin.loader.scan.PluginInventory
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider

/** Manifest JSON for test JARs; [implementations] are the extension classes. */
fun manifestJson(
    id: String,
    vararg implementations: String,
    versionRange: String = ">=3.0.0",
    apiVersion: String? = KumlPluginApi.VERSION,
): String {
    val extensions =
        implementations
            .mapIndexed { i, impl -> """{"category":"theme","implementation":"$impl","id":"e$i"}""" }
            .joinToString(",")
    val api = apiVersion?.let { """"pluginApiVersion":"$it",""" }.orEmpty()
    return """{"schemaVersion":1,"id":"$id","name":"N","version":"1.0.0","kumlVersionRange":"$versionRange",$api""" +
        """"extensions":[$extensions]}"""
}

/** Writes a JAR with the given entries. */
fun writeJar(
    file: File,
    entries: Map<String, ByteArray>,
): File {
    ZipOutputStream(file.outputStream()).use { zip ->
        entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return file
}

/**
 * The class files of the package of [anchor] from its test output directory, as JAR entries. Plugins see no host
 * classes, so a fixture plugin has to come from its own JAR.
 */
fun fixtureClassEntries(anchor: Class<*>): Map<String, ByteArray> {
    val root =
        File(
            anchor.protectionDomain.codeSource.location
                .toURI(),
        )
    val packagePath = anchor.packageName.replace('.', '/')
    return checkNotNull(File(root, packagePath).listFiles()) { "no class files for ${anchor.name}" }
        .filter { it.isFile && it.name.endsWith(".class") }
        .associate { "$packagePath/${it.name}" to it.readBytes() }
}

/** A JAR with a manifest and the fixture classes of the package of [anchor]. */
fun manifestJar(
    dir: File,
    fileName: String,
    manifest: String,
    anchor: Class<*> = FixturePlugin::class.java,
): File =
    writeJar(
        file = File(dir, fileName),
        entries = fixtureClassEntries(anchor = anchor) + ("kuml-plugin.json" to manifest.toByteArray()),
    )

/**
 * Compiles [sources] (simple name to Java source, package [packageName]) against the host classes and returns
 * the class files of [keep] as JAR entries, so that the others are missing at load time.
 */
fun compileFixture(
    workDir: File,
    sources: Map<String, String>,
    keep: List<String>,
    classpath: List<Class<*>>,
    packageName: String = "a2fixture",
): Map<String, ByteArray> {
    val out = File(workDir, "out").apply { mkdirs() }
    val files =
        sources.map { (name, source) ->
            File(workDir, "$name.java").apply { writeText(source) }
        }
    val cp =
        classpath.joinToString(File.pathSeparator) {
            File(
                it.protectionDomain.codeSource.location
                    .toURI(),
            ).absolutePath
        }
    val compiler = checkNotNull(ToolProvider.getSystemJavaCompiler()) { "tests need a JDK" }
    val args = listOf("-proc:none", "-classpath", cp, "-d", out.absolutePath) + files.map { it.absolutePath }
    check(compiler.run(null, null, null, *args.toTypedArray()) == 0) { "fixture compilation failed" }
    val packagePath = packageName.replace('.', '/')
    return keep.associate { "$packagePath/$it.class" to File(out, "$packagePath/$it.class").readBytes() }
}

/** Records every JAR of [dir] that has a readable manifest, as `kuml plugin adopt` would. */
fun adoptAll(dir: File) {
    if (!dir.isDirectory) return
    val report = PluginInventory.scan(dirs = listOf(dir.toPath()))
    val jars = (report.plugins + report.duplicates).map { it.jar }
    PluginInstallStore(dir = dir.toPath()).update { jars.forEach { adopt(it) } }
}
