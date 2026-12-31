package com.anikesh.anikhata.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anikesh.anikhata.App

/** Colours for money, which the Material roles have no names for. */
class Inks(val received: Color, val late: Color, val rule: Color)

val LocalInks = staticCompositionLocalOf { Inks(Color.Unspecified, Color.Unspecified, Color.Unspecified) }

// The maroon cloth cover and cream paper of a bahi-khata.
private val light = lightColorScheme(
    primary = Color(0xFF86202E), onPrimary = Color.White, primaryContainer = Color(0xFFF5DCDA), onPrimaryContainer = Color(0xFF4A0D17),
    secondary = Color(0xFF6E5A52), onSecondary = Color.White, secondaryContainer = Color(0xFFF0DDD6), onSecondaryContainer = Color(0xFF3A2A24),
    tertiary = Color(0xFF1C6B48), onTertiary = Color.White,
    background = Color(0xFFFBF7F2), onBackground = Color(0xFF211B19), surface = Color(0xFFFBF7F2), onSurface = Color(0xFF211B19),
    surfaceVariant = Color(0xFFEFE6DF), onSurfaceVariant = Color(0xFF665851), outline = Color(0xFF93837B), outlineVariant = Color(0xFFDED1C8),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F1EB), surfaceContainer = Color(0xFFF3EBE4),
    surfaceContainerHigh = Color(0xFFEEE5DD), surfaceContainerHighest = Color(0xFFE8DED6), error = Color(0xFFB0420F),
)
private val dark = darkColorScheme(
    primary = Color(0xFFF3A8AC), onPrimary = Color(0xFF55101C), primaryContainer = Color(0xFF6B1925), onPrimaryContainer = Color(0xFFFFDAD9),
    secondary = Color(0xFFD9C2B8), onSecondary = Color(0xFF3C2D27), secondaryContainer = Color(0xFF50403A), onSecondaryContainer = Color(0xFFF6DED4),
    tertiary = Color(0xFF86D6AC), onTertiary = Color(0xFF003822),
    background = Color(0xFF171211), onBackground = Color(0xFFEDE0DB), surface = Color(0xFF171211), onSurface = Color(0xFFEDE0DB),
    surfaceVariant = Color(0xFF4A3F3B), onSurfaceVariant = Color(0xFFCDBDB6), outline = Color(0xFF968781), outlineVariant = Color(0xFF453A36),
    surfaceContainerLowest = Color(0xFF110D0C), surfaceContainerLow = Color(0xFF1E1917), surfaceContainer = Color(0xFF241E1C),
    surfaceContainerHigh = Color(0xFF2F2826), surfaceContainerHighest = Color(0xFF3A3230), error = Color(0xFFFFB591),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val isDark = when (App.prefs.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val inks = if (isDark) Inks(Color(0xFF86D6AC), Color(0xFFFFB591), Color(0xFF8A3A45)) else Inks(Color(0xFF1C6B48), Color(0xFFB0420F), Color(0xFFD59A9C))
    androidx.compose.runtime.CompositionLocalProvider(LocalInks provides inks) {
        MaterialTheme(
            colorScheme = if (isDark) dark else light,
            shapes = Shapes(small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp)),
            typography = Typography().run {
                copy(
                    headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 28.sp).figures(),
                    titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold).figures(),
                    titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold).figures(),
                    bodyLarge = bodyLarge.figures(), bodyMedium = bodyMedium.figures(), bodySmall = bodySmall.figures(),
                )
            },
            content = content,
        )
    }
}

/** Digits of equal width, so amounts line up in a column. */
private fun TextStyle.figures() = copy(fontFeatureSettings = "tnum")
