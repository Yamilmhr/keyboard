// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private val MhrObsidianColorScheme = darkColorScheme(
    primary = Color(0xFF787FE8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF282D5C),
    onPrimaryContainer = Color(0xFFD6DAEE),
    secondary = Color(0xFF8C9EFF),
    onSecondary = Color(0xFF0D0F18),
    secondaryContainer = Color(0xFF232638),
    onSecondaryContainer = Color(0xFFD6DAEE),
    tertiary = Color(0xFF93F0A3),
    onTertiary = Color(0xFF0B2913),
    tertiaryContainer = Color(0xFF1C3828),
    onTertiaryContainer = Color(0xFF93F0A3),
    background = Color(0xFF0D0F18),
    onBackground = Color(0xFFF3F5FC),
    surface = Color(0xFF0D0F18),
    onSurface = Color(0xFFF3F5FC),
    surfaceVariant = Color(0xFF171923),
    onSurfaceVariant = Color(0xFF9EA5C4),
    surfaceContainerLowest = Color(0xFF0A0C14),
    surfaceContainerLow = Color(0xFF131622),
    surfaceContainer = Color(0xFF11131F),
    surfaceContainerHigh = Color(0xFF171923),
    surfaceContainerHighest = Color(0xFF1E2232),
    outline = Color(0xFF2B2F44),
    outlineVariant = Color(0xFF2B2F44),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3E1B20),
    errorContainer = Color(0xFF3E1B20),
    onErrorContainer = Color(0xFFFFA8AD)
)

@Composable
@Suppress("UNUSED_PARAMETER")
fun Theme(dark: Boolean = true, content: @Composable () -> Unit) {
    val material3 = Typography()
    MaterialTheme(
        colorScheme = MhrObsidianColorScheme,
        typography = Typography(
            titleLarge = material3.titleLarge.copy(fontWeight = FontWeight.Bold),
            titleMedium = material3.titleMedium.copy(fontWeight = FontWeight.Bold),
            titleSmall = material3.titleSmall.copy(fontWeight = FontWeight.Bold)
        ),
        content = content
    )
}

const val previewDark = true
