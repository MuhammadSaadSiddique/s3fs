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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.ConnectionHealth
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.ui.components.ConnectionEditorDialog
import com.s3fs.android.ui.components.TextInputDialog
import com.s3fs.android.ui.theme.S3Amber
import com.s3fs.android.ui.theme.S3Coral
import com.s3fs.android.ui.theme.S3Emerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionsScreen(
    connections: List<S3Connection>,
    testResult: String?,
    onClearTestResult: () -> Unit,
    onSaveConnection: (S3Connection) -> Unit,
    onActivate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onTest: (S3Connection) -> Unit
) {
    var editingConnection by remember { mutableStateOf<S3Connection?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var renamingConnection by remember { mutableStateOf<S3Connection?>(null) }
    var deletingConnection by remember { mutableStateOf<S3Connection?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("S3 Connections", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Manage buckets, endpoints, ports, and credentials",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = {
                    onClearTestResult()
                    showAddDialog = true
                }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Connection")
            }
        }

        if (connections.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp)
                    )
                    Text("No S3 Storage Configured", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Add your S3-compatible server (AWS, MinIO, Ceph, Garage, Wasabi, SeaweedFS) to start browsing and transferring files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { showAddDialog = true }) {
                        Text("Create First Connection")
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(connections, key = { it.id }) { conn ->
                    val border = if (conn.isActive) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (conn.isActive) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        border = border,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(conn.name, style = MaterialTheme.typography.titleMedium)
                                        if (conn.isActive) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    "ACTIVE",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        conn.endpointDisplay(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "Region: ${conn.region} • ${if (conn.pathStyle) "Path-style" else "Virtual-host"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                val healthColor = when (conn.health) {
                                    ConnectionHealth.CONNECTED -> S3Emerald
                                    ConnectionHealth.DEGRADED -> S3Amber
                                    ConnectionHealth.UNREACHABLE -> S3Coral
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        conn.health.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = healthColor
                                    )
                                    conn.lastLatencyMs?.let {
                                        Text("${it} ms", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }

                            if (!conn.lastError.isNullOrBlank() && conn.health == ConnectionHealth.UNREACHABLE) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    conn.lastError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = S3Coral
                                )
                            }

                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!conn.isActive) {
                                    Button(onClick = { onActivate(conn.id) }) {
                                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Connect")
                                    }
                                }
                                OutlinedButton(onClick = { onTest(conn) }) {
                                    Icon(Icons.Rounded.NetworkCheck, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ping")
                                }
                                OutlinedButton(onClick = { renamingConnection = conn }) {
                                    Icon(Icons.Rounded.DriveFileRenameOutline, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rename")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onClearTestResult()
                                        editingConnection = conn
                                    }
                                ) {
                                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit")
                                }
                                IconButton(onClick = { onDuplicate(conn.id) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate connection")
                                }
                                IconButton(onClick = { deletingConnection = conn }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove connection", tint = S3Coral)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        ConnectionEditorDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = {
                onSaveConnection(it)
                showAddDialog = false
            },
            onTest = onTest,
            testResult = testResult
        )
    }

    editingConnection?.let { conn ->
        ConnectionEditorDialog(
            initial = conn,
            onDismiss = { editingConnection = null },
            onSave = {
                onSaveConnection(it)
                editingConnection = null
            },
            onTest = onTest,
            testResult = testResult
        )
    }

    renamingConnection?.let { conn ->
        TextInputDialog(
            title = "Rename Connection",
            label = "New Name",
            initialValue = conn.name,
            confirmLabel = "Rename",
            onDismiss = { renamingConnection = null },
            onConfirm = { newName ->
                onRename(conn.id, newName)
                renamingConnection = null
            }
        )
    }

    deletingConnection?.let { conn ->
        AlertDialog(
            onDismissRequest = { deletingConnection = null },
            title = { Text("Remove '${conn.name}'?") },
            text = { Text("This removes the saved connection and its secret key from this device. Remote S3 files are not deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(conn.id)
                        deletingConnection = null
                    }
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { deletingConnection = null }) { Text("Cancel") }
            }
        )
    }
}
