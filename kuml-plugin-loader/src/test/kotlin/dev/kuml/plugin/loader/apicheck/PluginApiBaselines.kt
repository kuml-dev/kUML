package dev.kuml.plugin.loader.apicheck

import dev.kuml.plugin.loader.manifest.PluginApiVersion
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readLines

/*
 * Baseline files `<major>.<minor>.txt`, one line `owner | [R] signature` per ApiLine.
 */

private const val SUFFIX = ".txt"
private const val SEPARATOR = " | "
private const val REQUIRED = "[R] "

internal fun formatLine(line: ApiLine): String {
    val marker = if (line.requiredOfImplementers) REQUIRED else ""
    return "${line.owner}$SEPARATOR$marker${line.signature}"
}

internal fun parseLine(text: String): ApiLine {
    val separator = text.indexOf(SEPARATOR)
    require(separator > 0) { "Not a baseline line: $text" }
    val rest = text.substring(separator + SEPARATOR.length)
    return ApiLine(
        owner = text.substring(startIndex = 0, endIndex = separator),
        signature = rest.removePrefix(REQUIRED),
        requiredOfImplementers = rest.startsWith(REQUIRED),
    )
}

internal fun formatBaseline(lines: Set<ApiLine>): String = lines.map { formatLine(it) }.sorted().joinToString(separator = "") { "$it\n" }

/** All baselines in [directory]. A `.txt` file with another name or a broken line is an error. */
internal fun readBaselines(directory: Path): List<Baseline> =
    directory
        .listDirectoryEntries()
        .filter { it.name.endsWith(SUFFIX) }
        .map { file ->
            val version =
                requireNotNull(PluginApiVersion.parseOrNull(file.name.removeSuffix(SUFFIX))) {
                    "Not a baseline file name: ${file.name}"
                }
            Baseline(version = version, lines = file.readLines().map { parseLine(it) }.toSet())
        }.sortedWith(compareBy(VERSION_ORDER) { it.version })

/** Writes the baseline of [version]. Never overwrites, and refuses a version that is too low for the changes. */
internal fun writeBaseline(
    directory: Path,
    version: PluginApiVersion,
    current: Set<ApiLine>,
): Path {
    Files.createDirectories(directory)
    val file = directory.resolve("$version$SUFFIX")
    check(!Files.exists(file)) {
        "$file exists and is never overwritten. Raise KumlPluginApi.VERSION, or delete the file if $version is unpublished."
    }
    val latest = readBaselines(directory).lastOrNull()
    if (latest != null) {
        val required = requiredVersion(from = latest.version, changes = diff(baseline = latest.lines, current = current))
        check(VERSION_ORDER.compare(version, required) >= 0) {
            "KumlPluginApi.VERSION is $version, but the changes since ${latest.version} need at least $required."
        }
    }
    return Files.writeString(file, formatBaseline(current), StandardOpenOption.CREATE_NEW)
}
