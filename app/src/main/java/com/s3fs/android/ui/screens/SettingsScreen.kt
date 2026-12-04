package com.s3fs.android.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.NetworkStatus
import com.s3fs.android.data.repository.AppSettings
import com.s3fs.android.data.repository.ThemeMode
import com.s3fs.android.ui.components.PermissionRowItem
import com.s3fs.android.util.PermissionStatusSnapshot
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    permissions: PermissionStatusSnapshot,
    networkStatus: NetworkStatus,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestStorage: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Settings & System Optimization", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Configure permissions, background execution, 5G/Wi-Fi/LAN parallel tuning, and appearance.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // System Permissions & Background Execution
        item {
            Text("Android Permissions & Background Reliability", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PermissionRowItem(
                    icon = Icons.Rounded.FolderOpen,
                    title = "All Files / Local Directory Access",
                    description = "Browse device directories to upload/download directly.",
                    granted = permissions.storageGranted,
                    actionLabel = "Allow",
                    onRequest = onRequestStorage
                )
                PermissionRowItem(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Transfer Notifications",
                    description = "Required for background foreground-service transfer progress.",
                    granted = permissions.notificationsGranted,
                    actionLabel = "Allow",
                    onRequest = onRequestNotifications
                )
                PermissionRowItem(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Ignore Battery Optimization",
                    description = "Prevents Android Doze from throttling or killing large transfers.",
                    granted = permissions.batteryOptimizationIgnored,
                    actionLabel = "Allow",
                    onRequest = onRequestBatteryOptimization
                )
                PermissionRowItem(
                    icon = Icons.Rounded.Layers,
                    title = "Display Over Other Apps",
                    description = "Allows floating real-time Up/Down speed HUD over other apps.",
                    granted = permissions.overlayGranted,
                    actionLabel = "Allow",
                    onRequest = onRequestOverlay
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show Floating Speed HUD", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (permissions.overlayGranted) "Draggable overlay pill showing live S3 speeds"
                            else "Grant 'Display Over Other Apps' above to enable",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.floatingOverlayEnabled && permissions.overlayGranted,
                        enabled = permissions.overlayGranted,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(floatingOverlayEnabled = enabled) }
                        }
                    )
                }
            }
        }

        // Network & Multipart Tuning
        item {
            Text("Network & Multipart Parallel Engine", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Adaptive Network Optimization", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Current: ${networkStatus.profile.label} • ${networkStatus.profile.maxConcurrency}x parallel • ${networkStatus.profile.partSizeBytes / (1024 * 1024)} MiB parts",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoAdaptiveNetwork,
                            onCheckedChange = { auto ->
                                onUpdateSettings { it.copy(autoAdaptiveNetwork = auto) }
                            }
                        )
                    }

                    if (!settings.autoAdaptiveNetwork) {
                        Column {
                            Text("Manual Parallel Workers: ${settings.manualParallelParts}", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = settings.manualParallelParts.toFloat(),
                                onValueChange = { v ->
                                    onUpdateSettings { it.copy(manualParallelParts = v.roundToInt()) }
                                },
                                valueRange = 1f..16f,
                                steps = 14
                            )
                        }
                        Column {
                            Text("Multipart Chunk Size: ${settings.manualPartSizeMb} MiB", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = settings.manualPartSizeMb.toFloat(),
                                onValueChange = { v ->
                                    onUpdateSettings { it.copy(manualPartSizeMb = v.roundToInt()) }
                                },
                                valueRange = 5f..64f
                            )
                        }
                    }

                    Column {
                        Text("Max Auto-Retries on Network Drop: ${settings.maxRetries}", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = settings.maxRetries.toFloat(),
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(maxRetries = v.roundToInt()) }
                            },
                            valueRange = 1f..25f
                        )
                    }

                    Column {
                        Text("Continuous Health Check Interval: ${settings.healthCheckIntervalSec}s", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = settings.healthCheckIntervalSec.toFloat(),
                            onValueChange = { v ->
                                onUpdateSettings { it.copy(healthCheckIntervalSec = v.roundToInt()) }
                            },
                            valueRange = 5f..60f
                        )
                    }
                }
            }
        }

        // Theme Mode
        item {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                        shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size)
                    ) {
                        Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                    }
                }
            }
        }
    }
}
