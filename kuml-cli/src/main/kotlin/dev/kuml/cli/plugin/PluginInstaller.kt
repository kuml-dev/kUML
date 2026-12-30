package dev.kuml.cli.plugin

import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.install.PluginInstallRecord
import dev.kuml.plugin.loader.install.PluginInstallRecordException
import dev.kuml.plugin.loader.install.PluginInstallSource
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginInstallUpdate
import dev.kuml.plugin.loader.install.PluginSignatureState
import dev.kuml.plugin.loader.loader.PluginCompatibility
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.scan.InstalledPlugin
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.SignaturePolicy
import dev.kuml.plugin.loader.signature.SignaturePolicyOutcome
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.util.zip.ZipFile

private const val MANIFEST_ENTRY = "kuml-plugin.json"
private const val MAX_MANIFEST_BYTES = 1024 * 1024
private const val MAX_ID_FILE_NAME_LENGTH = 100
private const val WORK_PREFIX = ".kuml-plugin-"

/** Failure of an install step; [message] is safe to print via [safeMessage], [exitCode] is used by `install`. */
internal class PluginInstallException(
    message: String,
    val exitCode: Int,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** What the registry says a downloaded JAR is. */
internal class ExpectedPlugin(
    val id: String,
    val version: String,
    val sha256: String,
    val pluginApiVersion: String,
    val permissions: List<String>,
)

/** JAR whose manifest was read and checked; not verified yet. */
internal class PluginCandidate internal constructor(
    val source: File,
    val manifest: PluginManifest,
    internal val bytes: ByteArray,
)

/** Only created by [PluginInstaller.verify]; the only type [PluginInstaller.install] accepts. */
internal class VerifiedPlugin internal constructor(
    val source: File,
    val manifest: PluginManifest,
    internal val sha256: ByteArray,
    val notice: String,
    val signature: PluginSignatureState,
) {
    val skipped: Boolean get() = signature == PluginSignatureState.CHECK_SKIPPED
}

internal class SignatureOptions(
    val skip: Boolean,
    val allowUnsigned: Boolean,
)

internal class PluginInstallResult(
    val jar: File,
    val removed: List<String>,
)

/**
 * The one way a plugin JAR gets into the user plugin directory, used by `install` and `upgrade`.
 *
 * Order: [inspect], [verify], then [install]: stage a copy in the plugin directory, check that the copy is the
 * verified JAR, load it once from the staging file (a failure leaves the installed plugin untouched), rename it
 * atomically into place and move the other JARs of the same id away. A failure in that last step restores the
 * previous state. Everything from the scan to the last step runs under the lock of the plugin directory, also the
 * trial load: a plugin that hangs makes other kuml processes run into the lock timeout.
 *
 * The install record is written before the JARs change (old entries plus the new one) and again afterwards, so that
 * there is no moment without a loadable plugin, also after a crash.
 *
 * @param copyJar      injectable for tests
 * @param moveJar      injectable for tests; must be atomic
 * @param store        injectable for tests
 * @param writeRecords injectable for tests
 */
internal class PluginInstaller(
    private val copyJar: (source: File, target: File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) },
    private val moveJar: (source: File, target: File) -> Unit = { source, target ->
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    },
    private val store: (Path) -> PluginInstallStore = { PluginInstallStore(dir = it) },
    private val writeRecords: PluginInstallUpdate.(List<PluginInstallRecord>) -> Unit = { write(it) },
) {
    /**
     * Reads and checks the manifest of [jar]; [label] names the JAR in messages. Runs no plugin code.
     *
     * With [expected] the SHA-256 is compared before the JAR is opened, and the manifest has to say what the
     * registry says; every deviation is [ExitCodes.PLUGIN_DOWNLOAD_FAILED].
     */
    fun inspect(
        jar: File,
        label: String,
        expected: ExpectedPlugin? = null,
    ): PluginCandidate {
        val bytes =
            try {
                jar.readBytes()
            } catch (e: IOException) {
                throw PluginInstallException(message = "Cannot read $label: ${e.message}", exitCode = ExitCodes.IO_ERROR, cause = e)
            }
        if (expected != null && !expected.sha256.equals(sha256(bytes).toHexString(), ignoreCase = true)) {
            throw mismatch(message = "The SHA-256 of the $label differs from the one the registry lists")
        }
        val manifest =
            try {
                readManifest(jar = jar, label = label)
            } catch (e: PluginInstallException) {
                if (expected == null) throw e
                throw mismatch(message = e.message.orEmpty(), cause = e)
            }

        if (expected != null) checkAgainstRegistry(manifest = manifest, expected = expected)

        PluginCompatibility.incompatibility(manifest = manifest, runtimeVersion = parseRuntimeVersion())?.let { reason ->
            throw PluginInstallException(message = reason, exitCode = ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
        }
        return PluginCandidate(source = jar, manifest = manifest, bytes = bytes)
    }

    private fun checkAgainstRegistry(
        manifest: PluginManifest,
        expected: ExpectedPlugin,
    ) {
        if (manifest.id != expected.id) {
            throw mismatch(message = "Downloaded JAR declares plugin id '${manifest.id}' but the registry entry is '${expected.id}'")
        }
        if (!sameVersion(registry = expected.version, manifest = manifest.version)) {
            throw mismatch(
                message = "Downloaded JAR declares version '${manifest.version}' but the registry lists '${expected.version}'",
            )
        }
        if (manifest.pluginApiVersion != expected.pluginApiVersion) {
            val declared = manifest.pluginApiVersion?.let { "plugin API version '$it'" } ?: "no plugin API version"
            throw mismatch(message = "Downloaded JAR declares $declared but the registry lists '${expected.pluginApiVersion}'")
        }
        if (manifest.permissions.toSet() != expected.permissions.toSet()) {
            throw mismatch(
                message =
                    "Downloaded JAR declares the permissions ${manifest.permissions} " +
                        "but the registry lists ${expected.permissions}",
            )
        }
    }

    private fun mismatch(
        message: String,
        cause: Throwable? = null,
    ) = PluginInstallException(message = message, exitCode = ExitCodes.PLUGIN_DOWNLOAD_FAILED, cause = cause)

    /**
     * Checks the signature of [candidate]. [trustedKeys] is not evaluated when the check is skipped.
     * The key declared in the plugin's own manifest is never one of them.
     */
    fun verify(
        candidate: PluginCandidate,
        signatureBase64: String?,
        options: SignatureOptions,
        trustedKeys: () -> List<PluginSigningKey>,
    ): VerifiedPlugin {
        var signature = PluginSignatureState.CHECK_SKIPPED
        val notice =
            if (options.skip) {
                "WARNING: signature verification skipped for '${safe(candidate.manifest.id)}'. " +
                    "Only do this for trusted local builds."
            } else {
                val outcome =
                    SignaturePolicy.evaluate(
                        jarBytes = candidate.bytes,
                        signatureBase64 = signatureBase64,
                        trustedKeys = trustedKeys(),
                        allowUnsigned = options.allowUnsigned,
                    )
                when (outcome) {
                    is SignaturePolicyOutcome.Rejected ->
                        throw PluginInstallException(message = outcome.message, exitCode = ExitCodes.PLUGIN_SIGNATURE_INVALID)
                    is SignaturePolicyOutcome.Accepted -> {
                        signature =
                            if (outcome.verified) PluginSignatureState.VERIFIED else PluginSignatureState.UNVERIFIED_ACCEPTED
                        outcome.message
                    }
                }
            }
        return VerifiedPlugin(
            source = candidate.source,
            manifest = candidate.manifest,
            sha256 = sha256(candidate.bytes),
            notice = notice,
            signature = signature,
        )
    }

    /** Early answer without the lock; [installLocked] checks again and decides. */
    fun refuseIfInstalled(
        id: String,
        source: PluginInstallSource,
    ) {
        val report = PluginInventory.scan(dirs = listOf(PluginScanPath.userPluginDir))
        if ((report.plugins + report.duplicates).any { it.manifest.id == id }) throw alreadyInstalled(id = id, source = source)
    }

    private fun alreadyInstalled(
        id: String,
        source: PluginInstallSource,
    ): PluginInstallException {
        val hint = if (source == PluginInstallSource.REGISTRY) " To update it use: kuml plugin upgrade ${safe(id)}" else ""
        return PluginInstallException(
            message = "Plugin '${safe(id)}' is already installed. Use --force to replace it.$hint",
            exitCode = 1,
        )
    }

    /**
     * Installs [plugin] under the first usable name of [targetNames] and records it.
     *
     * @param replaceInstalled  whether an installed JAR of the same id may be replaced
     * @param overwriteUnusable whether a file without a usable manifest may be overwritten
     * @param origin            what is recorded as the origin: a file name or a URL without secrets
     */
    fun install(
        plugin: VerifiedPlugin,
        targetNames: List<String>,
        replaceInstalled: Boolean,
        overwriteUnusable: Boolean,
        source: PluginInstallSource,
        origin: String,
    ): PluginInstallResult {
        try {
            val userDir = PluginScanPath.userPluginDir
            userDir.toFile().mkdirs()
            return store(userDir).update {
                installLocked(
                    plugin = plugin,
                    targetNames = targetNames,
                    replaceInstalled = replaceInstalled,
                    overwriteUnusable = overwriteUnusable,
                    source = source,
                    origin = origin,
                )
            }
        } catch (e: PluginInstallRecordException) {
            throw PluginInstallException(message = e.message.orEmpty(), exitCode = ExitCodes.IO_ERROR, cause = e)
        } catch (e: IOException) {
            throw PluginInstallException(message = "Error copying plugin: ${e.message}", exitCode = ExitCodes.IO_ERROR, cause = e)
        }
    }

    private fun PluginInstallUpdate.installLocked(
        plugin: VerifiedPlugin,
        targetNames: List<String>,
        replaceInstalled: Boolean,
        overwriteUnusable: Boolean,
        source: PluginInstallSource,
        origin: String,
    ): PluginInstallResult {
        val id = plugin.manifest.id
        val userDir = PluginScanPath.userPluginDir
        val dir = userDir.toFile()
        // Read first: with an unusable record nothing is changed.
        val oldRecords = records()
        val report = PluginInventory.scan(dirs = listOf(userDir))
        val sameId: List<InstalledPlugin> = (report.plugins + report.duplicates).filter { it.manifest.id == id }
        if (!replaceInstalled && sameId.isNotEmpty()) throw alreadyInstalled(id = id, source = source)
        val installed = sameId.map { it.jar }
        val usable = { target: File ->
            isUsableTarget(target = target, id = id, installed = installed, overwriteUnusable = overwriteUnusable)
        }
        val target =
            targetNames.map { File(dir, it) }.firstOrNull(usable)
                ?: throw PluginInstallException(
                    message =
                        "Cannot install '${safe(id)}': " +
                            "${targetNames.joinToString(" and ") { "'${safe(it)}'" }} belongs to another plugin or file.",
                    exitCode = ExitCodes.IO_ERROR,
                )

        val staged = File.createTempFile(WORK_PREFIX, ".tmp", dir)
        try {
            copyJar(plugin.source, staged)
            checkStaged(staged = staged, plugin = plugin)
            probeLoad(staged = staged, id = id, sha256 = plugin.sha256.toHexString())
            val others = installed.filterNot { isSameEntry(first = it, second = target) }
            val record =
                PluginInstallRecord(
                    id = id,
                    version = plugin.manifest.version,
                    fileName = target.name,
                    sha256 = plugin.sha256.toHexString(),
                    source = source,
                    origin = origin,
                    signature = plugin.signature,
                    declaredPermissions = plugin.manifest.permissions,
                    installedAt = Instant.now().toString(),
                )
            commit(
                staged = staged,
                target = target,
                others = others,
                oldRecords = oldRecords,
                record = record,
                stillUsable = { usable(target) },
            )
            return PluginInstallResult(jar = target, removed = others.map { it.name })
        } finally {
            if (staged.exists()) staged.delete()
        }
    }

    private fun readManifest(
        jar: File,
        label: String,
    ): PluginManifest {
        val bytes =
            readManifestBytes(jar)
                ?: throw PluginInstallException(
                    message = "$label does not contain a $MANIFEST_ENTRY manifest.",
                    exitCode = ExitCodes.PLUGIN_NOT_FOUND,
                )
        if (bytes.size > MAX_MANIFEST_BYTES) {
            throw PluginInstallException(
                message = "Invalid manifest in $label: $MANIFEST_ENTRY is larger than 1 MiB",
                exitCode = ExitCodes.PLUGIN_NOT_FOUND,
            )
        }
        return try {
            PluginManifestParser.parse(bytes.toString(Charsets.UTF_8))
        } catch (e: ManifestParseException) {
            throw PluginInstallException(
                message =
                    "Invalid manifest in $label: ${e.message
                        .orEmpty()
                        .lineSequence()
                        .first()}",
                exitCode = ExitCodes.PLUGIN_NOT_FOUND,
                cause = e,
            )
        }
    }

    /** At most one byte more than the limit; `null` if the JAR or the entry cannot be read. */
    private fun readManifestBytes(jar: File): ByteArray? =
        runCatching {
            ZipFile(jar).use { zip ->
                zip.getEntry(MANIFEST_ENTRY)?.let { entry ->
                    zip.getInputStream(entry).use { it.readNBytes(MAX_MANIFEST_BYTES + 1) }
                }
            }
        }.getOrNull()

    /** The bytes that get loaded must be the bytes that were verified. */
    private fun checkStaged(
        staged: File,
        plugin: VerifiedPlugin,
    ) {
        val unchanged =
            MessageDigest.isEqual(sha256(staged.readBytes()), plugin.sha256) &&
                readManifest(jar = staged, label = "the staged JAR") == plugin.manifest
        if (!unchanged) {
            throw PluginInstallException(
                message = "The staged copy differs from the verified JAR; nothing was changed.",
                exitCode = ExitCodes.IO_ERROR,
            )
        }
    }

    /** Loads the staged JAR once and unloads it again, so that no file handle stays open. */
    private fun probeLoad(
        staged: File,
        id: String,
        sha256: String,
    ) {
        PluginRegistry.unload(id)
        try {
            PluginLoader.loadJar(jar = staged, runtimeVersion = parseRuntimeVersion(), expectedSha256 = sha256)
        } catch (e: VersionMismatchException) {
            throw PluginInstallException(
                message = e.message.orEmpty(),
                exitCode = ExitCodes.PLUGIN_VERSION_INCOMPATIBLE,
                cause = e,
            )
        } catch (e: ManifestParseException) {
            throw loadFailure(e)
        } catch (e: PluginLoadException) {
            throw loadFailure(e)
        } finally {
            PluginRegistry.unload(id)
        }
    }

    private fun loadFailure(e: RuntimeException) =
        PluginInstallException(message = "Failed to load plugin: ${e.message}", exitCode = ExitCodes.PLUGIN_NOT_FOUND, cause = e)

    private fun isUsableTarget(
        target: File,
        id: String,
        installed: List<File>,
        overwriteUnusable: Boolean,
    ): Boolean {
        val path = target.toPath()
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return true
        if (installed.any { isSameEntry(first = it, second = target) }) return true
        // A directory, a pipe or the like; a dangling symlink counts as an unusable file.
        if (Files.exists(path) && !Files.isRegularFile(path)) return false
        val other =
            runCatching { readManifest(jar = target, label = "target").id }.getOrNull()
                ?: return overwriteUnusable
        return other == id
    }

    /**
     * Whether both names mean the same directory entry. Two symlinks or hard links are different entries;
     * names that differ only in case or Unicode normalisation are one entry on macOS and Windows.
     */
    private fun isSameEntry(
        first: File,
        second: File,
    ): Boolean {
        if (first.name == second.name) return true
        val a = Normalizer.normalize(first.name, Normalizer.Form.NFC)
        val b = Normalizer.normalize(second.name, Normalizer.Form.NFC)
        if (!a.equals(b, ignoreCase = true)) return false
        return runCatching { Files.isSameFile(first.toPath(), second.toPath()) }.getOrDefault(false)
    }

    /**
     * Renames [staged] to [target], moves [others] away and records [record]. There is no moment without a working
     * JAR; on any failure the previous files and records are put back.
     */
    private fun PluginInstallUpdate.commit(
        staged: File,
        target: File,
        others: List<File>,
        oldRecords: List<PluginInstallRecord>,
        record: PluginInstallRecord,
        stillUsable: () -> Boolean,
    ) {
        var backup: File? = null
        val moved = mutableListOf<Pair<File, File>>()
        var committed = false
        var failure: Throwable? = null
        try {
            // Old and new entry: whichever JAR is in place when this process dies is recorded.
            writeRecords(oldRecords + record)
            if (Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                val copy = File.createTempFile(WORK_PREFIX, ".bak", target.parentFile)
                backup = copy
                Files.copy(
                    target.toPath(),
                    copy.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.COPY_ATTRIBUTES,
                    LinkOption.NOFOLLOW_LINKS,
                )
            }
            // An atomic move replaces whatever is there, so the target is checked again right before it.
            if (!stillUsable()) throw IOException("'${target.name}' changed during the installation")
            moveJar(staged, target)
            for (old in others) {
                val away = File.createTempFile(WORK_PREFIX, ".bak", target.parentFile)
                try {
                    moveJar(old, away)
                } catch (e: IOException) {
                    away.delete()
                    throw e
                }
                moved += old to away
            }
            writeRecords(without(records = oldRecords, fileNames = others.map { it.name } + target.name) + record)
            committed = true
        } catch (e: IOException) {
            failure = e
            throw e
        } finally {
            if (committed) {
                // Best effort: `.bak` files are never scanned.
                backup?.delete()
                moved.forEach { (_, away) -> away.delete() }
            } else {
                rollback(
                    staged = staged,
                    target = target,
                    backup = backup,
                    moved = moved,
                    oldRecords = oldRecords,
                    failure = failure,
                )
            }
        }
    }

    /** Throws if something could not be put back; the message names the files that hold the old JARs. */
    private fun PluginInstallUpdate.rollback(
        staged: File,
        target: File,
        backup: File?,
        moved: List<Pair<File, File>>,
        oldRecords: List<PluginInstallRecord>,
        failure: Throwable?,
    ) {
        val lost = mutableListOf<Pair<File, File>>()
        for ((original, away) in moved.asReversed()) {
            runCatching { moveJar(away, original) }.onFailure { lost += away to original }
        }
        val placed = !staged.exists()
        when {
            !placed -> backup?.delete()
            backup != null -> runCatching { moveJar(backup, target) }.onFailure { lost += backup to target }
            else -> target.delete()
        }
        if (lost.isEmpty()) {
            // Best effort: if this fails the record keeps old and new entry, which only allows checked bytes.
            runCatching { writeRecords(oldRecords) }
            return
        }
        val kept = lost.joinToString(", ") { (away, original) -> "'${safe(away.name)}' (was '${safe(original.name)}')" }
        throw PluginInstallException(
            message =
                "Error copying plugin: ${failure?.message.orEmpty()}. " +
                    "Could not restore the previous state; the old JAR is kept as $kept.",
            exitCode = ExitCodes.IO_ERROR,
            cause = failure,
        )
    }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
}

/** [name] if it can be used as the file name of an installed plugin, otherwise `null`. */
internal fun fileNameOrNull(name: String): String? {
    val usable =
        name.endsWith(".jar") &&
            '/' !in name &&
            '\\' !in name &&
            PluginDisplayText.sanitize(raw = name, maxLength = maxOf(name.length, 1)) == name
    return name.takeIf { usable }
}

/** A file name derived from the plugin id; never a path. */
internal fun fileNameForId(id: String): String =
    id
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .take(MAX_ID_FILE_NAME_LENGTH) + ".jar"

/** Whether the registry and the manifest mean the same version. Unreadable versions must be equal as text. */
internal fun sameVersion(
    registry: String,
    manifest: String,
): Boolean {
    val first = PluginVersion.parseOrNull(registry)
    val second = PluginVersion.parseOrNull(manifest)
    return if (first != null && second != null) first == second else registry == manifest
}
