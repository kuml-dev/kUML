package dev.kuml.web

/**
 * Standalone entry point for the kUML Web server.
 *
 * Listens on loopback only (127.0.0.1:8080) unless `KUML_WEB_HOST` is set; a token can be supplied
 * through `KUML_SERVE_TOKEN`. For full control use the `kuml serve` CLI subcommand.
 */
fun main() {
    KumlWebServer.start(
        WebServerConfig(
            host = System.getenv("KUML_WEB_HOST")?.takeIf { it.isNotBlank() } ?: WebServerConfig.DEFAULT_HOST,
            authToken = System.getenv("KUML_SERVE_TOKEN")?.takeIf { it.isNotBlank() },
        ),
    )
}
