package com.s3fs.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.ConnectionHealth
import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.NetworkProfile
import com.s3fs.android.data.model.NetworkStatus
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.ui.theme.S3Amber
import com.s3fs.android.ui.theme.S3Coral
import com.s3fs.android.ui.theme.S3Emerald
import com.s3fs.android.ui.theme.S3Teal
import com.s3fs.android.util.Formatters
import com.s3fs.android.util.PermissionStatusSnapshot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusHeaderBar(
    activeConnection: S3Connection?,
    networkStatus: NetworkStatus,
    encryptionEnabled: Boolean,
    algorithm: EncryptionAlgorithm,
    upBps: Long,
    downBps: Long,
    onEncryptionClick: () -> Unit,
    onConnectionClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Active S3 Connection Pill
            val healthColor = when (activeConnection?.health) {
                ConnectionHealth.CONNECTED -> S3Emerald
                ConnectionHealth.DEGRADED -> S3Amber
                ConnectionHealth.UNREACHABLE -> S3Coral
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            StatusPill(
                icon = if (activeConnection?.health == ConnectionHealth.UNREACHABLE) {
                    Icons.Rounded.CloudOff
                } else {
                    Icons.Rounded.CloudDone
                },
                iconTint = healthColor,
                text = if (activeConnection != null) {
                    val lat = activeConnection.lastLatencyMs?.let { " • ${it}ms" } ?: ""
                    "${activeConnection.name} (${activeConnection.bucket})$lat"
                } else {
                    "No S3 Connection"
                },
                onClick = onConnectionClick
            )

            // Network Profile Pill
            val netColor = if (networkStatus.isConnected) S3Teal else S3Coral
            StatusPill(
                icon = Icons.Rounded.Wifi,
                iconTint = netColor,
                text = if (networkStatus.isConnected) {
                    "${networkStatus.profile.label} • ${networkStatus.profile.maxConcurrency}x"
                } else {
                    "Offline"
                }
            )

            // Encryption Pill
            StatusPill(
                icon = if (encryptionEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                iconTint = if (encryptionEnabled) S3Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                text = if (encryptionEnabled) "Enc: ${algorithm.shortName}" else "Plaintext Mode",
                onClick = onEncryptionClick
            )

            // Live throughput pill when active
            if (upBps > 0L || downBps > 0L) {
                StatusPill(
                    icon = Icons.Rounded.Speed,
                    iconTint = S3Teal,
                    text = "↑ ${Formatters.formatSpeed(upBps)}  ↓ ${Formatters.formatSpeed(downBps)}"
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    onClick: (() -> Unit)? = null
) {
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(15.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onRequest: () -> Unit
) {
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
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (granted) S3Emerald.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (granted) S3Emerald else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Allowed",
                        tint = S3Emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Allowed", style = MaterialTheme.typography.labelMedium, color = S3Emerald)
                }
            } else {
                OutlinedButton(onClick = onRequest) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun PermissionOnboardingDialog(
    permissions: PermissionStatusSnapshot,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestStorage: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Optimize S3FS for Android", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Allow these system capabilities so S3FS can browse local directories, maintain maximum 5G/Wi-Fi multipart speeds in the background, and recover from network drops.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PermissionRowItem(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Local Storage Access",
                    description = "Browse device folders to upload/download like s3fs.",
                    granted = permissions.storageGranted,
                    actionLabel = "Allow",
                    onRequest = onRequestStorage
                )
                PermissionRowItem(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Transfer Notifications",
                    description = "Show live speed, duration, and background progress.",
                    granted = permissions.notificationsGranted,
                    actionLabel = "Allow",
                    onRequest = onRequestNotifications
                )
                PermissionRowItem(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Unrestricted Background",
                    description = "Disable battery optimization so large uploads aren't killed.",
                    granted = permissions.batteryOptimizationIgnored,
                    actionLabel = "Optimize",
                    onRequest = onRequestBatteryOptimization
                )
                PermissionRowItem(
                    icon = Icons.Rounded.Layers,
                    title = "Display Over Other Apps",
                    description = "Optional floating real-time Up/Down speed HUD.",
                    granted = permissions.overlayGranted,
                    actionLabel = "Enable",
                    onRequest = onRequestOverlay
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(if (permissions.allRecommendedGranted) "Continue" else "Done for Now")
            }
        }
    )
}

@Composable
fun ConnectionEditorDialog(
    initial: S3Connection?,
    onDismiss: () -> Unit,
    onSave: (S3Connection) -> Unit,
    onTest: (S3Connection) -> Unit,
    testResult: String?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var portStr by remember { mutableStateOf((initial?.port ?: 443).toString()) }
    var useHttps by remember { mutableStateOf(initial?.useHttps ?: true) }
    var pathStyle by remember { mutableStateOf(initial?.pathStyle ?: true) }
    var region by remember { mutableStateOf(initial?.region ?: "us-east-1") }
    var bucket by remember { mutableStateOf(initial?.bucket ?: "") }
    var accessKey by remember { mutableStateOf(initial?.accessKey ?: "") }
    var secretKey by remember { mutableStateOf(initial?.secretKey ?: "") }
    var showSecret by remember { mutableStateOf(false) }

    fun buildCandidate(): S3Connection {
        val parsedPort = portStr.toIntOrNull() ?: if (useHttps) 443 else 80
        return S3Connection(
            id = initial?.id ?: "",
            name = name.ifBlank { bucket.ifBlank { host } },
            host = host.trim(),
            port = parsedPort,
            useHttps = useHttps,
            pathStyle = pathStyle,
            region = region.trim().ifEmpty { "us-east-1" },
            bucket = bucket.trim(),
            accessKey = accessKey.trim(),
            secretKey = secretKey.trim(),
            isActive = initial?.isActive ?: true,
            createdAt = initial?.createdAt ?: System.currentTimeMillis()
        )
    }

    val isValid = host.isNotBlank() && bucket.isNotBlank() && accessKey.isNotBlank() && secretKey.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "Add S3 Connection" else "Edit '${initial.name}'")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Connection Name") },
                    placeholder = { Text("e.g. Home MinIO, Prod Backups") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Server IP or Domain *") },
                        placeholder = { Text("s3.example.com or 192.168.1.50") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = portStr,
                        onValueChange = { input -> portStr = input.filter { it.isDigit() } },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.width(96.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = region,
                        onValueChange = { region = it },
                        label = { Text("Region") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = bucket,
                        onValueChange = { bucket = it },
                        label = { Text("Bucket Name *") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = accessKey,
                    onValueChange = { accessKey = it },
                    label = { Text("Access Key *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = secretKey,
                    onValueChange = { secretKey = it },
                    label = { Text("Secret Key *") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle secret visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Use HTTPS (TLS)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = useHttps,
                        onCheckedChange = {
                            useHttps = it
                            if (portStr == "443" && !it) portStr = "9000"
                            if (portStr == "9000" && it) portStr = "443"
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Path-Style URL", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Recommended for MinIO, Ceph, SeaweedFS & LAN IPs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = pathStyle, onCheckedChange = { pathStyle = it })
                }

                if (!testResult.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = testResult,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = isValid,
                    onClick = { onTest(buildCandidate()) }
                ) {
                    Text("Test")
                }
                Button(
                    enabled = isValid,
                    onClick = { onSave(buildCandidate()) }
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmLabel: String = "Confirm",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
