package com.uniscan.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val MIN_PIN = 4
private const val MAX_PIN = 8

/**
 * Lock screen with an on-screen keypad. Used both for first-run PIN creation (enter + confirm)
 * and for unlocking. Fingerprint unlock is offered automatically when enabled.
 */
@Composable
fun PinGate(
    setupRequired: Boolean,
    onUnlock: (String) -> Boolean,
    onSetPin: (String) -> Unit,
    onBiometric: () -> Unit,
    biometricAvailable: Boolean
) {
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    val confirming = setupRequired && firstPin != null

    LaunchedEffect(Unit) {
        if (!setupRequired && biometricAvailable) onBiometric()
    }

    fun submit() {
        when {
            pin.length < MIN_PIN -> error = "Use at least $MIN_PIN digits"
            setupRequired && firstPin == null -> { firstPin = pin; pin = ""; error = "" }
            setupRequired -> {
                if (pin == firstPin) onSetPin(pin)
                else { error = "PINs didn't match. Start again."; firstPin = null; pin = "" }
            }
            !onUnlock(pin) -> { error = "Incorrect PIN"; pin = "" }
        }
    }

    val title = when {
        !setupRequired -> "Welcome back"
        confirming -> "Confirm your PIN"
        else -> "Create a PIN"
    }
    val subtitle = when {
        !setupRequired -> "Enter your PIN to open your documents"
        confirming -> "Enter the same PIN again"
        else -> "Choose $MIN_PIN–$MAX_PIN digits to protect your scans"
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.6f))
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.DocumentScanner, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            PinDots(length = pin.length, isError = error.isNotEmpty())
            Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.weight(0.4f))

            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { digit ->
                            KeypadKey(label = digit) { if (pin.length < MAX_PIN) { pin += digit; error = "" } }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (!setupRequired && biometricAvailable) KeypadKey(icon = Icons.Default.Fingerprint, description = "Unlock with fingerprint", tonal = false, onClick = onBiometric)
                    else Spacer(Modifier.size(64.dp))
                    KeypadKey(label = "0") { if (pin.length < MAX_PIN) { pin += "0"; error = "" } }
                    KeypadKey(icon = Icons.Default.Backspace, description = "Delete digit", tonal = false) { pin = pin.dropLast(1) }
                }
            }
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = { submit() },
                enabled = pin.length >= MIN_PIN,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text(
                    when {
                        !setupRequired -> "Unlock"
                        confirming -> "Set PIN"
                        else -> "Continue"
                    },
                    style = MaterialTheme.typography.titleSmall
                )
            }
            if (confirming) {
                TextButton(onClick = { firstPin = null; pin = ""; error = "" }) { Text("Start over") }
            }
        }
    }
}

@Composable
private fun PinDots(length: Int, isError: Boolean) {
    val slots = maxOf(MIN_PIN, length)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(slots) { i ->
            val filled = i < length
            val color by animateColorAsState(
                when {
                    isError -> MaterialTheme.colorScheme.error
                    filled -> MaterialTheme.colorScheme.primary
                    else -> Color.Transparent
                }, label = "pinDot"
            )
            Box(
                Modifier.size(14.dp).clip(CircleShape).background(color)
                    .border(1.5.dp, if (filled || isError) color else MaterialTheme.colorScheme.outline, CircleShape)
            )
        }
    }
}

@Composable
private fun KeypadKey(
    label: String? = null,
    icon: ImageVector? = null,
    description: String? = null,
    tonal: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(64.dp),
        shape = CircleShape,
        color = if (tonal) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (label != null) Text(label, fontSize = 26.sp, fontWeight = FontWeight.Medium)
            if (icon != null) Icon(icon, description, modifier = Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
