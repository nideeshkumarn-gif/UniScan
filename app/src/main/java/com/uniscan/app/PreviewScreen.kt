package com.uniscan.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import java.io.File

private const val MIN_CROP = 0.15f

private fun loadPreviewBitmap(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * Full-screen document viewer and page editor. Edits are previewed live (rotation, crop,
 * brightness, contrast and black & white) and only written to disk when Apply is pressed.
 * Every applied edit is recorded in the per-page undo/redo history.
 */
@Composable
fun DocumentPreviewDialog(
    doc: ScanDoc,
    version: Int,
    confirmDelete: Boolean,
    onDismiss: () -> Unit,
    onUndoPageEdit: (File) -> Unit,
    onRedoPageEdit: (File) -> Unit,
    onRestoreOriginal: (File) -> Unit,
    onEditPage: (File, PageEditSettings) -> Unit,
    onDeletePage: (File) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onAddPages: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var pageIndex by remember(doc.pdf.absolutePath) { mutableIntStateOf(0) }
    var rotation by remember { mutableIntStateOf(0) }
    var left by remember { mutableFloatStateOf(0f) }
    var top by remember { mutableFloatStateOf(0f) }
    var right by remember { mutableFloatStateOf(0f) }
    var bottom by remember { mutableFloatStateOf(0f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var grayscale by remember { mutableStateOf(false) }
    var perspective by remember { mutableFloatStateOf(0f) }
    var editing by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    var pendingDeletePage by remember { mutableStateOf<Pair<Int, File>?>(null) }

    fun resetEdits() {
        rotation = 0; left = 0f; top = 0f; right = 0f; bottom = 0f
        brightness = 0f; contrast = 1f; grayscale = false; perspective = 0f; editing = false
    }

    val pages = remember(doc.pdf.absolutePath, version) {
        File(doc.pdf.parentFile, "pages").listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()
    }
    pageIndex = pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val pageFile = pages.getOrNull(pageIndex)

    // Keep the swipeable pager and the selected page in step both ways: a finished swipe selects
    // the page, and the arrow buttons or the page list move the pager.
    val pagerState = rememberPagerState { pages.size }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { settled ->
            if (settled != pageIndex && settled in pages.indices) { resetEdits(); pageIndex = settled }
        }
    }
    LaunchedEffect(pageIndex, pages.size, showPages) {
        if (pages.isNotEmpty() && pagerState.currentPage != pageIndex) {
            if (kotlin.math.abs(pagerState.currentPage - pageIndex) == 1) pagerState.animateScrollToPage(pageIndex)
            else pagerState.scrollToPage(pageIndex)
        }
    }
    val bitmap = remember(pageFile?.absolutePath, pageFile?.lastModified(), version) { pageFile?.let { loadPreviewBitmap(it) } }
    val shown = remember(bitmap, rotation) {
        if (bitmap == null || rotation % 360 == 0) bitmap
        else {
            val m = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        }
    }
    val settings = PageEditSettings(rotation, left, top, right, bottom, brightness, contrast, grayscale, perspective)
    val hasEdits = rotation != 0 || left > 0f || top > 0f || right > 0f || bottom > 0f || brightness != 0f || contrast != 1f || grayscale || perspective > 0f

    val historyRoot = pageFile?.let { File(File(doc.pdf.parentFile, "edit_history"), it.nameWithoutExtension) }
    val canUndo = remember(pageFile?.absolutePath, version) {
        (File(historyRoot, "undo").listFiles()?.any { it.isFile && it.extension.equals("jpg", true) } == true) ||
            (pageFile?.let { File(File(doc.pdf.parentFile, "edit_originals"), it.name).exists() } == true)
    }
    val canRedo = remember(pageFile?.absolutePath, version) {
        File(historyRoot, "redo").listFiles()?.any { it.isFile && it.extension.equals("jpg", true) } == true
    }

    // Shown as a full-screen layer inside the activity rather than a dialog window, so the
    // system bar insets are always known and no button can end up behind the navigation bar.
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close preview") }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(doc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${pageLabel(pages.size)} · ${doc.folder}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    IconButton(onClick = onAddPages) { Icon(Icons.Default.NoteAdd, "Add pages") }
                    IconButton(onClick = { showPages = !showPages; editing = false }) {
                        Icon(if (showPages) Icons.Default.Visibility else Icons.Default.ViewList, if (showPages) "Back to preview" else "Manage pages")
                    }
                }

                if (showPages) {
                    Text("Tap a page to view it. Reorder or remove pages below.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (pages.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No page images available.", color = colors.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(pages, key = { _, f -> f.absolutePath }) { index, file ->
                                PageManagerRow(
                                    index = index,
                                    file = file,
                                    last = index == pages.lastIndex,
                                    selected = index == pageIndex,
                                    version = version,
                                    onOpen = { pageIndex = index; showPages = false },
                                    onUp = { onMovePage(index, -1) },
                                    onDown = { onMovePage(index, 1) },
                                    onDelete = {
                                        if (confirmDelete) pendingDeletePage = index to file
                                        else { onDeletePage(file); pageIndex = (pageIndex - 1).coerceAtLeast(0) }
                                    }
                                )
                            }
                        }
                    }
                    Button(onClick = { showPages = false }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) { Text("Done") }
                } else if (shown != null) {
                    // Page canvas
                    var dragMode by remember { mutableStateOf("") }
                    val filter = remember(brightness, contrast, grayscale) {
                        if (brightness == 0f && contrast == 1f && !grayscale) null
                        else {
                            val m = ColorMatrix().apply { setToSaturation(if (grayscale) 0f else 1f) }
                            val c = contrast.coerceIn(0.5f, 2f)
                            val b = brightness.coerceIn(-80f, 80f)
                            m.timesAssign(ColorMatrix(floatArrayOf(
                                c, 0f, 0f, 0f, b,
                                0f, c, 0f, 0f, b,
                                0f, 0f, c, 0f, b,
                                0f, 0f, 0f, 1f, 0f
                            )))
                            ColorFilter.colorMatrix(m)
                        }
                    }
                    // Pages sit side by side: swipe left or right to move between them. Swiping is paused
                    // while a page has unapplied edits or the crop box is open, so a stray swipe can never
                    // throw away edits or fight with crop dragging.
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        pageSpacing = 12.dp,
                        beyondViewportPageCount = 1,
                        userScrollEnabled = !editing && !hasEdits,
                        key = { pages.getOrNull(it)?.absolutePath ?: it }
                    ) { page ->
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(colors.surfaceContainerHigh).padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (page != pageIndex) {
                            pages.getOrNull(page)?.let { PagerPageImage(it, page, version) }
                        } else {
                        val primary = colors.primary
                        Box(
                            Modifier
                                .aspectRatio(shown.width.toFloat() / shown.height.toFloat().coerceAtLeast(1f))
                                .pointerInput(editing) {
                                    if (editing) detectDragGestures(
                                        onDragStart = { point ->
                                            // Only start a crop drag when the finger lands on a handle, an edge or
                                            // inside the crop box. Touches elsewhere are ignored, so a stray swipe
                                            // can never shave content off the page.
                                            val tx = 28.dp.toPx() / size.width
                                            val ty = 28.dp.toPx() / size.height
                                            val px = point.x / size.width; val py = point.y / size.height
                                            val l = left; val r = 1f - right; val t = top; val b = 1f - bottom
                                            val nearL = kotlin.math.abs(px - l) < tx; val nearR = kotlin.math.abs(px - r) < tx
                                            val nearT = kotlin.math.abs(py - t) < ty; val nearB = kotlin.math.abs(py - b) < ty
                                            val inX = px > l - tx && px < r + tx; val inY = py > t - ty && py < b + ty
                                            dragMode = when {
                                                nearL && nearT -> "tl"; nearR && nearT -> "tr"
                                                nearL && nearB -> "bl"; nearR && nearB -> "br"
                                                nearL && inY -> "l"; nearR && inY -> "r"
                                                nearT && inX -> "t"; nearB && inX -> "b"
                                                px in l..r && py in t..b -> "move"
                                                else -> ""
                                            }
                                        },
                                        onDragEnd = { dragMode = "" },
                                        onDragCancel = { dragMode = "" },
                                        onDrag = { change, amount ->
                                            if (dragMode.isEmpty()) return@detectDragGestures
                                            change.consume()
                                            val dx = amount.x / size.width; val dy = amount.y / size.height
                                            val m = dragMode
                                            if (m == "move") {
                                                val sx = dx.coerceIn(-left, right); val sy = dy.coerceIn(-top, bottom)
                                                left += sx; right -= sx; top += sy; bottom -= sy
                                            } else {
                                                if ('l' in m) left = (left + dx).coerceIn(0f, 1f - right - MIN_CROP)
                                                if ('r' in m) right = (right - dx).coerceIn(0f, 1f - left - MIN_CROP)
                                                if ('t' in m) top = (top + dy).coerceIn(0f, 1f - bottom - MIN_CROP)
                                                if ('b' in m) bottom = (bottom - dy).coerceIn(0f, 1f - top - MIN_CROP)
                                            }
                                        }
                                    )
                                }
                        ) {
                            Image(
                                shown.asImageBitmap(),
                                "Scanned page ${pageIndex + 1}",
                                Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)),
                                contentScale = ContentScale.Fit,
                                colorFilter = filter
                            )
                            if (editing) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                                val l = size.width * left; val t = size.height * top
                                val r = size.width * (1f - right); val b = size.height * (1f - bottom)
                                val shade = Color.Black.copy(alpha = 0.45f)
                                drawRect(shade, Offset(0f, 0f), Size(size.width, t))
                                drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                                drawRect(shade, Offset(0f, t), Size(l, b - t))
                                drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                                drawRect(primary, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 2.5.dp.toPx()))
                                val grid = Color.White.copy(alpha = 0.55f)
                                for (i in 1..2) {
                                    val gx = l + (r - l) * i / 3f; val gy = t + (b - t) * i / 3f
                                    drawLine(grid, Offset(gx, t), Offset(gx, b), strokeWidth = 1.dp.toPx())
                                    drawLine(grid, Offset(l, gy), Offset(r, gy), strokeWidth = 1.dp.toPx())
                                }
                                val handle = 9.dp.toPx()
                                listOf(
                                    Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b),
                                    Offset((l + r) / 2, t), Offset((l + r) / 2, b), Offset(l, (t + b) / 2), Offset(r, (t + b) / 2)
                                ).forEach {
                                    drawCircle(Color.White, handle, it)
                                    drawCircle(primary, handle, it, style = Stroke(width = 2.5.dp.toPx()))
                                }
                            }
                        }
                        }
                    }
                    }

                    // History + page navigation
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = { pageFile?.let(onUndoPageEdit); resetEdits() },
                            enabled = canUndo
                        ) { Icon(Icons.Default.Undo, "Undo last edit on this page") }
                        FilledTonalIconButton(
                            onClick = { pageFile?.let(onRedoPageEdit); resetEdits() },
                            enabled = canRedo
                        ) { Icon(Icons.Default.Redo, "Redo edit on this page") }
                        FilledTonalIconButton(
                            onClick = { pageFile?.let(onRestoreOriginal); resetEdits() },
                            enabled = canUndo
                        ) { Icon(Icons.Default.RestartAlt, "Restore original page") }
                        Spacer(Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(50), color = colors.surfaceContainerHigh) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { if (pageIndex > 0) { resetEdits(); pageIndex-- } }, enabled = pageIndex > 0) { Icon(Icons.Default.ChevronLeft, "Previous page") }
                                Text("${pageIndex + 1} / ${pages.size}", style = MaterialTheme.typography.labelLarge)
                                IconButton(onClick = { if (pageIndex < pages.lastIndex) { resetEdits(); pageIndex++ } }, enabled = pageIndex < pages.lastIndex) { Icon(Icons.Default.ChevronRight, "Next page") }
                            }
                        }
                    }

                    // Editing tools
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        EditorAction("Rotate", Icons.Default.RotateRight, Modifier.weight(1f), selected = rotation != 0) { rotation = (rotation + 90) % 360 }
                        EditorAction("Crop & adjust", Icons.Default.Tune, Modifier.weight(1f), selected = editing) { editing = !editing }
                        EditorAction(if (grayscale) "Colour" else "B&W", Icons.Default.Contrast, Modifier.weight(1f), selected = grayscale) { grayscale = !grayscale }
                    }
                    if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Drag the corners or edges of the box to crop.",
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { left = 0f; top = 0f; right = 0f; bottom = 0f; perspective = 0f }, enabled = left + top + right + bottom + perspective > 0f) { Text("Reset crop") }
                        }
                        Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer) {
                            LazyColumn(Modifier.heightIn(max = 200.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
                                item { EditSlider("Keystone", perspective) { perspective = it } }
                                item { EditSlider("Brightness", (brightness + 80f) / 160f) { brightness = it * 160f - 80f } }
                                item { EditSlider("Contrast", (contrast - 0.5f) / 1.5f) { contrast = 0.5f + it * 1.5f } }
                            }
                        }
                    }

                    // Primary actions
                    if (hasEdits) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { resetEdits() }, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp)) { Text("Discard") }
                            Button(
                                onClick = { pageFile?.let { onEditPage(it, settings) }; resetEdits() },
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Apply") }
                        }
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        EmptyState(Icons.Default.Image, "No page images", "This document has no page images. You can still share its PDF from the document menu.")
                    }
                }
            }
        }

        pendingDeletePage?.let { (index, file) ->
            ConfirmDialog(
                title = "Delete page ${index + 1}?",
                message = "This page will be removed from the document and its PDF will be rebuilt.",
                confirmLabel = "Delete",
                destructive = true,
                onDismiss = { pendingDeletePage = null },
                onConfirm = {
                    onDeletePage(file)
                    pageIndex = (pageIndex - 1).coerceAtLeast(0)
                    pendingDeletePage = null
                }
            )
        }
    }
}

/** A neighbouring page shown while swiping; it has no edit overlay. */
@Composable
private fun PagerPageImage(file: File, index: Int, version: Int) {
    val bitmap = remember(file.absolutePath, file.lastModified(), version) { loadPreviewBitmap(file) }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            "Scanned page ${index + 1}",
            Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun PageManagerRow(
    index: Int,
    file: File,
    last: Boolean,
    selected: Boolean,
    version: Int,
    onOpen: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val thumb = rememberThumbnail(file, maxWidth = 160, maxHeight = 200, version = version)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.6f) else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(44.dp).height(56.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Text("Page ${index + 1}", modifier = Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            IconButton(onClick = onUp, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, "Move page up") }
            IconButton(onClick = onDown, enabled = !last) { Icon(Icons.Default.KeyboardArrowDown, "Move page down") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Delete page", tint = colors.error) }
        }
    }
}

@Composable
private fun EditorAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            Icon(icon, null, tint = if (selected) colors.onPrimaryContainer else colors.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EditSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.width(84.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value.coerceIn(0f, 1f), onValueChange = onValueChange, valueRange = 0f..1f, modifier = Modifier.weight(1f))
        Text("${(value * 100).toInt()}%", modifier = Modifier.width(40.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
