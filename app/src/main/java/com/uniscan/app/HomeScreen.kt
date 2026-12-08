@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.uniscan.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All the operations the UI can ask the activity to perform. */
class UniScanActions(
    val onScan: (folder: String) -> Unit,
    val onImport: (folder: String) -> Unit,
    val onAddPages: (ScanDoc) -> Unit,
    val onCreateFolder: (String) -> Unit,
    val onRenameFolder: (String, String) -> Unit,
    val onDeleteFolder: (String) -> Unit,
    val onRename: (ScanDoc, String) -> Unit,
    val onMoveFolder: (ScanDoc, String) -> Unit,
    val onDelete: (ScanDoc) -> Unit,
    val onSharePdf: (ScanDoc) -> Unit,
    val onShareImages: (ScanDoc) -> Unit,
    val onSavePdf: (ScanDoc) -> Unit,
    val onSaveImages: (ScanDoc) -> Unit,
    val onEditPage: (ScanDoc, File, PageEditSettings) -> Unit,
    val onUndoPageEdit: (ScanDoc, File) -> Unit,
    val onRedoPageEdit: (ScanDoc, File) -> Unit,
    val onRestoreOriginal: (ScanDoc, File) -> Unit,
    val onDeletePage: (ScanDoc, File) -> Unit,
    val onMovePage: (ScanDoc, Int, Int) -> Unit,
    val onBackup: () -> Unit,
    val onRestore: () -> Unit,
    val onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    val onToggleBiometric: (Boolean) -> Unit,
    val onChangePin: (current: String, new: String) -> Boolean,
    val onLock: () -> Unit
)

private enum class HomeTab(val label: String) { DOCUMENTS("Documents"), FOLDERS("Folders"), SETTINGS("Settings") }

const val DEFAULT_FOLDER = "Unsorted"

fun pageLabel(count: Int) = "$count ${if (count == 1) "page" else "pages"}"

/** Decodes a downsampled thumbnail off the main thread. */
@Composable
fun rememberThumbnail(file: File?, maxWidth: Int = 360, maxHeight: Int = 460, version: Int = 0): ImageBitmap? {
    val state = produceState<ImageBitmap?>(null, file?.absolutePath, file?.lastModified(), version) {
        value = withContext(Dispatchers.IO) {
            if (file == null || !file.exists()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxWidth || bounds.outHeight / sample > maxHeight) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })?.asImageBitmap()
        }
    }
    return state.value
}

@Composable
fun UniScanHome(
    documents: List<ScanDoc>,
    folders: List<String>,
    settings: AppSettings,
    version: Int,
    appVersion: String,
    actions: UniScanActions
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.DOCUMENTS) }
    var activeFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var optionsDoc by remember { mutableStateOf<ScanDoc?>(null) }
    var previewDoc by remember { mutableStateOf<ScanDoc?>(null) }
    var renameDoc by remember { mutableStateOf<ScanDoc?>(null) }
    var moveDoc by remember { mutableStateOf<ScanDoc?>(null) }
    var deleteDoc by remember { mutableStateOf<ScanDoc?>(null) }
    var createFolderDialog by remember { mutableStateOf(false) }
    var folderOptions by remember { mutableStateOf<String?>(null) }
    var renameFolder by remember { mutableStateOf<String?>(null) }
    var deleteFolder by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(folders) {
        if (activeFolder?.let { it !in folders } == true) activeFolder = null
    }

    val scanTarget = activeFolder ?: DEFAULT_FOLDER
    val visible = remember(documents, activeFolder, query, settings.sortOrder) {
        val filtered = documents
            .filter { activeFolder == null || it.folder == activeFolder }
            .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) || it.folder.contains(query.trim(), ignoreCase = true) }
        when (settings.sortOrder) {
            SortOrder.NEWEST -> filtered.sortedByDescending { it.modified }
            SortOrder.OLDEST -> filtered.sortedBy { it.modified }
            SortOrder.NAME_AZ -> filtered.sortedBy { it.name.lowercase(Locale.getDefault()) }
            SortOrder.NAME_ZA -> filtered.sortedByDescending { it.name.lowercase(Locale.getDefault()) }
            SortOrder.MOST_PAGES -> filtered.sortedByDescending { it.pages.size }
        }
    }
    val requestDelete: (ScanDoc) -> Unit = { doc -> if (settings.confirmDelete) deleteDoc = doc else actions.onDelete(doc) }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val gridState = rememberLazyGridState()
    val fabExpanded by remember { derivedStateOf { gridState.firstVisibleItemIndex < 2 } }
    val colors = MaterialTheme.colorScheme

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background, scrolledContainerColor = colors.surfaceContainer),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(colors.primary),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.DocumentScanner, null, tint = colors.onPrimary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Text(if (tab == HomeTab.DOCUMENTS) "UniScan" else tab.label, style = MaterialTheme.typography.titleLarge)
                    }
                },
                actions = {
                    when (tab) {
                        HomeTab.DOCUMENTS -> {
                            var sortMenu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.SwapVert, "Sort documents") }
                                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    SortOrder.entries.forEach { order ->
                                        DropdownMenuItem(
                                            text = { Text(order.label) },
                                            trailingIcon = { if (order == settings.sortOrder) Icon(Icons.Default.Check, null, tint = colors.primary) },
                                            onClick = { sortMenu = false; actions.onUpdateSettings { it.copy(sortOrder = order) } }
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { actions.onUpdateSettings { it.copy(gridView = !it.gridView) } }) {
                                Icon(if (settings.gridView) Icons.Default.ViewAgenda else Icons.Default.GridView, if (settings.gridView) "Show as list" else "Show as grid")
                            }
                            IconButton(onClick = { actions.onImport(scanTarget) }) { Icon(Icons.Default.FileOpen, "Import documents") }
                        }
                        HomeTab.FOLDERS -> IconButton(onClick = { createFolderDialog = true }) { Icon(Icons.Default.CreateNewFolder, "Create folder") }
                        HomeTab.SETTINGS -> IconButton(onClick = actions.onLock) { Icon(Icons.Default.Lock, "Lock UniScan") }
                    }
                }
            )
        },
        floatingActionButton = {
            if (tab != HomeTab.SETTINGS) {
                ExtendedFloatingActionButton(
                    onClick = { actions.onScan(scanTarget) },
                    expanded = fabExpanded || tab == HomeTab.FOLDERS,
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    shape = RoundedCornerShape(20.dp),
                    icon = { Icon(Icons.Default.DocumentScanner, null) },
                    text = { Text("Scan", style = MaterialTheme.typography.labelLarge) }
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = colors.surfaceContainer, tonalElevation = 0.dp) {
                HomeTab.entries.forEach { item ->
                    val icon = when (item) {
                        HomeTab.DOCUMENTS -> Icons.Default.Description
                        HomeTab.FOLDERS -> Icons.Default.Folder
                        HomeTab.SETTINGS -> Icons.Default.Settings
                    }
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(icon, null) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        when (tab) {
            HomeTab.DOCUMENTS -> DocumentsTab(
                padding = padding,
                gridState = gridState,
                documents = documents,
                visible = visible,
                folders = folders,
                settings = settings,
                version = version,
                activeFolder = activeFolder,
                scanTarget = scanTarget,
                query = query,
                onQuery = { query = it },
                onSelectFolder = { activeFolder = it },
                onNewFolder = { createFolderDialog = true },
                onOpen = { previewDoc = it },
                onMore = { optionsDoc = it }
            )
            HomeTab.FOLDERS -> FoldersTab(
                padding = padding,
                documents = documents,
                folders = folders,
                onOpen = { activeFolder = it; query = ""; tab = HomeTab.DOCUMENTS },
                onMore = { folderOptions = it },
                onNewFolder = { createFolderDialog = true }
            )
            HomeTab.SETTINGS -> SettingsTab(
                padding = padding,
                settings = settings,
                appVersion = appVersion,
                documentCount = documents.size,
                actions = actions,
                importFolder = scanTarget
            )
        }
    }

    // ---- Dialogs and sheets ----

    previewDoc?.let { stale ->
        val doc = documents.firstOrNull { it.pdf.absolutePath == stale.pdf.absolutePath } ?: stale
        DocumentPreviewDialog(
            doc = doc,
            version = version,
            confirmDelete = settings.confirmDelete,
            onDismiss = { previewDoc = null },
            onUndoPageEdit = { page -> actions.onUndoPageEdit(doc, page) },
            onRedoPageEdit = { page -> actions.onRedoPageEdit(doc, page) },
            onRestoreOriginal = { page -> actions.onRestoreOriginal(doc, page) },
            onEditPage = { page, s -> actions.onEditPage(doc, page, s) },
            onDeletePage = { page -> actions.onDeletePage(doc, page) },
            onMovePage = { index, delta -> actions.onMovePage(doc, index, delta) },
            onAddPages = { actions.onAddPages(doc) }
        )
    }

    optionsDoc?.let { doc ->
        DocumentOptionsSheet(
            doc = doc,
            version = version,
            onDismiss = { optionsDoc = null },
            onOpen = { optionsDoc = null; previewDoc = doc },
            onSharePdf = { optionsDoc = null; actions.onSharePdf(doc) },
            onShareImages = { optionsDoc = null; actions.onShareImages(doc) },
            onSavePdf = { optionsDoc = null; actions.onSavePdf(doc) },
            onSaveImages = { optionsDoc = null; actions.onSaveImages(doc) },
            onAddPages = { optionsDoc = null; actions.onAddPages(doc) },
            onRename = { optionsDoc = null; renameDoc = doc },
            onMove = { optionsDoc = null; moveDoc = doc },
            onDelete = { optionsDoc = null; requestDelete(doc) }
        )
    }

    renameDoc?.let { doc ->
        TextInputDialog(
            title = "Rename document",
            label = "Document name",
            initial = doc.name,
            confirmLabel = "Save",
            icon = Icons.Default.DriveFileRenameOutline,
            onDismiss = { renameDoc = null },
            onConfirm = { actions.onRename(doc, it); renameDoc = null }
        )
    }

    moveDoc?.let { doc ->
        MoveDocumentDialog(
            doc = doc,
            folders = folders,
            onDismiss = { moveDoc = null },
            onMove = { actions.onMoveFolder(doc, it); moveDoc = null }
        )
    }

    deleteDoc?.let { doc ->
        ConfirmDialog(
            title = "Delete document?",
            message = "“${doc.name}” and all of its pages and edit history will be permanently removed from UniScan.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deleteDoc = null },
            onConfirm = { actions.onDelete(doc); deleteDoc = null; if (previewDoc?.pdf?.absolutePath == doc.pdf.absolutePath) previewDoc = null }
        )
    }

    if (createFolderDialog) {
        TextInputDialog(
            title = "New folder",
            label = "Folder name",
            initial = "",
            confirmLabel = "Create",
            icon = Icons.Default.CreateNewFolder,
            onDismiss = { createFolderDialog = false },
            onConfirm = { name ->
                actions.onCreateFolder(name)
                createFolderDialog = false
            }
        )
    }

    folderOptions?.let { folder ->
        FolderOptionsSheet(
            folder = folder,
            count = documents.count { it.folder == folder },
            onDismiss = { folderOptions = null },
            onOpen = { folderOptions = null; activeFolder = folder; query = ""; tab = HomeTab.DOCUMENTS },
            onScanHere = { folderOptions = null; actions.onScan(folder) },
            onRename = { folderOptions = null; renameFolder = folder },
            onDelete = { folderOptions = null; deleteFolder = folder }
        )
    }

    renameFolder?.let { folder ->
        TextInputDialog(
            title = "Rename folder",
            label = "Folder name",
            initial = folder,
            confirmLabel = "Save",
            icon = Icons.Default.DriveFileRenameOutline,
            onDismiss = { renameFolder = null },
            onConfirm = { actions.onRenameFolder(folder, it); renameFolder = null }
        )
    }

    deleteFolder?.let { folder ->
        val count = documents.count { it.folder == folder }
        ConfirmDialog(
            title = "Delete folder?",
            message = if (count == 0) "The empty folder “$folder” will be removed."
            else "“$folder” and the $count ${if (count == 1) "document" else "documents"} inside it will be permanently deleted.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deleteFolder = null },
            onConfirm = { actions.onDeleteFolder(folder); deleteFolder = null }
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Documents tab
// ---------------------------------------------------------------------------------------------

@Composable
private fun DocumentsTab(
    padding: PaddingValues,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    documents: List<ScanDoc>,
    visible: List<ScanDoc>,
    folders: List<String>,
    settings: AppSettings,
    version: Int,
    activeFolder: String?,
    scanTarget: String,
    query: String,
    onQuery: (String) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onNewFolder: () -> Unit,
    onOpen: (ScanDoc) -> Unit,
    onMore: (ScanDoc) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val columns = if (settings.gridView) 2 else 1
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = gridState,
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SearchField(query = query, onQuery = onQuery)
        }
        if (query.isBlank() && activeFolder == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                LibrarySummary(documents = documents, folderCount = folders.size)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                item {
                    FilterChip(
                        selected = activeFolder == null,
                        onClick = { onSelectFolder(null) },
                        label = { Text("All") },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                items(folders) { folder ->
                    FilterChip(
                        selected = activeFolder == folder,
                        onClick = { onSelectFolder(if (activeFolder == folder) null else folder) },
                        label = { Text(folder, maxLines = 1) },
                        leadingIcon = if (activeFolder == folder) { { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) } } else null,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                item {
                    AssistChip(
                        onClick = onNewFolder,
                        label = { Text("New") },
                        leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            query.isNotBlank() -> "Results"
                            activeFolder != null -> activeFolder
                            else -> "All documents"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(settings.sortOrder.label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                Text(
                    "New scans and imports go to $scanTarget",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        if (visible.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    icon = if (query.isNotBlank()) Icons.Default.Search else Icons.Default.DocumentScanner,
                    title = if (query.isNotBlank()) "No matches" else "No documents yet",
                    message = if (query.isNotBlank()) "Nothing matches “${query.trim()}”. Try a different name."
                    else "Tap Scan to capture your first document, or import a PDF or image."
                )
            }
        }
        gridItems(visible, key = { it.pdf.absolutePath }) { doc ->
            if (settings.gridView) DocumentGridCard(doc, version, onClick = { onOpen(doc) }, onMore = { onMore(doc) })
            else DocumentRow(doc, version, onClick = { onOpen(doc) }, onMore = { onMore(doc) })
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Search documents") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "Clear search") }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceContainerHigh,
            unfocusedContainerColor = colors.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        )
    )
}

@Composable
private fun LibrarySummary(documents: List<ScanDoc>, folderCount: Int) {
    val colors = MaterialTheme.colorScheme
    val pageCount = documents.sumOf { it.pages.size }
    Surface(shape = RoundedCornerShape(24.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Your library", style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer.copy(alpha = 0.75f))
                Spacer(Modifier.height(2.dp))
                Text("${documents.size} ${if (documents.size == 1) "document" else "documents"}", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(2.dp))
                Text("${pageLabel(pageCount)} · $folderCount ${if (folderCount == 1) "folder" else "folders"}", style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer.copy(alpha = 0.75f))
            }
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.Description, null, tint = colors.primary, modifier = Modifier.size(26.dp)) }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(colors.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.primary, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DocThumbnail(doc: ScanDoc, version: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val thumb = rememberThumbnail(doc.pages.firstOrNull(), version = version)
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        if (thumb != null) {
            Image(thumb, "Preview of ${doc.name}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Default.Description, null, tint = colors.primary.copy(alpha = 0.7f), modifier = Modifier.size(30.dp))
        }
    }
}

private fun formatDate(millis: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))

@Composable
private fun DocumentRow(doc: ScanDoc, version: Int, onClick: () -> Unit, onMore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onMore),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DocThumbnail(doc, version, Modifier.width(60.dp).height(76.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(doc.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatDate(doc.modified), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetaChip(pageLabel(doc.pages.size))
                    MetaChip(doc.folder, icon = Icons.Default.Folder)
                }
            }
            IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "Document options", tint = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun DocumentGridCard(doc: ScanDoc, version: Int, onClick: () -> Unit, onMore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onMore),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(8.dp)) {
            DocThumbnail(doc, version, Modifier.fillMaxWidth().aspectRatio(0.8f))
            Row(Modifier.padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(doc.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pageLabel(doc.pages.size)} · ${formatDate(doc.modified)}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onMore, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.MoreVert, "Document options", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun MetaChip(text: String, icon: ImageVector? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(colors.secondaryContainer.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(12.dp), tint = colors.onSecondaryContainer.copy(alpha = 0.8f)); Spacer(Modifier.width(4.dp)) }
        Text(text, style = MaterialTheme.typography.labelSmall, color = colors.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Folders tab
// ---------------------------------------------------------------------------------------------

@Composable
private fun FoldersTab(
    padding: PaddingValues,
    documents: List<ScanDoc>,
    folders: List<String>,
    onOpen: (String) -> Unit,
    onMore: (String) -> Unit,
    onNewFolder: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    "${folders.size} ${if (folders.size == 1) "folder" else "folders"} · tap to open, long-press for options",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(onClick = onNewFolder, shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New")
                }
            }
        }
        gridItems(folders, key = { it }) { folder ->
            val docs = documents.filter { it.folder == folder }
            Surface(
                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onOpen(folder) }, onLongClick = { onMore(folder) }),
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
            ) {
                Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 6.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(if (folder == DEFAULT_FOLDER) Icons.Default.Inbox else Icons.Default.Folder, null, tint = colors.onPrimaryContainer)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { onMore(folder) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.MoreVert, "Folder options", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(folder, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${docs.size} ${if (docs.size == 1) "doc" else "docs"} · ${pageLabel(docs.sumOf { it.pages.size })}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sheets and dialogs
// ---------------------------------------------------------------------------------------------

@Composable
private fun SheetAction(label: String, icon: ImageVector, destructive: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        destructive -> colors.error
        else -> colors.onSurface
    }
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (destructive || !enabled) tint else colors.primary)
            Spacer(Modifier.width(16.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, color = tint, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DocumentOptionsSheet(
    doc: ScanDoc,
    version: Int,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSharePdf: () -> Unit,
    onShareImages: () -> Unit,
    onSavePdf: () -> Unit,
    onSaveImages: () -> Unit,
    onAddPages: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                DocThumbnail(doc, version, Modifier.width(48.dp).height(60.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${pageLabel(doc.pages.size)} · ${doc.folder} · ${formatDate(doc.modified)}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Share PDF", Icons.Default.PictureAsPdf, Modifier.weight(1f), onSharePdf)
                ActionTile("Share images", Icons.Default.Collections, Modifier.weight(1f), onShareImages)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Save PDF", Icons.Default.Download, Modifier.weight(1f), onSavePdf)
                ActionTile("Save images", Icons.Default.AddPhotoAlternate, Modifier.weight(1f), onSaveImages)
            }
            Spacer(Modifier.height(10.dp))
            SheetAction("Open", Icons.Default.Visibility, onClick = onOpen)
            SheetAction("Add pages", Icons.Default.NoteAdd, onClick = onAddPages)
            SheetAction("Rename", Icons.Default.DriveFileRenameOutline, onClick = onRename)
            SheetAction("Move to folder", Icons.Default.DriveFileMove, onClick = onMove)
            HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 12.dp), color = colors.outlineVariant)
            SheetAction("Delete document", Icons.Default.DeleteOutline, destructive = true, onClick = onDelete)
        }
    }
}

@Composable
private fun FolderOptionsSheet(
    folder: String,
    count: Int,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onScanHere: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val protected = folder == DEFAULT_FOLDER
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Folder, null, tint = colors.onPrimaryContainer)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(folder, style = MaterialTheme.typography.titleMedium)
                    Text("$count ${if (count == 1) "document" else "documents"}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            SheetAction("Open folder", Icons.Default.FolderOpen, onClick = onOpen)
            SheetAction("Scan into this folder", Icons.Default.DocumentScanner, onClick = onScanHere)
            SheetAction("Rename folder", Icons.Default.DriveFileRenameOutline, enabled = !protected, onClick = onRename)
            HorizontalDivider(Modifier.padding(vertical = 6.dp, horizontal = 12.dp), color = colors.outlineVariant)
            SheetAction("Delete folder", Icons.Default.DeleteOutline, destructive = true, enabled = !protected, onClick = onDelete)
            if (protected) {
                Text(
                    "Unsorted is the default folder and can't be renamed or deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun ActionTile(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier.height(76.dp), shape = RoundedCornerShape(18.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val valid = text.isNotBlank() && text.trim() != initial
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, null) },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Letters, numbers, spaces, - and _ are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = valid) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (destructive) Icons.Default.DeleteOutline else Icons.Default.Info, null, tint = if (destructive) colors.error else colors.primary) },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError) else ButtonDefaults.buttonColors()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MoveDocumentDialog(doc: ScanDoc, folders: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var choice by remember { mutableStateOf(folders.firstOrNull { it != doc.folder } ?: doc.folder) }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DriveFileMove, null) },
        title = { Text("Move to folder") },
        text = {
            Column {
                Text("Choose where “${doc.name}” should live.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(folders) { folder ->
                        val current = folder == doc.folder
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !current) { choice = folder }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = choice == folder, onClick = { choice = folder }, enabled = !current)
                            Text(folder, modifier = Modifier.weight(1f), color = if (current) colors.onSurfaceVariant else colors.onSurface)
                            if (current) Text("Current", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onMove(choice) }, enabled = choice != doc.folder) { Text("Move") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
