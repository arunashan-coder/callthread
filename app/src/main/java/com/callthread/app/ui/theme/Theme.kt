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
 * CallThread design language ("Thread"): calm ink-navy / paper neutrals, one teal accent for the
 * primary thread of activity and indigo for intelligence (Ask, suggestions). Outcome colours are fixed
 * and used identically in every icon, chart and pill. Light tones are darkened for ≥ 4.5:1 contrast.
 */
@Immutable
data class Tones(
    val teal: Color, val indigo: Color, val muted: Color, val card: Color, val cardHigh: Color, val stroke: Color,
    val incoming: Color, val outgoing: Color, val missed: Color, val rejected: Color, val blocked: Color, val voicemail: Color,
    val warn: Color, val ok: Color, val dark: Boolean,
) {
    fun outcome(o: Outcome): Color = when (o) {
        Outcome.INCOMING, Outcome.ANSWERED_EXTERNALLY -> incoming
        Outcome.OUTGOING -> outgoing
        Outcome.MISSED -> missed
        Outcome.REJECTED -> rejected
        Outcome.BLOCKED -> blocked
        Outcome.VOICEMAIL -> voicemail
        Outcome.OTHER -> muted
    }
    val series: List<Color> get() = listOf(teal, indigo, incoming, rejected, voicemail, missed, blocked, ok)
}

private val DarkTones = Tones(
    teal = Color(0xFF2DD4BF), indigo = Color(0xFF8B93FA), muted = Color(0xFF9AA6BC), card = Color(0xFF131B2C), cardHigh = Color(0xFF1A2438),
    stroke = Color(0xFF26324A), incoming = Color(0xFF60A5FA), outgoing = Color(0xFF2DD4BF), missed = Color(0xFFF87171), rejected = Color(0xFFFBBF24),
    blocked = Color(0xFF94A3B8), voicemail = Color(0xFFC084FC), warn = Color(0xFFFBBF24), ok = Color(0xFF34D399), dark = true,
)
private val LightTones = Tones(
    teal = Color(0xFF0B7F72), indigo = Color(0xFF4F46E5), muted = Color(0xFF56627A), card = Color(0xFFFFFFFF), cardHigh = Color(0xFFF1F3F8),
    stroke = Color(0xFFE2E6EE), incoming = Color(0xFF1D5FD1), outgoing = Color(0xFF0B7F72), missed = Color(0xFFC0262D), rejected = Color(0xFF8A5A00),
    blocked = Color(0xFF5B6475), voicemail = Color(0xFF7E3BC1), warn = Color(0xFF8A5A00), ok = Color(0xFF0A7A54), dark = false,
)

val LocalTones = staticCompositionLocalOf { DarkTones }

private val DarkScheme = darkColorScheme(
    primary = DarkTones.teal, onPrimary = Color(0xFF00201C), primaryContainer = Color(0xFF0E3B37), onPrimaryContainer = Color(0xFFB2F1E8),
    secondary = DarkTones.indigo, onSecondary = Color(0xFF14164A), secondaryContainer = Color(0xFF262A5C), onSecondaryContainer = Color(0xFFE0E2FF),
    background = Color(0xFF0C1220), onBackground = Color(0xFFEEF2F8), surface = Color(0xFF0C1220), onSurface = Color(0xFFEEF2F8),
    surfaceVariant = DarkTones.cardHigh, onSurfaceVariant = Color(0xFFB7C1D3), surfaceContainerLowest = Color(0xFF080D18), surfaceContainerLow = Color(0xFF0F1626),
    surfaceContainer = DarkTones.card, surfaceContainerHigh = DarkTones.cardHigh, surfaceContainerHighest = Color(0xFF222E46),
    outline = Color(0xFF3A4864), outlineVariant = DarkTones.stroke, error = Color(0xFFFF7A85), onError = Color(0xFF3A0008),
)
private val LightScheme = lightColorScheme(
    primary = LightTones.teal, onPrimary = Color.White, primaryContainer = Color(0xFFCDF3EC), onPrimaryContainer = Color(0xFF00332D),
    secondary = LightTones.indigo, onSecondary = Color.White, secondaryContainer = Color(0xFFE4E3FF), onSecondaryContainer = Color(0xFF1B1660),
    background = Color(0xFFF6F7FB), onBackground = Color(0xFF0F172A), surface = Color(0xFFF6F7FB), onSurface = Color(0xFF0F172A),
    surfaceVariant = LightTones.cardHigh, onSurfaceVariant = Color(0xFF475467), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = Color.White, surfaceContainerHigh = LightTones.cardHigh, surfaceContainerHighest = Color(0xFFE6EAF2),
    outline = Color(0xFFC9D0DC), outlineVariant = LightTones.stroke, error = Color(0xFFC0262D),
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
    displaySmall = t(34, FontWeight.ExtraBold, 40, -0.5),
    headlineMedium = t(26, FontWeight.Bold, 32, -0.3),
    headlineSmall = t(22, FontWeight.Bold, 28, -0.2),
    titleLarge = t(19, FontWeight.Bold, 25),
    titleMedium = t(16, FontWeight.SemiBold, 22),
    titleSmall = t(14, FontWeight.SemiBold, 20),
    bodyLarge = t(16, FontWeight.Normal, 23),
    bodyMedium = t(14, FontWeight.Normal, 20),
    bodySmall = t(12, FontWeight.Normal, 17),
    labelLarge = t(14, FontWeight.SemiBold, 20),
    labelMedium = t(12, FontWeight.Medium, 16),
    labelSmall = t(11, FontWeight.Medium, 15, 0.2),
)

@Composable
fun CallThreadTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp)),
            content = content,
        )
    }
}
