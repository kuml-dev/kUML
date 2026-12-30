package dev.kuml.cli.plugin

import dev.kuml.plugin.loader.registry.PluginRegistryClient
import java.net.InetAddress

/** Client for a mock registry on the loopback address; the generous timeouts cover a loaded build machine. */
internal class LoopbackRegistryClient(
    port: Int,
) : PluginRegistryClient(baseUrl = "http://127.0.0.1:$port", timeoutSeconds = 60, totalTimeoutSeconds = 60) {
    override fun urlProblem(
        scheme: String,
        host: String,
        port: Int,
    ): String? = if (scheme == "http" && host == "127.0.0.1") null else "not the test server"

    override fun isAddressAllowed(address: InetAddress): Boolean = address.isLoopbackAddress
}
