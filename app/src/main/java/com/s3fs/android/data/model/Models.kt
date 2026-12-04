package com.s3fs.android.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class EncryptionAlgorithm(
    val id: Byte,
    val displayName: String,
    val shortName: String,
    val description: String,
    val badgeColorHex: Long
) {
    AES_256_GCM(
        id = 1,
        displayName = "AES-256-GCM",
        shortName = "AES-GCM",
        description = "Hardware-accelerated AEAD on ARMv8. Best balance of speed and integrity.",
        badgeColorHex = 0xFF00D2B8
    ),
    CHACHA20_POLY1305(
        id = 2,
        displayName = "ChaCha20-Poly1305",
        shortName = "ChaCha20",
        description = "High-speed constant-time stream AEAD. Ideal on devices without AES hardware.",
        badgeColorHex = 0xFF6C8EFF
    ),
    AES_256_CTR_HMAC(
        id = 3,
        displayName = "AES-256-CTR + HMAC-SHA256",
        shortName = "AES-CTR+HMAC",
        description = "Classic Encrypt-then-MAC chunked cipher with SHA-256 authentication.",
        badgeColorHex = 0xFFF5A623
    );

    companion object {
        fun fromId(id: Byte): EncryptionAlgorithm =
            entries.firstOrNull { it.id == id } ?: AES_256_GCM

        fun fromName(name: String?): EncryptionAlgorithm =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) }
                ?: AES_256_GCM
    }
}

enum class ConnectionHealth {
    UNKNOWN,
    CHECKING,
    CONNECTED,
    DEGRADED,
    UNREACHABLE
}

data class S3Connection(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val useHttps: Boolean = true,
    val pathStyle: Boolean = true,
    val region: String = "us-east-1",
    val bucket: String,
    val accessKey: String,
    val secretKey: String,
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastLatencyMs: Long? = null,
    val health: ConnectionHealth = ConnectionHealth.UNKNOWN,
    val lastError: String? = null
) {
    fun baseUrl(): String {
        val scheme = if (useHttps) "https" else "http"
        val cleanHost = host.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
        val isDefaultPort = (useHttps && port == 443) || (!useHttps && port == 80)
        return if (isDefaultPort || port <= 0) {
            "$scheme://$cleanHost"
        } else {
            "$scheme://$cleanHost:$port"
        }
    }

    fun endpointDisplay(): String {
        val scheme = if (useHttps) "https" else "http"
        return "$scheme://$host:$port/$bucket"
    }
}

data class S3ObjectItem(
    val key: String,
    val name: String,
    val isFolder: Boolean,
    val size: Long,
    val lastModified: String = "",
    val eTag: String = "",
    val storageClass: String = "",
    val isEncrypted: Boolean = false,
    val encryptionAlgo: EncryptionAlgorithm? = null,
    val keyFingerprint: String? = null,
    val originalSize: Long? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class LocalFileItem(
    val name: String,
    val path: String,
    val uriString: String? = null,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val mimeType: String = "application/octet-stream",
    val canRead: Boolean = true,
    val canWrite: Boolean = true
)

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD
}

enum class TransferStatus {
    QUEUED,
    RUNNING,
    WAITING_NETWORK,
    RETRYING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED

    val isActive: Boolean
        get() = this == QUEUED || this == RUNNING || this == WAITING_NETWORK || this == RETRYING
}

enum class NetworkProfile(
    val label: String,
    val maxConcurrency: Int,
    val partSizeBytes: Long,
    val connectTimeoutSec: Long,
    val readTimeoutSec: Long,
    val writeTimeoutSec: Long
) {
    ETHERNET_LAN(
        label = "LAN / Ethernet",
        maxConcurrency = 8,
        partSizeBytes = 16L * 1024L * 1024L,
        connectTimeoutSec = 10,
        readTimeoutSec = 30,
        writeTimeoutSec = 30
    ),
    WIFI_HIGH(
        label = "Wi-Fi High-Speed",
        maxConcurrency = 6,
        partSizeBytes = 16L * 1024L * 1024L,
        connectTimeoutSec = 15,
        readTimeoutSec = 45,
        writeTimeoutSec = 45
    ),
    CELLULAR_5G(
        label = "5G Parallel",
        maxConcurrency = 8,
        partSizeBytes = 12L * 1024L * 1024L,
        connectTimeoutSec = 15,
        readTimeoutSec = 45,
        writeTimeoutSec = 45
    ),
    CELLULAR_4G(
        label = "4G LTE",
        maxConcurrency = 4,
        partSizeBytes = 8L * 1024L * 1024L,
        connectTimeoutSec = 20,
        readTimeoutSec = 60,
        writeTimeoutSec = 60
    ),
    CELLULAR_SLOW(
        label = "Slow / Constrained",
        maxConcurrency = 2,
        partSizeBytes = 5L * 1024L * 1024L, // S3 minimum multipart size
        connectTimeoutSec = 30,
        readTimeoutSec = 90,
        writeTimeoutSec = 90
    ),
    OFFLINE(
        label = "Offline",
        maxConcurrency = 0,
        partSizeBytes = 5L * 1024L * 1024L,
        connectTimeoutSec = 15,
        readTimeoutSec = 30,
        writeTimeoutSec = 30
    )
}

data class NetworkStatus(
    val isConnected: Boolean = false,
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
    val profile: NetworkProfile = NetworkProfile.OFFLINE,
    val downstreamKbps: Int = 0,
    val upstreamKbps: Int = 0,
    val transportSummary: String = "Offline"
)

data class TransferItem(
    val id: String,
    val connectionId: String,
    val connectionName: String,
    val fileName: String,
    val localPath: String,
    val s3Key: String,
    val direction: TransferDirection,
    val status: TransferStatus,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val realtimeSpeedBps: Long = 0L,
    val averageSpeedBps: Long = 0L,
    val elapsedMs: Long = 0L,
    val etaMs: Long = 0L,
    val completedParts: Int = 0,
    val totalParts: Int = 1,
    val activeParallelWorkers: Int = 0,
    val retryCount: Int = 0,
    val encrypted: Boolean = false,
    val encryptionAlgo: EncryptionAlgorithm? = null,
    val keyFingerprint: String? = null,
    val networkProfile: NetworkProfile = NetworkProfile.OFFLINE,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progress: Float
        get() = if (totalBytes <= 0L) {
            if (status == TransferStatus.COMPLETED) 1f else 0f
        } else {
            (bytesTransferred.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        }
}

data class SavedEncryptionKey(
    val fingerprint: String,
    val label: String,
    val encodedKey: String,
    val createdAt: Long,
    val isPrimary: Boolean
)
