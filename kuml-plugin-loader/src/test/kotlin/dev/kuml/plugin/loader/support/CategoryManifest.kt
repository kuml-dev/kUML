package dev.kuml.plugin.loader.support

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.loader.loader.FixturePlugin
import java.io.File

private const val PACKAGE = "dev.kuml.plugin.loader.loader."

/** A JAR with the fixture classes and one extension per pair of category and fixture class name. */
fun categoryJar(
    dir: File,
    id: String,
    vararg extensions: Pair<String, String>,
    fileName: String = "$id.jar",
    apiVersion: String = KumlPluginApi.VERSION,
): File {
    val entries =
        extensions
            .mapIndexed { i, (category, impl) -> """{"category":"$category","implementation":"$PACKAGE$impl","id":"e$i"}""" }
            .joinToString(",")
    val manifest =
        """{"schemaVersion":1,"id":"$id","name":"N","version":"1.0.0","pluginApiVersion":"$apiVersion",""" +
            """"extensions":[$entries]}"""
    return manifestJar(dir = dir, fileName = fileName, manifest = manifest, anchor = FixturePlugin::class.java)
}
