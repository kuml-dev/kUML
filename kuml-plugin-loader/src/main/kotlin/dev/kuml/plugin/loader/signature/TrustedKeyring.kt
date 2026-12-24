package dev.kuml.plugin.loader.signature

import dev.kuml.plugin.loader.registry.PluginSigningKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/** One locally trusted Ed25519 public key, optionally restricted to plugin ids matching [pluginIdPattern]. */
@Serializable
public data class TrustedKey(
    val keyId: String,
    val publicKey: String,
    /** `*` for any plugin, a trailing `*` for a prefix (`dev.kuml.*`), otherwise an exact id. */
    val pluginIdPattern: String = "*",
    val addedAt: String = LocalDate.now().toString(),
)

/**
 * The user's local trust anchors for plugin signatures (`~/.kuml/trusted-plugin-keys.json`).
 *
 * A key embedded in a plugin's own manifest is never a trust anchor (anyone can sign their own JAR
 * with their own key); only keys placed here or passed explicitly with `--trusted-key` are.
 * A missing file means "no trusted keys"; a corrupt file is an error (fail closed).
 */
public class TrustedKeyring(
    private val file: Path = defaultPath(),
) {
    private val json = Json { prettyPrint = true }

    public fun load(): List<TrustedKey> {
        if (!Files.exists(file)) return emptyList()
        return try {
            json.decodeFromString(ListSerializer(TrustedKey.serializer()), Files.readString(file))
        } catch (e: Exception) {
            throw IllegalStateException("Trusted key file is unreadable or corrupt: $file", e)
        }
    }

    /** The keys applicable to [pluginId], as `ACTIVE` signing keys usable with `verifyWithKeys`. */
    public fun keysFor(pluginId: String): List<PluginSigningKey> =
        load()
            .filter { matches(pattern = it.pluginIdPattern, pluginId = pluginId) }
            .map { PluginSigningKey(publicKey = it.publicKey, keyId = it.keyId, validFrom = "1970-01-01") }

    public fun add(key: TrustedKey) {
        val updated = load().filterNot { it.keyId == key.keyId } + key
        Files.createDirectories(file.parent)
        val tmp = Files.createTempFile(file.parent, "trusted-keys", ".tmp")
        Files.writeString(tmp, json.encodeToString(ListSerializer(TrustedKey.serializer()), updated))
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
    }

    public companion object {
        public fun defaultPath(): Path = Path.of(System.getProperty("user.home"), ".kuml", "trusted-plugin-keys.json")

        internal fun matches(
            pattern: String,
            pluginId: String,
        ): Boolean =
            when {
                pattern == "*" -> true
                pattern.endsWith("*") -> pluginId.startsWith(pattern.dropLast(1))
                else -> pattern == pluginId
            }
    }
}
