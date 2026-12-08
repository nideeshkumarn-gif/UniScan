package com.uniscan.app

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Light / dark behaviour chosen by the user. */
enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Order of the document list. */
enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    NAME_AZ("Name A–Z"),
    NAME_ZA("Name Z–A"),
    MOST_PAGES("Most pages")
}

/**
 * Accent palettes. Each palette defines the key accent colours for light and dark themes;
 * the neutral surfaces are shared and only very slightly tinted by the accent.
 */
enum class AccentPalette(
    val label: String,
    val light: Color,
    val lightContainer: Color,
    val onLightContainer: Color,
    val dark: Color,
    val darkContainer: Color,
    val onDarkContainer: Color,
    val secondaryLight: Color,
    val secondaryDark: Color
) {
    OCEAN("Ocean", Color(0xFF2563EB), Color(0xFFDCE6FF), Color(0xFF0B2A6B), Color(0xFFA8C2FF), Color(0xFF173A84), Color(0xFFDCE6FF), Color(0xFF0891B2), Color(0xFF7DD3E8)),
    AQUA("Aqua", Color(0xFF0E8AA8), Color(0xFFCFF1FA), Color(0xFF003947), Color(0xFF6FD3EE), Color(0xFF004E61), Color(0xFFCFF1FA), Color(0xFF2563EB), Color(0xFFA8C2FF)),
    EMERALD("Emerald", Color(0xFF0E8F68), Color(0xFFCDF3E2), Color(0xFF00382A), Color(0xFF6BD9AE), Color(0xFF005139), Color(0xFFCDF3E2), Color(0xFF5B7F12), Color(0xFFB8DA7C)),
    VIOLET("Violet", Color(0xFF6D4AE0), Color(0xFFE7DFFF), Color(0xFF24105F), Color(0xFFC9B8FF), Color(0xFF4A2EA8), Color(0xFFE7DFFF), Color(0xFFB0427F), Color(0xFFF2AFD2)),
    SUNSET("Sunset", Color(0xFFD9541E), Color(0xFFFFE1D3), Color(0xFF4A1500), Color(0xFFFFB698), Color(0xFF7A2C08), Color(0xFFFFE1D3), Color(0xFFB7791F), Color(0xFFF2C77E)),
    ROSE("Rose", Color(0xFFC8336A), Color(0xFFFFDCE6), Color(0xFF4A0A22), Color(0xFFFFB1C8), Color(0xFF7D1B42), Color(0xFFFFDCE6), Color(0xFF8E4FC2), Color(0xFFD9B4FF)),
    GRAPHITE("Graphite", Color(0xFF3F4A5C), Color(0xFFDDE3EC), Color(0xFF131C2B), Color(0xFFC3CCD9), Color(0xFF3A4555), Color(0xFFE1E7F0), Color(0xFF5F6B7D), Color(0xFFA9B4C4))
}

/** User preferences that are persisted in SharedPreferences. */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentPalette = AccentPalette.OCEAN,
    val dynamicColor: Boolean = false,
    val pureBlack: Boolean = false,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val gridView: Boolean = false,
    val confirmDelete: Boolean = true,
    val autoLock: Boolean = false,
    val biometricEnabled: Boolean = false
)

fun dynamicColorSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun AppSettings.isDark(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun tint(base: Color, accent: Color, amount: Float) = lerp(base, accent, amount)

fun lightSchemeFor(p: AccentPalette): ColorScheme {
    val a = p.light
    return lightColorScheme(
        primary = a,
        onPrimary = Color.White,
        primaryContainer = p.lightContainer,
        onPrimaryContainer = p.onLightContainer,
        inversePrimary = p.dark,
        secondary = p.secondaryLight,
        onSecondary = Color.White,
        secondaryContainer = tint(Color(0xFFEEF1F5), a, 0.10f),
        onSecondaryContainer = Color(0xFF1C2430),
        tertiary = p.secondaryLight,
        onTertiary = Color.White,
        background = tint(Color(0xFFF7F8FA), a, 0.025f),
        onBackground = Color(0xFF121821),
        surface = tint(Color(0xFFF7F8FA), a, 0.025f),
        onSurface = Color(0xFF121821),
        surfaceVariant = tint(Color(0xFFE6EAF0), a, 0.04f),
        onSurfaceVariant = Color(0xFF586274),
        surfaceTint = a,
        outline = Color(0xFF8A93A3),
        outlineVariant = tint(Color(0xFFDDE2E9), a, 0.03f),
        error = Color(0xFFC62828),
        onError = Color.White,
        errorContainer = Color(0xFFFDE3E1),
        onErrorContainer = Color(0xFF5F1010),
        surfaceBright = Color.White,
        surfaceDim = tint(Color(0xFFDDE1E7), a, 0.03f),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = tint(Color(0xFFF1F3F6), a, 0.03f),
        surfaceContainerHigh = tint(Color(0xFFEBEEF2), a, 0.035f),
        surfaceContainerHighest = tint(Color(0xFFE4E8ED), a, 0.04f)
    )
}

fun darkSchemeFor(p: AccentPalette, pureBlack: Boolean): ColorScheme {
    val a = p.dark
    val bg = if (pureBlack) Color.Black else tint(Color(0xFF0F1217), a, 0.03f)
    return darkColorScheme(
        primary = a,
        onPrimary = p.onLightContainer,
        primaryContainer = p.darkContainer,
        onPrimaryContainer = p.onDarkContainer,
        inversePrimary = p.light,
        secondary = p.secondaryDark,
        onSecondary = Color(0xFF10151C),
        secondaryContainer = tint(Color(0xFF262C36), a, 0.12f),
        onSecondaryContainer = Color(0xFFE3E7EE),
        tertiary = p.secondaryDark,
        onTertiary = Color(0xFF10151C),
        background = bg,
        onBackground = Color(0xFFE6E9EF),
        surface = bg,
        onSurface = Color(0xFFE6E9EF),
        surfaceVariant = tint(if (pureBlack) Color(0xFF1C1E22) else Color(0xFF2A303A), a, 0.05f),
        onSurfaceVariant = Color(0xFFA6AFBD),
        surfaceTint = a,
        outline = Color(0xFF6F7887),
        outlineVariant = if (pureBlack) Color(0xFF26282C) else tint(Color(0xFF2E343E), a, 0.04f),
        error = Color(0xFFFF8A80),
        onError = Color(0xFF5F1010),
        errorContainer = Color(0xFF5C1A1A),
        onErrorContainer = Color(0xFFFFDAD6),
        surfaceBright = tint(Color(0xFF353B45), a, 0.04f),
        surfaceDim = bg,
        surfaceContainerLowest = if (pureBlack) Color.Black else tint(Color(0xFF0A0C10), a, 0.02f),
        surfaceContainerLow = if (pureBlack) Color(0xFF0C0D0F) else tint(Color(0xFF171B21), a, 0.03f),
        surfaceContainer = if (pureBlack) Color(0xFF111215) else tint(Color(0xFF1B2028), a, 0.035f),
        surfaceContainerHigh = if (pureBlack) Color(0xFF17181C) else tint(Color(0xFF232933), a, 0.04f),
        surfaceContainerHighest = if (pureBlack) Color(0xFF1E2024) else tint(Color(0xFF2C323D), a, 0.045f)
    )
}

private val UniScanTypography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
        labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp)
    )
}

private val UniScanShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UniScanTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = settings.isDark()
    val context = LocalContext.current
    val scheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) {
                val dyn = dynamicDarkColorScheme(context)
                if (settings.pureBlack) dyn.copy(
                    background = Color.Black, surface = Color.Black,
                    surfaceContainerLowest = Color.Black, surfaceDim = Color.Black
                ) else dyn
            } else dynamicLightColorScheme(context)
        }
        dark -> darkSchemeFor(settings.accent, settings.pureBlack)
        else -> lightSchemeFor(settings.accent)
    }
    MaterialTheme(colorScheme = scheme, typography = UniScanTypography, shapes = UniScanShapes, content = content)
}
