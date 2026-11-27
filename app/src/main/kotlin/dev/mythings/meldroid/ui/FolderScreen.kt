package dev.mythings.meldroid.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.mythings.meldroid.folder.FolderCompareResult
import dev.mythings.meldroid.folder.FolderKind
import dev.mythings.meldroid.folder.FolderRow

data class FolderSelection(
    val uri: Uri,
    val name: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(
    left: FolderSelection?,
    right: FolderSelection?,
    result: FolderCompareResult?,
    busy: Boolean,
    error: String?,
    onPickLeft: () -> Unit,
    onPickRight: () -> Unit,
    onCompare: () -> Unit,
    onBack: () -> Unit,
    onReset: () -> Unit,
    onOpenRow: (FolderRow) -> Unit,
    onSample: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("‹", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                title = {
                    Column {
                        Text("Folder compare")
                        Text(
                            text = if (result == null) "Choose two folders" else "Tap a changed file to diff it",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (result != null) {
                        TextButton(onClick = onReset) {
                            Text("Folders")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (result == null) {
            FolderSetup(
                left = left,
                right = right,
                busy = busy,
                error = error,
                innerPadding = innerPadding,
                onPickLeft = onPickLeft,
                onPickRight = onPickRight,
                onCompare = onCompare,
                onSample = onSample,
            )
        } else {
            FolderResultList(
                result = result,
                innerPadding = innerPadding,
                onOpenRow = onOpenRow,
            )
        }
    }
}

@Composable
private fun FolderSetup(
    left: FolderSelection?,
    right: FolderSelection?,
    busy: Boolean,
    error: String?,
    innerPadding: PaddingValues,
    onPickLeft: () -> Unit,
    onPickRight: () -> Unit,
    onCompare: () -> Unit,
    onSample: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(innerPadding)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Compare two folder trees by relative path and content hash. " +
                "Files with the same name but different bytes are marked modified.",
            style = MaterialTheme.typography.bodyLarge,
        )
        FolderSlot(
            label = "Left folder",
            selection = left,
            onPick = onPickLeft,
        )
        FolderSlot(
            label = "Right folder",
            selection = right,
            onPick = onPickRight,
        )
        Button(
            onClick = onCompare,
            enabled = left != null && right != null && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (busy) "Scanning…" else "Compare folders")
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = "Walking both trees and hashing files with SHA-256. Large folders can take a while.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onSample,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Try the sample folder comparison")
        }
        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun FolderSlot(
    label: String,
    selection: FolderSelection?,
    onPick: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = selection?.name ?: "No folder selected",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            OutlinedButton(onClick = onPick) {
                Text(if (selection == null) "Choose folder" else "Replace folder")
            }
        }
    }
}

@Composable
private fun FolderResultList(
    result: FolderCompareResult,
    innerPadding: PaddingValues,
    onOpenRow: (FolderRow) -> Unit,
) {
    var changedOnly by remember(result) { mutableStateOf(true) }
    val rows = if (changedOnly) {
        result.rows.filter { it.kind != FolderKind.IDENTICAL }
    } else {
        result.rows
    }
    val items = remember(rows) { buildFolderItems(rows) }
    val dark = isSystemInDarkTheme()

    Column(
        modifier = Modifier
            .padding(innerPadding)
            .fillMaxSize(),
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${result.stats.changed} changed · ${result.stats.identical} identical",
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { changedOnly = !changedOnly }) {
                    Text(if (changedOnly) "Changed only" else "All files")
                }
            }
        }

        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No differences",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "The two folders contain the same files with the same contents.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(
                    count = items.size,
                    key = { index -> index },
                ) { index ->
                    when (val item = items[index]) {
                        is FolderListItem.Header -> FolderHeader(item.path)
                        is FolderListItem.File -> FolderFileRow(
                            row = item.row,
                            dark = dark,
                            onClick = { onOpenRow(item.row) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderHeader(path: String) {
    Text(
        text = if (path.isEmpty()) "/" else path,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun FolderFileRow(
    row: FolderRow,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val color = folderColor(row.kind, dark)
    val enabled = row.kind != FolderKind.IDENTICAL
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(30.dp)
                .background(color),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
        ) {
            Text(
                text = row.path.substringAfterLast('/'),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = folderLabel(row.kind),
                style = MaterialTheme.typography.labelSmall,
                color = color,
            )
        }
        Text(
            text = folderSize(row),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private sealed interface FolderListItem {
    data class Header(val path: String) : FolderListItem
    data class File(val row: FolderRow) : FolderListItem
}

private fun buildFolderItems(rows: List<FolderRow>): List<FolderListItem> {
    val items = ArrayList<FolderListItem>()
    var currentDirectory: String? = null
    for (row in rows) {
        val directory = row.path.substringBeforeLast('/', "")
        if (directory != currentDirectory) {
            items += FolderListItem.Header(directory)
            currentDirectory = directory
        }
        items += FolderListItem.File(row)
    }
    return items
}

private fun folderColor(kind: FolderKind, dark: Boolean): Color = when (kind) {
    FolderKind.MODIFIED -> if (dark) Color(0xFFFFB74D) else Color(0xFFF57C00)
    FolderKind.ADDED -> if (dark) Color(0xFF81C784) else Color(0xFF2E7D32)
    FolderKind.DELETED -> if (dark) Color(0xFFE57373) else Color(0xFFC62828)
    FolderKind.IDENTICAL -> if (dark) Color(0xFF90A4AE) else Color(0xFF607D8B)
}

private fun folderLabel(kind: FolderKind): String = when (kind) {
    FolderKind.MODIFIED -> "modified"
    FolderKind.ADDED -> "added"
    FolderKind.DELETED -> "deleted"
    FolderKind.IDENTICAL -> "identical"
}

private fun folderSize(row: FolderRow): String = when (row.kind) {
    FolderKind.MODIFIED -> "${formatBytes(row.leftSize)} → ${formatBytes(row.rightSize)}"
    FolderKind.ADDED -> formatBytes(row.rightSize)
    FolderKind.DELETED -> formatBytes(row.leftSize)
    FolderKind.IDENTICAL -> formatBytes(row.rightSize)
}

private fun formatBytes(bytes: Long?): String {
    if (bytes == null) return "—"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.1f GB", mb / 1024.0)
}
