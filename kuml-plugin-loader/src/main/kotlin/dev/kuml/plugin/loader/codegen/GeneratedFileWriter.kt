package dev.kuml.plugin.loader.codegen

import dev.kuml.codegen.api.CodeGenerationException
import dev.kuml.plugin.api.codegen.GeneratedFile
import dev.kuml.plugin.loader.registry.WINDOWS_DEVICE_NAME
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.text.Normalizer
import java.util.Locale

/**
 * Writes the files returned by a plugin generator into the output directory.
 *
 * All files and all existing targets are validated before the first one is written. Existing regular files are
 * replaced, as the built-in generators do. Symbolic links below the output directory are never
 * followed. A small window remains if another local process replaces directories between check and open.
 */
internal class GeneratedFileWriter(
    private val limits: Limits = Limits(),
) {
    internal data class Limits(
        val maxFiles: Int = 10_000,
        val maxFileBytes: Int = 16 * 1024 * 1024,
        val maxTotalBytes: Long = 256L * 1024 * 1024,
    )

    private class Prepared(
        val path: String,
        val segments: List<String>,
        val bytes: ByteArray,
    )

    /** Bounded copy of plugin-supplied data; stops at the limit. */
    fun snapshot(raw: Iterable<*>): List<GeneratedFile> {
        val files = ArrayList<GeneratedFile>()
        for (element in raw) {
            if (files.size >= limits.maxFiles) reject("The generator returned more than ${limits.maxFiles} files")
            files += element as? GeneratedFile ?: reject("The generator returned an element that is not a GeneratedFile")
        }
        return files
    }

    /** Validates everything first, then writes. Returns `File(outputDir, path)` in input order. */
    fun write(
        files: List<GeneratedFile>,
        outputDir: File,
    ): List<File> {
        val prepared = prepare(files)
        val root =
            try {
                // createDirectories fails on an existing link to a directory, which is a valid output directory.
                if (!Files.isDirectory(outputDir.toPath())) Files.createDirectories(outputDir.toPath())
                outputDir.toPath().toRealPath()
            } catch (e: IOException) {
                throw CodeGenerationException(message = "Cannot create the output directory", cause = e)
            }
        // All targets first: a conflict at file 5 must not leave files 1 to 4 already replaced.
        prepared.forEach { file -> translated(file = file) { checkTarget(root = root, file = file) } }
        return prepared.map { file ->
            translated(file = file) { writeOne(root = root, file = file) }
            File(outputDir, file.path)
        }
    }

    private fun translated(
        file: Prepared,
        block: () -> Unit,
    ) {
        try {
            block()
        } catch (e: IOException) {
            throw CodeGenerationException(message = "Cannot write generated file '${shown(file.path)}'", cause = e)
        } catch (e: InvalidPathException) {
            // The file system cannot represent the name (e.g. non-ASCII under a POSIX locale).
            throw CodeGenerationException(message = "Cannot write generated file '${shown(file.path)}'", cause = e)
        }
    }

    /** Read-only checks against what already exists below [root]; [writeOne] repeats them at write time. */
    private fun checkTarget(
        root: Path,
        file: Prepared,
    ) {
        var directory = root
        for (segment in file.segments.dropLast(1)) {
            directory = directory.resolve(segment)
            if (Files.isSymbolicLink(directory)) rejectLink(file.path)
            // Nothing below a missing directory can exist.
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) return
            requireDirectory(root = root, directory = directory, path = file.path)
        }
        requireFileTarget(target = directory.resolve(file.segments.last()), path = file.path)
    }

    private fun requireDirectory(
        root: Path,
        directory: Path,
        path: String,
    ) {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            reject("Cannot write '${shown(path)}': a parent is not a directory")
        }
        // Catches Windows junctions, which are not reported as symbolic links.
        if (!directory.toRealPath().startsWith(root)) rejectLink(path)
    }

    private fun requireFileTarget(
        target: Path,
        path: String,
    ) {
        if (Files.isSymbolicLink(target)) rejectLink(path)
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            reject("Cannot write '${shown(path)}': it exists and is not a regular file")
        }
    }

    private fun prepare(files: List<GeneratedFile>): List<Prepared> {
        if (files.size > limits.maxFiles) reject("The generator returned more than ${limits.maxFiles} files")
        val fileKeys = HashSet<String>()
        val directoryKeys = HashSet<String>()
        var total = 0L
        return files.map { file ->
            val path = file.path
            val segments = segmentsOf(path)

            val keys = segments.map { Normalizer.normalize(it, Normalizer.Form.NFC).lowercase(Locale.ROOT) }
            var prefix = ""
            for (index in 0 until keys.size - 1) {
                prefix += keys[index] + "/"
                val directory = prefix.dropLast(1)
                if (directory in fileKeys) reject("'${shown(path)}' needs a directory where another file has the same path")
                directoryKeys += directory
            }
            val key = keys.joinToString("/")
            if (key in directoryKeys) reject("'${shown(path)}' is both a file and a directory")
            if (!fileKeys.add(key)) reject("Duplicate generated file path '${shown(path)}' (compared case-insensitively)")

            val content = file.content
            // UTF-8 is never shorter than the number of UTF-16 units, so this avoids encoding huge strings.
            if (content.length > limits.maxFileBytes) rejectTooLarge(path)
            val bytes = content.toByteArray(Charsets.UTF_8)
            if (bytes.size > limits.maxFileBytes) rejectTooLarge(path)
            total += bytes.size
            if (total > limits.maxTotalBytes) reject("The generated files are larger than ${limits.maxTotalBytes} bytes in total")

            Prepared(path = path, segments = segments, bytes = bytes)
        }
    }

    private fun segmentsOf(path: String): List<String> {
        if (path.isEmpty()) reject("A generated file has an empty path")
        if (path.length > MAX_PATH_LENGTH) reject("Generated file path is longer than $MAX_PATH_LENGTH characters: '${shown(path)}'")
        if (path.startsWith('/')) reject("Generated file path must be relative: '${shown(path)}'")
        // canEncode is false for unpaired surrogates.
        if (path.any { it in FORBIDDEN_CHARACTERS || it.isISOControl() } || !Charsets.UTF_8.newEncoder().canEncode(path)) {
            reject("Generated file path contains a forbidden character: '${shown(path)}'")
        }
        val segments = path.split('/')
        for (segment in segments) {
            val invalid =
                segment.isEmpty() ||
                    segment == "." ||
                    segment == ".." ||
                    segment.length > MAX_SEGMENT_LENGTH ||
                    segment.toByteArray(Charsets.UTF_8).size > MAX_SEGMENT_LENGTH ||
                    segment.endsWith('.') ||
                    segment.endsWith(' ') ||
                    WINDOWS_DEVICE_NAME.matches(segment.substringBefore('.').trimEnd(' '))
            if (invalid) reject("Generated file path is not allowed: '${shown(path)}'")
        }
        return segments
    }

    private fun writeOne(
        root: Path,
        file: Prepared,
    ) {
        var directory = root
        for (segment in file.segments.dropLast(1)) {
            directory = directory.resolve(segment)
            if (Files.isSymbolicLink(directory)) rejectLink(file.path)
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.createDirectory(directory)
                } catch (e: FileAlreadyExistsException) {
                    // Created concurrently: the checks below still apply.
                }
            }
            requireDirectory(root = root, directory = directory, path = file.path)
        }
        val target = directory.resolve(file.segments.last())
        requireFileTarget(target = target, path = file.path)
        Files
            .newOutputStream(
                target,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS,
            ).use { it.write(file.bytes) }
    }

    private fun rejectTooLarge(path: String): Nothing =
        reject("Generated file '${shown(path)}' is larger than ${limits.maxFileBytes} bytes")

    private fun rejectLink(path: String): Nothing = reject("Cannot write '${shown(path)}': the path goes through a link")

    private fun reject(message: String): Nothing = throw CodeGenerationException(message = message)

    private fun shown(path: String): String = PluginDisplayText.sanitize(raw = path)

    private companion object {
        const val MAX_PATH_LENGTH = 1024
        const val MAX_SEGMENT_LENGTH = 255
        const val FORBIDDEN_CHARACTERS = "\\:*?\"<>|"
    }
}
