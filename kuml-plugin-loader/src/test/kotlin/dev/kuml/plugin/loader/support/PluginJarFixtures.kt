package dev.kuml.plugin.loader.support

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider

/** Manifest JSON for test JARs; [implementations] are the extension classes. */
fun manifestJson(
    id: String,
    vararg implementations: String,
    versionRange: String = ">=3.0.0",
): String {
    val extensions =
        implementations
            .mapIndexed { i, impl -> """{"category":"theme","implementation":"$impl","id":"e$i"}""" }
            .joinToString(",")
    return """{"schemaVersion":1,"id":"$id","name":"N","version":"1.0.0","kumlVersionRange":"$versionRange",""" +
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

/** A JAR that holds only a manifest; its classes are resolved through the parent class loader. */
fun manifestJar(
    dir: File,
    fileName: String,
    manifest: String,
): File = writeJar(file = File(dir, fileName), entries = mapOf("kuml-plugin.json" to manifest.toByteArray()))

/**
 * Compiles [sources] (simple name to Java source, package `a2fixture`) against the host classes and returns
 * the class files of [keep] as JAR entries, so that the others are missing at load time.
 */
fun compileFixture(
    workDir: File,
    sources: Map<String, String>,
    keep: List<String>,
    classpath: List<Class<*>>,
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
    return keep.associate { "a2fixture/$it.class" to File(out, "a2fixture/$it.class").readBytes() }
}
