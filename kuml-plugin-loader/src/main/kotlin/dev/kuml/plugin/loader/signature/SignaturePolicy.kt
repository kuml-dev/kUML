package dev.kuml.plugin.loader.signature

import dev.kuml.plugin.loader.registry.PluginSigningKey

/** Decision of [SignaturePolicy.evaluate]. */
public sealed interface SignaturePolicyOutcome {
    /** Install may proceed. [verified] is `false` only for an explicitly allowed unsigned plugin. */
    public data class Accepted(
        val verified: Boolean,
        val message: String,
    ) : SignaturePolicyOutcome

    public data class Rejected(
        val message: String,
    ) : SignaturePolicyOutcome
}

/**
 * The one signature policy for `plugin install` and `plugin upgrade`.
 *
 * - A valid signature from a *trusted* key (keyring, `--trusted-key`, registry) is accepted.
 * - A present but invalid signature is always rejected, even with `allowUnsigned`.
 * - A missing signature, or no usable trusted key, is rejected unless `allowUnsigned` is set.
 *
 * The key embedded in a plugin's own manifest is not a trust anchor and must never be passed here.
 */
public object SignaturePolicy {
    public fun evaluate(
        jarBytes: ByteArray,
        signatureBase64: String?,
        trustedKeys: List<PluginSigningKey>,
        allowUnsigned: Boolean,
    ): SignaturePolicyOutcome {
        val unsignedMessage = "unsigned plugin; use --allow-unsigned to install anyway"
        if (signatureBase64.isNullOrBlank()) {
            return if (allowUnsigned) {
                SignaturePolicyOutcome.Accepted(verified = false, message = "WARNING: no signature present; installing unsigned plugin")
            } else {
                SignaturePolicyOutcome.Rejected(unsignedMessage)
            }
        }
        if (trustedKeys.none { it.isUsable() }) {
            return if (allowUnsigned) {
                SignaturePolicyOutcome.Accepted(
                    verified = false,
                    message = "WARNING: no trusted key for this plugin; signature not verified",
                )
            } else {
                SignaturePolicyOutcome.Rejected(
                    "no trusted signing key for this plugin (add one with `kuml plugin trust add` or --trusted-key); $unsignedMessage",
                )
            }
        }
        return when (
            val r =
                PluginSignatureVerifier.verifyWithKeys(
                    jarBytes = jarBytes,
                    signatureBase64 = signatureBase64,
                    signingKeys = trustedKeys,
                )
        ) {
            is SignatureVerificationResult.Valid ->
                SignaturePolicyOutcome.Accepted(verified = true, message = "Signature verified (key: ${r.keyId ?: r.publicKeyFingerprint})")
            is SignatureVerificationResult.Invalid -> SignaturePolicyOutcome.Rejected("signature verification FAILED: ${r.reason}")
            SignatureVerificationResult.Unsigned -> SignaturePolicyOutcome.Rejected(unsignedMessage)
        }
    }
}
