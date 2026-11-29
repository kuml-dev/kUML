package dev.kuml.ai.acp

import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Path sandbox for agent file access. Everything must stay below the real workspace root.
 *
 * Rejections carry only a [AcpPathRejected.Reason], never the root or the requested path.
 * Residual risk (documented): a TOCTOU window between this check and the file access.
 */
public class AcpPathGuard(
    workspaceRoot: Path,
) {
    public val root: Path = workspaceRoot.toRealPath().also { require(Files.isDirectory(it)) { "workspace root must be a directory" } }

    public fun resolveForRead(raw: String): Path {
        val lexical = lexical(raw)
        val real = realOrNull(lexical) ?: throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
        if (!real.startsWith(root)) throw AcpPathRejected(AcpPathRejected.Reason.SYMLINK_ESCAPE)
        if (!Files.isRegularFile(real)) throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
        return real
    }

    public fun resolveForWrite(raw: String): Path {
        val lexical = lexical(raw)
        if (Files.exists(lexical, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(lexical)) throw AcpPathRejected(AcpPathRejected.Reason.SYMLINK_ESCAPE)
            val real = realOrNull(lexical) ?: throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
            if (!real.startsWith(root)) throw AcpPathRejected(AcpPathRejected.Reason.SYMLINK_ESCAPE)
            if (!Files.isRegularFile(real)) throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
            return real
        }
        val parent = lexical.parent ?: throw AcpPathRejected(AcpPathRejected.Reason.OUTSIDE_ROOT)
        val realParent = realOrNull(parent) ?: throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
        if (!realParent.startsWith(root)) throw AcpPathRejected(AcpPathRejected.Reason.SYMLINK_ESCAPE)
        if (!Files.isDirectory(realParent)) throw AcpPathRejected(AcpPathRejected.Reason.NOT_REGULAR_FILE)
        return realParent.resolve(lexical.fileName)
    }

    private fun lexical(raw: String): Path {
        if (raw.isEmpty()) throw AcpPathRejected(AcpPathRejected.Reason.EMPTY)
        if (raw.contains('\u0000')) throw AcpPathRejected(AcpPathRejected.Reason.NUL_BYTE)
        val path =
            try {
                Path.of(raw)
            } catch (_: InvalidPathException) {
                throw AcpPathRejected(AcpPathRejected.Reason.NOT_ABSOLUTE)
            }
        if (!path.isAbsolute) throw AcpPathRejected(AcpPathRejected.Reason.NOT_ABSOLUTE)
        // Checked on the raw string, before normalisation could hide it.
        if (raw.split('/', '\\').any { it == ".." }) throw AcpPathRejected(AcpPathRejected.Reason.DOT_DOT_SEGMENT)
        val normalized = path.normalize()
        if (!normalized.startsWith(root)) throw AcpPathRejected(AcpPathRejected.Reason.OUTSIDE_ROOT)
        return normalized
    }

    private fun realOrNull(path: Path): Path? =
        try {
            path.toRealPath()
        } catch (_: IOException) {
            null
        }
}

public class AcpPathRejected(
    public val reason: Reason,
) : Exception("path rejected: $reason") {
    public enum class Reason { EMPTY, NUL_BYTE, NOT_ABSOLUTE, DOT_DOT_SEGMENT, OUTSIDE_ROOT, SYMLINK_ESCAPE, NOT_REGULAR_FILE }
}
