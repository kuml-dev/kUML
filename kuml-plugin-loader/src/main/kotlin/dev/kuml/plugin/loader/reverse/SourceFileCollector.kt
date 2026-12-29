package dev.kuml.plugin.loader.reverse

import dev.kuml.codegen.reverse.ReverseDiagnostic
import dev.kuml.plugin.api.reverse.SourceFile
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Collects and reads the source files for a reverse plugin.
 *
 * Symbolic links below a root are never followed (the root itself may be a link). Messages contain relative
 * paths only and no exception texts.
 */
internal class SourceFileCollector(
    private val limits: Limits = Limits(),
) {
    internal data class Limits(
        val maxFiles: Int = 10_000,
        val maxFileBytes: Int = 10 * 1024 * 1024,
        val maxTotalBytes: Long = 128L * 1024 * 1024,
        val maxVisitedEntries: Int = 1_000_000,
        val maxDiagnostics: Int = 100,
    )

    internal class Collected(
        val files: List<SourceFile>,
        val diagnostics: List<ReverseDiagnostic>,
    )

    /** [accepts] receives the path relative to its root with `/` separators. */
    fun collect(
        roots: List<Path>,
        accepts: (String) -> Boolean,
    ): Collected {
        val run = Run(accepts = accepts)
        for ((index, root) in roots.withIndex()) {
            if (run.stopped) break
            run.root(root = root, number = index + 1)
        }
        return run.result()
    }

    private class Candidate(
        val relative: String,
        val path: Path,
        val size: Long,
    )

    private inner class Run(
        private val accepts: (String) -> Boolean,
    ) {
        private val files = mutableListOf<SourceFile>()
        private val diagnostics = mutableListOf<ReverseDiagnostic>()
        private val seen = HashSet<Path>()
        private var reported = 0
        private var omitted = 0
        private var visited = 0
        private var totalBytes = 0L

        /** Set when the file or the total size limit is reached; nothing is read after that. */
        var stopped = false
            private set
        private var walkStopped = false

        fun result(): Collected {
            if (omitted > 0) add(code = "REV-PLUG-008", message = "$omitted further messages omitted.")
            return Collected(files = files, diagnostics = diagnostics)
        }

        fun root(
            root: Path,
            number: Int,
        ) {
            val name =
                root
                    .toAbsolutePath()
                    .normalize()
                    .fileName
                    ?.toString() ?: "."
            val real: Path
            val attributes: BasicFileAttributes
            try {
                real = root.toRealPath()
                attributes = Files.readAttributes(real, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            } catch (e: IOException) {
                report(code = "REV-PLUG-006", message = "Source root $number does not exist or cannot be read.", file = name)
                return
            }
            val candidates = mutableListOf<Candidate>()
            when {
                attributes.isRegularFile ->
                    if (accepts(name)) candidates += Candidate(relative = name, path = real, size = attributes.size())
                attributes.isDirectory -> walk(root = real, candidates = candidates)
            }
            // Sort first, then read: the limits must not depend on the order of the file system.
            candidates.sortBy { it.relative }
            for (candidate in candidates) {
                if (stopped) break
                read(candidate)
            }
        }

        private fun walk(
            root: Path,
            candidates: MutableList<Candidate>,
        ) {
            if (walkStopped) return

            fun relative(path: Path): String = root.relativize(path).joinToString("/") { it.toString() }

            fun unreadable(path: Path) = report(code = "REV-PLUG-006", message = "Cannot be read.", file = relative(path).ifEmpty { "." })

            fun linkNotFollowed(path: Path) = report(code = "REV-PLUG-004", message = "Link not followed.", file = relative(path))

            fun countEntry(): Boolean {
                visited++
                if (visited <= limits.maxVisitedEntries) return true
                walkStopped = true
                add(
                    code = "REV-PLUG-009",
                    message = "More than ${limits.maxVisitedEntries} directory entries; the remaining ones are ignored.",
                )
                return false
            }

            val visitor =
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(
                        dir: Path,
                        attrs: BasicFileAttributes,
                    ): FileVisitResult {
                        if (dir == root) return FileVisitResult.CONTINUE
                        if (!countEntry()) return FileVisitResult.TERMINATE
                        // Windows junctions are not reported as symbolic links.
                        val inside =
                            try {
                                !attrs.isOther && dir.toRealPath().startsWith(root)
                            } catch (e: IOException) {
                                unreadable(dir)
                                return FileVisitResult.SKIP_SUBTREE
                            }
                        if (inside) return FileVisitResult.CONTINUE
                        linkNotFollowed(dir)
                        return FileVisitResult.SKIP_SUBTREE
                    }

                    override fun visitFile(
                        file: Path,
                        attrs: BasicFileAttributes,
                    ): FileVisitResult {
                        if (!countEntry()) return FileVisitResult.TERMINATE
                        if (attrs.isSymbolicLink) {
                            if (accepts(relative(file)) || Files.isDirectory(file)) linkNotFollowed(file)
                        } else if (attrs.isRegularFile) {
                            val path = relative(file)
                            if (accepts(path)) candidates += Candidate(relative = path, path = file, size = attrs.size())
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(
                        file: Path,
                        exc: IOException,
                    ): FileVisitResult {
                        unreadable(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(
                        dir: Path,
                        exc: IOException?,
                    ): FileVisitResult {
                        if (exc != null) unreadable(dir)
                        return FileVisitResult.CONTINUE
                    }
                }
            try {
                Files.walkFileTree(root, visitor)
            } catch (e: IOException) {
                unreadable(root)
            }
        }

        private fun read(candidate: Candidate) {
            if (!seen.add(candidate.path)) return
            if (files.size >= limits.maxFiles) {
                stopped = true
                add(code = "REV-PLUG-001", message = "More than ${limits.maxFiles} files; the remaining ones are ignored.")
                return
            }
            if (candidate.size > limits.maxFileBytes) return tooLarge(candidate)
            val bytes =
                try {
                    // Bounded even if the file grows after the size check.
                    Files.newInputStream(candidate.path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(limits.maxFileBytes + 1) }
                } catch (e: IOException) {
                    report(code = "REV-PLUG-006", message = "Cannot be read.", file = candidate.relative)
                    return
                }
            if (bytes.size > limits.maxFileBytes) return tooLarge(candidate)
            if (totalBytes + bytes.size > limits.maxTotalBytes) {
                stopped = true
                add(
                    code = "REV-PLUG-002",
                    message = "More than ${limits.maxTotalBytes} bytes in total; the remaining files are ignored.",
                )
                return
            }
            totalBytes += bytes.size
            files += SourceFile(path = candidate.relative, content = decode(bytes = bytes, relative = candidate.relative))
        }

        private fun tooLarge(candidate: Candidate) =
            report(
                code = "REV-PLUG-003",
                message = "Skipped: larger than ${limits.maxFileBytes} bytes.",
                file = candidate.relative,
            )

        private fun decode(
            bytes: ByteArray,
            relative: String,
        ): String {
            val decoder =
                Charsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text =
                try {
                    decoder.decode(ByteBuffer.wrap(bytes)).toString()
                } catch (e: CharacterCodingException) {
                    report(code = "REV-PLUG-005", message = "Not valid UTF-8; invalid bytes were replaced.", file = relative)
                    String(bytes, Charsets.UTF_8)
                }
            return text.removePrefix("\uFEFF")
        }

        /** A message about one entry; only the first [Limits.maxDiagnostics] are kept. */
        private fun report(
            code: String,
            message: String,
            file: String,
        ) {
            if (reported >= limits.maxDiagnostics) {
                omitted++
                return
            }
            reported++
            add(code = code, message = message, file = file)
        }

        private fun add(
            code: String,
            message: String,
            file: String? = null,
        ) {
            diagnostics +=
                ReverseDiagnostic(
                    severity = ReverseDiagnostic.Severity.WARN,
                    code = code,
                    message = message,
                    file = file?.let { PluginDisplayText.sanitize(raw = it, maxLength = 1024) },
                )
        }
    }
}
