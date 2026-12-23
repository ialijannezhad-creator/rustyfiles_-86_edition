package com.rustyfiles.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile

private val Ink = Color(0xFF101114)
private val Panel = Color(0xFF1A1C21)
private val Panel2 = Color(0xFF24272E)
private val Accent = Color(0xFFFF7628)
private val Muted = Color(0xFF9BA1AC)

class MainActivity : ComponentActivity() {
    private var onFolderPicked: ((DocumentFile?) -> Unit)? = null
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val folder = uri?.let { DocumentFile.fromTreeUri(this, it) }
        onFolderPicked?.invoke(folder)
        onFolderPicked = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var root by remember { mutableStateOf<DocumentFile?>(null) }
            var current by remember { mutableStateOf<DocumentFile?>(null) }
            var entries by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
            var selected by remember { mutableStateOf<DocumentFile?>(null) }
            var showMenu by remember { mutableStateOf(false) }
            var query by remember { mutableStateOf("") }
            var activeTab by remember { mutableStateOf("Internal storage") }

            fun load(folder: DocumentFile?) {
                current = folder
                entries = folder?.listFiles()?.sortedWith(compareBy<DocumentFile> { !it.isDirectory }.thenBy { it.name?.lowercase() ?: "" }) ?: emptyList()
                selected = null
            }
            fun chooseFolder() {
                onFolderPicked = { picked ->
                    if (picked != null) {
                        root = picked
                        load(picked)
                        activeTab = picked.name ?: "Storage"
                    }
                }
                folderPicker.launch(null)
            }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink, surface = Panel, surfaceVariant = Panel2,
                primary = Accent, onBackground = Color.White, onSurface = Color.White
            )) {
                Column(Modifier.fillMaxSize().background(Ink)) {
                    // RustyFiles-inspired title and tab strip, adapted for touch.
                    Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderOpen, null, tint = Accent)
                        Spacer(Modifier.width(10.dp))
                        Text("rustyfiles", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { chooseFolder() }) { Icon(Icons.Default.Add, "Open folder") }
                        Box {
                            IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                listOf("New tab", "Select all", "Sort by", "View options", "Settings", "About RustyFiles").forEach {
                                    DropdownMenuItem(text = { Text(it) }, onClick = { showMenu = false })
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().background(Panel2).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(activeTab, color = Color.White, modifier = Modifier.weight(1f))
                        Text("＋", color = Accent)
                    }
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, null, tint = Muted)
                        Spacer(Modifier.width(8.dp))
                        TextField(
                            value = query, onValueChange = { query = it },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            placeholder = { Text("Search files and folders…", color = Muted) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                                focusedIndicatorColor = Accent, unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Column(Modifier.width(64.dp).fillMaxHeight().background(Panel).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            listOf(Icons.Default.Home, Icons.Default.Folder, Icons.Default.Star,
                                Icons.Default.History, Icons.Default.Delete, Icons.Default.Settings).forEach { icon ->
                                IconButton(onClick = { if (icon == Icons.Default.Folder) chooseFolder() }) {
                                    Icon(icon, null, tint = Muted)
                                }
                            }
                        }
                        Column(Modifier.weight(1f).fillMaxHeight().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { load(current?.parentFile) }) { Icon(Icons.Default.ArrowBack, "Back") }
                                Text(current?.name ?: "Choose a folder", fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f))
                                Text("${entries.size} items", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                            if (root == null) {
                                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.FolderOpen, null, tint = Accent, modifier = Modifier.size(52.dp))
                                    Spacer(Modifier.height(12.dp))
                                    Text("Welcome to RustyFiles", fontWeight = FontWeight.Bold)
                                    Text("Choose a folder to start browsing", color = Muted)
                                    Spacer(Modifier.height(16.dp))
                                    Button(onClick = { chooseFolder() }) { Text("Open folder") }
                                }
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    items(entries.filter { it.name.orEmpty().contains(query, true) }, key = { it.uri.toString() }) { file ->
                                        Row(
                                            Modifier.fillMaxWidth().background(
                                                if (selected == file) Color(0xFF3A2A21) else Panel,
                                                RoundedCornerShape(12.dp)
                                            ).clickable {
                                                if (file.isDirectory) load(file) else selected = file
                                            }.padding(horizontal = 12.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(if (file.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                                null, tint = if (file.isDirectory) Accent else Muted)
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(file.name ?: "Unnamed", maxLines = 1)
                                                Text(if (file.isDirectory) "Folder" else formatSize(file.length()),
                                                    color = Muted, style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(onClick = { selected = file }) {
                                                Icon(Icons.Default.MoreHoriz, "File actions", tint = Muted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Touch-friendly action shelf; commands will be wired to the shared Rust engine in later stages.
                    Row(Modifier.fillMaxWidth().background(Panel).navigationBarsPadding().padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly) {
                        ActionItem("Copy", Icons.Default.ContentCopy) { }
                        ActionItem("Move", Icons.Default.DriveFileMove) { }
                        ActionItem("Rename", Icons.Default.Edit) { }
                        ActionItem("Delete", Icons.Default.Delete) { }
                        ActionItem("More", Icons.Default.MoreHoriz) { showMenu = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Icon(icon, null, tint = Accent)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}
