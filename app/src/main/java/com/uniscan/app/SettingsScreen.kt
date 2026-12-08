@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.uniscan.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun SettingsTab(
    padding: PaddingValues,
    settings: AppSettings,
    appVersion: String,
    documentCount: Int,
    actions: UniScanActions,
    importFolder: String
) {
    var changePin by remember { mutableStateOf(false) }
    val dark = settings.isDark()
    val update = actions.onUpdateSettings

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SettingsSection("Appearance") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { update { it.copy(themeMode = mode) } },
                                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                                icon = {
                                    Icon(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
                                            ThemeMode.LIGHT -> Icons.Default.LightMode
                                            ThemeMode.DARK -> Icons.Default.DarkMode
                                        },
                                        null,
                                        Modifier.size(SegmentedButtonDefaults.IconSize)
                                    )
                                },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Accent colour", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(
                            if (settings.dynamicColor && dynamicColorSupported()) "From wallpaper" else settings.accent.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AccentPalette.entries.forEach { palette ->
                            AccentSwatch(
                                palette = palette,
                                dark = dark,
                                selected = settings.accent == palette && !(settings.dynamicColor && dynamicColorSupported()),
                                onClick = { update { it.copy(accent = palette, dynamicColor = false) } }
                            )
                        }
                    }
                }
                if (dynamicColorSupported()) {
                    SettingsSwitch(
                        icon = Icons.Default.Wallpaper,
                        title = "Match wallpaper colours",
                        subtitle = "Use Material You colours from your wallpaper",
                        checked = settings.dynamicColor,
                        onChange = { on -> update { it.copy(dynamicColor = on) } }
                    )
                }
                SettingsSwitch(
                    icon = Icons.Default.Contrast,
                    title = "Pure black dark theme",
                    subtitle = "Deeper blacks for OLED screens in dark mode",
                    checked = settings.pureBlack,
                    onChange = { on -> update { it.copy(pureBlack = on) } }
                )
            }
        }

        item {
            SettingsSection("Library") {
                var sortMenu by remember { mutableStateOf(false) }
                Box {
                    SettingsRow(
                        icon = Icons.Default.SwapVert,
                        title = "Sort documents",
                        subtitle = settings.sortOrder.label,
                        onClick = { sortMenu = true }
                    )
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }, offset = androidx.compose.ui.unit.DpOffset(56.dp, 0.dp)) {
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = { Text(order.label) },
                                trailingIcon = { if (order == settings.sortOrder) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { sortMenu = false; update { it.copy(sortOrder = order) } }
                            )
                        }
                    }
                }
                SettingsSwitch(
                    icon = Icons.Default.GridView,
                    title = "Grid layout",
                    subtitle = "Show documents as large thumbnails",
                    checked = settings.gridView,
                    onChange = { on -> update { it.copy(gridView = on) } }
                )
                SettingsSwitch(
                    icon = Icons.Default.DeleteOutline,
                    title = "Confirm before deleting",
                    subtitle = "Ask before removing documents or pages",
                    checked = settings.confirmDelete,
                    onChange = { on -> update { it.copy(confirmDelete = on) } }
                )
            }
        }

        item {
            SettingsSection("Security") {
                SettingsSwitch(
                    icon = Icons.Default.Fingerprint,
                    title = "Fingerprint unlock",
                    subtitle = "Unlock with a fingerprint instead of your PIN",
                    checked = settings.biometricEnabled,
                    onChange = actions.onToggleBiometric
                )
                SettingsSwitch(
                    icon = Icons.Default.LockClock,
                    title = "Lock when leaving the app",
                    subtitle = "Ask for your PIN each time you come back",
                    checked = settings.autoLock,
                    onChange = { on -> update { it.copy(autoLock = on) } }
                )
                SettingsRow(icon = Icons.Default.Password, title = "Change PIN", subtitle = "Update the PIN that protects UniScan", onClick = { changePin = true })
                SettingsRow(icon = Icons.Default.Lock, title = "Lock now", subtitle = null, onClick = actions.onLock)
            }
        }

        item {
            SettingsSection("Backup & import") {
                SettingsRow(icon = Icons.Default.FileOpen, title = "Import documents", subtitle = "PDF, JPEG or PNG into $importFolder", onClick = { actions.onImport(importFolder) })
                SettingsRow(icon = Icons.Default.CloudUpload, title = "Back up documents", subtitle = "Save all folders and scans to a ZIP file", onClick = actions.onBackup)
                SettingsRow(icon = Icons.Default.CloudDownload, title = "Restore backup", subtitle = "Merge a UniScan ZIP backup into this device", onClick = actions.onRestore)
            }
        }

        item {
            SettingsSection("About") {
                SettingsRow(
                    icon = Icons.Default.Info,
                    title = "UniScan $appVersion",
                    subtitle = "$documentCount ${if (documentCount == 1) "document" else "documents"} stored privately on this device. Nothing is uploaded.",
                    onClick = null
                )
            }
        }
    }

    if (changePin) {
        ChangePinDialog(onDismiss = { changePin = false }, onChange = actions.onChangePin)
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), content = content)
        }
    }
}

@Composable
private fun SettingsIcon(icon: ImageVector) {
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)?) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onClick != null) Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsSwitch(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AccentSwatch(palette: AccentPalette, dark: Boolean, selected: Boolean, onClick: () -> Unit) {
    val main = if (dark) palette.dark else palette.light
    val container = if (dark) palette.darkContainer else palette.lightContainer
    val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .border(2.dp, ring, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${palette.label} accent" + if (selected) ", selected" else "" },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(main), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Default.Check, null, tint = if (dark) palette.onLightContainer else Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ChangePinDialog(onDismiss: () -> Unit, onChange: (String, String) -> Boolean) {
    var current by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val accept: (String, (String) -> Unit) -> Unit = { value, set ->
        if (value.length <= 8 && value.all(Char::isDigit)) { set(value); error = "" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Password, null) },
        title = { Text("Change PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinInput(current, "Current PIN") { v -> accept(v) { current = it } }
                PinInput(newPin, "New PIN (4–8 digits)") { v -> accept(v) { newPin = it } }
                PinInput(confirm, "Confirm new PIN") { v -> accept(v) { confirm = it } }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    newPin.length < 4 -> error = "The new PIN needs at least 4 digits."
                    newPin != confirm -> error = "The new PINs don't match."
                    !onChange(current, newPin) -> error = "The current PIN is incorrect."
                    else -> onDismiss()
                }
            }, enabled = current.length >= 4 && newPin.isNotEmpty() && confirm.isNotEmpty()) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PinInput(value: String, label: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}
