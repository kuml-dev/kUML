package dev.kuml.plugin.loader.scan

import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.loader.MAX_JAR_BYTES
import dev.kuml.plugin.loader.loader.PluginLoadFailure
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.loader.jarTooLargeMessage
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.zip.ZipFile

/** A plugin JAR with a valid manifest. */
public class InstalledPlugin internal constructor(
    public val jar: File,
    public val manifest: PluginManifest,
)

/**
 * Result of [PluginInventory.scan].
 *
 * @param plugins    One entry per plugin id (the preferred JAR), in scan order
 * @param duplicates JARs with a valid manifest that lost against a preferred JAR of the same id
 * @param failures   Unreadable JARs, missing or invalid manifests and the duplicates
 */
public class PluginInventoryReport internal constructor(
    public val plugins: List<InstalledPlugin>,
    public val duplicates: List<InstalledPlugin>,
    public val failures: List<PluginLoadFailure>,
)

/**
 * Lists installed plugins from their manifests.
 *
 * ## Precedence for a duplicate id
 * The directory scanned later wins (extra paths over user over system); within one directory the
 * alphabetically first file name wins.
 */
public object PluginInventory {
    internal const val MANIFEST_ENTRY = "kuml-plugin.json"

    internal const val MAX_MANIFEST_BYTES: Int = 1024 * 1024

    /**
     * Reads manifests only. Never creates a class loader or runs plugin code. Compatibility is not checked here, see
     * [dev.kuml.plugin.loader.loader.PluginCompatibility].
     *
     * The result does not say whether a plugin really loads: if the preferred JAR of an id is defective,
     * [dev.kuml.plugin.loader.loader.PluginLoader.load] may use another candidate.
     */
    public fun scan(dirs: List<Path> = PluginScanPath.defaults()): PluginInventoryReport {
        val candidates = readCandidates(dirs)
        val preferred = candidates.groups.map { it.first() }
        val losers = candidates.groups.flatMap { group -> group.drop(1).map { it to group.first() } }
        val failures =
            candidates.failures +
                losers.map { (loser, winner) ->
                    ScanFailure(dirIndex = loser.dirIndex, failure = duplicateFailure(loser = loser, winner = winner))
                }
        return PluginInventoryReport(
            plugins = preferred.map { InstalledPlugin(jar = it.jar, manifest = it.manifest) },
            duplicates =
                losers
                    .map { it.first }
                    .sortedWith(SCAN_ORDER)
                    .map { InstalledPlugin(jar = it.jar, manifest = it.manifest) },
            failures = sortByScanOrder(failures),
        )
    }

    /** Candidates grouped by raw id, each group ordered by precedence; groups ordered by their preferred JAR. */
    internal fun readCandidates(dirs: List<Path>): Candidates {
        val found = mutableListOf<Candidate>()
        val failures = mutableListOf<ScanFailure>()
        // A directory listed twice counts at its last position, so that it keeps the higher precedence.
        val unique = dirs.asReversed().distinctBy { canonical(it) }.asReversed()
        unique.forEachIndexed { dirIndex, dir ->
            for (jar in PluginScanPath.jarsIn(dir)) {
                when (val read = readManifest(jar = jar)) {
                    is ManifestRead.Ok -> found += Candidate(dirIndex = dirIndex, jar = jar, manifest = read.manifest)
                    is ManifestRead.Failed -> failures += ScanFailure(dirIndex = dirIndex, failure = read.failure)
                }
            }
        }
        val precedence = compareByDescending<Candidate> { it.dirIndex }.thenBy { it.jar.name }
        val groups =
            found
                .groupBy { it.manifest.id }
                .values
                .map { it.sortedWith(precedence) }
                .sortedWith { a, b -> SCAN_ORDER.compare(a.first(), b.first()) }
        return Candidates(groups = groups, failures = failures)
    }

    internal fun readManifest(
        jar: File,
        jarLimit: Long = MAX_JAR_BYTES.toLong(),
    ): ManifestRead {
        // Before ZipFile reads the central directory, whose size is not limited.
        if (jar.length() > jarLimit) {
            return failed(
                jar = jar,
                reason = PluginLoadFailureReason.UNREADABLE_JAR,
                message = "cannot use the JAR: ${jarTooLargeMessage(jarLimit)}",
            )
        }
        val bytes =
            try {
                ZipFile(jar).use { zip ->
                    zip.getEntry(MANIFEST_ENTRY)?.let { entry ->
                        zip.getInputStream(entry).use { it.readNBytes(MAX_MANIFEST_BYTES + 1) }
                    }
                }
            } catch (e: Exception) {
                // The exception text contains absolute paths, only the class name is reported.
                return failed(
                    jar = jar,
                    reason = PluginLoadFailureReason.UNREADABLE_JAR,
                    message = "cannot read the JAR (${e.javaClass.simpleName})",
                    cause = e,
                )
            } catch (e: OutOfMemoryError) {
                // Only the ZIP reading of the host is inside this try.
                return failed(
                    jar = jar,
                    reason = PluginLoadFailureReason.UNREADABLE_JAR,
                    message = "cannot use the JAR: there is not enough memory to read it",
                    cause = e,
                )
            }
        return parseManifest(jar = jar, bytes = bytes)
    }

    /** Parses the content of the manifest entry of [jar]; `null` means that the JAR has none. */
    internal fun parseManifest(
        jar: File,
        bytes: ByteArray?,
    ): ManifestRead {
        if (bytes == null) {
            return failed(
                jar = jar,
                reason = PluginLoadFailureReason.MISSING_MANIFEST,
                message = "no $MANIFEST_ENTRY found in the JAR",
            )
        }
        if (bytes.size > MAX_MANIFEST_BYTES) {
            return failed(
                jar = jar,
                reason = PluginLoadFailureReason.INVALID_MANIFEST,
                message = "$MANIFEST_ENTRY is larger than 1 MiB",
            )
        }
        return try {
            ManifestRead.Ok(PluginManifestParser.parse(bytes.toString(Charsets.UTF_8)))
        } catch (e: ManifestParseException) {
            failed(
                jar = jar,
                reason = PluginLoadFailureReason.INVALID_MANIFEST,
                message = PluginDisplayText.sanitize(raw = e.message?.lineSequence()?.firstOrNull() ?: "invalid $MANIFEST_ENTRY"),
                cause = e,
            )
        }
    }

    internal fun duplicateFailure(
        loser: Candidate,
        winner: Candidate,
    ): PluginLoadFailure =
        PluginLoadFailure(
            jar = loser.jar,
            pluginId = loser.manifest.id,
            reason = PluginLoadFailureReason.DUPLICATE_ID,
            message =
                "id '${PluginDisplayText.sanitize(raw = loser.manifest.id)}' is already provided by " +
                    PluginDisplayText.sanitize(raw = winner.jar.name),
        )

    internal fun sortByScanOrder(failures: List<ScanFailure>): List<PluginLoadFailure> =
        failures.sortedWith(compareBy<ScanFailure> { it.dirIndex }.thenBy { it.failure.jar.name }).map { it.failure }

    private fun failed(
        jar: File,
        reason: PluginLoadFailureReason,
        message: String,
        cause: Throwable? = null,
    ): ManifestRead =
        ManifestRead.Failed(
            PluginLoadFailure(jar = jar, pluginId = null, reason = reason, message = message, cause = cause),
        )

    private fun canonical(dir: Path): Path =
        try {
            dir.toRealPath()
        } catch (e: IOException) {
            dir.toAbsolutePath().normalize()
        }

    private val SCAN_ORDER = compareBy<Candidate> { it.dirIndex }.thenBy { it.jar.name }

    internal class Candidate(
        val dirIndex: Int,
        val jar: File,
        val manifest: PluginManifest,
    )

    internal class ScanFailure(
        val dirIndex: Int,
        val failure: PluginLoadFailure,
    )

    internal class Candidates(
        val groups: List<List<Candidate>>,
        val failures: List<ScanFailure>,
    )

    internal sealed interface ManifestRead {
        class Ok(
            val manifest: PluginManifest,
        ) : ManifestRead

        class Failed(
            val failure: PluginLoadFailure,
        ) : ManifestRead
    }
}
