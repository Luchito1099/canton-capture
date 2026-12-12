package com.cantoncapture.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cantoncapture.app.R

/** Tokens de docs/design/tokens.json (tomados del Dashboard). */
object C {
    val dark = Color(0xFF131A2B)
    val dark2 = Color(0xFF1B2438)
    val dark3 = Color(0xFF22304A)
    val accent = Color(0xFF14B8A6)
    val accentInk = Color(0xFF06302C)
    val accentOnDark = Color(0xFF5EEAD4)
    val primary = Color(0xFF00A4A7)
    val onDark = Color(0xFFFFFFFF)
    val onDark2 = Color(0xFF9AB4CC)
    val warning = Color(0xFFDE9400)
    val warningOnDark = Color(0xFFFFC24B)
    val error = Color(0xFFDE3B3D)
    val success = Color(0xFF089428)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

val Jakarta = variable(R.font.plus_jakarta_sans, 400, 500, 600, 700, 800)
val Mono = variable(R.font.jetbrains_mono, 400, 500, 700)

@Composable
fun CantonTheme(content: @Composable () -> Unit) {
    val base = Typography()
    val t = TextStyle(fontFamily = Jakarta)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.accent, onPrimary = C.accentInk,
            secondary = C.primary,
            background = C.dark, onBackground = C.onDark,
            surface = C.dark2, onSurface = C.onDark,
            surfaceVariant = C.dark3, onSurfaceVariant = C.onDark2,
            error = C.error,
        ),
        typography = Typography(
            displaySmall = base.displaySmall.merge(t),
            headlineMedium = base.headlineMedium.merge(t),
            headlineSmall = base.headlineSmall.merge(t),
            titleLarge = base.titleLarge.merge(t),
            titleMedium = base.titleMedium.merge(t),
            titleSmall = base.titleSmall.merge(t),
            bodyLarge = base.bodyLarge.merge(t),
            bodyMedium = base.bodyMedium.merge(t),
            bodySmall = base.bodySmall.merge(t),
            labelLarge = base.labelLarge.merge(t),
            labelMedium = base.labelMedium.merge(t),
            labelSmall = base.labelSmall.merge(t).copy(fontSize = 11.sp),
        ),
        content = content,
    )
}
