package com.s3fs.android.data.repository

import com.s3fs.android.data.local.ConnectionDao
import com.s3fs.android.data.local.ConnectionEntity
import com.s3fs.android.data.local.SecureCredentialStore
import com.s3fs.android.data.model.ConnectionHealth
import com.s3fs.android.data.model.NetworkProfile
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.s3.S3Client
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import java.util.UUID

class ConnectionRepository(
    private val dao: ConnectionDao,
    private val secureStore: SecureCredentialStore,
    private val s3Client: S3Client
) {
    private val healthState = MutableStateFlow<Map<String, Pair<ConnectionHealth, String?>>>(emptyMap())

    val connections: Flow<List<S3Connection>> = combine(
        dao.observeAll(),
        healthState
    ) { entities, healthMap ->
        entities.map { entity ->
            val h = healthMap[entity.id]
            entity.toModel(
                secretKey = secureStore.getSecretKey(entity.id),
                health = h?.first ?: ConnectionHealth.UNKNOWN,
                lastError = h?.second
            )
        }
    }

    suspend fun getAll(): List<S3Connection> {
        val healthMap = healthState.value
        return dao.getAll().map { entity ->
            val h = healthMap[entity.id]
            entity.toModel(
                secretKey = secureStore.getSecretKey(entity.id),
                health = h?.first ?: ConnectionHealth.UNKNOWN,
                lastError = h?.second
            )
        }
    }

    suspend fun getById(id: String): S3Connection? {
        val entity = dao.getById(id) ?: return null
        val h = healthState.value[id]
        return entity.toModel(
            secretKey = secureStore.getSecretKey(id),
            health = h?.first ?: ConnectionHealth.UNKNOWN,
            lastError = h?.second
        )
    }

    suspend fun getActive(): S3Connection? {
        val entity = dao.getActive() ?: dao.getAll().firstOrNull() ?: return null
        val h = healthState.value[entity.id]
        return entity.toModel(
            secretKey = secureStore.getSecretKey(entity.id),
            health = h?.first ?: ConnectionHealth.UNKNOWN,
            lastError = h?.second
        )
    }

    suspend fun saveConnection(connection: S3Connection): S3Connection {
        val id = connection.id.ifBlank { UUID.randomUUID().toString() }
        val existing = dao.getAll()
        val shouldBeActive = connection.isActive || existing.isEmpty()
        val now = System.currentTimeMillis()
        val entity = ConnectionEntity(
            id = id,
            name = connection.name.trim(),
            host = connection.host.trim(),
            port = connection.port,
            useHttps = connection.useHttps,
            pathStyle = connection.pathStyle,
            region = connection.region.trim().ifEmpty { "us-east-1" },
            bucket = connection.bucket.trim(),
            accessKey = connection.accessKey.trim(),
            isActive = shouldBeActive,
            createdAt = if (connection.createdAt > 0) connection.createdAt else now,
            updatedAt = now,
            lastLatencyMs = connection.lastLatencyMs
        )
        secureStore.saveSecretKey(id, connection.secretKey)
        dao.upsert(entity)
        if (shouldBeActive) {
            dao.setActive(id, now)
        }
        return entity.toModel(connection.secretKey)
    }

    suspend fun setActive(id: String) {
        dao.setActive(id)
    }

    suspend fun renameConnection(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            dao.rename(id, trimmed)
        }
    }

    suspend fun duplicateConnection(id: String): S3Connection? {
        val original = getById(id) ?: return null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = "${original.name} (Copy)",
            isActive = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            lastLatencyMs = null
        )
        return saveConnection(copy)
    }

    suspend fun deleteConnection(id: String) {
        dao.delete(id)
        secureStore.deleteSecretKey(id)
        val remaining = dao.getAll()
        if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
            dao.setActive(remaining.first().id)
        }
    }

    suspend fun checkHealth(connection: S3Connection, profile: NetworkProfile = NetworkProfile.WIFI_HIGH): Result<Long> {
        updateHealth(connection.id, ConnectionHealth.CHECKING, null)
        return try {
            val latencyMs = s3Client.headBucket(connection, profile)
            dao.updateLatency(connection.id, latencyMs)
            val health = if (latencyMs > 1500L) ConnectionHealth.DEGRADED else ConnectionHealth.CONNECTED
            updateHealth(connection.id, health, null)
            Result.success(latencyMs)
        } catch (t: Throwable) {
            updateHealth(connection.id, ConnectionHealth.UNREACHABLE, t.message ?: "Connection failed")
            Result.failure(t)
        }
    }

    private fun updateHealth(id: String, health: ConnectionHealth, error: String?) {
        healthState.value = healthState.value.toMutableMap().apply {
            put(id, health to error)
        }
    }

    private fun ConnectionEntity.toModel(
        secretKey: String,
        health: ConnectionHealth = ConnectionHealth.UNKNOWN,
        lastError: String? = null
    ) = S3Connection(
        id = id,
        name = name,
        host = host,
        port = port,
        useHttps = useHttps,
        pathStyle = pathStyle,
        region = region,
        bucket = bucket,
        accessKey = accessKey,
        secretKey = secretKey,
        isActive = isActive,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastLatencyMs = lastLatencyMs,
        health = health,
        lastError = lastError
    )
}
