package com.callthread.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.AskTurn
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*

val askExamples = listOf(
    "Who called me the most this month?",
    "Who called at least three times yesterday and is still awaiting a response?",
    "How much time did I spend on calls outside my work hours this week?",
    "Which prospects haven't I spoken to for 60 days?",
    "Compare customers versus colleagues this quarter",
    "List all calls with government contacts this financial year",
    "Find calls longer than 20 minutes this month",
    "Who did I spend the most time with last month?",
)

private val exampleIcons: List<ImageVector> = listOf(Icons.Outlined.Person, Icons.Outlined.PhoneMissed, Icons.Outlined.NightsStay, Icons.Outlined.HourglassEmpty,
    Icons.Outlined.BarChart, Icons.Outlined.AccountBalance, Icons.Outlined.Timer, Icons.Outlined.Schedule)

@Composable
fun AskScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.askTurns.size) { if (vm.askTurns.isNotEmpty()) listState.animateScrollToItem(vm.askTurns.size) }
    fun submit() { if (q.isNotBlank()) { vm.ask(q.trim()); q = "" } }

    Column(Modifier.fillMaxSize()) {
        BrandBar { if (vm.askTurns.isNotEmpty()) TextButton(onClick = { vm.askTurns.clear() }) { Text("New") } }
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(if (vm.askTurns.isEmpty()) 76.dp else 48.dp).clip(RoundedCornerShape(22.dp)).background(tones.brand), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(if (vm.askTurns.isEmpty()) 40.dp else 26.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Ask CallThread", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                    Text("Instant answers from your calls, people and notes. Worked out on this phone; nothing is sent anywhere.",
                        style = MaterialTheme.typography.bodyMedium, color = tones.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp))
                }
            }
            if (vm.askTurns.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.cardHigh).padding(16.dp)) {
                        Text("What would you like to know?", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(10.dp))
                        AskInput(q, { q = it }, ::submit)
                    }
                }
                item { Text("Try asking", style = MaterialTheme.typography.titleMedium) }
                item {
                    val pairs = askExamples.zip(exampleIcons).chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        pairs.forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (e, ic) -> ExampleCard(e, ic, Modifier.weight(1f)) { vm.ask(e) } } } }
                    }
                }
                item {
                    Text("You can name people, organisations and categories in your ledger, outcomes (missed, outgoing), durations and periods such as \"last week\" or \"this financial year\".",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            itemsIndexed(vm.askTurns) { _, t -> AskTurnView(vm, t, facts) }
        }
        if (vm.askTurns.isNotEmpty()) Box(Modifier.fillMaxWidth().background(tones.canvas).padding(12.dp)) { AskInput(q, { q = it }, ::submit) }
    }
}

@Composable
private fun AskInput(value: String, onChange: (String) -> Unit, onSend: () -> Unit) {
    val tones = LocalTones.current
    OutlinedTextField(value, onChange, placeholder = { Text("Who called me the most this month?") }, singleLine = true, shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { onSend() }),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = tones.card, focusedContainerColor = tones.card, unfocusedBorderColor = tones.stroke),
        trailingIcon = {
            FilledIconButton(onClick = onSend, enabled = value.isNotBlank(), shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(end = 6.dp)) {
                Icon(Icons.AutoMirrored.Outlined.Send, "Ask")
            }
        }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ExampleCard(text: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(modifier.heightIn(min = 72.dp).clip(RoundedCornerShape(18.dp)).background(tones.brandSoft.copy(alpha = 0.7f)).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tones.brand, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AskTurnView(vm: AppViewModel, t: AskTurn, facts: List<CallFact>) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val zone = vm.zone()
    val a = t.answer
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(t.question, modifier = Modifier.fillMaxWidth(0.85f).clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)).background(tones.brand).padding(12.dp),
                style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = tones.brand, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Answer", style = MaterialTheme.typography.titleSmall, color = tones.brand)
            }
            Spacer(Modifier.height(6.dp))
            val lead = if (a.query.intent == AskIntent.TOP_CONTACTS) a.table?.rows?.firstOrNull() else null
            if (lead != null) {
                Text("Leading by ${a.query.rankBy.label.lowercase()} for ${a.window.lowercase()}", style = MaterialTheme.typography.bodyMedium)
                Text(lead[0], style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Pill("${lead[1]} calls · ${lead[4]}", tones.brand, icon = Icons.Outlined.Call)
                Spacer(Modifier.height(14.dp))
                Text("Calls and talk time (${a.window.lowercase()})", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                val rows = a.table?.rows.orEmpty().take(6)
                val maxCalls = rows.maxOfOrNull { it[1].toIntOrNull() ?: 0 }?.coerceAtLeast(1) ?: 1
                rows.forEachIndexed { i, r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r[0], style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(tones.cardHigh)) {
                            Box(Modifier.fillMaxWidth((r[1].toIntOrNull() ?: 0).toFloat() / maxCalls).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(if (i == 0) tones.brand else tones.sage))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("${r[1]} calls · ${r[4]}", style = MaterialTheme.typography.labelMedium, color = tones.muted)
                    }
                }
            } else {
                Text(a.headline, style = MaterialTheme.typography.titleLarge)
                t.extra.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tones.cardHigh).padding(10.dp)) }
                a.table?.let { tbl ->
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.horizontalScroll(rememberScrollState())) {
                        Row { tbl.header.forEach { h -> Text(h, Modifier.width(cellWidth(h)), style = MaterialTheme.typography.labelMedium, color = tones.muted, fontWeight = FontWeight.SemiBold) } }
                        tbl.rows.take(50).forEach { r -> Row(Modifier.padding(vertical = 4.dp)) { r.forEachIndexed { i, c -> Text(c, Modifier.width(cellWidth(tbl.header.getOrElse(i) { "" })), style = MaterialTheme.typography.bodySmall, maxLines = 2) } } }
                        if (tbl.rows.size > 50) Text("…and ${tbl.rows.size - 50} more", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                }
                if (a.chart.size > 1 && a.query.intent != AskIntent.LIST_CALLS) { Spacer(Modifier.height(8.dp)); BreakdownList(a.chart, a.chart.any { it.talkSec > 0 }, 8) }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = tones.stroke)
            Spacer(Modifier.height(8.dp))
            if (a.window.isNotEmpty()) Detail(Icons.Outlined.DateRange, "Period: ${a.window}")
            if (a.definition.isNotEmpty()) Detail(Icons.Outlined.Rule, a.definition)
            a.assumptions.forEach { Detail(Icons.Outlined.Info, "Assumed: $it", tones.warn) }
            val oldest = facts.minOfOrNull { it.startedAt }
            Detail(Icons.Outlined.Storage, "Coverage: ${facts.size} events" + (oldest?.let { " from ${Dates.day(it, zone)}" } ?: "") + ". Calls Android no longer keeps cannot be counted.")
            if (a.facts.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                a.facts.take(3).forEach { f -> CallRow(f, zone, showDate = true) { vm.open(Screen.CallDetail(f.id)) } }
                Row {
                    TextButton(onClick = {
                        val period = AskEngine.periodOf(a.query, System.currentTimeMillis(), zone, facts.minOfOrNull { it.startedAt } ?: 0L)
                        if (a.query.intent in setOf(AskIntent.LIST_CALLS, AskIntent.COUNT_WITH, AskIntent.TALK_TIME, AskIntent.TOP_CONTACTS)) vm.drill(a.query.filter.copy(period = period))
                        else vm.drill(FactFilter(period = Period(0L, Long.MAX_VALUE, "All history"), identityKeys = a.facts.map { it.identityKey }.toSet()))
                    }) { Text("Open ${a.facts.size} calls") }
                    TextButton(onClick = {
                        val text = buildString {
                            append(t.question).append("\n").append(lead?.let { "${it[0]}: ${it[1]} calls, ${it[4]}" } ?: a.headline).append("\n").append("Period: ${a.window}\n")
                            a.table?.let { tbl -> append(tbl.header.joinToString(" | ")).append("\n"); tbl.rows.forEach { append(it.joinToString(" | ")).append("\n") } }
                        }
                        shareText(ctx, "Share answer", text)
                    }) { Text("Share…") }
                }
            }
            if (a.query.intent == AskIntent.UNSUPPORTED) {
                Spacer(Modifier.height(6.dp))
                askExamples.take(3).forEach { e -> SuggestionChip(onClick = { vm.ask(e) }, label = { Text(e) }) }
            }
        }
    }
}

@Composable
private fun Detail(icon: ImageVector, text: String, color: Color? = null) {
    val tones = LocalTones.current
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = color ?: tones.muted, modifier = Modifier.size(15.dp).padding(top = 2.dp)); Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color ?: tones.muted)
    }
}

private fun cellWidth(h: String) = when (h) { "Contact", "Caller", "Metric" -> 150.dp; "Status" -> 170.dp; else -> 92.dp }
