package dev.kuml.plugin.loader.install

import dev.kuml.plugin.loader.loader.PluginJarException
import dev.kuml.plugin.loader.loader.PluginJarSnapshot
import dev.kuml.plugin.loader.loader.PluginLoadFailure
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.text.PluginDisplayText
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.text.Normalizer
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

private const val LOCK_FILE_NAME = ".installed-plugins.lock"
private const val SCHEMA_VERSION = 1
private const val MAX_RECORD_BYTES = 8 * 1024 * 1024
private const val LOCK_POLL_MILLIS = 100L
private const val MAX_MESSAGE_LENGTH = 600
private const val BUSY_MESSAGE = "another kuml process is changing the plugins in this directory; try again"
private val SHA256_HEX = Regex("[0-9a-f]{64}")

/** Whether two file names can mean the same directory entry on a case or normalisation insensitive file system. */
internal fun sameFileName(
    a: String,
    b: String,
): Boolean =
    Normalizer
        .normalize(a, Normalizer.Form.NFC)
        .equals(Normalizer.normalize(b, Normalizer.Form.NFC), ignoreCase = true)

/**
 * The install record `installed-plugins.json` of one plugin directory. [dev.kuml.plugin.loader.loader.PluginLoader.load]
 * only loads a JAR whose file name and SHA-256 are recorded in the directory the JAR is in.
 *
 * A file name matches case and Unicode normalisation insensitively, because a rename over an entry with a different
 * spelling leaves open which spelling the directory keeps. On a case sensitive file system this means that removing
 * `a.jar` also removes the record of `A.jar`, which then is no longer loaded (fail closed).
 *
 * The record protects against JARs that are put into the directory by accident or in passing. It does **not** protect
 * against somebody who can write to the directory, who can change the record too.
 *
 * @param dir               The plugin directory
 * @param lockTimeoutMillis How long [update] waits for another writer
 */
public class PluginInstallStore(
    private val dir: Path,
    private val lockTimeoutMillis: Long = 10_000,
) {
    private val file: Path = dir.resolve(FILE_NAME)

    /**
     * All records; empty if the file does not exist.
     *
     * @throws PluginInstallRecordException if the file is unusable
     */
    public fun records(): List<PluginInstallRecord> =
        when (val snapshot = snapshot()) {
            is Snapshot.Ok -> snapshot.records
            is Snapshot.Unusable ->
                throw PluginInstallRecordException(
                    message = unusableMessage(reason = snapshot.reason, hint = "kuml plugin adopt <jar-file-name>"),
                )
        }

    /** The record that allows [jar] to be loaded, or `null`. */
    public fun recordOf(jar: File): PluginInstallRecord? {
        val snapshot = snapshot() as? Snapshot.Ok ?: return null
        val sha256 = hashOf(jar) ?: return null
        return snapshot.records.firstOrNull { sameFileName(a = it.fileName, b = jar.name) && it.sha256 == sha256 }
    }

    /** Why the loader would refuse [jar] of this directory, or `null`. Runs no plugin code. */
    public fun refusal(
        jar: File,
        pluginId: String?,
    ): PluginLoadFailure? {
        val snapshot = snapshot()
        // First, so that a JAR that is not recorded is not read at all.
        checkName(snapshot = snapshot, jar = jar, pluginId = pluginId)?.let { return it }
        val sha256 =
            try {
                PluginJarSnapshot.readHashed(jar = jar).sha256
            } catch (e: PluginJarException) {
                return failure(
                    jar = jar,
                    pluginId = pluginId,
                    reason = PluginLoadFailureReason.UNREADABLE_JAR,
                    message = "cannot use the JAR: ${e.message}",
                )
            }
        return check(snapshot = snapshot, jar = jar, pluginId = pluginId, sha256 = sha256)
    }

    /**
     * Runs [block] while holding the lock of this directory, which is shared between processes. The lock is not
     * reentrant: write only through the receiver of [block]. The directory must exist.
     *
     * @throws IOException if the lock is not available in time
     */
    public fun <T> update(block: PluginInstallUpdate.() -> T): T {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(lockTimeoutMillis)
        // At most one channel per JVM and lock file: closing any channel of a file drops the locks of the process.
        val local = localLock()
        if (!local.tryAcquire(lockTimeoutMillis, TimeUnit.MILLISECONDS)) throw IOException(BUSY_MESSAGE)
        try {
            val channel =
                try {
                    FileChannel.open(dir.resolve(LOCK_FILE_NAME), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                } catch (e: IOException) {
                    throw IOException("cannot open the lock file $LOCK_FILE_NAME (${e.javaClass.simpleName})", e)
                }
            channel.use {
                val lock = acquire(channel = channel, deadline = deadline)
                try {
                    return PluginInstallUpdate(store = this, dir = dir).block()
                } finally {
                    lock.release()
                }
            }
        } finally {
            local.release()
        }
    }

    private fun localLock(): Semaphore {
        val key =
            try {
                dir.toRealPath()
            } catch (e: IOException) {
                dir.toAbsolutePath().normalize()
            }
        return localLocks.computeIfAbsent(key) { Semaphore(1) }
    }

    private fun acquire(
        channel: FileChannel,
        deadline: Long,
    ): FileLock {
        while (true) {
            val lock =
                try {
                    channel.tryLock()
                } catch (e: OverlappingFileLockException) {
                    null
                }
            if (lock != null) return lock
            if (System.nanoTime() >= deadline) throw IOException(BUSY_MESSAGE)
            Thread.sleep(LOCK_POLL_MILLIS)
        }
    }

    /** The content of the record file, read once. */
    internal fun snapshot(): Snapshot {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return Snapshot.Ok(records = emptyList())
        // A directory, a pipe or a dangling symlink; reading a pipe would block.
        if (!Files.isRegularFile(file)) return Snapshot.Unusable(reason = "it is not a readable regular file")
        val bytes =
            try {
                Files.newInputStream(file).use { it.readNBytes(MAX_RECORD_BYTES + 1) }
            } catch (e: IOException) {
                return Snapshot.Unusable(reason = "it cannot be read, ${e.javaClass.simpleName}")
            }
        if (bytes.size > MAX_RECORD_BYTES) return Snapshot.Unusable(reason = "it is larger than 8 MiB")
        return parse(text = bytes.toString(Charsets.UTF_8))
    }

    private fun parse(text: String): Snapshot {
        val parsed =
            try {
                // The version first, so that a newer format is named as such. Both decoders skip unknown values
                // without recursion, so a deeply nested file cannot overflow the stack.
                if (json.decodeFromString(PluginInstallFileHeader.serializer(), text).schemaVersion > SCHEMA_VERSION) {
                    return Snapshot.Unusable(reason = "it was written by a newer kUML")
                }
                json.decodeFromString(PluginInstallFile.serializer(), text)
            } catch (e: IllegalArgumentException) {
                // SerializationException; its text quotes the file and is not repeated.
                return Snapshot.Unusable(reason = "it is not a valid install record")
            }
        if (parsed.schemaVersion != SCHEMA_VERSION) return Snapshot.Unusable(reason = "unsupported schema version")
        if (!parsed.plugins.all { isValid(it) }) return Snapshot.Unusable(reason = "it has an invalid entry")
        return Snapshot.Ok(records = parsed.plugins)
    }

    internal fun write(records: List<PluginInstallRecord>) {
        if (!records.all { isValid(it) }) throw IOException("cannot record a JAR with this file name or hash")
        val bytes =
            json
                .encodeToString(PluginInstallFile.serializer(), PluginInstallFile(schemaVersion = SCHEMA_VERSION, plugins = records))
                .encodeToByteArray()
        // Checked before writing: a larger file would make the whole directory unusable.
        if (bytes.size > MAX_RECORD_BYTES) throw IOException("$FILE_NAME would be larger than 8 MiB; nothing was written")
        try {
            // Not Files.createTempFile: that one is private to the user, a system-wide record must be readable.
            val temp = File.createTempFile(".kuml-plugin-", ".tmp", dir.toFile())
            try {
                FileOutputStream(temp).use { out ->
                    out.write(bytes)
                    out.channel.force(true)
                }
                Files.move(temp.toPath(), file, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                if (temp.exists()) temp.delete()
            }
        } catch (e: IOException) {
            throw IOException("cannot write $FILE_NAME (${e.javaClass.simpleName})", e)
        }
    }

    /**
     * What can be decided without reading the JAR: the record is unusable or has no entry for the file name.
     */
    internal fun checkName(
        snapshot: Snapshot,
        jar: File,
        pluginId: String?,
    ): PluginLoadFailure? =
        when (snapshot) {
            is Snapshot.Unusable ->
                failure(
                    jar = jar,
                    pluginId = pluginId,
                    reason = PluginLoadFailureReason.RECORD_UNUSABLE,
                    message = unusableMessage(reason = snapshot.reason, hint = adoptHint(jar)),
                )
            is Snapshot.Ok ->
                if (snapshot.records.any { sameFileName(a = it.fileName, b = jar.name) }) {
                    null
                } else {
                    val adopt = adoptHint(jar)
                    failure(
                        jar = jar,
                        pluginId = pluginId,
                        reason = PluginLoadFailureReason.NOT_RECORDED,
                        message =
                            if (adopt == null) {
                                "is not recorded in this directory"
                            } else {
                                "not installed with 'kuml plugin install'; if you trust this JAR run: $adopt"
                            },
                    )
                }
        }

    /** Decides for the hash of the bytes that are going to be loaded. */
    internal fun check(
        snapshot: Snapshot,
        jar: File,
        pluginId: String?,
        sha256: String,
    ): PluginLoadFailure? {
        checkName(snapshot = snapshot, jar = jar, pluginId = pluginId)?.let { return it }
        val records = (snapshot as Snapshot.Ok).records
        if (records.any { sameFileName(a = it.fileName, b = jar.name) && it.sha256 == sha256 }) return null
        return failure(
            jar = jar,
            pluginId = pluginId,
            reason = PluginLoadFailureReason.MODIFIED,
            message =
                "differs from the installed file (SHA-256 does not match the install record)" +
                    adoptHint(jar)?.let { "; reinstall it, or if you trust the change run: $it" }.orEmpty(),
        )
    }

    private fun failure(
        jar: File,
        pluginId: String?,
        reason: PluginLoadFailureReason,
        message: String,
    ) = PluginLoadFailure(
        jar = jar,
        pluginId = pluginId,
        reason = reason,
        message = PluginDisplayText.sanitize(raw = message, maxLength = MAX_MESSAGE_LENGTH),
    )

    private fun adoptHint(jar: File): String? {
        val name = PluginDisplayText.sanitize(raw = jar.name)
        return when {
            isDirectory(PluginScanPath.userPluginDir) -> "kuml plugin adopt $name"
            isDirectory(PluginScanPath.systemPluginDir) -> "kuml plugin adopt --system $name"
            else -> null
        }
    }

    private fun isDirectory(other: Path?): Boolean =
        other != null && runCatching { Files.isSameFile(dir, other) }.getOrDefault(dir == other)

    private fun hashOf(jar: File): String? =
        try {
            PluginJarSnapshot.sha256(PluginJarSnapshot.readBytes(jar = jar))
        } catch (e: IOException) {
            null
        }

    private fun unusableMessage(
        reason: String,
        hint: String?,
    ): String =
        "the install record $FILE_NAME cannot be used ($reason)" +
            hint?.let { "; move it away, then reinstall the plugins or run: $it" }.orEmpty()

    private fun isValid(record: PluginInstallRecord): Boolean =
        SHA256_HEX.matches(record.sha256) &&
            record.fileName.endsWith(".jar") &&
            '/' !in record.fileName &&
            '\\' !in record.fileName

    internal sealed interface Snapshot {
        class Ok(
            val records: List<PluginInstallRecord>,
        ) : Snapshot

        class Unusable(
            val reason: String,
        ) : Snapshot
    }

    public companion object {
        /** Name of the record file inside a plugin directory. */
        public const val FILE_NAME: String = "installed-plugins.json"

        private val localLocks = ConcurrentHashMap<Path, Semaphore>()

        private val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = false
                encodeDefaults = true
                prettyPrint = true
            }
    }
}

/** Changes of the record; only available inside [PluginInstallStore.update], so there is no write without the lock. */
public class PluginInstallUpdate internal constructor(
    private val store: PluginInstallStore,
    private val dir: Path,
) {
    /** @throws PluginInstallRecordException if the file is unusable */
    public fun records(): List<PluginInstallRecord> = store.records()

    /** Replaces the file atomically. @throws IOException if it cannot be written; the old file is then unchanged */
    public fun write(records: List<PluginInstallRecord>) {
        store.write(records)
    }

    /** [records] without the entries of the files [fileNames]. */
    public fun without(
        records: List<PluginInstallRecord>,
        fileNames: Collection<String>,
    ): List<PluginInstallRecord> = records.filterNot { record -> fileNames.any { sameFileName(a = it, b = record.fileName) } }

    /**
     * Records a JAR that is already in this directory, replacing other records of its file name. Manifest and hash come
     * from the same bytes. Runs no plugin code.
     *
     * @throws IOException if the JAR or its manifest cannot be read or the record cannot be written
     */
    public fun adopt(jar: File): PluginInstallRecord {
        val parent = jar.absoluteFile.parentFile.toPath()
        if (!Files.isSameFile(parent, dir)) throw IOException("the JAR is not in this plugin directory")
        val old = records()
        val snapshot = PluginJarSnapshot.read(jar = jar)
        val manifest =
            when (val read = PluginInventory.parseManifest(jar = jar, bytes = snapshot.entries[PluginInventory.MANIFEST_ENTRY])) {
                is PluginInventory.ManifestRead.Ok -> read.manifest
                is PluginInventory.ManifestRead.Failed -> throw IOException(read.failure.message)
            }
        val record =
            PluginInstallRecord(
                id = manifest.id,
                version = manifest.version,
                fileName = jar.name,
                sha256 = snapshot.sha256,
                source = PluginInstallSource.ADOPTED,
                origin = PluginDisplayText.sanitize(raw = jar.name),
                signature = PluginSignatureState.NOT_CHECKED,
                declaredPermissions = manifest.permissions,
                installedAt = Instant.now().toString(),
            )
        write(without(records = old, fileNames = listOf(jar.name)) + record)
        return record
    }
}
