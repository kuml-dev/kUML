package dev.kuml.ai.vault

import dev.kuml.ai.settings.XdgPaths
import dev.kuml.ai.spi.KumlProviderId
import org.slf4j.LoggerFactory

/**
 * Facade over the platform-detected backend.
 * Construct via [ApiKeyVault.detect] for production use.
 *
 * V3.1.20: supports optional AES-256-GCM master-password encryption via
 * [enableMasterPassword] / [lock]. The raw backend is wrapped in a
 * [MasterPasswordVaultBackend] decorator; the swap is atomic and thread-safe.
 */
public class ApiKeyVault internal constructor(
    backend: KeyVaultBackend,
) {
    /** Active backend — may be swapped on [enableMasterPassword]. */
    @Volatile
    private var _backend: KeyVaultBackend = backend

    /** Visible for tests / diagnostics. */
    public val backend: KeyVaultBackend get() = _backend

    /** Read an API key for a provider. */
    public fun get(provider: KumlProviderId): String? = _backend.get(KeyVaultBackend.keyFor(provider))

    /**
     * Tri-state existence probe for [provider] — see [KeyVaultBackend.has]'s contract. Prefer
     * this over `get(provider) != null` whenever only presence matters: it lets backends that
     * shell out to an OS keystore (macOS Keychain, Linux libsecret) distinguish a definite
     * "no key configured" from "the backend itself failed to answer" instead of silently
     * collapsing both into `false`.
     */
    public fun has(provider: KumlProviderId): Boolean? = _backend.has(KeyVaultBackend.keyFor(provider))

    /** Store an API key. */
    public fun put(
        provider: KumlProviderId,
        key: String,
    ): Unit = _backend.put(key = KeyVaultBackend.keyFor(provider), secret = key)

    /** Delete an API key. */
    public fun delete(provider: KumlProviderId): Unit = _backend.delete(KeyVaultBackend.keyFor(provider))

    /** True if running on a fallback (plain-text) backend — UI should warn the user. */
    public val isFallback: Boolean
        get() {
            val b = _backend
            return b is PlainJsonFallbackBackend ||
                (b is MasterPasswordVaultBackend && b.inner is PlainJsonFallbackBackend)
        }

    /** True when master-password encryption is active on this vault instance. */
    public val isMasterPasswordEnabled: Boolean get() = _backend is MasterPasswordVaultBackend

    /**
     * True, if on this machine there is still a leftover item in the macOS Keychain from the
     * shared-service era (< V3.7.4), when every provider's API key overwrote the same Keychain
     * item. Always `false` on every other backend/OS. The item is never read and never deleted --
     * see [MacOsKeychainBackend.legacySharedItemExists]'s KDoc -- this is used solely to surface
     * a hint in the provider settings dialog.
     */
    public fun hasLegacySharedKeychainItem(): Boolean {
        val raw =
            when (val b = _backend) {
                is MasterPasswordVaultBackend -> b.inner
                else -> b
            }
        return (raw as? MacOsKeychainBackend)?.legacySharedItemExists() ?: false
    }

    /**
     * Wrap the current backend in a [MasterPasswordVaultBackend] using AES-256-GCM encryption.
     *
     * The raw [masterPassword] CharArray is zero-filled immediately after key derivation —
     * the caller MUST NOT use it after this call. If master-password mode is already active,
     * this replaces the existing encryption context (re-key).
     *
     * After this call all [put]/[get] operations encrypt/decrypt transparently.
     * Call [lock] to zero-fill the derived key in memory.
     */
    public fun enableMasterPassword(masterPassword: CharArray) {
        val innerBackend =
            when (val b = _backend) {
                is MasterPasswordVaultBackend -> b.inner // unwrap first if re-keying
                else -> b
            }
        _backend = MasterPasswordVaultBackend.create(masterPassword = masterPassword, inner = innerBackend)
    }

    /**
     * Zero-fill the in-memory encryption key and revert to the unencrypted inner backend.
     *
     * After this call [isMasterPasswordEnabled] is false and subsequent [get]/[put] calls
     * access the inner backend directly (still encrypted on disk, but key is gone from RAM).
     * No-op if master-password mode is not active.
     */
    public fun lock() {
        val b = _backend
        if (b is MasterPasswordVaultBackend) {
            b.lock()
            _backend = b.inner
        }
    }

    public companion object {
        private val log = LoggerFactory.getLogger(ApiKeyVault::class.java)

        /**
         * OS-aware backend selection:
         *  macOS Keychain → Linux libsecret → Windows DPAPI → plain JSON fallback.
         *
         * Override for tests: set system property `kuml.ai.vault.backend` to one of:
         *  "plain", "macos", "linux", "windows".
         */
        public fun detect(): ApiKeyVault {
            // Test override — highest priority
            System.getProperty("kuml.ai.vault.backend")?.let { force ->
                return ApiKeyVault(forceBackend(force))
            }

            // OS-specific candidate
            val candidate: KeyVaultBackend? =
                when (OsDetection.current()) {
                    OsDetection.Os.MAC -> MacOsKeychainBackend()
                    OsDetection.Os.LINUX -> LinuxSecretToolBackend()
                    OsDetection.Os.WINDOWS -> WindowsDpapiBackend()
                    OsDetection.Os.OTHER -> null
                }

            // Check availability (tool installed, working, etc.)
            if (candidate != null && candidate.isAvailable()) {
                return ApiKeyVault(candidate)
            }

            // Suppress warning if user has explicitly opted in
            val suppressWarning = System.getenv("KUML_AI_PLAIN_OK") == "1"
            if (!suppressWarning) {
                log.warn(
                    "No OS keystore available — storing API keys in PLAIN JSON at {}. " +
                        "Set KUML_AI_PLAIN_OK=1 to suppress this warning.",
                    XdgPaths.plainSecretsPath(),
                )
            }
            return ApiKeyVault(PlainJsonFallbackBackend())
        }

        private fun forceBackend(name: String): KeyVaultBackend =
            when (name.lowercase()) {
                "plain" -> PlainJsonFallbackBackend()
                "macos" -> MacOsKeychainBackend()
                "linux" -> LinuxSecretToolBackend()
                "windows" -> WindowsDpapiBackend()
                else -> PlainJsonFallbackBackend()
            }
    }
}
