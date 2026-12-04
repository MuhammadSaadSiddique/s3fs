package com.s3fs.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.NetworkStatus
import com.s3fs.android.data.model.TransferDirection
import com.s3fs.android.data.model.TransferItem
import com.s3fs.android.data.model.TransferStatus
import com.s3fs.android.ui.theme.S3Amber
import com.s3fs.android.ui.theme.S3Coral
import com.s3fs.android.ui.theme.S3Emerald
import com.s3fs.android.ui.theme.S3Indigo
import com.s3fs.android.ui.theme.S3Teal
import com.s3fs.android.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransfersScreen(
    transfers: List<TransferItem>,
    networkStatus: NetworkStatus,
    totalUpBps: Long,
    totalDownBps: Long,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onPauseAll: () -> Unit,
    onClearHistory: () -> Unit
) {
    val activeCount = transfers.count { it.status.isActive }
    val completedCount = transfers.count { it.status == TransferStatus.COMPLETED }

    Column(modifier = Modifier.fillMaxSize()) {
        // Global Live Telemetry Header
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Speed, null, tint = S3Teal)
                        Spacer(Modifier.width(8.dp))
                        Text("Live Throughput", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "${networkStatus.profile.label} (${networkStatus.profile.maxConcurrency}x parts)",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (networkStatus.isConnected) S3Teal else S3Coral
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricBlock("Upload Speed", Formatters.formatSpeed(totalUpBps), S3Teal)
                    MetricBlock("Download Speed", Formatters.formatSpeed(totalDownBps), S3Indigo)
                    MetricBlock("Active", activeCount.toString(), S3Amber)
                    MetricBlock("Completed", completedCount.toString(), S3Emerald)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activeCount > 0) {
                        OutlinedButton(onClick = onPauseAll) {
                            Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause All")
                        }
                    }
                    if (transfers.any { it.status.isTerminal }) {
                        OutlinedButton(onClick = onClearHistory) {
                            Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear Finished")
                        }
                    }
                }
            }
        }

        if (transfers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(Icons.Rounded.SwapVert, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(52.dp))
                    Text("No Transfers Yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Select local files to upload or S3 objects to download from the Browser tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(transfers, key = { it.id }) { item ->
                    TransferCard(
                        item = item,
                        onPause = { onPause(item.id) },
                        onResume = { onResume(item.id) },
                        onCancel = { onCancel(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBlock(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferCard(
    item: TransferItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val statusColor = when (item.status) {
        TransferStatus.RUNNING -> S3Teal
        TransferStatus.COMPLETED -> S3Emerald
        TransferStatus.WAITING_NETWORK, TransferStatus.RETRYING, TransferStatus.PAUSED -> S3Amber
        TransferStatus.FAILED, TransferStatus.CANCELLED -> S3Coral
        TransferStatus.QUEUED -> MaterialTheme.colorScheme.secondary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (item.direction == TransferDirection.UPLOAD) {
                        Icons.Rounded.CloudUpload
                    } else {
                        Icons.Rounded.CloudDownload
                    },
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            item.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.encrypted) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Encrypted", tint = S3Emerald, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        "${item.connectionName} • ${item.s3Key}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Controls
                when (item.status) {
                    TransferStatus.RUNNING, TransferStatus.QUEUED, TransferStatus.RETRYING, TransferStatus.WAITING_NETWORK -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = S3Coral)
                        }
                    }
                    TransferStatus.PAUSED, TransferStatus.FAILED -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                if (item.status == TransferStatus.FAILED) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                                contentDescription = "Resume / Retry",
                                tint = S3Teal
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = S3Coral)
                        }
                    }
                    TransferStatus.COMPLETED -> {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Completed", tint = S3Emerald)
                    }
                    TransferStatus.CANCELLED -> {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = "Cancelled", tint = S3Coral)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { item.progress },
                color = statusColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        item.status.name.replace('_', ' '),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    "${Formatters.formatBytes(item.bytesTransferred)} / ${Formatters.formatBytes(item.totalBytes)} (${(item.progress * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    "Live: ${Formatters.formatSpeed(item.realtimeSpeedBps)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = S3Teal
                )
                Text(
                    "Avg: ${Formatters.formatSpeed(item.averageSpeedBps)}",
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    "Duration: ${Formatters.formatDuration(item.elapsedMs)}",
                    style = MaterialTheme.typography.labelSmall
                )
                if (item.etaMs > 0L && item.status == TransferStatus.RUNNING) {
                    Text(
                        "ETA: ${Formatters.formatDuration(item.etaMs)}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (item.totalParts > 1) {
                    Text(
                        "Parts: ${item.completedParts}/${item.totalParts} (${item.activeParallelWorkers} active)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                if (item.encryptionAlgo != null) {
                    Text(
                        item.encryptionAlgo.shortName,
                        style = MaterialTheme.typography.labelSmall,
                        color = S3Emerald
                    )
                }
            }

            if (!item.errorMessage.isNullOrBlank()) {
                Text(
                    item.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == TransferStatus.FAILED) S3Coral else S3Amber
                )
            }
        }
    }
}
