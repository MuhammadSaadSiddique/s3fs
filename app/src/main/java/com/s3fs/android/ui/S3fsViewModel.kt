package com.s3fs.android.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.s3fs.android.S3fsApplication
import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.LocalFileItem
import com.s3fs.android.data.model.NetworkStatus
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.data.model.S3ObjectItem
import com.s3fs.android.data.model.SavedEncryptionKey
import com.s3fs.android.data.model.TransferItem
import com.s3fs.android.data.repository.AppSettings
import com.s3fs.android.data.repository.ThemeMode
import com.s3fs.android.service.FloatingSpeedOverlayService
import com.s3fs.android.util.PermissionHelper
import com.s3fs.android.util.PermissionStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppDestination(val label: String) {
    BROWSER("Browser"),
    TRANSFERS("Transfers"),
    CONNECTIONS("Connections"),
    ENCRYPTION("Encryption"),
    SETTINGS("Settings")
}

class S3fsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as S3fsApplication
    private val connectionRepo = app.connectionRepository
    private val localRepo = app.localStorageRepository
    private val s3Client = app.s3Client
    private val keyManager = app.keyManager
    private val transferEngine = app.transferEngine
    private val networkMonitor = app.networkMonitor
    private val settingsRepo = app.settingsRepository

    val connections: StateFlow<List<S3Connection>> = connectionRepo.connections
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val transfers: StateFlow<List<TransferItem>> = transferEngine.transfers
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.status
        .stateIn(viewModelScope, SharingStarted.Eagerly, NetworkStatus())

    val settings: StateFlow<AppSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val encryptionEnabled: StateFlow<Boolean> = keyManager.encryptionEnabled
    val selectedAlgorithm: StateFlow<EncryptionAlgorithm> = keyManager.selectedAlgorithm
    val savedKeys: StateFlow<List<SavedEncryptionKey>> = keyManager.savedKeys
    val totalUpBps: StateFlow<Long> = transferEngine.totalRealtimeUpBps
    val totalDownBps: StateFlow<Long> = transferEngine.totalRealtimeDownBps

    private val _permissions = MutableStateFlow(PermissionHelper.checkAll(application))
    val permissions: StateFlow<PermissionStatusSnapshot> = _permissions.asStateFlow()

    // Local Browser State
    private val _localPath = MutableStateFlow(
        settingsRepo.settings.value.defaultLocalPath?.takeIf { File(it).exists() }
            ?: localRepo.defaultRootDirectory().absolutePath
    )
    val localPath: StateFlow<String> = _localPath.asStateFlow()

    private val _localItems = MutableStateFlow<List<LocalFileItem>>(emptyList())
    val localItems: StateFlow<List<LocalFileItem>> = _localItems.asStateFlow()

    private val _localSelectedPaths = MutableStateFlow<Set<String>>(emptySet())
    val localSelectedPaths: StateFlow<Set<String>> = _localSelectedPaths.asStateFlow()

    private val _localError = MutableStateFlow<String?>(null)
    val localError: StateFlow<String?> = _localError.asStateFlow()

    private val _localSearch = MutableStateFlow("")
    val localSearch: StateFlow<String> = _localSearch.asStateFlow()

    // S3 Browser State
    private val _s3Prefix = MutableStateFlow("")
    val s3Prefix: StateFlow<String> = _s3Prefix.asStateFlow()

    private val _s3Items = MutableStateFlow<List<S3ObjectItem>>(emptyList())
    val s3Items: StateFlow<List<S3ObjectItem>> = _s3Items.asStateFlow()

    private val _s3SelectedKeys = MutableStateFlow<Set<String>>(emptySet())
    val s3SelectedKeys: StateFlow<Set<String>> = _s3SelectedKeys.asStateFlow()

    private val _s3Loading = MutableStateFlow(false)
    val s3Loading: StateFlow<Boolean> = _s3Loading.asStateFlow()

    private val _s3Error = MutableStateFlow<String?>(null)
    val s3Error: StateFlow<String?> = _s3Error.asStateFlow()

    private val _s3Search = MutableStateFlow("")
    val s3Search: StateFlow<String> = _s3Search.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _testConnectionResult = MutableStateFlow<String?>(null)
    val testConnectionResult: StateFlow<String?> = _testConnectionResult.asStateFlow()

    init {
        refreshLocalDirectory()
        viewModelScope.launch {
            connections.collect { list ->
                val active = list.firstOrNull { it.isActive } ?: list.firstOrNull()
                if (active != null && _s3Items.value.isEmpty() && !_s3Loading.value) {
                    refreshS3Objects()
                }
            }
        }
    }

    fun refreshPermissions(context: Context = app) {
        _permissions.value = PermissionHelper.checkAll(context)
    }

    fun showMessage(message: String) {
        _uiMessage.value = message
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun clearTestConnectionResult() {
        _testConnectionResult.value = null
    }

    fun localShortcuts(): List<Pair<String, File>> = localRepo.quickShortcuts()

    fun setLocalSearch(query: String) {
        _localSearch.value = query
    }

    fun setS3Search(query: String) {
        _s3Search.value = query
    }

    fun navigateLocal(path: String) {
        _localPath.value = path
        _localSelectedPaths.value = emptySet()
        settingsRepo.update { it.copy(defaultLocalPath = path) }
        refreshLocalDirectory()
    }

    fun navigateLocalUp() {
        val parent = File(_localPath.value).parentFile
        if (parent != null && parent.exists() && parent.canRead()) {
            navigateLocal(parent.absolutePath)
        }
    }

    fun refreshLocalDirectory() {
        viewModelScope.launch {
            val result = localRepo.listDirectory(_localPath.value)
            result.onSuccess { list ->
                _localItems.value = list
                _localError.value = null
            }.onFailure { err ->
                _localItems.value = emptyList()
                _localError.value = err.message ?: "Unable to read directory"
            }
        }
    }

    fun toggleLocalSelection(path: String) {
        val current = _localSelectedPaths.value.toMutableSet()
        if (!current.add(path)) current.remove(path)
        _localSelectedPaths.value = current
    }

    fun clearLocalSelection() {
        _localSelectedPaths.value = emptySet()
    }

    fun createLocalFolder(name: String) {
        viewModelScope.launch {
            localRepo.createDirectory(_localPath.value, name)
                .onSuccess {
                    _uiMessage.value = "Created folder ${it.name}"
                    refreshLocalDirectory()
                }
                .onFailure { _uiMessage.value = it.message }
        }
    }

    fun deleteSelectedLocal() {
        val paths = _localSelectedPaths.value.toList()
        if (paths.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            for (p in paths) {
                if (localRepo.deletePath(p).isSuccess) count++
            }
            _localSelectedPaths.value = emptySet()
            _uiMessage.value = "Deleted $count local item(s)"
            refreshLocalDirectory()
        }
    }

    // S3 Navigation & Operations
    fun navigateS3(prefix: String) {
        _s3Prefix.value = prefix
        _s3SelectedKeys.value = emptySet()
        refreshS3Objects()
    }

    fun navigateS3Up() {
        val current = _s3Prefix.value.trimEnd('/')
        if (current.isEmpty()) return
        val lastSlash = current.lastIndexOf('/')
        val parent = if (lastSlash <= 0) "" else current.substring(0, lastSlash + 1)
        navigateS3(parent)
    }

    fun refreshS3Objects() {
        viewModelScope.launch {
            val active = connectionRepo.getActive()
            if (active == null) {
                _s3Items.value = emptyList()
                _s3Error.value = null
                return@launch
            }
            _s3Loading.value = true
            _s3Error.value = null
            try {
                val list = s3Client.listAllObjects(
                    connection = active,
                    prefix = _s3Prefix.value,
                    profile = networkStatus.value.profile
                )
                // Enrich small pages or detect encryption badges via HEAD on demand or filename/cache
                _s3Items.value = list
                connectionRepo.checkHealth(active, networkStatus.value.profile)
            } catch (t: Throwable) {
                _s3Error.value = t.message ?: "Failed to list bucket objects"
            } finally {
                _s3Loading.value = false
            }
        }
    }

    fun inspectS3ObjectMetadata(item: S3ObjectItem, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val active = connectionRepo.getActive() ?: return@launch
            try {
                val head = s3Client.headObject(active, item.key, networkStatus.value.profile)
                val encLine = if (head.isEncrypted) {
                    "Encrypted: Yes (${head.algorithm?.displayName ?: "Unknown"}, FP: ${head.keyFingerprint ?: "-"})"
                } else {
                    "Encrypted: Plaintext"
                }
                val origLine = head.originalSize?.let { "\nOriginal Size: $it bytes" } ?: ""
                onResult(
                    "Key: ${item.key}\nSize: ${head.contentLength} bytes$origLine\nETag: ${head.eTag}\nContent-Type: ${head.contentType}\n$encLine"
                )
            } catch (t: Throwable) {
                onResult("Failed to inspect object: ${t.message}")
            }
        }
    }

    fun toggleS3Selection(key: String) {
        val current = _s3SelectedKeys.value.toMutableSet()
        if (!current.add(key)) current.remove(key)
        _s3SelectedKeys.value = current
    }

    fun clearS3Selection() {
        _s3SelectedKeys.value = emptySet()
    }

    fun createS3Folder(name: String) {
        val clean = name.trim().trim('/')
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val active = connectionRepo.getActive() ?: return@launch
            runCatching {
                s3Client.createFolder(active, "${_s3Prefix.value}$clean/", networkStatus.value.profile)
            }.onSuccess {
                _uiMessage.value = "Created S3 folder $clean/"
                refreshS3Objects()
            }.onFailure {
                _uiMessage.value = it.message ?: "Failed to create folder"
            }
        }
    }

    fun renameS3Object(item: S3ObjectItem, newName: String) {
        val clean = newName.trim().trim('/')
        if (clean.isEmpty() || item.isFolder) return
        viewModelScope.launch {
            val active = connectionRepo.getActive() ?: return@launch
            val parentPrefix = item.key.substringBeforeLast('/', "")
            val destKey = if (parentPrefix.isEmpty()) clean else "$parentPrefix/$clean"
            runCatching {
                s3Client.renameObject(active, item.key, destKey, networkStatus.value.profile)
            }.onSuccess {
                _uiMessage.value = "Renamed to $clean"
                refreshS3Objects()
            }.onFailure {
                _uiMessage.value = it.message ?: "Rename failed"
            }
        }
    }

    fun deleteSelectedS3Objects() {
        val keys = _s3SelectedKeys.value.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            val active = connectionRepo.getActive() ?: return@launch
            var deleted = 0
            for (k in keys) {
                if (runCatching { s3Client.deleteObject(active, k, networkStatus.value.profile) }.isSuccess) {
                    deleted++
                }
            }
            _s3SelectedKeys.value = emptySet()
            _uiMessage.value = "Deleted $deleted S3 object(s)"
            refreshS3Objects()
        }
    }

    // Transfers: Upload & Download (including recursive folder upload!)
    fun uploadSelectedLocal() {
        val paths = _localSelectedPaths.value.toList()
        if (paths.isEmpty()) return
        uploadLocalPaths(paths)
        _localSelectedPaths.value = emptySet()
    }

    fun uploadLocalPaths(paths: List<String>) {
        viewModelScope.launch {
            val active = connectionRepo.getActive()
            if (active == null) {
                _uiMessage.value = "Configure and select an S3 connection first"
                return@launch
            }
            var enqueued = 0
            val basePrefix = _s3Prefix.value
            withContext(Dispatchers.IO) {
                for (path in paths) {
                    val file = File(path)
                    if (!file.exists()) continue
                    if (file.isFile) {
                        transferEngine.enqueueUpload(active, file, basePrefix)
                        enqueued++
                    } else if (file.isDirectory) {
                        val rootParent = file.parentFile?.absolutePath ?: ""
                        file.walkTopDown().filter { it.isFile }.forEach { child ->
                            val relDir = child.parentFile?.absolutePath
                                ?.removePrefix(rootParent)
                                ?.trimStart('/')
                                ?.let { if (it.isEmpty()) "" else "$it/" }
                                ?: ""
                            transferEngine.enqueueUpload(active, child, "$basePrefix$relDir")
                            enqueued++
                        }
                    }
                }
            }
            _uiMessage.value = "Queued $enqueued upload(s)"
        }
    }

    fun downloadSelectedS3() {
        val keys = _s3SelectedKeys.value
        val items = _s3Items.value.filter { it.key in keys }
        if (items.isEmpty()) return
        downloadS3Items(items)
        _s3SelectedKeys.value = emptySet()
    }

    fun downloadS3Items(items: List<S3ObjectItem>) {
        viewModelScope.launch {
            val active = connectionRepo.getActive()
            if (active == null) {
                _uiMessage.value = "No active S3 connection"
                return@launch
            }
            val destDir = File(_localPath.value)
            var enqueued = 0
            for (item in items) {
                if (item.isFolder) {
                    // Expand folder recursively
                    val folderItems = collectFolderObjects(active, item.key)
                    for (sub in folderItems) {
                        val rel = sub.key.removePrefix(item.key.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" })
                        val targetFile = File(destDir, rel)
                        targetFile.parentFile?.mkdirs()
                        transferEngine.enqueueDownload(
                            connection = active,
                            s3Key = sub.key,
                            fileName = targetFile.name,
                            localDirectory = targetFile.parentFile ?: destDir,
                            knownSize = sub.size,
                            knownEncrypted = sub.isEncrypted
                        )
                        enqueued++
                    }
                } else {
                    transferEngine.enqueueDownload(
                        connection = active,
                        s3Key = item.key,
                        fileName = item.name,
                        localDirectory = destDir,
                        knownSize = item.size,
                        knownEncrypted = item.isEncrypted
                    )
                    enqueued++
                }
            }
            _uiMessage.value = "Queued $enqueued download(s) to ${destDir.name}"
        }
    }

    private suspend fun collectFolderObjects(connection: S3Connection, prefix: String): List<S3ObjectItem> {
        val result = mutableListOf<S3ObjectItem>()
        val children = s3Client.listAllObjects(connection, prefix, networkStatus.value.profile)
        for (c in children) {
            if (c.isFolder) {
                result.addAll(collectFolderObjects(connection, c.key))
            } else {
                result.add(c)
            }
        }
        return result
    }

    fun pauseTransfer(id: String) = transferEngine.pauseTransfer(id)
    fun resumeTransfer(id: String) = transferEngine.resumeTransfer(id)
    fun cancelTransfer(id: String) = transferEngine.cancelTransfer(id)
    fun pauseAllTransfers() = transferEngine.pauseAll()
    fun clearTransferHistory() = transferEngine.clearHistory()

    // Connection Management
    fun saveConnection(connection: S3Connection) {
        viewModelScope.launch {
            val saved = connectionRepo.saveConnection(connection)
            _uiMessage.value = "Saved connection '${saved.name}'"
            if (saved.isActive) {
                _s3Prefix.value = ""
                refreshS3Objects()
            }
        }
    }

    fun activateConnection(id: String) {
        viewModelScope.launch {
            connectionRepo.setActive(id)
            _s3Prefix.value = ""
            refreshS3Objects()
        }
    }

    fun renameConnection(id: String, newName: String) {
        viewModelScope.launch {
            connectionRepo.renameConnection(id, newName)
            _uiMessage.value = "Renamed connection to '$newName'"
        }
    }

    fun duplicateConnection(id: String) {
        viewModelScope.launch {
            val dup = connectionRepo.duplicateConnection(id)
            if (dup != null) _uiMessage.value = "Duplicated '${dup.name}'"
        }
    }

    fun deleteConnection(id: String) {
        viewModelScope.launch {
            connectionRepo.deleteConnection(id)
            _uiMessage.value = "Connection removed"
            refreshS3Objects()
        }
    }

    fun testConnection(connection: S3Connection) {
        viewModelScope.launch {
            _testConnectionResult.value = "Testing ${connection.endpointDisplay()}..."
            connectionRepo.checkHealth(connection, networkStatus.value.profile)
                .onSuccess { ms ->
                    _testConnectionResult.value = "Connected to '${connection.bucket}' in ${ms}ms"
                }
                .onFailure { err ->
                    _testConnectionResult.value = "Connection failed: ${err.message}"
                }
        }
    }

    // Encryption & Key Management
    fun setEncryptionEnabled(enabled: Boolean) {
        keyManager.setEncryptionEnabled(enabled)
    }

    fun setEncryptionAlgorithm(algorithm: EncryptionAlgorithm) {
        keyManager.setAlgorithm(algorithm)
    }

    fun generateNewEncryptionKey(label: String) {
        val created = keyManager.generateNewKey(label)
        _uiMessage.value = "Generated key '${created.label}' (FP: ${created.fingerprint})"
    }

    fun importEncryptionKey(rawKey: String, label: String): Result<SavedEncryptionKey> {
        val res = keyManager.importKey(rawKey, label, setAsPrimary = true)
        res.onSuccess {
            _uiMessage.value = "Restored key '${it.label}' (FP: ${it.fingerprint})"
        }
        return res
    }

    fun setPrimaryEncryptionKey(fingerprint: String) = keyManager.setPrimaryKey(fingerprint)
    fun renameEncryptionKey(fingerprint: String, label: String) = keyManager.renameKey(fingerprint, label)
    fun deleteEncryptionKey(fingerprint: String) = keyManager.deleteKey(fingerprint)

    // Settings & Services
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val prev = settingsRepo.settings.value
        settingsRepo.update(transform)
        val next = settingsRepo.settings.value
        if (prev.floatingOverlayEnabled != next.floatingOverlayEnabled) {
            if (next.floatingOverlayEnabled) {
                FloatingSpeedOverlayService.start(app)
            } else {
                FloatingSpeedOverlayService.stop(app)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun markOnboardingCompleted() = updateSettings { it.copy(onboardingCompleted = true) }
}
