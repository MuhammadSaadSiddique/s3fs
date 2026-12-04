package com.s3fs.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.s3fs.android.ui.components.PermissionOnboardingDialog
import com.s3fs.android.ui.components.StatusHeaderBar
import com.s3fs.android.ui.screens.BrowserScreen
import com.s3fs.android.ui.screens.ConnectionsScreen
import com.s3fs.android.ui.screens.EncryptionScreen
import com.s3fs.android.ui.screens.SettingsScreen
import com.s3fs.android.ui.screens.TransfersScreen
import com.s3fs.android.ui.theme.S3Teal
import com.s3fs.android.ui.theme.S3fsTheme
import java.io.File

@Composable
fun S3fsApp(
    viewModel: S3fsViewModel,
    windowSizeClass: WindowSizeClass,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestStorage: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connections by viewModel.connections.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val encryptionEnabled by viewModel.encryptionEnabled.collectAsStateWithLifecycle()
    val selectedAlgorithm by viewModel.selectedAlgorithm.collectAsStateWithLifecycle()
    val savedKeys by viewModel.savedKeys.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val totalUpBps by viewModel.totalUpBps.collectAsStateWithLifecycle()
    val totalDownBps by viewModel.totalDownBps.collectAsStateWithLifecycle()

    val localPath by viewModel.localPath.collectAsStateWithLifecycle()
    val localItems by viewModel.localItems.collectAsStateWithLifecycle()
    val localSelected by viewModel.localSelectedPaths.collectAsStateWithLifecycle()
    val localError by viewModel.localError.collectAsStateWithLifecycle()
    val localSearch by viewModel.localSearch.collectAsStateWithLifecycle()

    val s3Prefix by viewModel.s3Prefix.collectAsStateWithLifecycle()
    val s3Items by viewModel.s3Items.collectAsStateWithLifecycle()
    val s3Selected by viewModel.s3SelectedKeys.collectAsStateWithLifecycle()
    val s3Loading by viewModel.s3Loading.collectAsStateWithLifecycle()
    val s3Error by viewModel.s3Error.collectAsStateWithLifecycle()
    val s3Search by viewModel.s3Search.collectAsStateWithLifecycle()

    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val testResult by viewModel.testConnectionResult.collectAsStateWithLifecycle()

    var currentDest by rememberSaveable { mutableStateOf(AppDestination.BROWSER) }
    val snackbarHostState = remember { SnackbarHostState() }

    val activeConnection = remember(connections) {
        connections.firstOrNull { it.isActive } ?: connections.firstOrNull()
    }
    val activeTransfersCount = remember(transfers) {
        transfers.count { it.status.isActive }
    }

    val isExpandedWidth = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded
    val useNavRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    S3fsTheme(themeMode = settings.themeMode) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentDest == dest,
                                onClick = { currentDest = dest },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        activeTransfersCount = activeTransfersCount
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        header = {
                            Text(
                                "S3FS",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = S3Teal,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    ) {
                        AppDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentDest == dest,
                                onClick = { currentDest = dest },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        activeTransfersCount = activeTransfersCount
                                    )
                                },
                                label = { Text(dest.label) }
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    StatusHeaderBar(
                        activeConnection = activeConnection,
                        networkStatus = networkStatus,
                        encryptionEnabled = encryptionEnabled,
                        algorithm = selectedAlgorithm,
                        upBps = totalUpBps,
                        downBps = totalDownBps,
                        onEncryptionClick = { currentDest = AppDestination.ENCRYPTION },
                        onConnectionClick = { currentDest = AppDestination.CONNECTIONS }
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentDest) {
                            AppDestination.BROWSER -> BrowserScreen(
                                isDualPane = isExpandedWidth,
                                activeConnection = activeConnection,
                                localPath = localPath,
                                localItems = localItems,
                                localSelected = localSelected,
                                localError = localError,
                                localSearch = localSearch,
                                localShortcuts = viewModel.localShortcuts(),
                                onLocalSearch = viewModel::setLocalSearch,
                                onNavigateLocal = viewModel::navigateLocal,
                                onNavigateLocalUp = viewModel::navigateLocalUp,
                                onRefreshLocal = viewModel::refreshLocalDirectory,
                                onToggleLocalSelect = viewModel::toggleLocalSelection,
                                onClearLocalSelect = viewModel::clearLocalSelection,
                                onCreateLocalFolder = viewModel::createLocalFolder,
                                onDeleteSelectedLocal = viewModel::deleteSelectedLocal,
                                onUploadSelectedLocal = {
                                    viewModel.uploadSelectedLocal()
                                    currentDest = AppDestination.TRANSFERS
                                },
                                onUploadSingleLocal = { item ->
                                    viewModel.uploadLocalPaths(listOf(item.path))
                                },
                                s3Prefix = s3Prefix,
                                s3Items = s3Items,
                                s3Selected = s3Selected,
                                s3Loading = s3Loading,
                                s3Error = s3Error,
                                s3Search = s3Search,
                                onS3Search = viewModel::setS3Search,
                                onNavigateS3 = viewModel::navigateS3,
                                onNavigateS3Up = viewModel::navigateS3Up,
                                onRefreshS3 = viewModel::refreshS3Objects,
                                onToggleS3Select = viewModel::toggleS3Selection,
                                onClearS3Select = viewModel::clearS3Selection,
                                onCreateS3Folder = viewModel::createS3Folder,
                                onRenameS3Object = viewModel::renameS3Object,
                                onDeleteSelectedS3 = viewModel::deleteSelectedS3Objects,
                                onDownloadSelectedS3 = {
                                    viewModel.downloadSelectedS3()
                                    currentDest = AppDestination.TRANSFERS
                                },
                                onDownloadSingleS3 = { item ->
                                    viewModel.downloadS3Items(listOf(item))
                                },
                                onInspectS3Object = viewModel::inspectS3ObjectMetadata,
                                onOpenConnections = { currentDest = AppDestination.CONNECTIONS },
                                onRequestStoragePermission = onRequestStorage
                            )

                            AppDestination.TRANSFERS -> TransfersScreen(
                                transfers = transfers,
                                networkStatus = networkStatus,
                                totalUpBps = totalUpBps,
                                totalDownBps = totalDownBps,
                                onPause = viewModel::pauseTransfer,
                                onResume = viewModel::resumeTransfer,
                                onCancel = viewModel::cancelTransfer,
                                onPauseAll = viewModel::pauseAllTransfers,
                                onClearHistory = viewModel::clearTransferHistory
                            )

                            AppDestination.CONNECTIONS -> ConnectionsScreen(
                                connections = connections,
                                testResult = testResult,
                                onClearTestResult = viewModel::clearTestConnectionResult,
                                onSaveConnection = viewModel::saveConnection,
                                onActivate = viewModel::activateConnection,
                                onRename = viewModel::renameConnection,
                                onDuplicate = viewModel::duplicateConnection,
                                onDelete = viewModel::deleteConnection,
                                onTest = viewModel::testConnection
                            )

                            AppDestination.ENCRYPTION -> EncryptionScreen(
                                encryptionEnabled = encryptionEnabled,
                                selectedAlgorithm = selectedAlgorithm,
                                savedKeys = savedKeys,
                                onToggleEncryption = viewModel::setEncryptionEnabled,
                                onSelectAlgorithm = viewModel::setEncryptionAlgorithm,
                                onGenerateNewKey = viewModel::generateNewEncryptionKey,
                                onImportKey = viewModel::importEncryptionKey,
                                onSetPrimaryKey = viewModel::setPrimaryEncryptionKey,
                                onDeleteKey = viewModel::deleteEncryptionKey,
                                onShowMessage = viewModel::showMessage
                            )

                            AppDestination.SETTINGS -> SettingsScreen(
                                settings = settings,
                                permissions = permissions,
                                networkStatus = networkStatus,
                                onUpdateSettings = viewModel::updateSettings,
                                onRequestNotifications = onRequestNotifications,
                                onRequestBatteryOptimization = onRequestBatteryOptimization,
                                onRequestOverlay = onRequestOverlay,
                                onRequestStorage = onRequestStorage
                            )
                        }
                    }
                }
            }
        }

        if (!settings.onboardingCompleted) {
            PermissionOnboardingDialog(
                permissions = permissions,
                onRequestNotifications = onRequestNotifications,
                onRequestBatteryOptimization = onRequestBatteryOptimization,
                onRequestOverlay = onRequestOverlay,
                onRequestStorage = onRequestStorage,
                onDismiss = viewModel::markOnboardingCompleted
            )
        }
    }
}

@Composable
private fun DestinationIcon(dest: AppDestination, activeTransfersCount: Int) {
    val icon: ImageVector = when (dest) {
        AppDestination.BROWSER -> Icons.Rounded.FolderCopy
        AppDestination.TRANSFERS -> Icons.Rounded.SwapVert
        AppDestination.CONNECTIONS -> Icons.Rounded.Storage
        AppDestination.ENCRYPTION -> Icons.Rounded.Lock
        AppDestination.SETTINGS -> Icons.Rounded.Settings
    }
    if (dest == AppDestination.TRANSFERS && activeTransfersCount > 0) {
        BadgedBox(badge = { Badge { Text(activeTransfersCount.toString()) } }) {
            Icon(icon, contentDescription = dest.label)
        }
    } else {
        Icon(icon, contentDescription = dest.label)
    }
}
