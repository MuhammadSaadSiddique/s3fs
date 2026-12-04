package com.s3fs.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.s3fs.android.data.model.LocalFileItem
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.data.model.S3ObjectItem
import com.s3fs.android.ui.components.TextInputDialog
import com.s3fs.android.ui.theme.S3Amber
import com.s3fs.android.ui.theme.S3Coral
import com.s3fs.android.ui.theme.S3Emerald
import com.s3fs.android.ui.theme.S3Teal
import com.s3fs.android.util.Formatters
import java.io.File

@Composable
fun BrowserScreen(
    isDualPane: Boolean,
    activeConnection: S3Connection?,
    localPath: String,
    localItems: List<LocalFileItem>,
    localSelected: Set<String>,
    localError: String?,
    localSearch: String,
    localShortcuts: List<Pair<String, File>>,
    onLocalSearch: (String) -> Unit,
    onNavigateLocal: (String) -> Unit,
    onNavigateLocalUp: () -> Unit,
    onRefreshLocal: () -> Unit,
    onToggleLocalSelect: (String) -> Unit,
    onClearLocalSelect: () -> Unit,
    onCreateLocalFolder: (String) -> Unit,
    onDeleteSelectedLocal: () -> Unit,
    onUploadSelectedLocal: () -> Unit,
    onUploadSingleLocal: (LocalFileItem) -> Unit,
    s3Prefix: String,
    s3Items: List<S3ObjectItem>,
    s3Selected: Set<String>,
    s3Loading: Boolean,
    s3Error: String?,
    s3Search: String,
    onS3Search: (String) -> Unit,
    onNavigateS3: (String) -> Unit,
    onNavigateS3Up: () -> Unit,
    onRefreshS3: () -> Unit,
    onToggleS3Select: (String) -> Unit,
    onClearS3Select: () -> Unit,
    onCreateS3Folder: (String) -> Unit,
    onRenameS3Object: (S3ObjectItem, String) -> Unit,
    onDeleteSelectedS3: () -> Unit,
    onDownloadSelectedS3: () -> Unit,
    onDownloadSingleS3: (S3ObjectItem) -> Unit,
    onInspectS3Object: (S3ObjectItem, (String) -> Unit) -> Unit,
    onOpenConnections: () -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    var selectedPhonePane by remember { mutableIntStateOf(1) } // 0 = Local, 1 = S3 Bucket

    if (isDualPane) {
        // Tablet / Fold / Samsung DeX Dual-Pane Commander
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                LocalBrowserPane(
                    localPath = localPath,
                    items = localItems,
                    selected = localSelected,
                    error = localError,
                    search = localSearch,
                    shortcuts = localShortcuts,
                    hasActiveS3 = activeConnection != null,
                    onSearchChange = onLocalSearch,
                    onNavigate = onNavigateLocal,
                    onNavigateUp = onNavigateLocalUp,
                    onRefresh = onRefreshLocal,
                    onToggleSelect = onToggleLocalSelect,
                    onClearSelect = onClearLocalSelect,
                    onCreateFolder = onCreateLocalFolder,
                    onDeleteSelected = onDeleteSelectedLocal,
                    onUploadSelected = onUploadSelectedLocal,
                    onUploadSingle = onUploadSingleLocal,
                    onRequestStoragePermission = onRequestStoragePermission
                )
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                S3BrowserPane(
                    activeConnection = activeConnection,
                    prefix = s3Prefix,
                    items = s3Items,
                    selected = s3Selected,
                    loading = s3Loading,
                    error = s3Error,
                    search = s3Search,
                    localDestName = File(localPath).name.ifEmpty { localPath },
                    onSearchChange = onS3Search,
                    onNavigate = onNavigateS3,
                    onNavigateUp = onNavigateS3Up,
                    onRefresh = onRefreshS3,
                    onToggleSelect = onToggleS3Select,
                    onClearSelect = onClearS3Select,
                    onCreateFolder = onCreateS3Folder,
                    onRenameObject = onRenameS3Object,
                    onDeleteSelected = onDeleteSelectedS3,
                    onDownloadSelected = onDownloadSelectedS3,
                    onDownloadSingle = onDownloadSingleS3,
                    onInspectObject = onInspectS3Object,
                    onOpenConnections = onOpenConnections
                )
            }
        }
    } else {
        // Compact / Phone Layout with clean pane switcher
        Column(modifier = Modifier.fillMaxSize()) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                SegmentedButton(
                    selected = selectedPhonePane == 0,
                    onClick = { selectedPhonePane = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Rounded.Folder, null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("Local Storage")
                }
                SegmentedButton(
                    selected = selectedPhonePane == 1,
                    onClick = { selectedPhonePane = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Rounded.Storage, null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text(activeConnection?.bucket ?: "S3 Bucket")
                }
            }

            if (selectedPhonePane == 0) {
                LocalBrowserPane(
                    localPath = localPath,
                    items = localItems,
                    selected = localSelected,
                    error = localError,
                    search = localSearch,
                    shortcuts = localShortcuts,
                    hasActiveS3 = activeConnection != null,
                    onSearchChange = onLocalSearch,
                    onNavigate = onNavigateLocal,
                    onNavigateUp = onNavigateLocalUp,
                    onRefresh = onRefreshLocal,
                    onToggleSelect = onToggleLocalSelect,
                    onClearSelect = onClearLocalSelect,
                    onCreateFolder = onCreateLocalFolder,
                    onDeleteSelected = onDeleteSelectedLocal,
                    onUploadSelected = {
                        onUploadSelectedLocal()
                    },
                    onUploadSingle = onUploadSingleLocal,
                    onRequestStoragePermission = onRequestStoragePermission
                )
            } else {
                S3BrowserPane(
                    activeConnection = activeConnection,
                    prefix = s3Prefix,
                    items = s3Items,
                    selected = s3Selected,
                    loading = s3Loading,
                    error = s3Error,
                    search = s3Search,
                    localDestName = File(localPath).name.ifEmpty { localPath },
                    onSearchChange = onS3Search,
                    onNavigate = onNavigateS3,
                    onNavigateUp = onNavigateS3Up,
                    onRefresh = onRefreshS3,
                    onToggleSelect = onToggleS3Select,
                    onClearSelect = onClearS3Select,
                    onCreateFolder = onCreateS3Folder,
                    onRenameObject = onRenameS3Object,
                    onDeleteSelected = onDeleteSelectedS3,
                    onDownloadSelected = onDownloadSelectedS3,
                    onDownloadSingle = onDownloadSingleS3,
                    onInspectObject = onInspectS3Object,
                    onOpenConnections = onOpenConnections
                )
            }
        }
    }
}

@Composable
private fun LocalBrowserPane(
    localPath: String,
    items: List<LocalFileItem>,
    selected: Set<String>,
    error: String?,
    search: String,
    shortcuts: List<Pair<String, File>>,
    hasActiveS3: Boolean,
    onSearchChange: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelect: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onUploadSelected: () -> Unit,
    onUploadSingle: (LocalFileItem) -> Unit,
    onRequestStoragePermission: () -> Unit
) {
    var showNewFolder by remember { mutableStateOf(false) }
    val filtered = remember(items, search) {
        if (search.isBlank()) items
        else items.filter { it.name.contains(search, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Pane Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Local Directory", style = MaterialTheme.typography.titleSmall, color = S3Teal)
                Text(
                    localPath,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { showNewFolder = true }) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Local Folder")
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Local")
            }
        }

        // Quick Shortcuts Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            shortcuts.forEach { (label, file) ->
                FilterChip(
                    selected = localPath == file.absolutePath,
                    onClick = { onNavigate(file.absolutePath) },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = { Text("Filter local files...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        if (selected.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${selected.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = hasActiveS3,
                        onClick = onUploadSelected,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.CloudUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload")
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDeleteSelected) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete selected", tint = S3Coral)
                    }
                    IconButton(onClick = onClearSelect) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                    }
                }
            }
        }

        if (error != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = S3Coral)
                    OutlinedButton(onClick = onRequestStoragePermission) {
                        Text("Grant All Files Access")
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filtered, key = { it.path }) { item ->
                val isChecked = item.path in selected
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.isDirectory) onNavigate(item.path) else onToggleSelect(item.path)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { onToggleSelect(item.path) }
                        )
                        Icon(
                            imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = if (item.isDirectory) S3Amber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (item.isDirectory) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (item.isDirectory) "Folder" else "${Formatters.formatBytes(item.size)} • ${Formatters.formatTimestamp(item.lastModified)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (hasActiveS3) {
                            IconButton(onClick = { onUploadSingle(item) }) {
                                Icon(
                                    Icons.Rounded.CloudUpload,
                                    contentDescription = "Upload to S3",
                                    tint = S3Teal
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolder) {
        TextInputDialog(
            title = "Create Local Folder",
            label = "Folder Name",
            confirmLabel = "Create",
            onDismiss = { showNewFolder = false },
            onConfirm = { name ->
                onCreateFolder(name)
                showNewFolder = false
            }
        )
    }
}

@Composable
private fun S3BrowserPane(
    activeConnection: S3Connection?,
    prefix: String,
    items: List<S3ObjectItem>,
    selected: Set<String>,
    loading: Boolean,
    error: String?,
    search: String,
    localDestName: String,
    onSearchChange: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelect: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameObject: (S3ObjectItem, String) -> Unit,
    onDeleteSelected: () -> Unit,
    onDownloadSelected: () -> Unit,
    onDownloadSingle: (S3ObjectItem) -> Unit,
    onInspectObject: (S3ObjectItem, (String) -> Unit) -> Unit,
    onOpenConnections: () -> Unit
) {
    var showNewFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<S3ObjectItem?>(null) }
    var inspectDialogText by remember { mutableStateOf<String?>(null) }

    if (activeConnection == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(Icons.Rounded.Storage, null, tint = S3Teal, modifier = Modifier.size(48.dp))
                Text("No S3 Bucket Connected", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Add an S3-compatible connection to browse remote objects, upload encrypted/plain files, and download to local storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onOpenConnections) {
                    Text("Configure Connection")
                }
            }
        }
        return
    }

    val filtered = remember(items, search) {
        if (search.isBlank()) items
        else items.filter { it.name.contains(search, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                enabled = prefix.isNotEmpty(),
                onClick = onNavigateUp
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "S3 Parent")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "s3://${activeConnection.bucket}/${prefix}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${activeConnection.name} • ${items.size} items",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { showNewFolder = true }) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New S3 Folder")
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh S3")
            }
        }

        // Breadcrumbs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = prefix.isEmpty(),
                onClick = { onNavigate("") },
                label = { Text("/") }
            )
            val segments = prefix.trimEnd('/').split('/').filter { it.isNotEmpty() }
            var acc = ""
            segments.forEach { seg ->
                acc += "$seg/"
                val targetPrefix = acc
                FilterChip(
                    selected = targetPrefix == prefix,
                    onClick = { onNavigate(targetPrefix) },
                    label = { Text(seg) }
                )
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = { Text("Filter bucket objects...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        )

        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (selected.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${selected.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onDownloadSelected,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.CloudDownload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download to $localDestName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDeleteSelected) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete S3 Objects", tint = S3Coral)
                    }
                    IconButton(onClick = onClearSelect) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                    }
                }
            }
        }

        if (error != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, S3Coral.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = S3Coral,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRefresh) { Text("Retry") }
                }
            }
        }

        if (!loading && filtered.isEmpty() && error == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Empty prefix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.key }) { item ->
                    val isChecked = item.key in selected
                    var menuOpen by remember { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isChecked) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (item.isFolder) onNavigate(item.key) else onToggleSelect(item.key)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { onToggleSelect(item.key) }
                            )
                            Icon(
                                imageVector = if (item.isFolder) Icons.Rounded.Folder else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = if (item.isFolder) S3Amber else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (item.isFolder) FontWeight.Medium else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.isEncrypted) {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            contentDescription = "Encrypted",
                                            tint = S3Emerald,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    if (item.isFolder) "Prefix / Folder"
                                    else "${Formatters.formatBytes(item.size)}${if (item.lastModified.isNotBlank()) " • ${item.lastModified.take(16).replace('T', ' ')}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDownloadSingle(item) }) {
                                Icon(
                                    Icons.Rounded.CloudDownload,
                                    contentDescription = "Download",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (!item.isFolder) {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Inspect Metadata / Encryption") },
                                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                            onClick = {
                                                menuOpen = false
                                                onInspectObject(item) { info -> inspectDialogText = info }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rename Object") },
                                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                            onClick = {
                                                menuOpen = false
                                                renameTarget = item
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolder) {
        TextInputDialog(
            title = "Create S3 Folder",
            label = "Folder Name",
            confirmLabel = "Create",
            onDismiss = { showNewFolder = false },
            onConfirm = { name ->
                onCreateFolder(name)
                showNewFolder = false
            }
        )
    }

    renameTarget?.let { target ->
        TextInputDialog(
            title = "Rename S3 Object",
            label = "New Filename",
            initialValue = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameObject(target, newName)
                renameTarget = null
            }
        )
    }

    inspectDialogText?.let { details ->
        AlertDialog(
            onDismissRequest = { inspectDialogText = null },
            title = { Text("S3 Object Metadata") },
            text = { Text(details, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { inspectDialogText = null }) { Text("Close") }
            }
        )
    }
}
