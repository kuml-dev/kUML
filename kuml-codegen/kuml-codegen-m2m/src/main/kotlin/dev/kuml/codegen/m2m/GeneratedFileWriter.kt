package dev.kuml.codegen.m2m

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

/**
 * Writes [GeneratedFile]s below an output directory, shared by the CLI and the Gradle plugin.
 *
 * Guards against path traversal: absolute paths and paths that leave the output directory
 * (for example `../x`) are rejected before anything is written. No link below the output directory
 * is followed, also one that stays inside it: a link or a junction in the way of a target is an
 * error. The output directory itself may be a link. All targets are checked before the first file
 * is written and again while it is written; a change between the last check and the write is not
 * ruled out. Files are written in sorted `relativePath` order so that repeated runs behave
 * identically.
 */
public object GeneratedFileWriter {
    /**
     * Checks that a transformer's raw [output] really is a list of [GeneratedFile]s.
     *
     * The registry lookup `TransformerRegistry.get<S, T>(id)` is an unchecked cast; transformers such
     * as `uml-to-exposed-psm` or `erm-to-exposed` produce other output types. Callers pass the output
     * as `Any?` (so the compiler inserts no cast) and get a clear error instead of a
     * [ClassCastException].
     *
     * @throws IllegalArgumentException when [output] is not a `List<GeneratedFile>`.
     */
    public fun requireFiles(
        output: Any?,
        transformerId: String,
    ): List<GeneratedFile> {
        require(output is List<*> && output.all { it is GeneratedFile }) {
            "Transformer '$transformerId' does not produce files " +
                "(output is ${output?.let { it::class.simpleName } ?: "null"}); choose a file-producing transformer."
        }
        @Suppress("UNCHECKED_CAST")
        return output as List<GeneratedFile>
    }

    /**
     * Writes [files] below [outputDir] (created when missing) and returns the written files.
     *
     * @param rejectDuplicates when `true`, a repeated `relativePath` is an error (typical symptom of
     *   colliding declarations when several models were merged). When `false`, the last entry wins.
     * @throws IllegalArgumentException for absolute or escaping paths, rejected duplicates, a link below
     *   the output directory, or a target that is in the way (a directory for a file or the reverse).
     * @throws java.io.IOException when writing fails.
     */
    public fun write(
        files: List<GeneratedFile>,
        outputDir: File,
        rejectDuplicates: Boolean,
    ): List<File> {
        val root: Path = outputDir.toPath().toAbsolutePath().normalize()

        if (rejectDuplicates) {
            val duplicate =
                files
                    .groupingBy { it.relativePath }
                    .eachCount()
                    .entries
                    .firstOrNull { it.value > 1 }
            require(duplicate == null) {
                "Generated file '${duplicate?.key}' was produced ${duplicate?.value} times; " +
                    "colliding declarations in the model?"
            }
        }

        val targets = LinkedHashMap<String, Pair<Path, GeneratedFile>>()
        for (file in files.sortedBy { it.relativePath }) {
            val relative = Paths.get(file.relativePath)
            require(!relative.isAbsolute && !file.relativePath.startsWith("/") && !file.relativePath.startsWith("\\")) {
                "Generated file path '${file.relativePath}' must be relative."
            }
            val target = root.resolve(relative).normalize()
            require(target.startsWith(root) && target != root) {
                "Generated file path '${file.relativePath}' escapes the output directory."
            }
            targets[file.relativePath] = target to file
        }

        // An existing directory is taken as it is: createDirectories fails for a link to a directory.
        if (!Files.isDirectory(root)) Files.createDirectories(root)
        val realRoot = root.toRealPath()

        // All targets are checked before the first one is written.
        for ((target, file) in targets.values) {
            checkTarget(realRoot = realRoot, relative = root.relativize(target), shown = file.relativePath)
        }
        return targets.values.map { (target, file) ->
            writeOne(realRoot = realRoot, relative = root.relativize(target), file = file)
            target.toFile()
        }
    }

    /** Checks the existing part of the way to [relative] below [realRoot]; creates nothing. */
    private fun checkTarget(
        realRoot: Path,
        relative: Path,
        shown: String,
    ) {
        var current = realRoot
        for (index in 0 until relative.nameCount - 1) {
            current = current.resolve(relative.getName(index))
            if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) return
            requireDirectory(realRoot = realRoot, directory = current, shown = shown)
        }
        requireFileTarget(target = current.resolve(relative.fileName), shown = shown)
    }

    private fun requireDirectory(
        realRoot: Path,
        directory: Path,
        shown: String,
    ) {
        require(!Files.isSymbolicLink(directory)) { "Generated file path '$shown' goes through a link." }
        require(Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            "Generated file path '$shown' needs a directory where a file exists."
        }
        // A Windows junction is not a symbolic link, but its real path leaves the output directory.
        require(directory.toRealPath().startsWith(realRoot)) { "Generated file path '$shown' goes through a link." }
    }

    private fun requireFileTarget(
        target: Path,
        shown: String,
    ) {
        require(!Files.isSymbolicLink(target)) { "Generated file path '$shown' goes through a link." }
        require(!Files.exists(target, LinkOption.NOFOLLOW_LINKS) || Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            "Generated file path '$shown' exists and is not a regular file."
        }
    }

    private fun writeOne(
        realRoot: Path,
        relative: Path,
        file: GeneratedFile,
    ) {
        var current = realRoot
        for (index in 0 until relative.nameCount - 1) {
            current = current.resolve(relative.getName(index))
            try {
                Files.createDirectory(current)
            } catch (_: FileAlreadyExistsException) {
                // Checked below, like a new one.
            }
            requireDirectory(realRoot = realRoot, directory = current, shown = file.relativePath)
        }
        val target = current.resolve(relative.fileName)
        requireFileTarget(target = target, shown = file.relativePath)
        Files
            .newOutputStream(
                target,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS,
            ).use { it.write(file.content.toByteArray(Charsets.UTF_8)) }
    }
}
