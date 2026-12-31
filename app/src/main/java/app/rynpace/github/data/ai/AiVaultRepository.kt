package app.rynpace.github.data.ai

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.rynpace.github.BuildConfig
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val Context.aiVaultDataStore by preferencesDataStore(
    name = "coremetric_ai_vault",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class VaultStorageErrorReason {
    STORAGE_UNAVAILABLE,
    KEY_INVALIDATED,
    CORRUPTED_DATA
}

class VaultStorageException(
    val reason: VaultStorageErrorReason,
    override val message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

data class VaultStorageStatus(
    val isHealthy: Boolean = true,
    val isProtectedStorage: Boolean = true,
    val errorReason: VaultStorageErrorReason? = null,
    val userMessage: String? = null
)

/**
 * Abstraction over on-device secret encryption so production ALWAYS uses Android Keystore
 * while unit tests can deterministically exercise healthy, unavailable, and invalidated states (#166).
 */
interface SecretStorageCipher {
    val isProtected: Boolean
    fun encrypt(plainText: String): Result<String>
    fun decrypt(cipherText: String): Result<String>
    fun resetProtectedKey(): Result<Unit>
}

/**
 * Production Android Keystore AES-256-GCM cipher (#166).
 * Never falls back to plaintext or Base64 encoding when Keystore is unavailable or invalidated.
 */
class AndroidKeystoreSecretCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : SecretStorageCipher {

    override val isProtected: Boolean = true

    override fun encrypt(plainText: String): Result<String> {
        if (plainText.isEmpty()) return Result.success("")
        return try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            Result.success("$PREFIX_AES_GCM$ivB64:$dataB64")
        } catch (e: Exception) {
            Result.failure(classifyKeystoreFailure(e, isDecrypt = false))
        }
    }

    override fun decrypt(cipherText: String): Result<String> {
        if (cipherText.isEmpty()) return Result.success("")
        if (cipherText.startsWith(LEGACY_INSECURE_PREFIX)) {
            return Result.failure(
                VaultStorageException(
                    reason = VaultStorageErrorReason.CORRUPTED_DATA,
                    message = "Unprotected legacy vault data is rejected in protected storage mode. Reset AI Vault credentials to save your keys securely."
                )
            )
        }
        if (!cipherText.startsWith(PREFIX_AES_GCM)) {
            return Result.failure(
                VaultStorageException(
                    reason = VaultStorageErrorReason.CORRUPTED_DATA,
                    message = "Saved AI Vault credentials could not be read safely. Reset AI Vault credentials and re-enter your API keys."
                )
            )
        }
        return try {
            val payload = cipherText.removePrefix(PREFIX_AES_GCM)
            val parts = payload.split(":", limit = 2)
            if (parts.size != 2) {
                return Result.failure(
                    VaultStorageException(
                        reason = VaultStorageErrorReason.CORRUPTED_DATA,
                        message = "Saved AI Vault credentials are malformed. Reset AI Vault credentials to re-enter your API keys."
                    )
                )
            }
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            Result.success(String(cipher.doFinal(encrypted), Charsets.UTF_8))
        } catch (e: Exception) {
            Result.failure(classifyKeystoreFailure(e, isDecrypt = true))
        }
    }

    override fun resetProtectedKey(): Result<Unit> {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) {
                ks.deleteEntry(keyAlias)
            }
            generateKey()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(
                VaultStorageException(
                    reason = VaultStorageErrorReason.STORAGE_UNAVAILABLE,
                    message = "Secure device storage is currently unavailable. Unlock your device and try resetting the AI Vault again.",
                    cause = e
                )
            )
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        return generateKey()
    }

    private fun buildKeySpec(requireUnlockedDevice: Boolean): KeyGenParameterSpec =
        KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply {
                if (requireUnlockedDevice) {
                    setUnlockedDeviceRequired(true)
                }
            }
            .build()

    private fun generateKey(): SecretKey {
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return try {
            keyGen.init(buildKeySpec(requireUnlockedDevice = true))
            keyGen.generateKey()
        } catch (_: Exception) {
            // On Android 14+ (API 34+) devices without a screen lock PIN/pattern configured,
            // Keystore2 throws ProviderException/KeyStoreException ("User ECDH key missing")
            // when setUnlockedDeviceRequired(true) is requested. Retry without that flag so
            // hardware-backed Keystore AES-256-GCM encryption remains active.
            keyGen.init(buildKeySpec(requireUnlockedDevice = false))
            keyGen.generateKey()
        }
    }

    private fun classifyKeystoreFailure(e: Exception, isDecrypt: Boolean): VaultStorageException {
        if (e is VaultStorageException) return e
        val isInvalidated = e is KeyPermanentlyInvalidatedException ||
            e is AEADBadTagException ||
            e is UnrecoverableKeyException ||
            e is InvalidKeyException ||
            e.cause is KeyPermanentlyInvalidatedException ||
            e.cause is AEADBadTagException
        return if (isInvalidated) {
            VaultStorageException(
                reason = VaultStorageErrorReason.KEY_INVALIDATED,
                message = "Device encryption key changed or was invalidated. Reset AI Vault credentials to re-enter your API keys safely.",
                cause = e
            )
        } else {
            val action = if (isDecrypt) "unlock" else "save"
            VaultStorageException(
                reason = VaultStorageErrorReason.STORAGE_UNAVAILABLE,
                message = "Protected device storage is temporarily unavailable so Rynpace could not $action your AI settings. Unlock your device and try again.",
                cause = e
            )
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "coremetric_ai_vault_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFIX_AES_GCM = "aes_gcm:"
        const val LEGACY_INSECURE_PREFIX = "b64_test:"
    }
}

/**
 * Ephemeral JVM-only AES-256-GCM cipher used strictly inside Robolectric debug tests where
 * AndroidKeyStore is not registered in the host JCA provider. Never selected in release builds
 * or on real Android devices (#166).
 */
internal class RobolectricTestSecretCipher : SecretStorageCipher {
    override val isProtected: Boolean = false

    private var secretKey: SecretKey = generateEphemeralKey()
    private val rng = SecureRandom()

    override fun encrypt(plainText: String): Result<String> {
        if (plainText.isEmpty()) return Result.success("")
        return runCatching {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$PREFIX_TEST_GCM$ivB64:$dataB64"
        }
    }

    override fun decrypt(cipherText: String): Result<String> {
        if (cipherText.isEmpty()) return Result.success("")
        if (!cipherText.startsWith(PREFIX_TEST_GCM)) {
            return Result.failure(
                VaultStorageException(
                    reason = VaultStorageErrorReason.KEY_INVALIDATED,
                    message = "Test vault cipher key mismatch. Reset AI Vault credentials."
                )
            )
        }
        return runCatching {
            val parts = cipherText.removePrefix(PREFIX_TEST_GCM).split(":", limit = 2)
            require(parts.size == 2) { "Malformed test vault payload" }
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.recoverCatching { e ->
            throw VaultStorageException(
                reason = VaultStorageErrorReason.KEY_INVALIDATED,
                message = "Saved AI Vault credentials could not be decrypted. Reset AI Vault credentials.",
                cause = e
            )
        }
    }

    override fun resetProtectedKey(): Result<Unit> {
        secretKey = generateEphemeralKey()
        return Result.success(Unit)
    }

    private fun generateEphemeralKey(): SecretKey {
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return SecretKeySpec(raw, "AES")
    }

    companion object {
        private const val PREFIX_TEST_GCM = "test_aes_gcm:"
    }
}

/**
 * Isolated encrypted DataStore for BYOK AI API keys, External MCP Server auth tokens,
 * and Local/Dynamic-Domain MCP/REST Bridge bearer credentials.
 *
 * Intentionally separated from UserPreferencesRepository and BackupRestoreManager so
 * sensitive API keys and bridge bearer tokens are NEVER exported in JSON backups (#166, #169).
 */
class AiVaultRepository(
    private val context: Context,
    secretCipher: SecretStorageCipher? = null,
    requireProtectedStorage: Boolean = !BuildConfig.DEBUG
) {

    val cipher: SecretStorageCipher = secretCipher ?: selectDefaultCipher(
        requireProtectedStorage = requireProtectedStorage,
        isDebugBuild = BuildConfig.DEBUG,
        isRobolectric = isRobolectricRuntime()
    )

    private object Keys {
        val PROFILES_ENC = stringPreferencesKey("ai_profiles_enc")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("ai_active_profile_id")
        val MCP_SERVERS_ENC = stringPreferencesKey("external_mcp_servers_enc")
        val BRIDGE_CONFIG_ENC = stringPreferencesKey("local_bridge_config_enc")
        val PREFERRED_SUBSCRIBED_APP = stringPreferencesKey("preferred_subscribed_ai_app")
        val CHAT_HISTORY_ENC = stringPreferencesKey("ai_chat_history_enc")
        val CONTEXT_OPTIONS_JSON = stringPreferencesKey("ai_context_options_json")
    }

    private val _storageStatus = MutableStateFlow(
        VaultStorageStatus(isHealthy = true, isProtectedStorage = cipher.isProtected)
    )
    val storageStatus: StateFlow<VaultStorageStatus> = _storageStatus.asStateFlow()

    val vaultFlow: Flow<AiVaultState> = context.aiVaultDataStore.data
        .catch { err ->
            if (err is IOException) {
                _storageStatus.value = VaultStorageStatus(
                    isHealthy = false,
                    isProtectedStorage = cipher.isProtected,
                    errorReason = VaultStorageErrorReason.CORRUPTED_DATA,
                    userMessage = "Protected AI vault storage could not be read and was reset safely."
                )
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
        var readError: VaultStorageException? = null

        val profiles = prefs[Keys.PROFILES_ENC]?.takeIf { it.isNotBlank() }?.let { enc ->
            cipher.decrypt(enc).fold(
                onSuccess = { decodeProfiles(it) },
                onFailure = { err ->
                    readError = asVaultException(err)
                    emptyList()
                }
            )
        } ?: emptyList()

        val servers = prefs[Keys.MCP_SERVERS_ENC]?.takeIf { it.isNotBlank() }?.let { enc ->
            cipher.decrypt(enc).fold(
                onSuccess = { decodeMcpServers(it) },
                onFailure = { err ->
                    if (readError == null) readError = asVaultException(err)
                    emptyList()
                }
            )
        } ?: emptyList()

        val bridge = prefs[Keys.BRIDGE_CONFIG_ENC]?.takeIf { it.isNotBlank() }?.let { enc ->
            cipher.decrypt(enc).fold(
                onSuccess = { decodeBridgeConfig(it) },
                onFailure = { err ->
                    if (readError == null) readError = asVaultException(err)
                    LocalBridgeConfig()
                }
            )
        } ?: LocalBridgeConfig()

        val activeId = prefs[Keys.ACTIVE_PROFILE_ID]?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id
        val preferredSubApp = prefs[Keys.PREFERRED_SUBSCRIBED_APP]
            ?.let { raw -> runCatching { SubscribedAiApp.valueOf(raw) }.getOrNull() }
            ?: SubscribedAiApp.CHATGPT

        val err = readError
        if (err != null) {
            _storageStatus.value = VaultStorageStatus(
                isHealthy = false,
                isProtectedStorage = cipher.isProtected,
                errorReason = err.reason,
                userMessage = err.message
            )
        } else if (!_storageStatus.value.isHealthy &&
            _storageStatus.value.errorReason != VaultStorageErrorReason.STORAGE_UNAVAILABLE
        ) {
            _storageStatus.value = VaultStorageStatus(
                isHealthy = true,
                isProtectedStorage = cipher.isProtected
            )
        }

        AiVaultState(
            profiles = profiles,
            activeProfileId = activeId,
            externalMcpServers = servers,
            bridgeConfig = bridge,
            preferredSubscribedApp = preferredSubApp
        )
    }

    suspend fun setPreferredSubscribedApp(app: SubscribedAiApp) {
        context.aiVaultDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_SUBSCRIBED_APP] = app.name
        }
    }

    suspend fun getVaultOnce(): AiVaultState = vaultFlow.first()

    suspend fun loadChatHistory(): List<AiChatMessage> {
        val prefs = context.aiVaultDataStore.data.catch { emit(emptyPreferences()) }.first()
        val enc = prefs[Keys.CHAT_HISTORY_ENC]?.takeIf { it.isNotBlank() } ?: return emptyList()
        return cipher.decrypt(enc).fold(
            onSuccess = { decodeChatHistory(it) },
            onFailure = { emptyList() }
        )
    }

    suspend fun saveChatHistory(messages: List<AiChatMessage>) {
        val trimmed = messages.takeLast(MAX_PERSISTED_CHAT_MESSAGES)
        val encrypted = runCatching { encryptOrThrow(encodeChatHistory(trimmed)) }.getOrNull() ?: return
        context.aiVaultDataStore.edit { prefs ->
            prefs[Keys.CHAT_HISTORY_ENC] = encrypted
        }
    }

    suspend fun clearChatHistory() {
        context.aiVaultDataStore.edit { prefs ->
            prefs.remove(Keys.CHAT_HISTORY_ENC)
        }
    }

    suspend fun loadContextOptions(): AiContextOptions? {
        val prefs = context.aiVaultDataStore.data.catch { emit(emptyPreferences()) }.first()
        val raw = prefs[Keys.CONTEXT_OPTIONS_JSON]?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val o = JSONObject(raw)
            AiContextOptions(
                includeTodaySummary = o.optBoolean("includeTodaySummary", false),
                includeRecentWorkouts = o.optBoolean("includeRecentWorkouts", false),
                includeMuscleRecovery = o.optBoolean("includeMuscleRecovery", false),
                includeBiometrics = o.optBoolean("includeBiometrics", false),
                includeExternalMcpTools = o.optBoolean("includeExternalMcpTools", false),
                includeHistory = o.optBoolean("includeHistory", false),
                includeDietaryAlerts = o.optBoolean("includeDietaryAlerts", false),
                includeFavoriteFoods = o.optBoolean("includeFavoriteFoods", false)
            )
        }.getOrNull()
    }

    suspend fun saveContextOptions(options: AiContextOptions) {
        val encoded = JSONObject()
            .put("includeTodaySummary", options.includeTodaySummary)
            .put("includeRecentWorkouts", options.includeRecentWorkouts)
            .put("includeMuscleRecovery", options.includeMuscleRecovery)
            .put("includeBiometrics", options.includeBiometrics)
            .put("includeExternalMcpTools", options.includeExternalMcpTools)
            .put("includeHistory", options.includeHistory)
            .put("includeDietaryAlerts", options.includeDietaryAlerts)
            .put("includeFavoriteFoods", options.includeFavoriteFoods)
            .toString()
        context.aiVaultDataStore.edit { prefs ->
            prefs[Keys.CONTEXT_OPTIONS_JSON] = encoded
        }
    }

    /**
     * Generates an initial cryptographically random Bearer token on first launch while
     * preserving least-privilege defaults (disabled, LOOPBACK mode, strict host checking) (#169).
     */
    suspend fun ensureBridgeTokenInitialized(): LocalBridgeConfig {
        var resolved = LocalBridgeConfig()
        context.aiVaultDataStore.edit { prefs ->
            val current = prefs[Keys.BRIDGE_CONFIG_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeBridgeConfig(it) } }
                ?: LocalBridgeConfig()
            if (current.bearerToken.isNotBlank()) {
                resolved = current
            } else {
                val next = current.copy(bearerToken = generateBearerToken()).deviceSafe()
                prefs[Keys.BRIDGE_CONFIG_ENC] = encryptOrThrow(encodeBridgeConfig(next))
                resolved = next
            }
        }
        return resolved
    }

    @Throws(VaultStorageException::class)
    suspend fun saveProviderProfile(profile: AiProviderProfile, makeActive: Boolean = true): AiProviderProfile {
        val cleanProfile = profile.copy(
            id = profile.id.ifBlank { UUID.randomUUID().toString() },
            name = profile.name.trim().ifBlank { profile.providerType.displayName },
            baseUrl = profile.baseUrl.trim().trimEnd('/'),
            modelId = profile.modelId.trim().ifBlank { profile.providerType.defaultModel },
            apiKey = profile.apiKey.trim()
        )
        context.aiVaultDataStore.edit { prefs ->
            val existing = prefs[Keys.PROFILES_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeProfiles(it) } }
                ?: emptyList()
            val updated = existing.filterNot { it.id == cleanProfile.id } + cleanProfile
            prefs[Keys.PROFILES_ENC] = encryptOrThrow(encodeProfiles(updated))
            if (makeActive || prefs[Keys.ACTIVE_PROFILE_ID].isNullOrBlank()) {
                prefs[Keys.ACTIVE_PROFILE_ID] = cleanProfile.id
            }
        }
        markStorageHealthy()
        return cleanProfile
    }

    @Throws(VaultStorageException::class)
    suspend fun deleteProviderProfile(profileId: String) {
        context.aiVaultDataStore.edit { prefs ->
            val existing = prefs[Keys.PROFILES_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeProfiles(it) } }
                ?: emptyList()
            val updated = existing.filterNot { it.id == profileId }
            prefs[Keys.PROFILES_ENC] = encryptOrThrow(encodeProfiles(updated))
            if (prefs[Keys.ACTIVE_PROFILE_ID] == profileId) {
                val nextId = updated.firstOrNull()?.id
                if (nextId != null) prefs[Keys.ACTIVE_PROFILE_ID] = nextId else prefs.remove(Keys.ACTIVE_PROFILE_ID)
            }
        }
        markStorageHealthy()
    }

    suspend fun setActiveProfile(profileId: String) {
        context.aiVaultDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_PROFILE_ID] = profileId
        }
    }

    @Throws(VaultStorageException::class)
    suspend fun saveExternalMcpServer(server: ExternalMcpServerConfig): ExternalMcpServerConfig {
        val clean = server.copy(
            id = server.id.ifBlank { UUID.randomUUID().toString() },
            name = server.name.trim().ifBlank { "MCP Server" },
            endpointUrl = server.endpointUrl.trim().trimEnd('/'),
            authToken = server.authToken.trim()
        )
        context.aiVaultDataStore.edit { prefs ->
            val existing = prefs[Keys.MCP_SERVERS_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeMcpServers(it) } }
                ?: emptyList()
            val updated = existing.filterNot { it.id == clean.id } + clean
            prefs[Keys.MCP_SERVERS_ENC] = encryptOrThrow(encodeMcpServers(updated))
        }
        markStorageHealthy()
        return clean
    }

    @Throws(VaultStorageException::class)
    suspend fun deleteExternalMcpServer(serverId: String) {
        context.aiVaultDataStore.edit { prefs ->
            val existing = prefs[Keys.MCP_SERVERS_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeMcpServers(it) } }
                ?: emptyList()
            val updated = existing.filterNot { it.id == serverId }
            prefs[Keys.MCP_SERVERS_ENC] = encryptOrThrow(encodeMcpServers(updated))
        }
        markStorageHealthy()
    }

    @Throws(VaultStorageException::class)
    suspend fun saveBridgeConfig(config: LocalBridgeConfig) {
        val normalized = config.copy(
            port = config.port.coerceIn(1024, 65535),
            bearerToken = config.bearerToken.ifBlank { generateBearerToken() },
            usernameHandle = DomainHandleValidator.sanitizeHandle(config.usernameHandle),
            baseDomain = config.normalizedBaseDomain,
            relayGatewayUrl = config.relayGatewayUrl.trim(),
            relayRegistrationSecret = config.relayRegistrationSecret.trim()
        )
        val encrypted = encryptOrThrow(encodeBridgeConfig(normalized.deviceSafe()))
        context.aiVaultDataStore.edit { prefs ->
            prefs[Keys.BRIDGE_CONFIG_ENC] = encrypted
        }
        markStorageHealthy()
    }

    @Throws(VaultStorageException::class)
    suspend fun rotateBridgeBearerToken(): String {
        val newToken = generateBearerToken()
        context.aiVaultDataStore.edit { prefs ->
            val current = prefs[Keys.BRIDGE_CONFIG_ENC]?.takeIf { it.isNotBlank() }
                ?.let { enc -> cipher.decrypt(enc).getOrNull()?.let { decodeBridgeConfig(it) } }
                ?: LocalBridgeConfig()
            val next = current.copy(bearerToken = newToken).deviceSafe()
            prefs[Keys.BRIDGE_CONFIG_ENC] = encryptOrThrow(encodeBridgeConfig(next))
        }
        markStorageHealthy()
        return newToken
    }

    /**
     * Explicit recovery path when protected storage key is invalidated or vault ciphertext is corrupted (#166):
     * - Resets/recreates the Keystore key.
     * - Clears ONLY the encrypted AI Vault credentials (profiles, external MCP servers, bridge config).
     * - Leaves all unrelated Room fitness records and UserPreferences completely intact.
     */
    suspend fun resetProtectedVaultSecrets(): Result<Unit> {
        val keyReset = cipher.resetProtectedKey()
        if (keyReset.isFailure) {
            val err = asVaultException(keyReset.exceptionOrNull()!!)
            _storageStatus.value = VaultStorageStatus(
                isHealthy = false,
                isProtectedStorage = cipher.isProtected,
                errorReason = err.reason,
                userMessage = err.message
            )
            return Result.failure(err)
        }
        context.aiVaultDataStore.edit { prefs ->
            prefs.remove(Keys.PROFILES_ENC)
            prefs.remove(Keys.ACTIVE_PROFILE_ID)
            prefs.remove(Keys.MCP_SERVERS_ENC)
            prefs.remove(Keys.BRIDGE_CONFIG_ENC)
            prefs.remove(Keys.CHAT_HISTORY_ENC)
        }
        markStorageHealthy()
        return Result.success(Unit)
    }

    fun clearTransientStorageError() {
        if (_storageStatus.value.errorReason == VaultStorageErrorReason.STORAGE_UNAVAILABLE) {
            markStorageHealthy()
        }
    }

    private fun encryptOrThrow(plainJson: String): String {
        return cipher.encrypt(plainJson).getOrElse { err ->
            val vaultErr = asVaultException(err)
            _storageStatus.value = VaultStorageStatus(
                isHealthy = false,
                isProtectedStorage = cipher.isProtected,
                errorReason = vaultErr.reason,
                userMessage = vaultErr.message
            )
            throw vaultErr
        }
    }

    private fun markStorageHealthy() {
        _storageStatus.value = VaultStorageStatus(
            isHealthy = true,
            isProtectedStorage = cipher.isProtected
        )
    }

    private fun asVaultException(t: Throwable): VaultStorageException {
        return t as? VaultStorageException ?: VaultStorageException(
            reason = VaultStorageErrorReason.STORAGE_UNAVAILABLE,
            message = "Protected device storage is unavailable. Unlock your device and try again.",
            cause = t
        )
    }

    private fun generateBearerToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "cm_live_$hex"
    }

    private fun encodeProfiles(profiles: List<AiProviderProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("providerType", p.providerType.name)
                    .put("baseUrl", p.baseUrl)
                    .put("modelId", p.modelId)
                    .put("apiKey", p.apiKey)
                    .put("supportsVision", p.supportsVision)
            )
        }
        return arr.toString()
    }

    private fun decodeProfiles(raw: String): List<AiProviderProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = AiProviderType.fromName(o.optString("providerType"))
                    add(
                        AiProviderProfile(
                            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = o.optString("name").ifBlank { type.displayName },
                            providerType = type,
                            baseUrl = o.optString("baseUrl").ifBlank { type.defaultBaseUrl },
                            modelId = o.optString("modelId").ifBlank { type.defaultModel },
                            apiKey = o.optString("apiKey"),
                            supportsVision = o.optBoolean("supportsVision", type.defaultVision)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeMcpServers(servers: List<ExternalMcpServerConfig>): String {
        val arr = JSONArray()
        servers.forEach { s ->
            val toolsArr = JSONArray()
            s.cachedTools.forEach { t ->
                toolsArr.put(
                    JSONObject()
                        .put("name", t.name)
                        .put("description", t.description)
                        .put("inputSchemaJson", t.inputSchemaJson)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("endpointUrl", s.endpointUrl)
                    .put("authToken", s.authToken)
                    .put("enabled", s.enabled)
                    .put("cachedTools", toolsArr)
            )
        }
        return arr.toString()
    }

    private fun decodeMcpServers(raw: String): List<ExternalMcpServerConfig> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val name = o.optString("name").ifBlank { "MCP Server" }
                    val toolsArr = o.optJSONArray("cachedTools")
                    val tools = buildList {
                        if (toolsArr != null) {
                            for (j in 0 until toolsArr.length()) {
                                val t = toolsArr.getJSONObject(j)
                                add(
                                    McpToolDefinition(
                                        name = t.optString("name"),
                                        description = t.optString("description"),
                                        inputSchemaJson = t.optString("inputSchemaJson", "{}"),
                                        serverId = id,
                                        serverName = name
                                    )
                                )
                            }
                        }
                    }
                    add(
                        ExternalMcpServerConfig(
                            id = id,
                            name = name,
                            endpointUrl = o.optString("endpointUrl"),
                            authToken = o.optString("authToken"),
                            enabled = o.optBoolean("enabled", true),
                            cachedTools = tools
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeChatHistory(messages: List<AiChatMessage>): String {
        val arr = JSONArray()
        messages.forEach { m ->
            val propArr = JSONArray()
            m.proposalIds.forEach { propArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("role", m.role.name)
                    .put("content", m.content)
                    .put("timestampMs", m.timestampMs)
                    .put("providerLabel", m.providerLabel)
                    .put("proposalIds", propArr)
                    .put("toolCallSummary", m.toolCallSummary ?: "")
            )
        }
        return arr.toString()
    }

    private fun decodeChatHistory(raw: String): List<AiChatMessage> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val role = runCatching { AiMessageRole.valueOf(o.optString("role")) }
                        .getOrDefault(AiMessageRole.USER)
                    val propArr = o.optJSONArray("proposalIds")
                    val propIds = buildList {
                        if (propArr != null) {
                            for (j in 0 until propArr.length()) {
                                val id = propArr.optString(j)
                                if (id.isNotBlank()) add(id)
                            }
                        }
                    }
                    val content = o.optString("content")
                    if (content.isNotBlank()) {
                        add(
                            AiChatMessage(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                role = role,
                                content = content,
                                timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
                                providerLabel = o.optString("providerLabel"),
                                proposalIds = propIds,
                                toolCallSummary = o.optString("toolCallSummary").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeBridgeConfig(c: LocalBridgeConfig): String {
        return JSONObject()
            .put("enabled", c.enabled)
            .put("bindLan", c.bindLan)
            .put("port", c.port)
            .put("bearerToken", c.bearerToken)
            .put("requireApprovalForWrites", c.requireApprovalForWrites)
            .put("exposureMode", c.exposureMode.name)
            .put("usernameHandle", c.usernameHandle)
            .put("baseDomain", c.baseDomain)
            .put("relayGatewayUrl", c.relayGatewayUrl)
            .put("relayRegistrationSecret", c.relayRegistrationSecret)
            .put("enforceHostHeader", c.enforceHostHeader)
            .toString()
    }

    internal fun decodeBridgeConfig(raw: String): LocalBridgeConfig {
        return parseBridgeConfigJson(raw)
    }

    companion object {
        private const val MAX_PERSISTED_CHAT_MESSAGES = 40

        fun isRobolectricRuntime(): Boolean {
            return runCatching {
                Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            }.getOrDefault(false)
        }

        /**
         * Selects the secret storage cipher based on build/runtime environment (#166):
         * - Release builds (`!isDebugBuild`) ALWAYS require protected Android Keystore storage.
         * - Real Android devices (`!isRobolectric`) ALWAYS use protected Android Keystore storage.
         * - Only debug Robolectric JVM test harnesses without `requireProtectedStorage = true`
         *   use the ephemeral JVM AES-256-GCM test cipher.
         */
        fun selectDefaultCipher(
            requireProtectedStorage: Boolean = !BuildConfig.DEBUG,
            isDebugBuild: Boolean = BuildConfig.DEBUG,
            isRobolectric: Boolean = isRobolectricRuntime()
        ): SecretStorageCipher {
            if (!isDebugBuild || requireProtectedStorage || !isRobolectric) {
                return AndroidKeystoreSecretCipher()
            }
            return RobolectricTestSecretCipher()
        }

        /**
         * Decodes persisted bridge config with least-privilege legacy migration (#169):
         * - Retains explicit relay settings and local defaults. Legacy Wi-Fi is disabled by deviceSafe().
         * - Migrates legacy configs missing `exposureMode` to `WIFI_LAN` if `bindLan == true`,
         *   otherwise `LOOPBACK` — NEVER silently upgrading to `CLOUD_DOMAIN`.
         */
        fun parseBridgeConfigJson(raw: String): LocalBridgeConfig {
            if (raw.isBlank()) return LocalBridgeConfig()
            return runCatching {
                val o = JSONObject(raw)
                val bindLan = o.optBoolean("bindLan", false)
                val explicitMode = BridgeExposureMode.fromName(o.optString("exposureMode").takeIf { it.isNotBlank() })
                val resolvedMode = explicitMode
                    ?: if (bindLan) BridgeExposureMode.WIFI_LAN else BridgeExposureMode.LOOPBACK
                LocalBridgeConfig(
                    enabled = o.optBoolean("enabled", false),
                    bindLan = resolvedMode == BridgeExposureMode.WIFI_LAN,
                    port = o.optInt("port", 8787).coerceIn(1024, 65535),
                    bearerToken = o.optString("bearerToken"),
                    requireApprovalForWrites = o.optBoolean("requireApprovalForWrites", true),
                    exposureMode = resolvedMode,
                    usernameHandle = o.optString("usernameHandle"),
                    baseDomain = o.optString("baseDomain").ifBlank { LocalBridgeConfig.DEFAULT_BASE_DOMAIN },
                    relayGatewayUrl = o.optString("relayGatewayUrl").ifBlank { LocalBridgeConfig.DEFAULT_RELAY_GATEWAY_URL },
                    relayRegistrationSecret = o.optString("relayRegistrationSecret"),
                    enforceHostHeader = o.optBoolean("enforceHostHeader", true)
                ).deviceSafe()
            }.getOrDefault(LocalBridgeConfig())
        }
    }
}
