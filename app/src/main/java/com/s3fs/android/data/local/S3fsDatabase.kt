package com.s3fs.android.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "connections")
data class ConnectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val useHttps: Boolean,
    val pathStyle: Boolean,
    val region: String,
    val bucket: String,
    val accessKey: String,
    val isActive: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastLatencyMs: Long?
)

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey val id: String,
    val connectionId: String,
    val connectionName: String,
    val fileName: String,
    val localPath: String,
    val s3Key: String,
    val direction: String,
    val status: String,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val averageSpeedBps: Long,
    val elapsedMs: Long,
    val completedParts: Int,
    val totalParts: Int,
    val retryCount: Int,
    val uploadId: String?,
    val partSizeBytes: Long,
    val encrypted: Boolean,
    val encryptionAlgo: String?,
    val keyFingerprint: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "transfer_parts",
    primaryKeys = ["transferId", "partNumber"]
)
data class TransferPartEntity(
    val transferId: String,
    val partNumber: Int,
    val offsetBytes: Long,
    val sizeBytes: Long,
    val eTag: String,
    val completed: Boolean
)

@Dao
interface ConnectionDao {
    @Query("SELECT * FROM connections ORDER BY isActive DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ConnectionEntity>>

    @Query("SELECT * FROM connections ORDER BY isActive DESC, updatedAt DESC")
    suspend fun getAll(): List<ConnectionEntity>

    @Query("SELECT * FROM connections WHERE id = :id")
    suspend fun getById(id: String): ConnectionEntity?

    @Query("SELECT * FROM connections WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): ConnectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConnectionEntity)

    @Query("UPDATE connections SET isActive = CASE WHEN id = :id THEN 1 ELSE 0 END, updatedAt = :now")
    suspend fun setActive(id: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE connections SET name = :newName, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, newName: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE connections SET lastLatencyMs = :latencyMs WHERE id = :id")
    suspend fun updateLatency(id: String, latencyMs: Long?)

    @Query("DELETE FROM connections WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE id = :id")
    suspend fun getById(id: String): TransferEntity?

    @Query("SELECT * FROM transfers WHERE status IN ('QUEUED', 'RUNNING', 'WAITING_NETWORK', 'RETRYING')")
    suspend fun getPendingOrActive(): List<TransferEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TransferEntity)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM transfers WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearHistory()
}

@Dao
interface TransferPartDao {
    @Query("SELECT * FROM transfer_parts WHERE transferId = :transferId ORDER BY partNumber ASC")
    suspend fun getParts(transferId: String): List<TransferPartEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPart(part: TransferPartEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(parts: List<TransferPartEntity>)

    @Query("DELETE FROM transfer_parts WHERE transferId = :transferId")
    suspend fun deleteForTransfer(transferId: String)
}

@Database(
    entities = [ConnectionEntity::class, TransferEntity::class, TransferPartEntity::class],
    version = 1,
    exportSchema = true
)
abstract class S3fsDatabase : RoomDatabase() {
    abstract fun connectionDao(): ConnectionDao
    abstract fun transferDao(): TransferDao
    abstract fun transferPartDao(): TransferPartDao
}
