package com.s3fs.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import com.s3fs.android.crypto.EncryptionKeyManager
import com.s3fs.android.data.local.S3fsDatabase
import com.s3fs.android.data.local.SecureCredentialStore
import com.s3fs.android.data.repository.AppSettingsRepository
import com.s3fs.android.data.repository.ConnectionRepository
import com.s3fs.android.data.repository.LocalStorageRepository
import com.s3fs.android.network.NetworkMonitor
import com.s3fs.android.s3.S3Client
import com.s3fs.android.service.FloatingSpeedOverlayService
import com.s3fs.android.service.TransferForegroundService
import com.s3fs.android.transfer.TransferEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class S3fsApplication : Application() {

    lateinit var database: S3fsDatabase
        private set
    lateinit var secureStore: SecureCredentialStore
        private set
    lateinit var s3Client: S3Client
        private set
    lateinit var keyManager: EncryptionKeyManager
        private set
    lateinit var networkMonitor: NetworkMonitor
        private set
    lateinit var settingsRepository: AppSettingsRepository
        private set
    lateinit var connectionRepository: ConnectionRepository
        private set
    lateinit var localStorageRepository: LocalStorageRepository
        private set
    lateinit var transferEngine: TransferEngine
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        database = Room.databaseBuilder(this, S3fsDatabase::class.java, "s3fs.db")
            .fallbackToDestructiveMigration()
            .build()

        secureStore = SecureCredentialStore(this)
        s3Client = S3Client()
        keyManager = EncryptionKeyManager(secureStore)
        networkMonitor = NetworkMonitor(this).apply { start() }
        settingsRepository = AppSettingsRepository(secureStore)
        connectionRepository = ConnectionRepository(
            dao = database.connectionDao(),
            secureStore = secureStore,
            s3Client = s3Client
        )
        localStorageRepository = LocalStorageRepository(this)

        transferEngine = TransferEngine(
            transferDao = database.transferDao(),
            partDao = database.transferPartDao(),
            connectionRepo = connectionRepository,
            s3Client = s3Client,
            keyManager = keyManager,
            networkMonitor = networkMonitor,
            settingsRepo = settingsRepository,
            onActiveTransfersChanged = { hasActive ->
                if (hasActive) {
                    runCatching { TransferForegroundService.start(this) }
                }
            }
        )

        appScope.launch {
            transferEngine.resumePendingOnStartup()
        }

        if (settingsRepository.settings.value.floatingOverlayEnabled) {
            runCatching { FloatingSpeedOverlayService.start(this) }
        }

        startContinuousHealthLoop()
    }

    private fun startContinuousHealthLoop() {
        appScope.launch {
            while (true) {
                val intervalSec = settingsRepository.settings.value.healthCheckIntervalSec.toLong()
                val net = networkMonitor.status.value
                val activeConn = connectionRepository.getActive()
                if (net.isConnected && activeConn != null) {
                    connectionRepository.checkHealth(activeConn, net.profile)
                }
                delay(intervalSec * 1000L)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                TransferForegroundService.CHANNEL_ID,
                getString(R.string.transfer_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.transfer_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }
}
