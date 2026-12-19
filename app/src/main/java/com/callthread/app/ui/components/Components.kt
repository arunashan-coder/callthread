package com.callthread.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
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

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val tones = LocalTones.current
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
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

@Composable
fun Kpi(label: String, value: String, sub: String? = null, modifier: Modifier = Modifier, accent: Color? = null, onClick: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Show calls", onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = accent ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 2)
    }
}

@Composable
fun OutcomeBadge(outcome: Outcome, size: Dp = 36.dp) {
    val tones = LocalTones.current
    val c = tones.outcome(outcome)
    val glyph = when (outcome) {
        Outcome.INCOMING, Outcome.ANSWERED_EXTERNALLY -> "↙"; Outcome.OUTGOING -> "↗"; Outcome.MISSED -> "↙"
        Outcome.REJECTED -> "✕"; Outcome.BLOCKED -> "⊘"; Outcome.VOICEMAIL -> "▷"; Outcome.OTHER -> "•"
    }
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.16f)).semantics { contentDescription = outcome.label }, contentAlignment = Alignment.Center) {
        Text(glyph, color = c, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.45f).sp)
    }
}

@Composable
fun Avatar(name: String, size: Dp = 40.dp, color: Color? = null) {
    val tones = LocalTones.current
    val initials = name.replace("(demo)", "").trim().split(' ', '.', '-').filter { it.isNotBlank() && it[0].isLetter() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "#" }
    val c = color ?: tones.series[(name.hashCode() and 0x7fffffff) % tones.series.size]
    Box(Modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Text(initials, color = c, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
    }
}

@Composable
fun Pill(text: String, color: Color? = null, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    val c = color ?: tones.muted
    Text(text, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp))
}

@Composable
fun EmptyState(title: String, text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tones.muted, textAlign = TextAlign.Center)
        if (action != null && onAction != null) { Spacer(Modifier.height(14.dp)); Button(onClick = onAction) { Text(action) } }
    }
}

@Composable
fun InfoBanner(text: String, color: Color? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val tones = LocalTones.current
    val c = color ?: tones.indigo
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.12f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

val periodChoices = listOf(PeriodPreset.TODAY, PeriodPreset.YESTERDAY, PeriodPreset.LAST_7, PeriodPreset.LAST_30, PeriodPreset.LAST_90,
    PeriodPreset.THIS_WEEK, PeriodPreset.THIS_MONTH, PeriodPreset.LAST_MONTH, PeriodPreset.THIS_QUARTER, PeriodPreset.THIS_YEAR,
    PeriodPreset.THIS_FY, PeriodPreset.LAST_FY, PeriodPreset.ALL, PeriodPreset.CUSTOM)

@Composable
fun PeriodBar(selected: PeriodPreset, onSelect: (PeriodPreset) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        items(periodChoices) { p -> FilterChip(selected = p == selected, onClick = { onSelect(p) }, label = { Text(p.label) }) }
    }
}

/** Vertical bars with tap-to-drill. Accessible: the whole chart has a text summary. */
@Composable
fun BarChart(values: List<Float>, labels: List<String>, color: Color, summary: String, modifier: Modifier = Modifier, height: Dp = 120.dp, onBar: ((Int) -> Unit)? = null) {
    val tones = LocalTones.current
    val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(height).semantics { contentDescription = summary }
                .then(if (onBar != null) Modifier.pointerInput(values) {
                    detectTapGestures { pos -> if (values.isNotEmpty()) onBar(((pos.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1)) }
                } else Modifier),
        ) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val w = (slot * 0.68f).coerceAtLeast(1f)
            values.forEachIndexed { i, v ->
                val h = (v / max) * (size.height - 4f)
                drawRoundRect(color = if (v > 0f) color else tones.stroke, topLeft = Offset(i * slot + (slot - w) / 2, size.height - h.coerceAtLeast(2f)),
                    size = Size(w, h.coerceAtLeast(2f)), cornerRadius = CornerRadius(w / 3, w / 3))
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1) }
        }
    }
}

/** Horizontal share bars for a breakdown (category, organisation...). Each row drills into the ledger. */
@Composable
fun BreakdownList(items: List<Breakdown>, byTime: Boolean, max: Int = 8, onClick: ((Breakdown) -> Unit)? = null) {
    val tones = LocalTones.current
    val total = if (byTime) items.sumOf { it.talkSec }.toFloat() else items.sumOf { it.events }.toFloat()
    if (items.isEmpty() || total <= 0f) { Text("No data in this period", color = tones.muted, style = MaterialTheme.typography.bodySmall); return }
    items.take(max).forEachIndexed { i, b ->
        val v = if (byTime) b.talkSec.toFloat() else b.events.toFloat()
        val frac = (v / total).coerceIn(0f, 1f)
        Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick(b) } else Modifier).padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${b.label}: ${b.events} calls, ${Fmt.duration(b.talkSec)}" }) {
            Row(Modifier.fillMaxWidth()) {
                Text(b.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (byTime) Fmt.duration(b.talkSec) else "${b.events}", style = MaterialTheme.typography.labelLarge)
                Text("  ${(frac * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = tones.muted)
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(tones.stroke)) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(tones.series[i % tones.series.size]))
            }
        }
    }
}

/** 7 × 24 activity heatmap (Mon–Sun × hour). */
@Composable
fun Heatmap(grid: Array<IntArray>, onCell: ((Int, Int) -> Unit)? = null) {
    val tones = LocalTones.current
    val max = grid.maxOf { r -> r.maxOrNull() ?: 0 }.coerceAtLeast(1)
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val busiest = grid.indices.flatMap { d -> grid[d].indices.map { h -> Triple(d, h, grid[d][h]) } }.maxByOrNull { it.third }
    Column(Modifier.semantics { contentDescription = busiest?.let { "Heatmap. Busiest slot ${days[it.first]} ${it.second}:00 with ${it.third} calls." } ?: "Heatmap" }) {
        grid.forEachIndexed { d, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[d], style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.width(30.dp))
                Canvas(Modifier.weight(1f).height(14.dp).then(if (onCell != null) Modifier.pointerInput(Unit) {
                    detectTapGestures { pos -> onCell(d, ((pos.x / size.width) * 24).toInt().coerceIn(0, 23)) } } else Modifier)) {
                    val cw = size.width / 24f
                    row.forEachIndexed { h, v ->
                        val a = if (v == 0) 0.06f else 0.18f + 0.82f * (v.toFloat() / max)
                        drawRoundRect(tones.teal.copy(alpha = a), topLeft = Offset(h * cw + 1f, 1f), size = Size(cw - 2f, size.height - 2f), cornerRadius = CornerRadius(3f, 3f))
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 30.dp)) {
            listOf("0", "6", "12", "18", "23").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.weight(1f)) }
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
    Row(Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back" }) { Text("←", fontSize = 22.sp) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 2)
        }
        actions()
    }
}
