package com.callthread.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callthread.app.R
import com.callthread.core.Outcome

/*
 * CallThread design language "Forest": warm paper background, deep forest green for the thread of
 * activity, soft sage containers, and fixed outcome colours (incoming green, outgoing blue, missed coral)
 * used identically in every icon, chart and pill. Light tones meet 4.5:1 contrast for small text.
 */
@Immutable
data class Tones(
    val brand: Color,        // forest green: primary actions, hero, selected states
    val brandDeep: Color,    // hero gradient end, pressed
    val brandSoft: Color,    // sage container: avatars, selected chips, tile icons
    val onBrandSoft: Color,  // text/icons on brandSoft
    val sage: Color,         // light chart series (outgoing/secondary bars)
    val canvas: Color,       // page background
    val card: Color,
    val cardHigh: Color,     // section bands (date headers, tab tracks)
    val stroke: Color,
    val muted: Color,
    val incoming: Color, val outgoing: Color, val missed: Color, val rejected: Color, val blocked: Color, val voicemail: Color,
    val warn: Color, val ok: Color, val danger: Color,
    val dark: Boolean,
) {
    // Older names kept so every screen shares one palette.
    val teal: Color get() = brand
    val indigo: Color get() = Color(0xFF28624E).takeIf { !dark } ?: Color(0xFF8CCFB0)

    fun outcome(o: Outcome): Color = when (o) {
        Outcome.INCOMING, Outcome.ANSWERED_EXTERNALLY -> incoming
        Outcome.OUTGOING -> outgoing
        Outcome.MISSED -> missed
        Outcome.REJECTED -> rejected
        Outcome.BLOCKED -> blocked
        Outcome.VOICEMAIL -> voicemail
        Outcome.OTHER -> muted
    }
    val series: List<Color> get() = listOf(brand, sage, outgoing, rejected, voicemail, Color(0xFF6E9C8A), missed, blocked)
}

private val LightTones = Tones(
    brand = Color(0xFF125B46), brandDeep = Color(0xFF134A34), brandSoft = Color(0xFFDCEEE2), onBrandSoft = Color(0xFF14513A),
    sage = Color(0xFFA9D3B5), canvas = Color(0xFFF5F7F4), card = Color(0xFFFFFFFF), cardHigh = Color(0xFFEAF1EA), stroke = Color(0xFFDCE5DF),
    muted = Color(0xFF4E6158),
    incoming = Color(0xFF176B45), outgoing = Color(0xFF2563C9), missed = Color(0xFFB43224), rejected = Color(0xFF835000),
    blocked = Color(0xFF5B6475), voicemail = Color(0xFF7E3BC1),
    warn = Color(0xFF835000), ok = Color(0xFF176B45), danger = Color(0xFFB43224), dark = false,
)
private val DarkTones = Tones(
    brand = Color(0xFF6CC79A), brandDeep = Color(0xFF0E3B2A), brandSoft = Color(0xFF1D4434), onBrandSoft = Color(0xFFCDEBD9),
    sage = Color(0xFF3F7A5E), canvas = Color(0xFF0D2219), card = Color(0xFF143126), cardHigh = Color(0xFF1A3B2E), stroke = Color(0xFF244A3A),
    muted = Color(0xFF9DB7AA),
    incoming = Color(0xFF6CC79A), outgoing = Color(0xFF7FB0FF), missed = Color(0xFFFF8A75), rejected = Color(0xFFF2C14E),
    blocked = Color(0xFFA7B2C2), voicemail = Color(0xFFD2A8FF),
    warn = Color(0xFFF2C14E), ok = Color(0xFF6CC79A), danger = Color(0xFFFF8A75), dark = true,
)

val LocalTones = staticCompositionLocalOf { LightTones }

private val LightScheme = lightColorScheme(
    primary = LightTones.brand, onPrimary = Color.White, primaryContainer = LightTones.brandSoft, onPrimaryContainer = LightTones.onBrandSoft,
    secondary = Color(0xFF28624E), onSecondary = Color.White, secondaryContainer = Color(0xFFD5EBDD), onSecondaryContainer = Color(0xFF123F2E),
    tertiary = LightTones.outgoing,
    background = LightTones.canvas, onBackground = Color(0xFF14211B), surface = LightTones.canvas, onSurface = Color(0xFF14211B),
    surfaceVariant = LightTones.cardHigh, onSurfaceVariant = Color(0xFF46544C),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBF9F3), surfaceContainer = Color(0xFFF3F1E8),
    surfaceContainerHigh = Color(0xFFEDEBE1), surfaceContainerHighest = Color(0xFFDCE5DF),
    outline = Color(0xFFC9CDC3), outlineVariant = LightTones.stroke, error = LightTones.danger,
)
private val DarkScheme = darkColorScheme(
    primary = DarkTones.brand, onPrimary = Color(0xFF00281A), primaryContainer = DarkTones.brandSoft, onPrimaryContainer = DarkTones.onBrandSoft,
    secondary = Color(0xFF8CCFB0), onSecondary = Color(0xFF00281A), secondaryContainer = Color(0xFF214D3C), onSecondaryContainer = Color(0xFFD5EBDD),
    tertiary = DarkTones.outgoing,
    background = DarkTones.canvas, onBackground = Color(0xFFE9F2EC), surface = DarkTones.canvas, onSurface = Color(0xFFE9F2EC),
    surfaceVariant = DarkTones.cardHigh, onSurfaceVariant = Color(0xFFB9CEC3),
    surfaceContainerLowest = Color(0xFF09190F), surfaceContainerLow = Color(0xFF10291E), surfaceContainer = DarkTones.card,
    surfaceContainerHigh = DarkTones.cardHigh, surfaceContainerHighest = Color(0xFF214636),
    outline = Color(0xFF3C6553), outlineVariant = DarkTones.stroke, error = DarkTones.danger, onError = Color(0xFF3A0008),
)

val Jakarta = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

private fun t(size: Int, weight: FontWeight, line: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = Jakarta, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp)

private val AppTypography = Typography(
    // Four roles with separate sizes for totals, section titles, reading and captions.
    displayLarge = t(36, FontWeight.Bold, 44, -0.8),
    displayMedium = t(32, FontWeight.Bold, 40, -0.6),
    displaySmall = t(32, FontWeight.Bold, 40, -0.6),
    headlineLarge = t(24, FontWeight.Bold, 32, -0.3),
    headlineMedium = t(24, FontWeight.Bold, 32, -0.3),
    headlineSmall = t(20, FontWeight.Bold, 26),
    titleLarge = t(20, FontWeight.Bold, 26),
    titleMedium = t(16, FontWeight.Bold, 22),
    titleSmall = t(14, FontWeight.Bold, 20),
    bodyLarge = t(16, FontWeight.Normal, 24),
    bodyMedium = t(14, FontWeight.Normal, 20),
    bodySmall = t(13, FontWeight.Normal, 18),
    labelLarge = t(14, FontWeight.Bold, 20),
    labelMedium = t(12, FontWeight.Bold, 16),
    labelSmall = t(12, FontWeight.Normal, 16),
)

@Composable
fun CallThreadTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
            content = content,
        )
    }
}
