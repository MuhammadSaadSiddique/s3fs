package com.s3fs.android.transfer

import com.s3fs.android.crypto.DecryptionKeyMismatchException
import com.s3fs.android.crypto.EncryptedHeader
import com.s3fs.android.crypto.EncryptionKeyManager
import com.s3fs.android.crypto.S3fsCryptoEngine
import com.s3fs.android.data.local.TransferDao
import com.s3fs.android.data.local.TransferEntity
import com.s3fs.android.data.local.TransferPartDao
import com.s3fs.android.data.local.TransferPartEntity
import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.NetworkProfile
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.data.model.TransferDirection
import com.s3fs.android.data.model.TransferItem
import com.s3fs.android.data.model.TransferStatus
import com.s3fs.android.data.repository.AppSettingsRepository
import com.s3fs.android.data.repository.ConnectionRepository
import com.s3fs.android.network.NetworkMonitor
import com.s3fs.android.s3.S3Client
import com.s3fs.android.s3.S3HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PushbackInputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.random.Random

class TransferEngine(
    private val transferDao: TransferDao,
    private val partDao: TransferPartDao,
    private val connectionRepo: ConnectionRepository,
    private val s3Client: S3Client,
    private val keyManager: EncryptionKeyManager,
    private val networkMonitor: NetworkMonitor,
    private val settingsRepo: AppSettingsRepository,
    private val onActiveTransfersChanged: (Boolean) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val speedTrackers = ConcurrentHashMap<String, SpeedTracker>()
    private val workerCounts = ConcurrentHashMap<String, AtomicInteger>()

    private val liveTelemetry = MutableStateFlow<Map<String, LiveTelemetry>>(emptyMap())

    private data class LiveTelemetry(
        val bytesTransferred: Long,
        val realtimeBps: Long,
        val averageBps: Long,
        val elapsedMs: Long,
        val etaMs: Long,
        val activeWorkers: Int
    )

    val transfers: Flow<List<TransferItem>> = combine(
        transferDao.observeAll(),
        liveTelemetry,
        networkMonitor.status
    ) { entities, telemetryMap, netStatus ->
        entities.map { entity ->
            val live = telemetryMap[entity.id]
            TransferItem(
                id = entity.id,
                connectionId = entity.connectionId,
                connectionName = entity.connectionName,
                fileName = entity.fileName,
                localPath = entity.localPath,
                s3Key = entity.s3Key,
                direction = TransferDirection.valueOf(entity.direction),
                status = TransferStatus.valueOf(entity.status),
                totalBytes = entity.totalBytes,
                bytesTransferred = live?.bytesTransferred ?: entity.bytesTransferred,
                realtimeSpeedBps = live?.realtimeBps ?: 0L,
                averageSpeedBps = live?.averageBps ?: entity.averageSpeedBps,
                elapsedMs = live?.elapsedMs ?: entity.elapsedMs,
                etaMs = live?.etaMs ?: 0L,
                completedParts = entity.completedParts,
                totalParts = entity.totalParts,
                activeParallelWorkers = live?.activeWorkers ?: 0,
                retryCount = entity.retryCount,
                encrypted = entity.encrypted,
                encryptionAlgo = entity.encryptionAlgo?.let { EncryptionAlgorithm.fromName(it) },
                keyFingerprint = entity.keyFingerprint,
                networkProfile = netStatus.profile,
                errorMessage = entity.errorMessage,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt
            )
        }
    }

    private val _totalRealtimeUpBps = MutableStateFlow(0L)
    val totalRealtimeUpBps: StateFlow<Long> = _totalRealtimeUpBps.asStateFlow()

    private val _totalRealtimeDownBps = MutableStateFlow(0L)
    val totalRealtimeDownBps: StateFlow<Long> = _totalRealtimeDownBps.asStateFlow()

    init {
        startTelemetryTicker()
    }

    private fun startTelemetryTicker() {
        scope.launch {
            while (true) {
                delay(500L)
                if (activeJobs.isEmpty()) {
                    if (_totalRealtimeUpBps.value != 0L) _totalRealtimeUpBps.value = 0L
                    if (_totalRealtimeDownBps.value != 0L) _totalRealtimeDownBps.value = 0L
                    continue
                }
                val map = mutableMapOf<String, LiveTelemetry>()
                var upSum = 0L
                var downSum = 0L
                val pendingEntities = transferDao.getPendingOrActive()
                for (entity in pendingEntities) {
                    val tracker = speedTrackers[entity.id] ?: continue
                    val snap = tracker.snapshot(entity.totalBytes)
                    val workers = workerCounts[entity.id]?.get() ?: 0
                    map[entity.id] = LiveTelemetry(
                        bytesTransferred = snap.bytesTransferred,
                        realtimeBps = snap.realtimeBps,
                        averageBps = snap.averageBps,
                        elapsedMs = snap.elapsedMs,
                        etaMs = snap.etaMs,
                        activeWorkers = workers
                    )
                    if (entity.status == TransferStatus.RUNNING.name) {
                        if (entity.direction == TransferDirection.UPLOAD.name) upSum += snap.realtimeBps
                        else downSum += snap.realtimeBps
                    }
                }
                liveTelemetry.value = map
                _totalRealtimeUpBps.value = upSum
                _totalRealtimeDownBps.value = downSum
            }
        }
    }

    suspend fun resumePendingOnStartup() {
        val pending = transferDao.getPendingOrActive()
        for (entity in pending) {
            if (!activeJobs.containsKey(entity.id)) {
                launchTransferJob(entity.id)
            }
        }
    }

    suspend fun enqueueUpload(
        connection: S3Connection,
        localFile: File,
        targetS3Prefix: String
    ): String {
        val cleanPrefix = if (targetS3Prefix.isEmpty() || targetS3Prefix.endsWith("/")) {
            targetS3Prefix
        } else {
            "$targetS3Prefix/"
        }
        val s3Key = "$cleanPrefix${localFile.name}"
        val encrypt = keyManager.encryptionEnabled.value
        val algo = if (encrypt) keyManager.selectedAlgorithm.value else null
        val keyFp = if (encrypt) keyManager.primaryKey?.fingerprint else null
        val plainSize = localFile.length()
        val totalUploadBytes = if (encrypt && algo != null) {
            S3fsCryptoEngine.encryptedTotalSize(plainSize, algo)
        } else {
            plainSize
        }

        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = TransferEntity(
            id = id,
            connectionId = connection.id,
            connectionName = connection.name,
            fileName = localFile.name,
            localPath = localFile.absolutePath,
            s3Key = s3Key,
            direction = TransferDirection.UPLOAD.name,
            status = TransferStatus.QUEUED.name,
            totalBytes = totalUploadBytes,
            bytesTransferred = 0L,
            averageSpeedBps = 0L,
            elapsedMs = 0L,
            completedParts = 0,
            totalParts = 1,
            retryCount = 0,
            uploadId = null,
            partSizeBytes = effectivePartSize(),
            encrypted = encrypt,
            encryptionAlgo = algo?.name,
            keyFingerprint = keyFp,
            errorMessage = null,
            createdAt = now,
            updatedAt = now
        )
        transferDao.upsert(entity)
        launchTransferJob(id)
        return id
    }

    suspend fun enqueueDownload(
        connection: S3Connection,
        s3Key: String,
        fileName: String,
        localDirectory: File,
        knownSize: Long = 0L,
        knownEncrypted: Boolean = false
    ): String {
        val targetFile = File(localDirectory, fileName)
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = TransferEntity(
            id = id,
            connectionId = connection.id,
            connectionName = connection.name,
            fileName = fileName,
            localPath = targetFile.absolutePath,
            s3Key = s3Key,
            direction = TransferDirection.DOWNLOAD.name,
            status = TransferStatus.QUEUED.name,
            totalBytes = knownSize,
            bytesTransferred = 0L,
            averageSpeedBps = 0L,
            elapsedMs = 0L,
            completedParts = 0,
            totalParts = 1,
            retryCount = 0,
            uploadId = null,
            partSizeBytes = effectivePartSize(),
            encrypted = knownEncrypted,
            encryptionAlgo = null,
            keyFingerprint = null,
            errorMessage = null,
            createdAt = now,
            updatedAt = now
        )
        transferDao.upsert(entity)
        launchTransferJob(id)
        return id
    }

    fun pauseTransfer(id: String) {
        activeJobs.remove(id)?.cancel()
        speedTrackers[id]?.markPausedOrWaiting()
        scope.launch {
            val entity = transferDao.getById(id) ?: return@launch
            val snap = speedTrackers[id]?.snapshot(entity.totalBytes)
            transferDao.upsert(
                entity.copy(
                    status = TransferStatus.PAUSED.name,
                    bytesTransferred = snap?.bytesTransferred ?: entity.bytesTransferred,
                    averageSpeedBps = snap?.averageBps ?: entity.averageSpeedBps,
                    elapsedMs = snap?.elapsedMs ?: entity.elapsedMs,
                    updatedAt = System.currentTimeMillis()
                )
            )
            notifyServiceState()
        }
    }

    fun resumeTransfer(id: String) {
        if (activeJobs.containsKey(id)) return
        scope.launch {
            val entity = transferDao.getById(id) ?: return@launch
            transferDao.upsert(
                entity.copy(
                    status = TransferStatus.QUEUED.name,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            launchTransferJob(id)
        }
    }

    fun cancelTransfer(id: String) {
        activeJobs.remove(id)?.cancel()
        speedTrackers.remove(id)
        workerCounts.remove(id)
        scope.launch {
            val entity = transferDao.getById(id) ?: return@launch
            if (!entity.uploadId.isNullOrBlank()) {
                val conn = connectionRepo.getById(entity.connectionId)
                if (conn != null) {
                    runCatching { s3Client.abortMultipartUpload(conn, entity.s3Key, entity.uploadId) }
                }
            }
            partDao.deleteForTransfer(id)
            transferDao.upsert(
                entity.copy(
                    status = TransferStatus.CANCELLED.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
            notifyServiceState()
        }
    }

    fun pauseAll() {
        activeJobs.keys.toList().forEach { pauseTransfer(it) }
    }

    fun clearHistory() {
        scope.launch { transferDao.clearHistory() }
    }

    private fun launchTransferJob(id: String) {
        if (activeJobs.containsKey(id)) return
        val job = scope.launch {
            notifyServiceState()
            try {
                executeWithRetry(id)
            } catch (_: CancellationException) {
                // Paused or cancelled explicitly
            } finally {
                activeJobs.remove(id)
                workerCounts.remove(id)
                notifyServiceState()
            }
        }
        activeJobs[id] = job
    }

    private suspend fun executeWithRetry(id: String) {
        var entity = transferDao.getById(id) ?: return
        val tracker = speedTrackers.getOrPut(id) {
            SpeedTracker(entity.bytesTransferred, entity.elapsedMs)
        }
        val workers = workerCounts.getOrPut(id) { AtomicInteger(0) }
        val maxRetries = settingsRepo.settings.value.maxRetries
        var retries = entity.retryCount

        while (true) {
            entity = transferDao.getById(id) ?: return
            if (entity.status == TransferStatus.PAUSED.name || entity.status == TransferStatus.CANCELLED.name) {
                return
            }

            // Wait for network if currently offline
            if (!networkMonitor.status.value.isConnected) {
                tracker.markPausedOrWaiting()
                transferDao.upsert(
                    entity.copy(
                        status = TransferStatus.WAITING_NETWORK.name,
                        errorMessage = "Waiting for network connection...",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                networkMonitor.status.first { it.isConnected }
            }

            val connection = connectionRepo.getById(entity.connectionId)
            if (connection == null) {
                failTransfer(entity, tracker, "Saved S3 connection no longer exists")
                return
            }

            try {
                tracker.markRunning()
                transferDao.upsert(
                    entity.copy(
                        status = TransferStatus.RUNNING.name,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis()
                    )
                )

                if (entity.direction == TransferDirection.UPLOAD.name) {
                    runUpload(entity, connection, tracker, workers)
                } else {
                    runDownload(entity, connection, tracker, workers)
                }

                val latest = transferDao.getById(id) ?: entity
                val finalSnap = tracker.snapshot(latest.totalBytes)
                transferDao.upsert(
                    latest.copy(
                        status = TransferStatus.COMPLETED.name,
                        bytesTransferred = latest.totalBytes.coerceAtLeast(finalSnap.bytesTransferred),
                        averageSpeedBps = finalSnap.averageBps,
                        elapsedMs = finalSnap.elapsedMs,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                partDao.deleteForTransfer(id)
                speedTrackers.remove(id)
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (keyErr: DecryptionKeyMismatchException) {
                failTransfer(entity, tracker, keyErr.message)
                return
            } catch (t: Throwable) {
                tracker.markPausedOrWaiting()
                if (!isRetryable(t) || retries >= maxRetries) {
                    failTransfer(entity, tracker, t.message ?: t.javaClass.simpleName)
                    return
                }
                retries++
                val backoffMs = computeBackoffMs(retries)
                val snap = tracker.snapshot(entity.totalBytes)
                val latest = transferDao.getById(id) ?: entity
                transferDao.upsert(
                    latest.copy(
                        status = if (!networkMonitor.status.value.isConnected) {
                            TransferStatus.WAITING_NETWORK.name
                        } else {
                            TransferStatus.RETRYING.name
                        },
                        retryCount = retries,
                        bytesTransferred = snap.bytesTransferred,
                        averageSpeedBps = snap.averageBps,
                        elapsedMs = snap.elapsedMs,
                        errorMessage = "Retry #$retries: ${t.message ?: "Network error"}",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                delay(backoffMs)
            }
        }
    }

    private suspend fun runUpload(
        initialEntity: TransferEntity,
        connection: S3Connection,
        tracker: SpeedTracker,
        workers: AtomicInteger
    ) {
        val file = File(initialEntity.localPath)
        if (!file.exists() || !file.canRead()) {
            throw IllegalStateException("Local file not found or unreadable: ${file.absolutePath}")
        }

        val profile = networkMonitor.status.value.profile
        val plainSize = file.length()
        val encrypt = initialEntity.encrypted
        val algo = initialEntity.encryptionAlgo?.let { EncryptionAlgorithm.fromName(it) }
            ?: EncryptionAlgorithm.AES_256_GCM
        val keyBytes = if (encrypt) {
            keyManager.findKeyBytesByFingerprint(initialEntity.keyFingerprint)
                ?: keyManager.getPrimaryKeyBytes()
                ?: throw IllegalStateException("Encryption enabled but no encryption key is available")
        } else {
            null
        }
        val keyFp = keyBytes?.let { S3fsCryptoEngine.keyFingerprintHex(it) }

        val userMetadata = if (encrypt && keyFp != null) {
            mapOf(
                S3Client.META_ENCRYPTED to "true",
                S3Client.META_ALGO to algo.name,
                S3Client.META_KEY_FP to keyFp,
                S3Client.META_ORIG_SIZE to plainSize.toString()
            )
        } else {
            emptyMap()
        }

        val chunkSize = S3fsCryptoEngine.DEFAULT_CHUNK_SIZE
        val partPlainSize = alignPartSizeToChunks(effectivePartSize(), chunkSize)

        // Single-PUT upload if small enough (< 5 MiB S3 multipart threshold)
        if (plainSize <= partPlainSize && plainSize < 5L * 1024L * 1024L) {
            workers.set(1)
            val payload = file.readBytes()
            val finalBytes = if (encrypt && keyBytes != null) {
                val header = EncryptedHeader(
                    version = S3fsCryptoEngine.VERSION_1,
                    algorithm = algo,
                    chunkSize = chunkSize,
                    baseNonce = S3fsCryptoEngine.generateBaseNonce(),
                    keyFingerprintHex = keyFp!!,
                    originalSize = plainSize
                )
                S3fsCryptoEngine.encryptChunks(
                    plainData = payload,
                    plainLength = payload.size,
                    startChunkIndex = 0L,
                    header = header,
                    keyBytes = keyBytes,
                    includeHeader = true
                )
            } else {
                payload
            }
            s3Client.putObjectBytes(
                connection = connection,
                key = initialEntity.s3Key,
                bytes = finalBytes,
                userMetadata = userMetadata,
                profile = profile,
                onBytesSent = { delta -> tracker.recordBytes(delta) }
            )
            workers.set(0)
            return
        }

        // Parallel Multipart Upload!
        // Note: if encrypted and resuming, we ensure deterministic upload by re-creating header only if fresh;
        // for simplicity & integrity on encrypted multipart, if resuming without saved nonce we restart uploadId.
        var entity = initialEntity
        var uploadId = entity.uploadId
        var parts = partDao.getParts(entity.id)

        // Store baseNonce hex inside errorMessage? No, let's keep a stable per-upload file nonce in a tiny sidecar or fresh multipart for encrypted resume
        val header = if (encrypt && keyBytes != null) {
            // Restart fresh multipart if encrypted so baseNonce matches all parts cleanly
            if (uploadId != null) {
                runCatching { s3Client.abortMultipartUpload(connection, entity.s3Key, uploadId, profile) }
                partDao.deleteForTransfer(entity.id)
                uploadId = null
                parts = emptyList()
            }
            EncryptedHeader(
                version = S3fsCryptoEngine.VERSION_1,
                algorithm = algo,
                chunkSize = chunkSize,
                baseNonce = S3fsCryptoEngine.generateBaseNonce(),
                keyFingerprintHex = keyFp!!,
                originalSize = plainSize
            )
        } else {
            null
        }

        if (uploadId == null) {
            uploadId = s3Client.createMultipartUpload(
                connection = connection,
                key = entity.s3Key,
                userMetadata = userMetadata,
                profile = profile
            )
            val totalParts = ((plainSize + partPlainSize - 1L) / partPlainSize).toInt().coerceAtLeast(1)
            val newParts = (1..totalParts).map { partNum ->
                val offset = (partNum - 1L) * partPlainSize
                val len = min(partPlainSize, plainSize - offset)
                TransferPartEntity(
                    transferId = entity.id,
                    partNumber = partNum,
                    offsetBytes = offset,
                    sizeBytes = len,
                    eTag = "",
                    completed = false
                )
            }
            partDao.upsertAll(newParts)
            parts = newParts
            entity = entity.copy(
                uploadId = uploadId,
                totalParts = totalParts,
                completedParts = 0,
                partSizeBytes = partPlainSize,
                updatedAt = System.currentTimeMillis()
            )
            transferDao.upsert(entity)
        }

        val pendingParts = parts.filter { !it.completed }
        val completedCount = AtomicInteger(parts.count { it.completed })
        val totalPartsCount = parts.size
        val semaphore = Semaphore(effectiveParallelism())

        coroutineScope {
            val deferred = pendingParts.map { part ->
                async {
                    semaphore.withPermit {
                        workers.incrementAndGet()
                        try {
                            val currentProfile = networkMonitor.status.value.profile
                            val plainBuf = ByteArray(part.sizeBytes.toInt())
                            RandomAccessFile(file, "r").use { raf ->
                                raf.seek(part.offsetBytes)
                                raf.readFully(plainBuf)
                            }
                            val uploadBytes = if (header != null && keyBytes != null) {
                                val startChunkIdx = part.offsetBytes / chunkSize
                                S3fsCryptoEngine.encryptChunks(
                                    plainData = plainBuf,
                                    plainLength = plainBuf.size,
                                    startChunkIndex = startChunkIdx,
                                    header = header,
                                    keyBytes = keyBytes,
                                    includeHeader = (part.partNumber == 1)
                                )
                            } else {
                                plainBuf
                            }

                            val eTag = s3Client.uploadPart(
                                connection = connection,
                                key = entity.s3Key,
                                uploadId = uploadId!!,
                                partNumber = part.partNumber,
                                bytes = uploadBytes,
                                profile = currentProfile,
                                onBytesSent = { delta -> tracker.recordBytes(delta) }
                            )
                            partDao.upsertPart(part.copy(eTag = eTag, completed = true))
                            val done = completedCount.incrementAndGet()
                            val snap = tracker.snapshot(entity.totalBytes)
                            transferDao.upsert(
                                entity.copy(
                                    completedParts = done,
                                    totalParts = totalPartsCount,
                                    bytesTransferred = snap.bytesTransferred,
                                    averageSpeedBps = snap.averageBps,
                                    elapsedMs = snap.elapsedMs,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        } finally {
                            workers.decrementAndGet()
                        }
                    }
                }
            }
            deferred.awaitAll()
        }

        val allCompleted = partDao.getParts(entity.id).map { it.partNumber to it.eTag }
        s3Client.completeMultipartUpload(
            connection = connection,
            key = entity.s3Key,
            uploadId = uploadId!!,
            parts = allCompleted,
            profile = networkMonitor.status.value.profile
        )
    }

    private suspend fun runDownload(
        initialEntity: TransferEntity,
        connection: S3Connection,
        tracker: SpeedTracker,
        workers: AtomicInteger
    ) {
        val profile = networkMonitor.status.value.profile
        val head = s3Client.headObject(connection, initialEntity.s3Key, profile)
        val totalSize = head.contentLength
        val targetFile = File(initialEntity.localPath)
        targetFile.parentFile?.mkdirs()
        val tempPartFile = File(targetFile.parentFile, "${targetFile.name}.s3fs.part")

        var entity = initialEntity.copy(
            totalBytes = totalSize,
            encrypted = head.isEncrypted,
            encryptionAlgo = head.algorithm?.name,
            keyFingerprint = head.keyFingerprint,
            updatedAt = System.currentTimeMillis()
        )
        transferDao.upsert(entity)

        val parallelism = effectiveParallelism()
        val partSize = effectivePartSize()

        // Parallel range download for large unencrypted objects on multi-connection networks
        if (!head.isEncrypted && totalSize >= 8L * 1024L * 1024L && parallelism > 1) {
            val totalParts = ((totalSize + partSize - 1L) / partSize).toInt()
            entity = entity.copy(totalParts = totalParts)
            transferDao.upsert(entity)

            RandomAccessFile(tempPartFile, "rw").use { raf ->
                raf.setLength(totalSize)
            }

            val completedCount = AtomicInteger(0)
            val semaphore = Semaphore(parallelism)
            coroutineScope {
                val jobs = (0 until totalParts).map { idx ->
                    async {
                        semaphore.withPermit {
                            workers.incrementAndGet()
                            try {
                                val start = idx.toLong() * partSize
                                val end = min(start + partSize - 1L, totalSize - 1L)
                                val chunkBytes = s3Client.downloadRangeBytes(
                                    connection = connection,
                                    key = entity.s3Key,
                                    rangeStart = start,
                                    rangeEndInclusive = end,
                                    profile = networkMonitor.status.value.profile,
                                    onBytesRead = { delta -> tracker.recordBytes(delta) }
                                )
                                RandomAccessFile(tempPartFile, "rw").use { raf ->
                                    raf.seek(start)
                                    raf.write(chunkBytes)
                                }
                                val done = completedCount.incrementAndGet()
                                val snap = tracker.snapshot(totalSize)
                                transferDao.upsert(
                                    entity.copy(
                                        completedParts = done,
                                        bytesTransferred = snap.bytesTransferred,
                                        averageSpeedBps = snap.averageBps,
                                        elapsedMs = snap.elapsedMs,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                )
                            } finally {
                                workers.decrementAndGet()
                            }
                        }
                    }
                }
                jobs.awaitAll()
            }
        } else {
            // Streaming download (automatically detects S3FSENC1 magic OR metadata and decrypts on the fly!)
            workers.set(1)
            try {
                s3Client.openObjectStream(connection, entity.s3Key, profile) { streamHead, rawStream ->
                    val pushback = PushbackInputStream(rawStream, 8)
                    val probe = ByteArray(8)
                    var readProbe = 0
                    while (readProbe < 8) {
                        val r = pushback.read(probe, readProbe, 8 - readProbe)
                        if (r == -1) break
                        readProbe += r
                    }
                    if (readProbe > 0) {
                        pushback.unread(probe, 0, readProbe)
                    }

                    val hasMagic = readProbe == 8 && probe.contentEquals(S3fsCryptoEngine.MAGIC)
                    val isEncrypted = streamHead.isEncrypted || hasMagic

                    if (isEncrypted) {
                        val encryptedTemp = File(targetFile.parentFile, "${targetFile.name}.s3fs.enc")
                        FileOutputStream(encryptedTemp).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val r = pushback.read(buf)
                                if (r == -1) break
                                out.write(buf, 0, r)
                                tracker.recordBytes(r.toLong())
                            }
                            out.flush()
                        }
                        try {
                            FileInputStream(encryptedTemp).use { encIn ->
                                FileOutputStream(tempPartFile).use { plainOut ->
                                    val decHeader = S3fsCryptoEngine.decryptStream(
                                        input = encIn,
                                        output = plainOut,
                                        keyLookup = { fp -> keyManager.findKeyBytesByFingerprint(fp) }
                                    )
                                    entity = entity.copy(
                                        encrypted = true,
                                        encryptionAlgo = decHeader.algorithm.name,
                                        keyFingerprint = decHeader.keyFingerprintHex
                                    )
                                    transferDao.upsert(entity)
                                }
                            }
                        } finally {
                            encryptedTemp.delete()
                        }
                    } else {
                        FileOutputStream(tempPartFile).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val r = pushback.read(buf)
                                if (r == -1) break
                                out.write(buf, 0, r)
                                tracker.recordBytes(r.toLong())
                            }
                            out.flush()
                        }
                    }
                }
            } finally {
                workers.set(0)
            }
        }

        if (targetFile.exists()) targetFile.delete()
        if (!tempPartFile.renameTo(targetFile)) {
            tempPartFile.copyTo(targetFile, overwrite = true)
            tempPartFile.delete()
        }
    }

    private suspend fun failTransfer(entity: TransferEntity, tracker: SpeedTracker, message: String) {
        val snap = tracker.snapshot(entity.totalBytes)
        transferDao.upsert(
            entity.copy(
                status = TransferStatus.FAILED.name,
                bytesTransferred = snap.bytesTransferred,
                averageSpeedBps = snap.averageBps,
                elapsedMs = snap.elapsedMs,
                errorMessage = message,
                updatedAt = System.currentTimeMillis()
            )
        )
        speedTrackers.remove(entity.id)
    }

    private fun effectiveParallelism(): Int {
        val settings = settingsRepo.settings.value
        val netProfile = networkMonitor.status.value.profile
        return if (settings.autoAdaptiveNetwork) {
            netProfile.maxConcurrency.coerceAtLeast(1)
        } else {
            settings.manualParallelParts.coerceIn(1, 16)
        }
    }

    private fun effectivePartSize(): Long {
        val settings = settingsRepo.settings.value
        val netProfile = networkMonitor.status.value.profile
        return if (settings.autoAdaptiveNetwork) {
            netProfile.partSizeBytes
        } else {
            settings.manualPartSizeMb.toLong() * 1024L * 1024L
        }
    }

    private fun alignPartSizeToChunks(requested: Long, chunkSize: Int): Long {
        val chunks = (requested / chunkSize).coerceAtLeast(5L) // >= 5 MiB S3 spec
        return chunks * chunkSize
    }

    private fun isRetryable(t: Throwable): Boolean {
        if (t is S3HttpException) {
            // Auth errors or bad bucket/key shouldn't spin infinitely
            return t.httpCode == 429 || t.httpCode == 408 || t.httpCode >= 500
        }
        return true
    }

    private fun computeBackoffMs(retryNumber: Int): Long {
        val base = 1000L * (1L shl min(retryNumber - 1, 5))
        val jitter = Random.nextLong(200L, 900L)
        return min(base + jitter, 30_000L)
    }

    private suspend fun notifyServiceState() {
        val active = transferDao.getPendingOrActive().isNotEmpty() || activeJobs.isNotEmpty()
        onActiveTransfersChanged(active)
    }
}
