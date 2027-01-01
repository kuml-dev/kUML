package dev.kuml.cli.plugin

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** Writes the output of a renderer plugin under the target rules of plugin generators (ADR-0018 (d)). */
internal object PluginOutputFile {
    /**
     * @throws IOException if [target] is a link, not a regular file, or the script [input] itself
     */
    fun check(
        target: Path,
        input: File,
    ) {
        if (Files.isSymbolicLink(target)) throw IOException("The output file is a symbolic link, not writing through it: $target")
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) throw IOException("The output path is not a regular file: $target")
        if (Files.isSameFile(target, input.toPath())) throw IOException("The output file is the input script: $target")
    }

    /** Repeats [check], creates a missing parent directory and writes [bytes]; an existing regular file is replaced. */
    fun write(
        target: Path,
        input: File,
        bytes: ByteArray,
    ) {
        check(target = target, input = input)
        val parent = target.parent
        // A parent that is a link to a directory is the choice of the user.
        if (parent != null && !Files.isDirectory(parent)) Files.createDirectories(parent)
        Files.write(
            target,
            bytes,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
            LinkOption.NOFOLLOW_LINKS,
        )
    }
}
