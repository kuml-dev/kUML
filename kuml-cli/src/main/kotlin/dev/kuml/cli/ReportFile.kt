package dev.kuml.cli

import com.github.ajalt.clikt.core.UsageError
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException

/** The `--report-file` target of `kuml validate` and `kuml matrix`. */
internal object ReportFile {
    /** @throws UsageError when [raw] cannot name a report file or would overwrite a model. */
    fun resolve(
        raw: String,
        input: File,
        workingDir: File,
    ): InitTarget {
        if (raw.isBlank()) throw UsageError("--report-file must not be empty.")
        val shown = InitTargetWriter.printable(raw)
        val path =
            try {
                workingDir.toPath().resolve(raw).toAbsolutePath()
            } catch (e: InvalidPathException) {
                throw UsageError("Invalid report file '$shown': ${InitTargetWriter.printable(e.reason)}")
            }
        // The report must never overwrite a model.
        val isInput = runCatching { Files.exists(path) && Files.isSameFile(path, input.toPath()) }.getOrDefault(false)
        val isScript =
            path.fileName
                ?.toString()
                .orEmpty()
                .endsWith(".kuml.kts", ignoreCase = true)
        if (isInput || isScript) {
            throw UsageError("--report-file must not be the input file or another *.kuml.kts script: '$shown'.")
        }
        return InitTarget(path = path, display = shown)
    }

    /**
     * Writes [document] plus a final newline. Symlinks are refused.
     *
     * @param raw the target as the user spelled it.
     * @throws IOException when the target cannot be written.
     */
    fun write(
        target: InitTarget,
        raw: String,
        document: String,
    ) {
        // Path normalisation would silently drop a trailing separator and write a file instead of failing.
        val namesDirectory =
            raw.endsWith('/') ||
                raw.endsWith(File.separatorChar) ||
                File(raw).name == "." ||
                File(raw).name == ".."
        if (namesDirectory) throw IOException("'${target.display}' names a directory.")
        InitTargetWriter.write(target = target, content = "$document\n".toByteArray(Charsets.UTF_8), force = true)
    }
}
