package com.callthread.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.AskTurn
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*

val askExamples = listOf(
    "Who called me most frequently in the last 90 days?",
    "Who called at least three times yesterday and is still awaiting a response?",
    "How much time did I spend on calls outside my work hours this week?",
    "Which prospects haven't I spoken to for 60 days?",
    "Compare customers versus colleagues this quarter",
    "List all calls with government contacts this financial year",
    "Find calls longer than 20 minutes this month",
    "Who did I spend the most time with last month?",
)

@Composable
fun AskScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(vm.askTurns.size) { if (vm.askTurns.isNotEmpty()) listState.animateScrollToItem(vm.askTurns.size) }
    fun submit() { if (q.isNotBlank()) { vm.ask(q.trim()); q = "" } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Ask CallThread", subtitle = "Answers are computed on this phone from your ledger. Nothing is sent anywhere.", actions = {
            if (vm.askTurns.isNotEmpty()) TextButton(onClick = { vm.askTurns.clear() }) { Text("Clear") }
        })
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                if (vm.askTurns.isEmpty()) {
                    Text("Try asking", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    askExamples.forEach { e -> SuggestionChip(onClick = { vm.ask(e) }, label = { Text(e) }, modifier = Modifier.padding(vertical = 2.dp)) }
                    Spacer(Modifier.height(8.dp))
                    Text("You can name people, organisations and categories already in your ledger, outcomes (missed, outgoing), durations and periods such as \"last week\" or \"this financial year\".",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            itemsIndexed(vm.askTurns) { _, t -> AskTurnView(vm, t, facts) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, placeholder = { Text("Ask about your calls") }, modifier = Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit() }))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { submit() }, enabled = q.isNotBlank()) { Text("Ask") }
        }
    }
}

@Composable
private fun AskTurnView(vm: AppViewModel, t: AskTurn, facts: List<CallFact>) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val zone = vm.zone()
    val a = t.answer
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(t.question, modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(tones.indigo.copy(alpha = 0.15f)).padding(12.dp), style = MaterialTheme.typography.bodyMedium)
        }
        SectionCard(null) {
            Text(a.headline, style = MaterialTheme.typography.titleMedium)
            if (a.window.isNotEmpty()) Text("Period: ${a.window}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            if (a.definition.isNotEmpty()) Text("How it's counted: ${a.definition}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            a.assumptions.forEach { Text("Assumed: $it", style = MaterialTheme.typography.bodySmall, color = tones.warn) }
            val oldest = facts.minOfOrNull { it.startedAt }
            Text("Coverage: ${facts.size} events in your ledger" + (oldest?.let { " from ${Dates.day(it, zone)}" } ?: "") + ". Calls Android no longer keeps cannot be counted.",
                style = MaterialTheme.typography.bodySmall, color = tones.muted)
            t.extra.forEach { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
            a.table?.let { tbl ->
                Spacer(Modifier.height(8.dp))
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    Row { tbl.header.forEach { h -> Text(h, Modifier.width(cellWidth(h)), style = MaterialTheme.typography.labelMedium, color = tones.muted, fontWeight = FontWeight.SemiBold) } }
                    tbl.rows.take(50).forEach { r -> Row(Modifier.padding(vertical = 3.dp)) { r.forEachIndexed { i, c -> Text(c, Modifier.width(cellWidth(tbl.header.getOrElse(i) { "" })), style = MaterialTheme.typography.bodySmall, maxLines = 2) } } }
                    if (tbl.rows.size > 50) Text("…and ${tbl.rows.size - 50} more", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            if (a.chart.size > 1 && a.query.intent != AskIntent.LIST_CALLS) { Spacer(Modifier.height(8.dp)); BreakdownList(a.chart, a.chart.any { it.talkSec > 0 }, 8) }
            if (a.facts.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                a.facts.take(5).forEach { f -> CallRow(f, zone, showDate = true) { vm.open(Screen.CallDetail(f.id)) } }
                Row {
                    if (a.facts.size > 5 || a.query.intent in setOf(AskIntent.LIST_CALLS, AskIntent.COUNT_WITH, AskIntent.TALK_TIME, AskIntent.TOP_CONTACTS))
                        TextButton(onClick = {
                            val period = AskEngine.periodOf(a.query, System.currentTimeMillis(), zone, facts.minOfOrNull { it.startedAt } ?: 0L)
                            if (a.query.intent in setOf(AskIntent.LIST_CALLS, AskIntent.COUNT_WITH, AskIntent.TALK_TIME, AskIntent.TOP_CONTACTS)) vm.drill(a.query.filter.copy(period = period))
                            else vm.drill(FactFilter(period = Period(0L, Long.MAX_VALUE, "All history"), identityKeys = a.facts.map { it.identityKey }.toSet()))
                        }) { Text("Open ${a.facts.size} calls in ledger") }
                    TextButton(onClick = {
                        val text = buildString {
                            append(t.question).append("\n").append(a.headline).append("\n").append("Period: ${a.window}\n")
                            a.table?.let { tbl -> append(tbl.header.joinToString(" | ")).append("\n"); tbl.rows.forEach { append(it.joinToString(" | ")).append("\n") } }
                        }
                        shareText(ctx, "Share answer", text)
                    }) { Text("Share answer…") }
                }
            }
            if (a.query.intent == AskIntent.UNSUPPORTED) {
                Spacer(Modifier.height(6.dp))
                askExamples.take(3).forEach { e -> SuggestionChip(onClick = { vm.ask(e) }, label = { Text(e) }) }
            }
        }
    }
}

private fun cellWidth(h: String) = when (h) { "Contact", "Caller", "Metric" -> 150.dp; "Status" -> 170.dp; else -> 92.dp }
