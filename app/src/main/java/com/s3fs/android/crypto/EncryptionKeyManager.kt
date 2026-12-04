package com.s3fs.android.crypto

import com.s3fs.android.data.local.SecureCredentialStore
import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.SavedEncryptionKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
private data class StoredKeyEntry(
    val fingerprint: String,
    val label: String,
    val encodedKey: String,
    val createdAt: Long,
    val isPrimary: Boolean
)

class EncryptionKeyManager(private val store: SecureCredentialStore) {

    companion object {
        private const val KEY_ENABLED = "enc_enabled"
        private const val KEY_ALGO = "enc_algo"
        private const val KEY_RING_JSON = "enc_keyring_v1"
        private const val PREFIX_V1 = "S3FS-KEY-V1-"
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val _encryptionEnabled = MutableStateFlow(store.getBoolean(KEY_ENABLED, false))
    val encryptionEnabled: StateFlow<Boolean> = _encryptionEnabled.asStateFlow()

    private val _selectedAlgorithm = MutableStateFlow(
        EncryptionAlgorithm.fromName(store.getString(KEY_ALGO, EncryptionAlgorithm.AES_256_GCM.name))
    )
    val selectedAlgorithm: StateFlow<EncryptionAlgorithm> = _selectedAlgorithm.asStateFlow()

    private val _savedKeys = MutableStateFlow<List<SavedEncryptionKey>>(loadKeys())
    val savedKeys: StateFlow<List<SavedEncryptionKey>> = _savedKeys.asStateFlow()

    val primaryKey: SavedEncryptionKey?
        get() = _savedKeys.value.firstOrNull { it.isPrimary } ?: _savedKeys.value.firstOrNull()

    fun setEncryptionEnabled(enabled: Boolean): SavedEncryptionKey? {
        if (enabled && _savedKeys.value.isEmpty()) {
            generateNewKey("Primary Key")
        }
        store.putBoolean(KEY_ENABLED, enabled)
        _encryptionEnabled.value = enabled
        return primaryKey
    }

    fun setAlgorithm(algorithm: EncryptionAlgorithm) {
        store.putString(KEY_ALGO, algorithm.name)
        _selectedAlgorithm.value = algorithm
    }

    fun generateNewKey(label: String = "Key ${(_savedKeys.value.size + 1)}"): SavedEncryptionKey {
        val raw = S3fsCryptoEngine.generateKeyBytes()
        val encoded = encodeFormattedKey(raw)
        val fp = S3fsCryptoEngine.keyFingerprintHex(raw)
        val entry = SavedEncryptionKey(
            fingerprint = fp,
            label = label.trim().ifEmpty { "Key $fp" },
            encodedKey = encoded,
            createdAt = System.currentTimeMillis(),
            isPrimary = true
        )
        val updated = _savedKeys.value
            .filterNot { it.fingerprint == fp }
            .map { it.copy(isPrimary = false) } + entry
        persistKeys(updated)
        return entry
    }

    fun importKey(
        input: String,
        label: String = "Restored Key",
        setAsPrimary: Boolean = true
    ): Result<SavedEncryptionKey> = runCatching {
        val raw = parseKeyBytes(input)
        val fp = S3fsCryptoEngine.keyFingerprintHex(raw)
        val formatted = encodeFormattedKey(raw)
        val existing = _savedKeys.value
        val updated = existing
            .filterNot { it.fingerprint == fp }
            .map { if (setAsPrimary) it.copy(isPrimary = false) else it } +
            SavedEncryptionKey(
                fingerprint = fp,
                label = label.trim().ifEmpty { "Restored $fp" },
                encodedKey = formatted,
                createdAt = System.currentTimeMillis(),
                isPrimary = setAsPrimary || existing.isEmpty()
            )
        persistKeys(updated)
        updated.first { it.fingerprint == fp }
    }

    fun setPrimaryKey(fingerprint: String) {
        val updated = _savedKeys.value.map { it.copy(isPrimary = it.fingerprint == fingerprint) }
        persistKeys(updated)
    }

    fun renameKey(fingerprint: String, newLabel: String) {
        val clean = newLabel.trim()
        if (clean.isEmpty()) return
        val updated = _savedKeys.value.map {
            if (it.fingerprint == fingerprint) it.copy(label = clean) else it
        }
        persistKeys(updated)
    }

    fun deleteKey(fingerprint: String) {
        val remaining = _savedKeys.value.filterNot { it.fingerprint == fingerprint }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isPrimary }) {
            remaining.mapIndexed { idx, key -> key.copy(isPrimary = idx == 0) }
        } else {
            remaining
        }
        persistKeys(normalized)
        if (normalized.isEmpty() && _encryptionEnabled.value) {
            setEncryptionEnabled(false)
        }
    }

    fun getPrimaryKeyBytes(): ByteArray? {
        val key = primaryKey ?: return null
        return runCatching { parseKeyBytes(key.encodedKey) }.getOrNull()
    }

    fun findKeyBytesByFingerprint(fingerprint: String?): ByteArray? {
        if (fingerprint.isNullOrBlank()) return getPrimaryKeyBytes()
        val match = _savedKeys.value.firstOrNull {
            it.fingerprint.equals(fingerprint, ignoreCase = true)
        } ?: return null
        return runCatching { parseKeyBytes(match.encodedKey) }.getOrNull()
    }

    private fun encodeFormattedKey(raw: ByteArray): String {
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        return "$PREFIX_V1$b64"
    }

    fun parseKeyBytes(input: String): ByteArray {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "Key cannot be empty" }

        if (trimmed.startsWith(PREFIX_V1, ignoreCase = true)) {
            val payload = trimmed.substring(PREFIX_V1.length)
            val decoded = Base64.getUrlDecoder().decode(payload)
            require(decoded.size == 32) { "Key must decode to 32 bytes (256 bits), got ${decoded.size}" }
            return decoded
        }

        // Support raw 64-char hex
        if (trimmed.length == 64 && trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return S3fsCryptoEngine.hexToBytes(trimmed)
        }

        // Support standard or URL-safe Base64
        val decoded = try {
            Base64.getDecoder().decode(trimmed)
        } catch (_: IllegalArgumentException) {
            Base64.getUrlDecoder().decode(trimmed)
        }
        require(decoded.size == 32) { "Key must be 256 bits (32 bytes), got ${decoded.size} bytes" }
        return decoded
    }

    private fun loadKeys(): List<SavedEncryptionKey> {
        val raw = store.getString(KEY_RING_JSON, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredKeyEntry>>(raw).map {
                SavedEncryptionKey(
                    fingerprint = it.fingerprint,
                    label = it.label,
                    encodedKey = it.encodedKey,
                    createdAt = it.createdAt,
                    isPrimary = it.isPrimary
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistKeys(keys: List<SavedEncryptionKey>) {
        val sorted = keys.sortedByDescending { it.isPrimary }
        val entries = sorted.map {
            StoredKeyEntry(
                fingerprint = it.fingerprint,
                label = it.label,
                encodedKey = it.encodedKey,
                createdAt = it.createdAt,
                isPrimary = it.isPrimary
            )
        }
        store.putString(KEY_RING_JSON, json.encodeToString(entries))
        _savedKeys.value = sorted
    }
}
