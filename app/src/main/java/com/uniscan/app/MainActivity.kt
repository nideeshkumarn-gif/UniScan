package com.uniscan.app

import android.content.ContentValues
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PageEditSettings(
    val rotation: Int = 0,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val grayscale: Boolean = false,
    val perspective: Float = 0f
)

data class ScanDoc(
    val name: String,
    val folder: String,
    val pdf: File,
    val pages: List<File>,
    val modified: Long
)

class MainActivity : FragmentActivity() {
    private var scanFolder = DEFAULT_FOLDER
    private var appendTarget: ScanDoc? = null
    private var incomingImportUris by mutableStateOf<List<Uri>>(emptyList())
    private var refresh by mutableIntStateOf(0)
    private var unlocked by mutableStateOf(false)
    private var settings by mutableStateOf(AppSettings())
    /** True while UniScan has handed off to another screen (scanner, picker, share sheet). */
    private var externalFlowActive = false
    private lateinit var prefs: SharedPreferences
    private lateinit var scanLauncher: ActivityResultLauncher<IntentSenderRequest>
    private lateinit var backupLauncher: ActivityResultLauncher<String>
    private lateinit var restoreLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var importLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var savePdfLauncher: ActivityResultLauncher<String>
    private lateinit var saveImagesTreeLauncher: ActivityResultLauncher<Uri?>
    /** Document waiting for the user to pick where its PDF or images should be saved. */
    private var pendingSaveDoc: ScanDoc? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("uniscan_settings", MODE_PRIVATE)
        settings = loadSettings()
        ensureFolders()
        incomingImportUris = extractIncomingUris(intent)
        scanLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                scan?.let {
                    val target = appendTarget
                    if (target != null) appendPages(target, it) else saveScan(it)
                }
            }
            appendTarget = null
        }
        backupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            uri?.let { createBackup(it) }
        }
        restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { restoreBackup(it) }
        }
        importLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) importDocuments(uris)
        }
        savePdfLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            val doc = pendingSaveDoc
            pendingSaveDoc = null
            if (uri != null && doc != null) savePdfTo(doc, uri)
        }
        saveImagesTreeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            val doc = pendingSaveDoc
            pendingSaveDoc = null
            if (tree != null && doc != null) saveImagesToTree(doc, tree)
        }
        // Draw behind the system bars from the first frame; icon contrast follows the chosen theme.
        val systemDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        applySystemBars(settings.themeMode == ThemeMode.DARK || (settings.themeMode == ThemeMode.SYSTEM && systemDark))
        val appVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }

        setContent {
            LaunchedEffect(unlocked, incomingImportUris) {
                if (unlocked && incomingImportUris.isNotEmpty()) {
                    val queued = incomingImportUris
                    incomingImportUris = emptyList()
                    importDocuments(queued)
                }
            }
            UniScanTheme(settings) {
                val dark = settings.isDark()
                LaunchedEffect(dark) { applySystemBars(dark) }
                val pinHash = prefs.getString("pin_hash", null)
                if (!unlocked) {
                    PinGate(
                        setupRequired = pinHash == null,
                        onUnlock = { entered -> val valid = verifyPin(entered); if (valid) unlocked = true; valid },
                        onSetPin = { newPin -> storePin(newPin); unlocked = true },
                        onBiometric = { launchBiometric() },
                        biometricAvailable = settings.biometricEnabled && biometricReady()
                    )
                } else {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    UniScanHome(
                        documents = remember(refresh) { loadDocuments() },
                        folders = remember(refresh) { listFolders() },
                        settings = settings,
                        version = refresh,
                        appVersion = appVersion,
                        actions = buildActions()
                    )
                    }
                }
            }
        }
    }

    private fun applySystemBars(dark: Boolean) {
        val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private fun buildActions() = UniScanActions(
        onScan = { folder -> appendTarget = null; scanFolder = folder; launchScanner() },
        onImport = { folder ->
            scanFolder = folder
            externalFlowActive = true
            importLauncher.launch(arrayOf("application/pdf", "image/jpeg", "image/png", "image/*"))
        },
        onAddPages = { doc -> appendTarget = doc; launchScanner() },
        onCreateFolder = { createFolder(it); refresh++ },
        onRenameFolder = { old, new -> renameFolder(old, new); refresh++ },
        onDeleteFolder = { deleteFolder(it); refresh++ },
        onRename = { doc, newName -> renameDocument(doc, newName); refresh++ },
        onMoveFolder = { doc, folder -> moveDocumentToFolder(doc, folder); refresh++ },
        onDelete = { doc -> doc.pdf.parentFile?.deleteRecursively(); refresh++ },
        onSharePdf = { sharePdf(it) },
        onShareImages = { shareImages(it.pages) },
        onSavePdf = { doc ->
            if (!doc.pdf.exists()) toast("This document has no PDF to save")
            else {
                pendingSaveDoc = doc
                externalFlowActive = true
                savePdfLauncher.launch("${exportBaseName(doc)}.pdf")
            }
        },
        onSaveImages = { doc -> saveImages(doc) },
        onEditPage = { doc, page, edit -> editPage(doc, page, edit); refresh++ },
        onUndoPageEdit = { doc, page -> undoPageEdit(doc, page); refresh++ },
        onRedoPageEdit = { doc, page -> redoPageEdit(doc, page); refresh++ },
        onRestoreOriginal = { doc, page -> restorePageOriginal(doc, page); refresh++ },
        onDeletePage = { doc, page -> deletePage(doc, page); refresh++ },
        onMovePage = { doc, index, delta -> movePage(doc, index, delta); refresh++ },
        onBackup = {
            externalFlowActive = true
            backupLauncher.launch("UniScan_Backup_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}.zip")
        },
        onRestore = {
            externalFlowActive = true
            restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        },
        onUpdateSettings = { transform -> updateSettings(transform(settings)) },
        onToggleBiometric = { enabled ->
            if (!enabled || biometricReady()) {
                updateSettings(settings.copy(biometricEnabled = enabled))
            } else {
                toast("Set up a fingerprint or screen lock in Android settings first.")
            }
        },
        onChangePin = { current, new -> if (verifyPin(current)) { storePin(new); toast("PIN updated"); true } else false },
        onLock = { unlocked = false }
    )

    // ---- Settings ----

    private fun loadSettings(): AppSettings {
        val legacyDark = prefs.getBoolean("dark_mode", false)
        val mode = prefs.getString("theme_mode", null)?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
            ?: if (legacyDark) ThemeMode.DARK else ThemeMode.SYSTEM
        return AppSettings(
            themeMode = mode,
            accent = prefs.getString("accent", null)?.let { name -> AccentPalette.entries.firstOrNull { it.name == name } } ?: AccentPalette.OCEAN,
            dynamicColor = prefs.getBoolean("dynamic_color", false),
            pureBlack = prefs.getBoolean("pure_black", false),
            sortOrder = prefs.getString("sort_order", null)?.let { name -> SortOrder.entries.firstOrNull { it.name == name } } ?: SortOrder.NEWEST,
            gridView = prefs.getBoolean("grid_view", false),
            confirmDelete = prefs.getBoolean("confirm_delete", true),
            autoLock = prefs.getBoolean("auto_lock", false),
            biometricEnabled = prefs.getBoolean("biometric_enabled", false)
        )
    }

    private fun updateSettings(new: AppSettings) {
        settings = new
        prefs.edit()
            .putString("theme_mode", new.themeMode.name)
            .putBoolean("dark_mode", new.themeMode == ThemeMode.DARK)
            .putString("accent", new.accent.name)
            .putBoolean("dynamic_color", new.dynamicColor)
            .putBoolean("pure_black", new.pureBlack)
            .putString("sort_order", new.sortOrder.name)
            .putBoolean("grid_view", new.gridView)
            .putBoolean("confirm_delete", new.confirmDelete)
            .putBoolean("auto_lock", new.autoLock)
            .putBoolean("biometric_enabled", new.biometricEnabled)
            .apply()
    }

    private fun biometricReady(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private fun verifyPin(entered: String): Boolean {
        val hash = prefs.getString("pin_hash", null) ?: return false
        return hash == hashPin(entered, prefs.getString("pin_salt", "") ?: "")
    }

    private fun storePin(newPin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        prefs.edit().putString("pin_salt", salt).putString("pin_hash", hashPin(newPin, salt)).apply()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    // ---- Auto-lock ----

    override fun onResume() {
        super.onResume()
        externalFlowActive = false
    }

    override fun onStop() {
        super.onStop()
        if (settings.autoLock && unlocked && !externalFlowActive && !isChangingConfigurations) {
            unlocked = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractIncomingUris(intent)
        if (incoming.isNotEmpty()) incomingImportUris = incoming
    }

    private fun extractIncomingUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val found = linkedSetOf<Uri>()
        intent.data?.let { found += it }
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { found += it }
        }
        try {
            if (intent.action == Intent.ACTION_SEND) {
                val uri = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                uri?.let { found += it }
            } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                @Suppress("DEPRECATION")
                val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                list?.forEach { found += it }
            }
        } catch (_: Exception) { }
        return found.toList()
    }

    private fun hashPin(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt.toByteArray(Charsets.UTF_8), 120_000, 256)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return derived.joinToString("") { "%02x".format(it) }
    }

    private fun launchBiometric() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock UniScan")
            .setSubtitle("Verify your identity to access your documents")
            .setNegativeButtonText("Use PIN")
            .build()
        prompt.authenticate(info)
    }

    private fun rootDir() = File(filesDir, "scans")
    private fun ensureFolders() {
        rootDir().mkdirs()
        File(rootDir(), "Unsorted").mkdirs()
    }
    private fun safeFolder(name: String) = name.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { "Unsorted" }
    private fun listFolders(): List<String> = (rootDir().listFiles()?.filter { it.isDirectory }?.map { it.name } ?: emptyList()).sorted()
    private fun createFolder(name: String) {
        val safe = safeFolder(name)
        File(rootDir(), safe).mkdirs()
    }

    private fun renameFolder(old: String, newName: String) {
        if (old == DEFAULT_FOLDER) return
        val cleaned = newName.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").trim()
        if (cleaned.isBlank()) return
        val source = File(rootDir(), old)
        val target = File(rootDir(), cleaned)
        when {
            target.exists() -> toast("A folder named $cleaned already exists")
            !source.renameTo(target) -> toast("Could not rename this folder")
        }
    }

    private fun deleteFolder(name: String) {
        if (name == DEFAULT_FOLDER) return
        val dir = File(rootDir(), name)
        if (dir.canonicalFile.parentFile?.canonicalPath != rootDir().canonicalPath) return
        if (!dir.deleteRecursively()) toast("Could not delete this folder")
    }

    private fun loadDocuments(): List<ScanDoc> {
        val result = mutableListOf<ScanDoc>()
        rootDir().walkTopDown().filter { it.isFile && it.name == "document.pdf" }.forEach { pdf ->
            val docDir = pdf.parentFile ?: return@forEach
            val pagesDir = File(docDir, "pages")
            val pages = pagesDir.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()
            val relative = docDir.relativeTo(rootDir()).invariantSeparatorsPath
            val folder = relative.substringBefore("/")
            result += ScanDoc(docDir.name, folder, pdf, pages, pdf.lastModified())
        }
        return result.sortedByDescending { it.modified }
    }


    // Creates a portable ZIP containing the complete scans/ folder hierarchy.
    private fun createBackup(destination: Uri) {
        try {
            contentResolver.openOutputStream(destination)?.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    val base = rootDir()
                    base.walkTopDown().filter { it.isFile }.forEach { file ->
                        val relative = file.relativeTo(base.parentFile).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry(relative))
                        FileInputStream(file).use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            Toast.makeText(this, "Backup created successfully", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Backup failed: ${e.localizedMessage ?: "unknown error"}", Toast.LENGTH_LONG).show()
        }
    }

    // Restores into app storage, merging folders. Existing files with the same path are replaced.
    // Canonical-path validation prevents ZIP entries from escaping the scans directory.
    private fun restoreBackup(source: Uri) {
        try {
            val base = rootDir()
            val baseCanonical = base.canonicalFile
            contentResolver.openInputStream(source)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val target = File(filesDir, entry.name).canonicalFile
                        val allowedRoot = baseCanonical.path + File.separator
                        if (!target.path.startsWith(allowedRoot) && target != baseCanonical) {
                            throw SecurityException("Backup contains an invalid file path")
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { output -> zip.copyTo(output) }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            }
            refresh++
            Toast.makeText(this, "Backup restored successfully", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Restore failed: ${e.localizedMessage ?: "invalid backup"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchScanner() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        val scanner = GmsDocumentScanning.getClient(options)
        scanner.getStartScanIntent(this)
            .addOnSuccessListener { sender ->
                externalFlowActive = true
                scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            .addOnFailureListener {
                appendTarget = null
                toast("Scanner unavailable: ${it.localizedMessage ?: "check Google Play services"}")
            }
    }



    private fun appendPages(doc: ScanDoc, result: GmsDocumentScanningResult) {
        try {
            val pagesDir = File(doc.pdf.parentFile, "pages")
            pagesDir.mkdirs()
            var next = (pagesDir.listFiles()?.count { it.extension.equals("jpg", true) } ?: 0) + 1
            result.pages?.forEach { page ->
                val target = File(pagesDir, "page_${next.toString().padStart(3, '0')}.jpg")
                contentResolver.openInputStream(page.imageUri)?.use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                next++
            }
            val updatedPages = pagesDir.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()
            rebuildPdf(doc.copy(pages = updatedPages))
            refresh++
            Toast.makeText(this, "Pages added to ${doc.name}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Could not append pages: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveScan(result: GmsDocumentScanningResult) {
        try {
            val now = Date()
            val year = SimpleDateFormat("yyyy", Locale.US).format(now)
            val month = SimpleDateFormat("MM_MMMM", Locale.US).format(now)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
            val monthDir = File(File(File(rootDir(), safeFolder(scanFolder)), year), month)
            monthDir.mkdirs()
            val docDir = File(monthDir, "Scan_$stamp")
            val pagesDir = File(docDir, "pages")
            pagesDir.mkdirs()

            result.pdf?.uri?.let { uri ->
                contentResolver.openInputStream(uri)?.use { input ->
                    File(docDir, "document.pdf").outputStream().use { output -> input.copyTo(output) }
                }
            }

            result.pages?.forEachIndexed { index, page ->
                contentResolver.openInputStream(page.imageUri)?.use { input ->
                    File(pagesDir, "page_${(index + 1).toString().padStart(3, '0')}.jpg")
                        .outputStream().use { output -> input.copyTo(output) }
                }
            }
            refresh++
            toast("Saved to ${safeFolder(scanFolder)}")
        } catch (e: Exception) {
            toast("Could not save scan: ${e.localizedMessage ?: "unknown error"}")
        }
    }





    private fun displayName(uri: Uri): String {
        var name: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
        }
        return (name ?: uri.lastPathSegment ?: "Imported_Document")
            .substringAfterLast('/').substringBeforeLast('.', missingDelimiterValue = name ?: "Imported_Document")
            .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Imported_Document" }
    }

    private fun createImportedDirectory(baseName: String): File {
        val now = Date()
        val year = SimpleDateFormat("yyyy", Locale.US).format(now)
        val month = SimpleDateFormat("MM_MMMM", Locale.US).format(now)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(now)
        val monthDir = File(File(File(rootDir(), safeFolder(scanFolder)), year), month)
        monthDir.mkdirs()
        val safeName = safeFolder(baseName).take(48)
        var dir = File(monthDir, "${safeName}_$stamp")
        var suffix = 1
        while (dir.exists()) {
            dir = File(monthDir, "${safeName}_${stamp}_${suffix++}")
        }
        File(dir, "pages").mkdirs()
        return dir
    }

    private fun importDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        var imported = 0
        var failed = 0
        val imageUris = mutableListOf<Uri>()
        uris.forEach { uri ->
            val mime = contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()
            val name = displayName(uri)
            try {
                if (mime == "application/pdf" || name.endsWith(".pdf", true)) {
                    if (importPdf(uri, name)) imported++ else failed++
                } else if (mime.startsWith("image/") ||
                    name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) || name.endsWith(".png", true)) {
                    imageUris += uri
                } else {
                    failed++
                }
            } catch (_: Exception) {
                failed++
            }
        }
        if (imageUris.isNotEmpty()) {
            try {
                if (importImages(imageUris)) imported++ else failed++
            } catch (_: Exception) { failed++ }
        }
        refresh++
        val message = when {
            imported > 0 && failed == 0 -> "$imported document(s) imported"
            imported > 0 -> "$imported imported; $failed could not be imported"
            else -> "No supported documents could be imported"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun importPdf(uri: Uri, originalName: String): Boolean {
        val dir = createImportedDirectory(originalName)
        val pdfFile = File(dir, "document.pdf")
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(pdfFile).use { output -> input.copyTo(output) }
        } ?: return false

        val pagesDir = File(dir, "pages")
        var rendered = 0
        val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(descriptor).use { renderer ->
            for (index in 0 until renderer.pageCount) {
                renderer.openPage(index).use { page ->
                    val maxDimension = maxOf(page.width, page.height).coerceAtLeast(1)
                    val scale = minOf(2.0f, 2200f / maxDimension)
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val target = File(pagesDir, "page_${(index + 1).toString().padStart(3, '0')}.jpg")
                    FileOutputStream(target).use { output -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output) }
                    bitmap.recycle()
                    rendered++
                }
            }
        }
        descriptor.close()
        if (rendered == 0) {
            dir.deleteRecursively()
            return false
        }
        return true
    }

    private fun importImages(uris: List<Uri>): Boolean {
        if (uris.isEmpty()) return false
        val baseName = if (uris.size == 1) displayName(uris.first()) else "Imported_Images"
        val dir = createImportedDirectory(baseName)
        val pagesDir = File(dir, "pages")
        var importedPages = 0
        uris.forEach { uri ->
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: return@forEach
            val target = File(pagesDir, "page_${(++importedPages).toString().padStart(3, '0')}.jpg")
            FileOutputStream(target).use { output -> bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output) }
            bitmap.recycle()
        }
        if (importedPages == 0) {
            dir.deleteRecursively()
            return false
        }
        val pageList = pagesDir.listFiles()?.filter { it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()
        val doc = ScanDoc(dir.name, dir.relativeTo(rootDir()).invariantSeparatorsPath.substringBefore("/"), File(dir, "document.pdf"), pageList, System.currentTimeMillis())
        rebuildPdf(doc)
        return true
    }

    private fun pageFiles(doc: ScanDoc): MutableList<File> {
        val dir = File(doc.pdf.parentFile, "pages")
        dir.mkdirs()
        return (dir.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) } ?: emptyList())
            .sortedBy { it.name }.toMutableList()
    }

    private fun renumberPages(doc: ScanDoc, ordered: List<File>) {
        val docDir = doc.pdf.parentFile ?: return
        val dir = File(docDir, "pages")
        val historyRoot = File(docDir, "edit_history")
        val legacyRoot = File(docDir, "edit_originals")
        // Stage pages together with their edit history so that undo/redo and "restore original"
        // keep following the same physical page after it is reordered.
        data class Staged(val page: File, val history: File?, val legacy: File?)
        val staged = mutableListOf<Staged>()
        ordered.forEachIndexed { index, file ->
            val token = "stage_${System.nanoTime()}_$index"
            val temp = File(dir, "$token.tmp")
            if (file.exists() && file.renameTo(temp)) {
                val h = File(historyRoot, file.nameWithoutExtension).takeIf { it.exists() }?.let { src ->
                    File(historyRoot, token).takeIf { src.renameTo(it) }
                }
                val lg = File(legacyRoot, file.name).takeIf { it.exists() }?.let { src ->
                    File(legacyRoot, "$token.tmp").takeIf { src.renameTo(it) }
                }
                staged += Staged(temp, h, lg)
            }
        }
        val finalFiles = staged.mapIndexed { index, item ->
            val base = "page_${(index + 1).toString().padStart(3, '0')}"
            val target = File(dir, "$base.jpg")
            if (target.exists()) target.delete()
            item.page.renameTo(target)
            item.history?.let { h ->
                val dest = File(historyRoot, base)
                if (dest.exists()) dest.deleteRecursively()
                h.renameTo(dest)
            }
            item.legacy?.let { lg ->
                val dest = File(legacyRoot, "$base.jpg")
                if (dest.exists()) dest.delete()
                lg.renameTo(dest)
            }
            target
        }
        rebuildPdf(doc.copy(pages = finalFiles))
    }

    private fun deletePage(doc: ScanDoc, page: File) {
        val ordered = pageFiles(doc).filter { it.absolutePath != page.absolutePath }
        page.delete()
        File(File(doc.pdf.parentFile, "edit_history"), page.nameWithoutExtension).deleteRecursively()
        File(File(doc.pdf.parentFile, "edit_originals"), page.name).delete()
        renumberPages(doc, ordered)
    }

    private fun movePage(doc: ScanDoc, index: Int, delta: Int) {
        val ordered = pageFiles(doc)
        val target = index + delta
        if (index !in ordered.indices || target !in ordered.indices) return
        val item = ordered.removeAt(index)
        ordered.add(target, item)
        renumberPages(doc, ordered)
    }

    private fun moveDocumentToFolder(doc: ScanDoc, folderName: String) {
        val destinationFolder = File(rootDir(), safeFolder(folderName))
        destinationFolder.mkdirs()
        val source = doc.pdf.parentFile ?: return
        if (source.parentFile?.absolutePath == destinationFolder.absolutePath) return
        val destination = File(destinationFolder, source.name)
        if (destination.exists()) {
            Toast.makeText(this, "A document with this name already exists in that folder", Toast.LENGTH_LONG).show()
            return
        }
        if (!source.renameTo(destination)) {
            Toast.makeText(this, "Could not move this document", Toast.LENGTH_LONG).show()
        }
    }

    private fun pageHistoryDir(doc: ScanDoc, pageFile: File, stack: String): File =
        File(File(File(doc.pdf.parentFile, "edit_history"), pageFile.nameWithoutExtension), stack)

    private fun historySnapshots(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()

    private fun hasPageUndo(doc: ScanDoc, pageFile: File): Boolean {
        val stack = historySnapshots(pageHistoryDir(doc, pageFile, "undo"))
        val legacy = File(File(doc.pdf.parentFile, "edit_originals"), pageFile.name)
        return stack.isNotEmpty() || legacy.exists()
    }

    private fun hasPageRedo(doc: ScanDoc, pageFile: File): Boolean =
        historySnapshots(pageHistoryDir(doc, pageFile, "redo")).isNotEmpty()

    private fun pushHistorySnapshot(doc: ScanDoc, pageFile: File, stack: String) {
        val dir = pageHistoryDir(doc, pageFile, stack)
        dir.mkdirs()
        val nextIndex = historySnapshots(dir).mapNotNull { it.nameWithoutExtension.toIntOrNull() }.maxOrNull()?.plus(1) ?: 1
        val next = nextIndex.toString().padStart(6, '0') + ".jpg"
        pageFile.copyTo(File(dir, next), overwrite = true)
        // Keep the history bounded to avoid unbounded storage growth.
        historySnapshots(dir).take((historySnapshots(dir).size - 20).coerceAtLeast(0)).forEach { it.delete() }
    }

    private fun undoPageEdit(doc: ScanDoc, pageFile: File) {
        val undoDir = pageHistoryDir(doc, pageFile, "undo")
        val snapshots = historySnapshots(undoDir)
        if (snapshots.isNotEmpty()) {
            val previous = snapshots.last()
            pushHistorySnapshot(doc, pageFile, "redo")
            pageFile.writeBytes(previous.readBytes())
            previous.delete()
        } else {
            // Backward compatibility with v1.5.9's single-original backup.
            val original = File(File(doc.pdf.parentFile, "edit_originals"), pageFile.name)
            if (!original.exists()) return
            pushHistorySnapshot(doc, pageFile, "redo")
            original.copyTo(pageFile, overwrite = true)
            original.delete()
            original.parentFile?.listFiles()?.takeIf { it.isEmpty() }?.let { original.parentFile?.delete() }
        }
        rebuildPdf(doc.copy(pages = pageFiles(doc)))
    }

    private fun redoPageEdit(doc: ScanDoc, pageFile: File) {
        val redoDir = pageHistoryDir(doc, pageFile, "redo")
        val snapshots = historySnapshots(redoDir)
        if (snapshots.isEmpty()) return
        pushHistorySnapshot(doc, pageFile, "undo")
        val next = snapshots.last()
        pageFile.writeBytes(next.readBytes())
        next.delete()
        rebuildPdf(doc.copy(pages = pageFiles(doc)))
    }

    private fun pageOriginalFile(doc: ScanDoc, pageFile: File): File =
        File(File(File(doc.pdf.parentFile, "edit_history"), pageFile.nameWithoutExtension), "original.jpg")

    /** Brings the page back to how it was scanned or imported, in one step. Undo reverses it. */
    private fun restorePageOriginal(doc: ScanDoc, pageFile: File) {
        val source = pageOriginalFile(doc, pageFile).takeIf { it.exists() }
            ?: historySnapshots(pageHistoryDir(doc, pageFile, "undo")).firstOrNull()
            ?: File(File(doc.pdf.parentFile, "edit_originals"), pageFile.name).takeIf { it.exists() }
            ?: run { toast("This page has no earlier version"); return }
        try {
            val bytes = source.readBytes()
            pushHistorySnapshot(doc, pageFile, "undo")
            pageFile.writeBytes(bytes)
            pageHistoryDir(doc, pageFile, "redo").deleteRecursively()
            rebuildPdf(doc.copy(pages = pageFiles(doc)))
            toast("Original page restored. Tap Undo to go back.")
        } catch (e: Exception) {
            toast("Could not restore the original: ${e.localizedMessage}")
        }
    }

    private fun editPage(doc: ScanDoc, pageFile: File, settings: PageEditSettings) {
        try {
            var bitmap = BitmapFactory.decodeFile(pageFile.absolutePath) ?: return
            if (settings.rotation % 360 != 0) {
                val matrix = Matrix().apply { postRotate(settings.rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) bitmap.recycle()
                bitmap = rotated
            }
            if (settings.perspective > 0f) {
                val w = bitmap.width.toFloat()
                val h = bitmap.height.toFloat()
                val inset = w * settings.perspective.coerceIn(0f, 0.2f)
                val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
                val dst = floatArrayOf(inset, 0f, w - inset, 0f, w, h, 0f, h)
                val transform = Matrix()
                transform.setPolyToPoly(src, 0, dst, 0, 4)
                val corrected = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(corrected)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(bitmap, transform, paint)
                bitmap.recycle()
                bitmap = corrected
            }
            val x = (bitmap.width * settings.left).toInt().coerceIn(0, bitmap.width - 1)
            val y = (bitmap.height * settings.top).toInt().coerceIn(0, bitmap.height - 1)
            val width = (bitmap.width * (1f - settings.left - settings.right)).toInt().coerceIn(1, bitmap.width - x)
            val height = (bitmap.height * (1f - settings.top - settings.bottom)).toInt().coerceIn(1, bitmap.height - y)
            val cropped = Bitmap.createBitmap(bitmap, x, y, width, height)
            if (cropped !== bitmap) bitmap.recycle()

            val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val contrast = settings.contrast.coerceIn(0.5f, 2f)
            val brightness = settings.brightness.coerceIn(-80f, 80f)
            val saturation = if (settings.grayscale) 0f else 1f
            val colorMatrix = ColorMatrix().apply { setSaturation(saturation) }
            val adjust = ColorMatrix(floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            ))
            colorMatrix.postConcat(adjust)
            paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
            canvas.drawBitmap(cropped, 0f, 0f, paint)
            cropped.recycle()
            val editedTemp = File(pageFile.parentFile, pageFile.nameWithoutExtension + ".edited.tmp")
            FileOutputStream(editedTemp).use { out ->
                if (!output.compress(Bitmap.CompressFormat.JPEG, 94, out)) throw IllegalStateException("Could not encode edited page")
            }
            output.recycle()
            val original = pageOriginalFile(doc, pageFile)
            if (!original.exists() && !hasPageUndo(doc, pageFile)) {
                original.parentFile?.mkdirs()
                pageFile.copyTo(original, overwrite = true)
            }
            pushHistorySnapshot(doc, pageFile, "undo")
            if (pageFile.exists() && !pageFile.delete()) throw IllegalStateException("Could not replace original page")
            if (!editedTemp.renameTo(pageFile)) {
                editedTemp.copyTo(pageFile, overwrite = true)
                editedTemp.delete()
            }
            // A new edit invalidates the redo branch.
            pageHistoryDir(doc, pageFile, "redo").deleteRecursively()
            rebuildPdf(doc.copy(pages = pageFiles(doc)))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Image edit failed: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Rebuilds the document PDF from its page images. The page JPEGs are embedded as they are,
     * so the PDF has exactly the scan's resolution and quality (no downscaling or re-compression).
     */
    private fun rebuildPdf(doc: ScanDoc) {
        JpegPdfWriter.writeFiles(doc.pages, doc.pdf) { file -> reencodeAsJpeg(file) }
    }

    /** Fallback for a page file that is not a plain JPEG: decode it and encode a high-quality JPEG. */
    private fun reencodeAsJpeg(file: File): ByteArray? {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        return try {
            java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Makes sure the PDF that is shared or saved is as sharp as the page images in the app.
     * Versions before 1.8.1 rebuilt the PDF with every page shrunk to 595 pixels wide, and the
     * scanner's own PDF can also hold smaller images than the scanned pages. When the PDF holds one
     * image per page and those images are smaller than the page files, it is rebuilt from the page
     * files. PDFs that are not like that, such as imported text PDFs, are left untouched.
     */
    private fun ensureFullQualityPdf(doc: ScanDoc) {
        try {
            val pages = pageFiles(doc)
            if (pages.isEmpty() || !doc.pdf.exists()) return
            val text = String(doc.pdf.readBytes(), Charsets.ISO_8859_1)
            val imageWidths = Regex("/Width\\s+(\\d+)").findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
            val pageWidth = pages.minOf { file ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                bounds.outWidth.coerceAtLeast(0)
            }
            val lowResolution = imageWidths.size == pages.size && imageWidths.max() < pageWidth
            if (lowResolution) rebuildPdf(doc.copy(pages = pages))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun renameDocument(doc: ScanDoc, newName: String) {
        val cleaned = newName.trim().replace(Regex("[^A-Za-z0-9 _-]"), "").ifBlank { return }
        doc.pdf.parentFile?.let { old ->
            val target = File(old.parentFile, cleaned)
            if (target.exists()) toast("A document named $cleaned already exists here")
            else if (!old.renameTo(target)) toast("Could not rename this document")
        }
    }

    // ---- Save to device ----

    private fun exportBaseName(doc: ScanDoc): String =
        doc.name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "UniScan document" }

    /** Writes a copy of the document's PDF to the location the user picked (Downloads, Drive, SD card, ...). */
    private fun savePdfTo(doc: ScanDoc, uri: Uri) {
        try {
            val output = contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("could not open the destination")
            ensureFullQualityPdf(doc)
            output.use { out -> FileInputStream(doc.pdf).use { it.copyTo(out) } }
            toast("Saved ${exportBaseName(doc)}.pdf")
        } catch (e: Exception) {
            toast("Could not save PDF: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    /**
     * Saves every page as a JPEG. On Android 10+ the pages go straight to the gallery under
     * Pictures/UniScan/<document>, with no storage permission needed. Older versions ask the user
     * to pick a folder instead.
     */
    private fun saveImages(doc: ScanDoc) {
        val pages = doc.pages.filter { it.exists() }
        if (pages.isEmpty()) { toast("This document has no page images to save"); return }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            pendingSaveDoc = doc
            externalFlowActive = true
            saveImagesTreeLauncher.launch(null)
            return
        }
        val base = exportBaseName(doc)
        val resolver = contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        var saved = 0
        pages.forEachIndexed { index, page ->
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, pageFileName(base, index, pages.size))
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/UniScan/$base")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val item = try { resolver.insert(collection, values) } catch (_: Exception) { null } ?: return@forEachIndexed
            try {
                resolver.openOutputStream(item)?.use { out -> FileInputStream(page).use { it.copyTo(out) } }
                    ?: throw IllegalStateException("no output stream")
                resolver.update(item, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                saved++
            } catch (_: Exception) {
                try { resolver.delete(item, null, null) } catch (_: Exception) {}
            }
        }
        reportImageSave(saved, pages.size, "Pictures/UniScan/$base")
    }

    private fun saveImagesToTree(doc: ScanDoc, tree: Uri) {
        val pages = doc.pages.filter { it.exists() }
        val base = exportBaseName(doc)
        var saved = 0
        try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val folder = DocumentsContract.createDocument(contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, base) ?: parent
            pages.forEachIndexed { index, page ->
                try {
                    val target = DocumentsContract.createDocument(contentResolver, folder, "image/jpeg", pageFileName(base, index, pages.size))
                        ?: return@forEachIndexed
                    contentResolver.openOutputStream(target)?.use { out -> FileInputStream(page).use { it.copyTo(out) } }
                    saved++
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            toast("Could not save images: ${e.localizedMessage ?: "unknown error"}")
            return
        }
        reportImageSave(saved, pages.size, "the chosen folder")
    }

    private fun pageFileName(base: String, index: Int, total: Int): String =
        if (total == 1) "$base.jpg" else "${base}_page_${(index + 1).toString().padStart(total.toString().length, '0')}.jpg"

    private fun reportImageSave(saved: Int, total: Int, where: String) {
        when {
            saved == total -> toast("Saved ${pageLabel(saved)} to $where")
            saved > 0 -> toast("Saved $saved of $total pages to $where")
            else -> toast("Could not save the page images")
        }
    }

    /**
     * Shares the PDF under the document's own name. The stored file is always called document.pdf,
     * and most apps (WhatsApp, Gmail, Drive, ...) show the shared file's name, so a copy named after
     * the document is placed in the cache and shared instead.
     */
    private fun sharePdf(doc: ScanDoc) {
        if (!doc.pdf.exists()) { toast("This document has no PDF to share"); return }
        val name = exportBaseName(doc)
        val shareDir = File(cacheDir, "share")
        try {
            shareDir.deleteRecursively()
            shareDir.mkdirs()
            ensureFullQualityPdf(doc)
            val copy = File(shareDir, "$name.pdf")
            doc.pdf.copyTo(copy, overwrite = true)
            shareFile(copy, "application/pdf", name)
        } catch (e: Exception) {
            toast("Could not share PDF: ${e.localizedMessage ?: "unknown error"}")
        }
    }

    private fun shareFile(file: File, mime: String, title: String? = null) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            if (title != null) {
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TITLE, title)
            }
            clipData = android.content.ClipData.newRawUri(title ?: file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        externalFlowActive = true
        startActivity(Intent.createChooser(intent, title?.let { "Share $it" } ?: "Share document"))
    }

    private fun shareImages(files: List<File>) {
        if (files.isEmpty()) return
        val uris = ArrayList<Uri>()
        files.forEach { uris += FileProvider.getUriForFile(this, "$packageName.fileprovider", it) }
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uris[0])
        } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        externalFlowActive = true
        startActivity(Intent.createChooser(intent, "Share scanned images"))
    }
}
