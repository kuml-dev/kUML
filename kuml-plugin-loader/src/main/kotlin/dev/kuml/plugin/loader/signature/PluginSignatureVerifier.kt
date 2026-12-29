package dev.kuml.plugin.loader.signature

import dev.kuml.plugin.loader.registry.PluginSigningKey
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Verifies Ed25519 signatures on plugin JARs.
 *
 * ## Signature scheme
 * `signature = base64(Ed25519.sign(sha256(jarBytes)))`
 *
 * The public key is stored in the registry index (`signingKeys` list, V3.1.14)
 * as a Base64-encoded DER/X.509 public key (`SubjectPublicKeyInfo` format).
 *
 * ## Key generation (for plugin authors)
 * ```bash
 * openssl genpkey -algorithm ed25519 -out private.pem
 * openssl pkey -in private.pem -pubout -outform DER | base64 > public.b64
 * ```
 *
 * ## Signing a JAR
 * The signature covers the binary SHA-256 digest of the JAR. Requires OpenSSL 3 or newer.
 * ```bash
 * openssl dgst -sha256 -binary plugin.jar > plugin.jar.sha256
 * openssl pkeyutl -sign -rawin -inkey private.pem -in plugin.jar.sha256 | base64 | tr -d '\n' > plugin.jar.sig
 * ```
 */
public object PluginSignatureVerifier {
    /**
     * Verify [jarBytes] against [signatureBase64] using a single [publicKeyBase64].
     *
     * This is the original single-key overload, still used by `PluginInstallCommand`
     * against `manifest.signature` and by all single-key tests. Do **not** remove.
     *
     * @param jarBytes         Raw bytes of the plugin JAR
     * @param signatureBase64  Base64-encoded Ed25519 signature (from manifest or `.sig` file)
     * @param publicKeyBase64  Base64-encoded DER/X.509 Ed25519 public key (from registry index)
     * @return [SignatureVerificationResult.Valid], [SignatureVerificationResult.Invalid],
     *         or [SignatureVerificationResult.Unsigned] if either parameter is null/blank
     */
    public fun verify(
        jarBytes: ByteArray,
        signatureBase64: String?,
        publicKeyBase64: String?,
    ): SignatureVerificationResult {
        if (signatureBase64.isNullOrBlank()) return SignatureVerificationResult.Unsigned
        if (publicKeyBase64.isNullOrBlank()) return SignatureVerificationResult.Unsigned

        return try {
            val sigBytes = Base64.getDecoder().decode(signatureBase64.trim())
            val pubKeyBytes = Base64.getDecoder().decode(publicKeyBase64.trim())

            val pubKeySpec = X509EncodedKeySpec(pubKeyBytes)
            val keyFactory = KeyFactory.getInstance("Ed25519")
            val publicKey = keyFactory.generatePublic(pubKeySpec)

            // Digest: sha256 of jar bytes → sign the digest
            val digest = MessageDigest.getInstance("SHA-256").digest(jarBytes)

            val sig = Signature.getInstance("Ed25519")
            sig.initVerify(publicKey)
            sig.update(digest)
            val valid = sig.verify(sigBytes)

            if (valid) {
                val fingerprint =
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(pubKeyBytes)
                        .take(8)
                        .joinToString(":") { "%02X".format(it) }
                SignatureVerificationResult.Valid(publicKeyFingerprint = fingerprint)
            } else {
                SignatureVerificationResult.Invalid("Signature does not match JAR content")
            }
        } catch (e: IllegalArgumentException) {
            SignatureVerificationResult.Invalid("Invalid Base64 encoding: ${e.message}")
        } catch (e: java.security.InvalidKeyException) {
            SignatureVerificationResult.Invalid("Invalid public key: ${e.message}")
        } catch (e: java.security.SignatureException) {
            SignatureVerificationResult.Invalid("Signature verification error: ${e.message}")
        } catch (e: Exception) {
            SignatureVerificationResult.Invalid("Unexpected error: ${e.message}")
        }
    }

    /**
     * Verify [jarBytes] against [signatureBase64] using a **list** of [PluginSigningKey]s.
     *
     * Introduced in V3.1.14 for key-rotation support. Verification succeeds if any
     * **usable** key validates the signature. Usability is determined by
     * [PluginSigningKey.isUsable] — keys that are revoked, expired, or outside their
     * date window are skipped.
     *
     * On success, [SignatureVerificationResult.Valid.keyId] carries the `keyId` of the
     * matching key so the caller can report which key verified the signature.
     *
     * @param jarBytes         Raw bytes of the plugin JAR
     * @param signatureBase64  Base64-encoded Ed25519 signature (from `.sig` file)
     * @param signingKeys      Registry key list (from [PluginRegistryEntry.signingKeys])
     * @param today            Injectable date for deterministic tests (default: today)
     */
    public fun verifyWithKeys(
        jarBytes: ByteArray,
        signatureBase64: String?,
        signingKeys: List<PluginSigningKey>,
        today: java.time.LocalDate = java.time.LocalDate.now(),
    ): SignatureVerificationResult {
        if (signatureBase64.isNullOrBlank()) return SignatureVerificationResult.Unsigned

        val usable = signingKeys.filter { it.isUsable(today) }
        if (usable.isEmpty()) {
            return SignatureVerificationResult.Invalid("No active signing key available")
        }

        var lastInvalid: SignatureVerificationResult.Invalid? = null
        for (key in usable) {
            when (val result = verify(jarBytes = jarBytes, signatureBase64 = signatureBase64, publicKeyBase64 = key.publicKey)) {
                is SignatureVerificationResult.Valid ->
                    return SignatureVerificationResult.Valid(publicKeyFingerprint = result.publicKeyFingerprint, keyId = key.keyId)
                is SignatureVerificationResult.Invalid -> lastInvalid = result
                SignatureVerificationResult.Unsigned -> { /* unreachable: sig non-blank */ }
            }
        }
        return lastInvalid ?: SignatureVerificationResult.Invalid("Signature did not match any active key")
    }

    /**
     * Read a `.sig` file alongside a JAR (convention: `plugin.jar` → `plugin.jar.sig`).
     * Returns null if the file does not exist or cannot be read.
     */
    public fun readSigFile(jarFile: java.io.File): String? {
        val sigFile = java.io.File(jarFile.parent, "${jarFile.name}.sig")
        return if (sigFile.exists()) {
            runCatching { sigFile.readText().trim() }.getOrNull()
        } else {
            null
        }
    }

    /**
     * Compute the hex fingerprint (first 8 bytes SHA-256, colon-separated) of a Base64 public key.
     * Returns null if the key cannot be decoded.
     */
    public fun publicKeyFingerprint(publicKeyBase64: String): String? =
        runCatching {
            val bytes = Base64.getDecoder().decode(publicKeyBase64.trim())
            MessageDigest
                .getInstance("SHA-256")
                .digest(bytes)
                .take(8)
                .joinToString(":") { "%02X".format(it) }
        }.getOrNull()
}
