package dev.kuml.cli

import com.github.ajalt.clikt.core.UsageError
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID

/**
 * Where `kuml init` writes: [path] is absolute, with `..` left for the file system to resolve
 * (textual removal would name another file behind a symlink or a missing directory),
 * [display] is the path the way the user spelled it (control characters replaced), used in messages.
 */
internal data class InitTarget(
    val path: Path,
    val display: String,
)

/**
 * Resolves the `kuml init` target argument and writes the starter script.
 *
 * Symlinks are never written through: a target (or target directory) that is a symlink is
 * refused, also with `--force`. Symlinks further up the path are allowed.
 */
internal object InitTargetWriter {
    const val DEFAULT_FILE_NAME: String = "diagram.kuml.kts"
    private const val SUFFIX = ".kuml.kts"

    /**
     * @throws UsageError if [raw] cannot name a script file.
     * @throws IOException if [raw] is a symlink.
     */
    fun resolve(
        raw: String?,
        workingDir: File,
    ): InitTarget {
        if (raw == null) {
            return InitTarget(
                path = workingDir.toPath().resolve(DEFAULT_FILE_NAME).toAbsolutePath(),
                display = DEFAULT_FILE_NAME,
            )
        }
        if (raw.isBlank()) throw UsageError("The target must not be empty.")
        val shown = printable(raw)
        val absolute =
            try {
                workingDir.toPath().resolve(raw).toAbsolutePath()
            } catch (e: InvalidPathException) {
                throw UsageError("Invalid target path '$shown': ${printable(e.reason)}")
            }
        val path = withoutDotSegments(absolute)
        if (Files.isSymbolicLink(path)) throw IOException("'$shown' is a symbolic link; refusing to write through it.")
        val trailingSeparator = raw.endsWith('/') || raw.endsWith(File.separatorChar)
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            return InitTarget(
                path = path.resolve(DEFAULT_FILE_NAME),
                display = printable(raw.trimEnd('/', File.separatorChar)) + "/" + DEFAULT_FILE_NAME,
            )
        }
        val name = path.fileName?.toString().orEmpty()
        // "file/." names a directory, like a trailing separator.
        val trailingDot = absolute.fileName?.toString() == "."
        if (trailingSeparator || trailingDot || !name.endsWith(SUFFIX) || name == SUFFIX) {
            throw UsageError("The target '$shown' must be an existing directory or a file name ending in $SUFFIX.")
        }
        return InitTarget(path = path, display = shown)
    }

    /** Drops `.` segments, so that `link/.` is still recognised as a symlink. `..` is kept. */
    private fun withoutDotSegments(path: Path): Path =
        path.fold(path.root) { result, segment ->
            if (segment.toString() == ".") result else result.resolve(segment)
        }

    /**
     * Writes [content] to [target]. Without [force] the file is created atomically and must not
     * exist; with [force] a regular file is replaced through a temporary file in the same directory.
     *
     * @throws IOException with a user-readable message if the file cannot be written.
     */
    fun write(
        target: InitTarget,
        content: ByteArray,
        force: Boolean,
    ) {
        val path = target.path
        val parent = path.parent
        if (parent == null || !Files.isDirectory(parent)) {
            throw IOException("Cannot create '${target.display}': the parent directory does not exist.")
        }
        if (Files.isSymbolicLink(path)) {
            throw IOException("'${target.display}' is a symbolic link; refusing to write through it.")
        }
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw IOException("'${target.display}' exists and is not a regular file.")
        }
        try {
            if (force) {
                replace(path = path, content = content)
            } else {
                createNew(path = path, content = content)
            }
        } catch (e: FileAlreadyExistsException) {
            throw IOException("'${target.display}' already exists. Use --force to overwrite it.", e)
        } catch (e: IOException) {
            throw IOException("Cannot write '${target.display}': ${e.javaClass.simpleName}", e)
        }
    }

    /** `CREATE_NEW` is atomic and does not follow a symlink that appeared after the checks. */
    private fun createNew(
        path: Path,
        content: ByteArray,
    ) {
        val channel = Files.newByteChannel(path, setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))
        var complete = false
        try {
            channel.use {
                val buffer = ByteBuffer.wrap(content)
                while (buffer.hasRemaining()) it.write(buffer)
            }
            complete = true
        } finally {
            // Only the file created just now is removed.
            if (!complete) Files.deleteIfExists(path)
        }
    }

    private fun replace(
        path: Path,
        content: ByteArray,
    ) {
        val temp = path.resolveSibling(".kuml-init-${UUID.randomUUID()}.tmp")
        try {
            createNew(path = temp, content = content)
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: FileAlreadyExistsException) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    /** [text] with control and format characters (ANSI escapes, bidi overrides) replaced by spaces. */
    fun printable(text: String): String =
        buildString {
            for (c in text) {
                val unsafe = c.isISOControl() || c.category == CharCategory.FORMAT
                append(if (unsafe) ' ' else c)
            }
        }
}
