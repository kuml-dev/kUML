package dev.kuml.cli.plugin

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Builds the plugin JARs of the tests of the commands that use installed plugins.

/** The class files of the fixtures in PluginUseFixtures.kt, as JAR entries. */
private fun useFixtureEntries(): Map<String, ByteArray> {
    val dir =
        File(
            UsePlugin::class.java.protectionDomain.codeSource.location
                .toURI(),
        )
    val path = UsePlugin::class.java.packageName.replace('.', '/')
    return File(dir, path)
        .listFiles()!!
        .filter {
            (it.name.startsWith("Use") && !it.name.startsWith("UsePluginJars")) ||
                it.name.startsWith("CanaryPluginKt") ||
                it.name.startsWith("PluginUseFixtures")
        }.associate { "$path/${it.name}" to it.readBytes() }
}

/** Writes `<id>.jar` with one extension into [dir] and records it, unless [record] is false. */
internal fun installUsePlugin(
    dir: File,
    id: String,
    category: String,
    implementation: String,
    record: Boolean = true,
    apiVersion: String = "1.0",
): File {
    val file = File(dir, "$id.jar")
    ZipOutputStream(file.outputStream()).use { zip ->
        useFixtureEntries().forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
        zip.putNextEntry(ZipEntry("kuml-plugin.json"))
        zip.write(
            (
                """{"schemaVersion":1,"id":"$id","name":"P","version":"1.0.0","pluginApiVersion":"$apiVersion",""" +
                    """"extensions":[{"category":"$category","implementation":"dev.kuml.cli.plugin.$implementation",""" +
                    """"id":"e"}]}"""
            ).toByteArray(),
        )
        zip.closeEntry()
    }
    if (record) adoptAll(dir)
    return file
}
