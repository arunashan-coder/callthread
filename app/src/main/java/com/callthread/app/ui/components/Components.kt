package com.callthread.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallMissed
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.Breakdown
import com.callthread.core.Fmt
import com.callthread.core.Outcome
import com.callthread.core.PeriodPreset

private val CardShape = RoundedCornerShape(20.dp)

/** App mark: forest-green rounded tile with a phone. */
@Composable
fun BrandMark(size: Dp = 30.dp) {
    val tones = LocalTones.current
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tones.brand), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Call, null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun BrandBar(actions: @Composable RowScope.() -> Unit = {}) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandMark(); Spacer(Modifier.width(10.dp))
        Text("CallThread", style = MaterialTheme.typography.titleLarge, color = tones.brand, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val tones = LocalTones.current
    Column(modifier.fillMaxWidth().clip(CardShape).background(tones.card).border(1.dp, tones.stroke, CardShape).padding(16.dp)) {
        if (title != null || action != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                else Spacer(Modifier.weight(1f))
                action?.invoke()
            }
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** Large forest-green hero with a soft hill curve, as on Home. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val tones = LocalTones.current
    val base = if (tones.dark) Color(0xFF1E6B4C) else tones.brand
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(base, tones.brandDeep)))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Canvas(Modifier.matchParentSize()) {
            val p = Path().apply {
                moveTo(size.width * 0.35f, size.height * 0.62f)
                cubicTo(size.width * 0.6f, size.height * 0.45f, size.width * 0.8f, size.height * 0.35f, size.width, size.height * 0.4f)
                lineTo(size.width, size.height); lineTo(size.width * 0.35f, size.height); close()
            }
            drawPath(p, Color.White.copy(alpha = 0.06f))
        }
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable
fun HeroStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
    }
}

/** Tile with a tinted icon bubble, label and value, as in the mockups. */
@Composable
fun StatTile(icon: ImageVector, label: String, value: String, tint: Color, modifier: Modifier = Modifier, sub: String? = null, onClick: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Show calls", onClick = onClick) else Modifier)
            .padding(12.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = tones.muted, maxLines = 2)
        }
    }
}

/** Compact stacked tile: icon on top, big number, caption (Recordings / Follow-ups headers). */
@Composable
fun MiniTile(icon: ImageVector, value: String, label: String, tint: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 1)
    }
}

/** Kept for analytics tiles: label, value, optional delta line. */
@Composable
fun Kpi(label: String, value: String, sub: String? = null, modifier: Modifier = Modifier, accent: Color? = null, onClick: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Show calls", onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) { },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = accent ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 2)
    }
}

fun outcomeIcon(o: Outcome): ImageVector = when (o) {
    Outcome.INCOMING, Outcome.ANSWERED_EXTERNALLY -> Icons.AutoMirrored.Outlined.CallReceived
    Outcome.OUTGOING -> Icons.AutoMirrored.Outlined.CallMade
    Outcome.MISSED -> Icons.AutoMirrored.Outlined.CallMissed
    Outcome.REJECTED -> Icons.Outlined.CallEnd
    Outcome.BLOCKED -> Icons.Outlined.Block
    Outcome.VOICEMAIL -> Icons.Outlined.Voicemail
    Outcome.OTHER -> Icons.Outlined.Call
}

/** Small coloured arrow used inline in rows ("↗ Outgoing · 12m 36s"). */
@Composable
fun OutcomeIcon(outcome: Outcome, size: Dp = 16.dp) {
    Icon(outcomeIcon(outcome), outcome.label, tint = LocalTones.current.outcome(outcome), modifier = Modifier.size(size))
}

@Composable
fun OutcomeBadge(outcome: Outcome, size: Dp = 36.dp) {
    val c = LocalTones.current.outcome(outcome)
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.14f)).semantics { contentDescription = outcome.label }, contentAlignment = Alignment.Center) {
        Icon(outcomeIcon(outcome), null, tint = c, modifier = Modifier.size(size * 0.5f))
    }
}

fun initialsOf(name: String): String =
    name.replace("(demo)", "").trim().split(' ', '.', '-').filter { it.isNotBlank() && it[0].isLetter() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" }

/** Initials on a soft sage tint (or a given tint, e.g. coral for a missed caller). */
@Composable
fun Avatar(name: String, size: Dp = 44.dp, color: Color? = null) {
    val tones = LocalTones.current
    val bg = color?.copy(alpha = 0.16f) ?: tones.brandSoft
    val fg = color ?: tones.onBrandSoft
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(initialsOf(name), color = fg, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
    }
}

@Composable
fun Pill(text: String, color: Color? = null, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val tones = LocalTones.current
    val c = color ?: tones.muted
    Row(modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, style = MaterialTheme.typography.labelMedium, color = c, maxLines = 1)
    }
}

@Composable
fun EmptyState(title: String, text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(tones.brandSoft), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Forum, null, tint = tones.onBrandSoft)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tones.muted, textAlign = TextAlign.Center)
        if (action != null && onAction != null) { Spacer(Modifier.height(14.dp)); Button(onClick = onAction) { Text(action) } }
    }
}

@Composable
fun InfoBanner(text: String, color: Color? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val tones = LocalTones.current
    val c = color ?: tones.brand
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.10f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Info, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** Full-width tinted row with chevron ("Pending callbacks ›"). */
@Composable
fun ActionRow(icon: ImageVector, label: String, count: Int? = null, tint: Color? = null, onClick: () -> Unit) {
    val tones = LocalTones.current
    val c = tint ?: tones.brand
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tones.cardHigh).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c); Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (count != null) { Pill("$count", c); Spacer(Modifier.width(6.dp)) }
        Icon(Icons.Outlined.ChevronRight, null, tint = tones.muted)
    }
}

val periodChoices = listOf(PeriodPreset.TODAY, PeriodPreset.YESTERDAY, PeriodPreset.LAST_7, PeriodPreset.LAST_30, PeriodPreset.LAST_90,
    PeriodPreset.THIS_WEEK, PeriodPreset.THIS_MONTH, PeriodPreset.LAST_MONTH, PeriodPreset.THIS_QUARTER, PeriodPreset.THIS_YEAR,
    PeriodPreset.THIS_FY, PeriodPreset.LAST_FY, PeriodPreset.ALL, PeriodPreset.CUSTOM)

/** Outlined pill with a dropdown of periods ("Last 30 days ⌄"). */
@Composable
fun PeriodDropdown(selected: PeriodPreset, label: String = selected.label, choices: List<PeriodPreset> = periodChoices, onSelect: (PeriodPreset) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Icon(Icons.Outlined.KeyboardArrowDown, null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(open, { open = false }) {
            choices.forEach { p -> DropdownMenuItem(text = { Text(p.label) }, onClick = { open = false; onSelect(p) }) }
        }
    }
}

@Composable
fun PeriodBar(selected: PeriodPreset, onSelect: (PeriodPreset) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(periodChoices) { p -> FilterChip(selected = p == selected, onClick = { onSelect(p) }, label = { Text(p.label) }) }
    }
}

/** Single-select pills with a filled selected state (All · Incoming · Outgoing · Missed). */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val tones = LocalTones.current
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(options) { (v, l) ->
            val on = v == selected
            Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) tones.brand else tones.card).border(1.dp, if (on) tones.brand else tones.stroke, RoundedCornerShape(14.dp))
                .clickable { onSelect(v) }.padding(horizontal = 18.dp, vertical = 9.dp).semantics { contentDescription = l + if (on) ", selected" else "" }) {
                Text(l, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Tab track used on profiles and the player (History · Recordings · Notes). */
@Composable
fun TabStrip(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tones.cardHigh).padding(4.dp)) {
        tabs.forEachIndexed { i, t ->
            val on = i == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) tones.brand else Color.Transparent).clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center) {
                Text(t, style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            }
        }
    }
}

/** Filled primary or soft outlined action ("Call" · "Note" · "Follow-up"). */
@Composable
fun SoftAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    if (primary) Button(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(16.dp)) {
        Icon(icon, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(label, maxLines = 1)
    } else OutlinedButton(onClick = onClick, modifier = modifier.height(48.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
        Icon(icon, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Green banded header used on Recordings and Follow-ups. */
@Composable
fun GreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth().background(if (tones.dark) tones.brandDeep else tones.brand).padding(bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
            else Spacer(Modifier.width(12.dp))
            Icon(Icons.Outlined.GraphicEq, null, tint = Color.White); Spacer(Modifier.width(8.dp))
            Text("CallThread", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
            CompositionLocalProvider(LocalContentColor provides Color.White) { actions() }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White, modifier = Modifier.padding(start = 20.dp, top = 6.dp).semantics { heading() })
    }
}

/** Vertical bars with tap-to-drill. Accessible: the chart carries a text summary. */
@Composable
fun BarChart(values: List<Float>, labels: List<String>, color: Color, summary: String, modifier: Modifier = Modifier, height: Dp = 130.dp, onBar: ((Int) -> Unit)? = null) {
    StackedBars(values.map { listOf(it) }, labels, listOf(color), summary, modifier, height, onBar = onBar)
}

/** Stacked bars (e.g. incoming dark green + outgoing sage) with y-axis ticks and an optional legend. */
@Composable
fun StackedBars(stacks: List<List<Float>>, labels: List<String>, colors: List<Color>, summary: String, modifier: Modifier = Modifier,
                height: Dp = 140.dp, legend: List<String> = emptyList(), unit: String = "", onBar: ((Int) -> Unit)? = null) {
    val tones = LocalTones.current
    val max = (stacks.maxOfOrNull { it.sum() } ?: 0f).coerceAtLeast(1f)
    val niceMax = niceCeil(max)
    Column(modifier) {
        Row {
            Column(Modifier.height(height).width(34.dp), verticalArrangement = Arrangement.SpaceBetween) {
                listOf(niceMax, niceMax * 0.5f, 0f).forEach { Text(tick(it) + unit, style = MaterialTheme.typography.labelSmall, color = tones.muted) }
            }
            Canvas(
                Modifier.weight(1f).height(height).semantics { contentDescription = summary }
                    .then(if (onBar != null) Modifier.pointerInput(stacks) {
                        detectTapGestures { pos -> if (stacks.isNotEmpty()) onBar(((pos.x / size.width) * stacks.size).toInt().coerceIn(0, stacks.size - 1)) }
                    } else Modifier),
            ) {
                listOf(0f, 0.5f, 1f).forEach { f -> drawLine(tones.stroke, Offset(0f, size.height * f), Offset(size.width, size.height * f), 1f) }
                if (stacks.isEmpty()) return@Canvas
                val slot = size.width / stacks.size
                val w = (slot * 0.56f).coerceIn(2f, 64f)
                stacks.forEachIndexed { i, st ->
                    var top = size.height
                    st.forEachIndexed { j, v ->
                        val h = (v / niceMax) * size.height
                        if (h > 0f) {
                            top -= h
                            drawRoundRect(colors[j % colors.size], topLeft = Offset(i * slot + (slot - w) / 2, top), size = Size(w, h), cornerRadius = CornerRadius(5f, 5f))
                        }
                    }
                    if (st.sum() == 0f) drawRoundRect(tones.stroke, topLeft = Offset(i * slot + (slot - w) / 2, size.height - 3f), size = Size(w, 3f))
                }
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 34.dp, top = 4.dp)) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1) }
        }
        if (legend.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            legend.forEachIndexed { i, l ->
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colors[i % colors.size])); Spacer(Modifier.width(6.dp))
                Text(l, style = MaterialTheme.typography.labelMedium); Spacer(Modifier.width(16.dp))
            }
        }
    }
}

private fun niceCeil(v: Float): Float {
    val steps = listOf(1f, 2f, 4f, 5f, 8f, 10f, 12f, 16f, 20f, 25f, 40f, 50f, 80f, 100f, 200f, 500f, 1000f, 2000f, 5000f)
    return steps.firstOrNull { it >= v } ?: v
}
private fun tick(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else "%.1f".format(v)

/** Category-style rows: icon bubble, label, bar, value and share. Each row drills into the ledger. */
@Composable
fun BreakdownList(items: List<Breakdown>, byTime: Boolean, max: Int = 8, iconFor: ((String) -> ImageVector)? = null, onClick: ((Breakdown) -> Unit)? = null) {
    val tones = LocalTones.current
    val total = if (byTime) items.sumOf { it.talkSec }.toFloat() else items.sumOf { it.events }.toFloat()
    if (items.isEmpty() || total <= 0f) { Text("No data in this period", color = tones.muted, style = MaterialTheme.typography.bodySmall); return }
    val top = (if (byTime) items.maxOf { it.talkSec }.toFloat() else items.maxOf { it.events }.toFloat()).coerceAtLeast(1f)
    items.take(max).forEachIndexed { i, b ->
        val v = if (byTime) b.talkSec.toFloat() else b.events.toFloat()
        val frac = (v / total).coerceIn(0f, 1f)
        val tint = tones.series[i % tones.series.size]
        Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(b) } else Modifier).padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${b.label}: ${b.events} calls, ${Fmt.duration(b.talkSec)}" }, verticalAlignment = Alignment.CenterVertically) {
            if (iconFor != null) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(iconFor(b.key), null, tint = if (tint == tones.sage) tones.brand else tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(b.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(112.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(tones.cardHigh)) {
                Box(Modifier.fillMaxWidth((v / top).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(if (i == 0) tones.brand else tones.sage))
            }
            Spacer(Modifier.width(10.dp))
            Text((if (byTime) Fmt.duration(b.talkSec) else "${b.events}") + " (${(frac * 100).toInt()}%)", style = MaterialTheme.typography.labelMedium, color = tones.muted)
        }
    }
}

/** 7 × 24 activity heatmap (Mon–Sun × hour), green scale with a Less/More legend. */
@Composable
fun Heatmap(grid: Array<IntArray>, onCell: ((Int, Int) -> Unit)? = null) {
    val tones = LocalTones.current
    val max = grid.maxOf { r -> r.maxOrNull() ?: 0 }.coerceAtLeast(1)
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val busiest = grid.indices.flatMap { d -> grid[d].indices.map { h -> Triple(d, h, grid[d][h]) } }.maxByOrNull { it.third }
    Column(Modifier.semantics { contentDescription = busiest?.let { "Heatmap. Busiest slot ${days[it.first]} ${it.second}:00 with ${it.third} calls." } ?: "Heatmap" }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text("Less ", style = MaterialTheme.typography.labelSmall, color = tones.muted)
            listOf(0.12f, 0.4f, 0.7f, 1f).forEach { a -> Box(Modifier.padding(1.dp).size(10.dp).clip(RoundedCornerShape(2.dp)).background(tones.brand.copy(alpha = a))) }
            Text(" More", style = MaterialTheme.typography.labelSmall, color = tones.muted)
        }
        Spacer(Modifier.height(6.dp))
        grid.forEachIndexed { d, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[d], style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.width(32.dp))
                Canvas(Modifier.weight(1f).height(15.dp).then(if (onCell != null) Modifier.pointerInput(Unit) {
                    detectTapGestures { pos -> onCell(d, ((pos.x / size.width) * 24).toInt().coerceIn(0, 23)) } } else Modifier)) {
                    val cw = size.width / 24f
                    row.forEachIndexed { h, v ->
                        val a = if (v == 0) 0.08f else 0.2f + 0.8f * (v.toFloat() / max)
                        drawRoundRect(tones.brand.copy(alpha = a), topLeft = Offset(h * cw + 1f, 1f), size = Size(cw - 2f, size.height - 2f), cornerRadius = CornerRadius(3f, 3f))
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 32.dp)) {
            listOf("12am", "6am", "12pm", "6pm", "11pm").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.weight(1f)) }
        }
    }
}

@Composable
fun KeyValue(k: String, v: String, sub: String? = null) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(k, style = MaterialTheme.typography.bodyMedium, color = tones.muted, modifier = Modifier.width(132.dp))
        Column(Modifier.weight(1f)) {
            Text(v, style = MaterialTheme.typography.bodyMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = tones.muted)
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
            actions()
        }
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = tones.brand, maxLines = 2,
            modifier = Modifier.padding(start = if (onBack != null) 52.dp else 20.dp, end = 16.dp))
    }
}

@Composable
fun OverflowMenu(items: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "More actions") }
        DropdownMenu(open, { open = false }) { items.forEach { (l, a) -> DropdownMenuItem(text = { Text(l) }, onClick = { open = false; a() }) } }
    }
}

/** Icon per category, for breakdown rows. */
fun categoryIcon(key: String): ImageVector = when {
    key.startsWith("business.customer") -> Icons.Outlined.Groups
    key.startsWith("business.prospect") -> Icons.AutoMirrored.Outlined.TrendingUp
    key.startsWith("business.partner") -> Icons.Outlined.Diversity3
    key.startsWith("business.government") || key.startsWith("business.representative") -> Icons.Outlined.AccountBalance
    key.startsWith("business.banking") -> Icons.Outlined.Savings
    key.startsWith("business.education") -> Icons.Outlined.School
    key.startsWith("business") -> Icons.Outlined.BusinessCenter
    key.startsWith("internal") -> Icons.Outlined.Work
    key.startsWith("personal.family") || key.startsWith("personal.extended") -> Icons.Outlined.Home
    key.startsWith("personal") -> Icons.Outlined.Favorite
    key.startsWith("social") -> Icons.Outlined.VolunteerActivism
    key.startsWith("other.spam") -> Icons.Outlined.Block
    else -> Icons.AutoMirrored.Outlined.HelpOutline
}
