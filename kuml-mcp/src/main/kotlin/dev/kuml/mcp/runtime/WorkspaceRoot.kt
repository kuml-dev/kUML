package dev.kuml.mcp.runtime

import java.nio.file.Path

/**
 * Directory below which `kuml_run_start` may read script files.
 *
 * `KUML_MCP_WORKSPACE_ROOT`, otherwise the server's working directory; always resolved
 * to a real path (symlinks followed) so containment checks compare canonical paths.
 */
internal object WorkspaceRoot {
    const val ENV_VAR: String = "KUML_MCP_WORKSPACE_ROOT"

    fun resolve(): Path {
        val raw = System.getenv(ENV_VAR)?.takeIf { it.isNotBlank() } ?: System.getProperty("user.dir")
        val root = Path.of(raw).toAbsolutePath().toRealPath()
        if (root.nameCount == 0 || root == Path.of(System.getProperty("user.home")).toAbsolutePath()) {
            // stderr only: stdout carries the MCP stdio protocol.
            System.err.println(
                "kuml-mcp WARNING: workspace root is '$root' (filesystem root or home directory); " +
                    "kuml_run_start may read any *.kuml.kts below it. Set $ENV_VAR to restrict it.",
            )
        }
        return root
    }
}
