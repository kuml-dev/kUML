package dev.kuml.mcp.tools

import com.sun.net.httpserver.HttpServer
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Client for a mock registry on the loopback address; a copy of the one in the kuml-cli tests. */
private class LoopbackRegistryClient(
    port: Int,
) : PluginRegistryClient(baseUrl = "http://127.0.0.1:$port", timeoutSeconds = 60, totalTimeoutSeconds = 60) {
    override fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? = if (scheme == "http" && host == "127.0.0.1") null else "not the test server"

    override fun isAddressAllowed(address: InetAddress): Boolean = address.isLoopbackAddress
}

/** [entries] read by the real parser, so that skipped entries are recorded as in production. */
internal fun registryIndex(vararg entries: String): PluginRegistryIndex {
    val body = """{"schemaVersion":1,"plugins":[${entries.joinToString(",")}]}""".toByteArray()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/plugins/index.json") { exchange ->
        exchange.sendResponseHeaders(200, body.size.toLong())
        exchange.responseBody.use { it.write(body) }
    }
    server.start()
    return try {
        LoopbackRegistryClient(server.address.port).fetchIndex()
    } finally {
        server.stop(0)
    }
}

internal fun registryEntry(
    id: String,
    name: String = "N",
    extra: String = "",
): String = """{"id":"$id","category":"theme","name":"$name","version":"1.0.0","manifest":"m","downloads":"d"$extra}"""

internal fun pluginManifest(
    id: String,
    name: String = "Test Plugin",
    permissions: String = "",
    implementation: String = "x.Y",
): String =
    """{"schemaVersion":1,"id":"$id","name":"$name","version":"1.0.0","pluginApiVersion":"1.0",""" +
        """"extensions":[{"category":"theme","implementation":"$implementation","id":"e"}],"permissions":[$permissions]}"""

/** Writes a JAR with [manifest] and [classes] into [dir]. */
internal fun pluginJar(
    dir: File,
    fileName: String,
    manifest: String,
    classes: Map<String, ByteArray> = emptyMap(),
): File {
    val jar = File(dir, fileName)
    ZipOutputStream(jar.outputStream()).use { zip ->
        for ((name, bytes) in classes + ("kuml-plugin.json" to manifest.toByteArray())) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return jar
}

/** Records every given JAR, as `kuml plugin adopt` would, and removes the lock file that writing leaves behind. */
internal fun record(
    dir: File,
    vararg jars: File,
) {
    PluginInstallStore(dir = dir.toPath()).update { jars.forEach { adopt(it) } }
    File(dir, ".installed-plugins.lock").delete()
}
