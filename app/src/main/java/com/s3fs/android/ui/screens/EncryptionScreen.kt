package com.s3fs.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.SavedEncryptionKey
import com.s3fs.android.ui.theme.S3Amber
import com.s3fs.android.ui.theme.S3Coral
import com.s3fs.android.ui.theme.S3Emerald
import com.s3fs.android.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EncryptionScreen(
    encryptionEnabled: Boolean,
    selectedAlgorithm: EncryptionAlgorithm,
    savedKeys: List<SavedEncryptionKey>,
    onToggleEncryption: (Boolean) -> Unit,
    onSelectAlgorithm: (EncryptionAlgorithm) -> Unit,
    onGenerateNewKey: (String) -> Unit,
    onImportKey: (String, String) -> Result<SavedEncryptionKey>,
    onSetPrimaryKey: (String) -> Unit,
    onDeleteKey: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var revealPrimaryKey by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showGenerateDialog by remember { mutableStateOf(false) }

    val primaryKey = savedKeys.firstOrNull { it.isPrimary } ?: savedKeys.firstOrNull()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("On-Device Encryption", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Files are encrypted locally before multipart upload and automatically decrypted on download using your saved local keyring.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Master Enable / Disable Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (encryptionEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    }
                ),
                border = BorderStroke(
                    1.dp,
                    if (encryptionEnabled) S3Emerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (encryptionEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (encryptionEnabled) S3Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (encryptionEnabled) "Client-Side Encryption Enabled" else "Encryption Disabled (Plaintext Uploads)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            if (encryptionEnabled) {
                                "New uploads use ${selectedAlgorithm.displayName}. Encrypted downloads always auto-decrypt."
                            } else {
                                "Uploads go as plain files. Encrypted files in your bucket still auto-decrypt on download."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = encryptionEnabled,
                        onCheckedChange = onToggleEncryption
                    )
                }
            }
        }

        // Algorithm Picker
        item {
            Text("Encryption Algorithm", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EncryptionAlgorithm.entries.forEach { algo ->
                    val selected = algo == selectedAlgorithm
                    Card(
                        onClick = { onSelectAlgorithm(algo) },
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) Color(algo.badgeColorHex) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectAlgorithm(algo) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(algo.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    algo.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Active Backup / Copy Key Card
        item {
            Text("Recovery & Backup Key", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = BorderStroke(1.dp, S3Amber.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (primaryKey != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, null, tint = S3Amber)
                                Spacer(Modifier.width(8.dp))
                                Text("${primaryKey.label} • FP: ${primaryKey.fingerprint}", style = MaterialTheme.typography.titleSmall)
                            }
                            IconButton(onClick = { revealPrimaryKey = !revealPrimaryKey }) {
                                Icon(
                                    if (revealPrimaryKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Show/hide key"
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (revealPrimaryKey) {
                                    primaryKey.encodedKey
                                } else {
                                    "S3FS-KEY-V1-••••••••••••••••••••••••••••••••••••"
                                },
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Save this key in a password manager or offline backup. Without it, encrypted S3 objects cannot be decrypted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = S3Amber
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(primaryKey.encodedKey))
                                    onShowMessage("Encryption key copied to clipboard")
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy Key")
                            }
                            OutlinedButton(onClick = { showGenerateDialog = true }) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New Key")
                            }
                            OutlinedButton(onClick = { showImportDialog = true }) {
                                Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore Key")
                            }
                        }
                    } else {
                        Text(
                            "No encryption key generated yet. Enable encryption above or generate/restore a key below.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showGenerateDialog = true }) {
                                Text("Generate Key")
                            }
                            OutlinedButton(onClick = { showImportDialog = true }) {
                                Text("Restore Key")
                            }
                        }
                    }
                }
            }
        }

        // Keyring History
        if (savedKeys.isNotEmpty()) {
            item {
                Text("Saved Keyring (${savedKeys.size})", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Older keys remain available so previously encrypted files still decrypt automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(savedKeys, key = { it.fingerprint }) { key ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(key.label, fontWeight = FontWeight.SemiBold)
                                if (key.isPrimary) {
                                    Text(
                                        "PRIMARY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = S3Emerald
                                    )
                                }
                            }
                            Text(
                                "Fingerprint: ${key.fingerprint} • Added ${Formatters.formatTimestamp(key.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!key.isPrimary) {
                            TextButton(onClick = { onSetPrimaryKey(key.fingerprint) }) {
                                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Use")
                            }
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(key.encodedKey))
                                onShowMessage("Copied key ${key.fingerprint}")
                            }
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy key")
                        }
                        IconButton(onClick = { onDeleteKey(key.fingerprint) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete key", tint = S3Coral)
                        }
                    }
                }
            }
        }
    }

    if (showGenerateDialog) {
        var label by remember { mutableStateOf("Key ${savedKeys.size + 1}") }
        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            title = { Text("Generate New 256-bit Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "A new cryptographically random 256-bit key will become primary. Previous keys stay in your keyring so old files still decrypt.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Key Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onGenerateNewKey(label)
                        showGenerateDialog = false
                    }
                ) { Text("Generate") }
            },
            dismissButton = {
                TextButton(onClick = { showGenerateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showImportDialog) {
        var rawKey by remember { mutableStateOf("") }
        var label by remember { mutableStateOf("Restored Key") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Restore / Import Encryption Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste an S3FS-KEY-V1-... string, 256-bit Base64 key, or 64-character Hex key.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Key Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rawKey,
                        onValueChange = {
                            rawKey = it
                            errorMsg = null
                        },
                        label = { Text("Key Value") },
                        placeholder = { Text("S3FS-KEY-V1-...") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = S3Coral, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = rawKey.isNotBlank(),
                    onClick = {
                        onImportKey(rawKey, label)
                            .onSuccess { showImportDialog = false }
                            .onFailure { errorMsg = it.message ?: "Invalid key format" }
                    }
                ) { Text("Restore Key") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}
