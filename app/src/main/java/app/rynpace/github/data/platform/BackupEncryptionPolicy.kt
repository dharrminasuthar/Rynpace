package app.rynpace.github.data.platform

import android.util.Base64
import org.json.JSONObject

/**
 * Versioned backup encryption policy & format registry (Gemini report follow-up #3).
 *
 * Centralizes algorithm choices, KDF parameter bounds, envelope validation, and legacy
 * format migration messaging so backup cryptography can evolve safely without breaking
 * existing user archives or silently downgrading to plaintext.
 */
object BackupEncryptionPolicy {

    const val ENCRYPTED_BACKUP_TYPE = "CoreMetricEncryptedBackup"
    const val CURRENT_ENVELOPE_VERSION = 3
    const val LEGACY_V1_ENVELOPE_VERSION = 1
    const val LEGACY_V2_ENVELOPE_VERSION = 2
    const val ACTIVE_POLICY_ID = "coremetric-enc-2026.1"

    const val KDF_PBKDF2_SHA256 = "PBKDF2WithHmacSHA256"
    const val CIPHER_AES_256_GCM = "AES-256-GCM"
    const val JCA_AES_GCM_TRANSFORM = "AES/GCM/NoPadding"

    const val MIN_PASSWORD_LENGTH = 6
    const val AES_KEY_BITS = 256
    const val GCM_TAG_BITS = 128
    const val GCM_TAG_BYTES = GCM_TAG_BITS / 8

    /** Bounded parameter limits enforced before allocating or executing PBKDF2 / AES-GCM. */
    const val MIN_ALLOWED_ITERATIONS = 10_000
    const val MAX_ALLOWED_ITERATIONS = 600_000
    const val MIN_SALT_BYTES_LEGACY = 8
    const val MIN_SALT_BYTES_CURRENT = 16
    const val MAX_SALT_BYTES = 64
    const val REQUIRED_GCM_IV_BYTES = 12
    const val MAX_ENCRYPTED_PAYLOAD_BYTES = 64 * 1024 * 1024 // 64 MiB defensive bound

    /**
     * Descriptor for a supported encrypted backup envelope format version.
     */
    data class EncryptionFormatSpec(
        val envelopeVersion: Int,
        val policyId: String,
        val kdfAlgorithm: String,
        val cipherAlgorithm: String,
        val defaultIterations: Int,
        val minIterations: Int,
        val maxIterations: Int,
        val minSaltBytes: Int,
        val defaultSaltBytes: Int,
        val requiredIvBytes: Int,
        val gcmTagBits: Int,
        val bindsHeaderAad: Boolean,
        val isLegacy: Boolean
    )

    val CURRENT_WRITE_SPEC = EncryptionFormatSpec(
        envelopeVersion = CURRENT_ENVELOPE_VERSION,
        policyId = ACTIVE_POLICY_ID,
        kdfAlgorithm = KDF_PBKDF2_SHA256,
        cipherAlgorithm = CIPHER_AES_256_GCM,
        defaultIterations = 210_000,
        minIterations = 100_000,
        maxIterations = MAX_ALLOWED_ITERATIONS,
        minSaltBytes = MIN_SALT_BYTES_CURRENT,
        defaultSaltBytes = 16,
        requiredIvBytes = REQUIRED_GCM_IV_BYTES,
        gcmTagBits = GCM_TAG_BITS,
        bindsHeaderAad = true,
        isLegacy = false
    )

    private val LEGACY_V2_SPEC = EncryptionFormatSpec(
        envelopeVersion = LEGACY_V2_ENVELOPE_VERSION,
        policyId = "coremetric-enc-legacy-v2",
        kdfAlgorithm = KDF_PBKDF2_SHA256,
        cipherAlgorithm = CIPHER_AES_256_GCM,
        defaultIterations = 120_000,
        minIterations = MIN_ALLOWED_ITERATIONS,
        maxIterations = MAX_ALLOWED_ITERATIONS,
        minSaltBytes = MIN_SALT_BYTES_LEGACY,
        defaultSaltBytes = 16,
        requiredIvBytes = REQUIRED_GCM_IV_BYTES,
        gcmTagBits = GCM_TAG_BITS,
        bindsHeaderAad = false,
        isLegacy = true
    )

    private val LEGACY_V1_SPEC = LEGACY_V2_SPEC.copy(
        envelopeVersion = LEGACY_V1_ENVELOPE_VERSION,
        policyId = "coremetric-enc-legacy-v1"
    )

    /** Explicit allowlist of readable encrypted backup format versions. */
    val SUPPORTED_READ_SPECS: Map<Int, EncryptionFormatSpec> = mapOf(
        LEGACY_V1_ENVELOPE_VERSION to LEGACY_V1_SPEC,
        LEGACY_V2_ENVELOPE_VERSION to LEGACY_V2_SPEC,
        CURRENT_ENVELOPE_VERSION to CURRENT_WRITE_SPEC
    )

    data class ValidatedEncryptedEnvelope(
        val spec: EncryptionFormatSpec,
        val envelopeVersion: Int,
        val policyId: String,
        val kdfAlgorithm: String,
        val cipherAlgorithm: String,
        val iterations: Int,
        val salt: ByteArray,
        val iv: ByteArray,
        val ciphertext: ByteArray,
        val aadBytes: ByteArray?
    ) {
        val isLegacyFormat: Boolean get() = spec.isLegacy
        val migrationNotice: String?
            get() = if (spec.isLegacy) {
                "Loaded legacy encrypted backup format (v$envelopeVersion). After restoring, save a new encrypted backup to upgrade to the latest format (v$CURRENT_ENVELOPE_VERSION)."
            } else {
                null
            }
    }

    sealed class EnvelopeValidationResult {
        data class Valid(val envelope: ValidatedEncryptedEnvelope) : EnvelopeValidationResult()
        data class UnsupportedFormat(val version: Int, val reason: String) : EnvelopeValidationResult()
        data class Malformed(val reason: String) : EnvelopeValidationResult()
    }

    /**
     * Builds canonical Associated Authenticated Data (AAD) binding envelope metadata to the
     * AES-GCM tag for v3+ encrypted backups so header fields cannot be altered undetected.
     */
    fun buildHeaderAad(
        envelopeVersion: Int,
        policyId: String,
        kdfAlgorithm: String,
        cipherAlgorithm: String,
        iterations: Int
    ): ByteArray =
        "CoreMetric|$ENCRYPTED_BACKUP_TYPE|v$envelopeVersion|$policyId|$kdfAlgorithm|$cipherAlgorithm|$iterations"
            .toByteArray(Charsets.UTF_8)

    /**
     * Validates an encrypted backup JSON envelope against the versioned format registry and
     * bounded parameter limits BEFORE deriving keys, decrypting, or touching the database.
     */
    fun validateEnvelope(envelope: JSONObject): EnvelopeValidationResult {
        if (envelope.optString("type") != ENCRYPTED_BACKUP_TYPE) {
            return EnvelopeValidationResult.Malformed("File is not an encrypted Rynpace backup.")
        }

        // optInt truncates fractions and coerces strings. Envelope fields are JSON integers.
        val version = envelope.opt("version") as? Int
            ?: return EnvelopeValidationResult.Malformed("Expected an integer backup version.")
        if (version <= 0) {
            return EnvelopeValidationResult.Malformed("Encrypted backup is missing a valid format version.")
        }
        val spec = SUPPORTED_READ_SPECS[version]
            ?: return EnvelopeValidationResult.UnsupportedFormat(
                version = version,
                reason = if (version > CURRENT_ENVELOPE_VERSION) {
                    "This encrypted backup uses a newer format (v$version) than this version of Rynpace supports. Update the app to restore it."
                } else {
                    "Unsupported encrypted backup format version (v$version)."
                }
            )

        val kdf = envelope.opt("kdf") as? String ?: ""
        if (kdf != spec.kdfAlgorithm) {
            return EnvelopeValidationResult.UnsupportedFormat(
                version = version,
                reason = "Unsupported key derivation algorithm (${kdf.ifBlank { "missing" }})."
            )
        }

        val cipher = envelope.opt("cipher") as? String ?: ""
        if (cipher != spec.cipherAlgorithm) {
            return EnvelopeValidationResult.UnsupportedFormat(
                version = version,
                reason = "Unsupported encryption cipher (${cipher.ifBlank { "missing" }})."
            )
        }

        val iterations = envelope.opt("iterations") as? Int
            ?: return EnvelopeValidationResult.Malformed("Expected an integer iteration count.")
        if (iterations !in spec.minIterations..spec.maxIterations) {
            return EnvelopeValidationResult.UnsupportedFormat(
                version = version,
                reason = "Backup key-derivation iterations ($iterations) are outside the supported safety range (${spec.minIterations}..${spec.maxIterations})."
            )
        }

        val policyId = spec.policyId
        // Only v1 and v2 were written without a policy identifier.
        if ((spec.bindsHeaderAad || envelope.has("policyId")) && envelope.opt("policyId") != policyId) {
            return EnvelopeValidationResult.UnsupportedFormat(version, "Missing or unsupported backup policy.")
        }
        val saltB64 = envelope.optString("saltB64", "")
        val ivB64 = envelope.optString("ivB64", "")
        val ciphertextB64 = envelope.optString("ciphertextB64", "")
        if (saltB64.isBlank() || ivB64.isBlank() || ciphertextB64.isBlank()) {
            return EnvelopeValidationResult.Malformed("Encrypted backup header is missing required cryptographic fields.")
        }

        val salt = runCatching { Base64.decode(saltB64, Base64.NO_WRAP) }.getOrNull()
            ?: return EnvelopeValidationResult.Malformed("Encrypted backup salt is corrupted.")
        val iv = runCatching { Base64.decode(ivB64, Base64.NO_WRAP) }.getOrNull()
            ?: return EnvelopeValidationResult.Malformed("Encrypted backup IV is corrupted.")
        val ciphertext = runCatching { Base64.decode(ciphertextB64, Base64.NO_WRAP) }.getOrNull()
            ?: return EnvelopeValidationResult.Malformed("Encrypted backup payload is corrupted.")

        if (salt.size !in spec.minSaltBytes..MAX_SALT_BYTES) {
            return EnvelopeValidationResult.Malformed("Encrypted backup salt length (${salt.size} bytes) is invalid.")
        }
        if (iv.size != spec.requiredIvBytes) {
            return EnvelopeValidationResult.Malformed("Encrypted backup IV length (${iv.size} bytes) is invalid.")
        }
        if (ciphertext.size < GCM_TAG_BYTES || ciphertext.size > MAX_ENCRYPTED_PAYLOAD_BYTES) {
            return EnvelopeValidationResult.Malformed("Encrypted backup payload size is invalid.")
        }

        val aad = if (spec.bindsHeaderAad) {
            buildHeaderAad(
                envelopeVersion = version,
                policyId = policyId,
                kdfAlgorithm = kdf,
                cipherAlgorithm = cipher,
                iterations = iterations
            )
        } else {
            null
        }

        return EnvelopeValidationResult.Valid(
            ValidatedEncryptedEnvelope(
                spec = spec,
                envelopeVersion = version,
                policyId = policyId,
                kdfAlgorithm = kdf,
                cipherAlgorithm = cipher,
                iterations = iterations,
                salt = salt,
                iv = iv,
                ciphertext = ciphertext,
                aadBytes = aad
            )
        )
    }
}
