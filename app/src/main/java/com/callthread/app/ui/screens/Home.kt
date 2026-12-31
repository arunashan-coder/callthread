package com.callthread.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.Tab
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val followUps by vm.repo.followUps.collectAsStateWithLifecycle()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val review by vm.repo.review.collectAsStateWithLifecycle()
    val state by vm.repo.syncState.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    val period = remember(pv, facts.size) { vm.period() }
    val zone = vm.zone()
    val work = remember(pv) { vm.prefs.workHours() }
    var rank by remember { mutableStateOf(RankBy.DURATION) }
    var byTime by remember { mutableStateOf(true) }
    var byWeekday by remember { mutableStateOf(true) }
    var customPicker by remember { mutableStateOf(false) }

    val dash by produceState<Dashboard?>(null, facts, period, work) { value = withContext(Dispatchers.Default) { Analytics.dashboard(facts, period, work, zone) } }
    val inPeriod by produceState(emptyList<CallFact>(), facts, period, work) { value = withContext(Dispatchers.Default) { FactFilter(period = period).apply(facts, work, zone) } }
    val top = remember(inPeriod, rank) { Analytics.top(Analytics.contacts(inPeriod), rank, 6) }
    val hints by produceState(emptyList<Analytics.Hint>(), facts, period) { value = withContext(Dispatchers.Default) { Analytics.hints(facts, period, zone) } }
    val now = System.currentTimeMillis()
    val openChains = chains.filter { it.isOpen && now - it.last.startedAt <= 30L * 86_400_000L }
    val overdue = followUps.count { (it.status == "PENDING" || it.status == "SNOOZED") && it.dueAt != null && it.dueAt < now }
    val unclassified = people.count { it.manualCategory == null && it.categoryConfidence < 0.7 && it.contactId != null }
    val inactiveVip = remember(facts, people, pv) {
        val stats = Analytics.contacts(facts).associateBy { it.personId }
        people.filter { p -> p.vip && (stats[p.id]?.lastAt ?: 0L) < now - (p.cadenceDays ?: vm.prefs.inactiveDays) * 86_400_000L }
    }
    val pendingRecordings = links.filter { it.status == "CANDIDATE" }.map { it.recordingId }.toSet().size
    val missedInPeriod = chains.filter { c -> c.attempts.any { it.startedAt in period } }
    // People plus unsaved callers; a person with two numbers counts once; withheld numbers are not counted.
    val contactsCount = remember(inPeriod) { inPeriod.filter { !it.identityKey.startsWith("private") && !it.identityKey.startsWith("unknown") }.map { Callbacks.identityOf(it) }.toSet().size }
    val hour = LocalTime.now(zone).hour
    val greeting = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" } +
        vm.prefs.userName.trim().takeIf { it.isNotEmpty() }?.let { ", $it" }.orEmpty()

    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            BrandBar {
                IconButton(onClick = { vm.selectTab(Tab.CALLS) }) { Icon(Icons.Outlined.Search, "Search calls") }
                OverflowMenu(listOf("Sync now" to { vm.syncNow() }, "Data sources" to { vm.open(Screen.DataSources) }, "Settings" to { vm.open(Screen.Settings) }))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, style = MaterialTheme.typography.titleLarge)
                    Text(coverageLine(state, facts, zone), style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
                PeriodDropdown(vm.prefs.period, period.label) { p -> if (p == PeriodPreset.CUSTOM) customPicker = true else vm.prefs.period = p }
            }
            if (vm.prefs.demoMode) Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { InfoBanner("Demo mode: fictional data only. Your real ledger is hidden, not mixed in.", tones.warn, "Exit demo") { vm.prefs.demoMode = false } }
        }
        val d = dash
        if (facts.isEmpty()) item {
            EmptyState("No calls yet", if (vm.prefs.callLogEnabled) "Use Sync in the menu. If this stays empty, open Diagnostics to see what Android allows CallThread to read."
                else "Turn on call-history access, import an exported history file, or explore the demo data.", "Data sources") { vm.open(Screen.DataSources) }
        }
        else if (d == null) item {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        else {
            item {
                HeroCard(Modifier.padding(horizontal = 16.dp), onClick = { vm.drill(FactFilter(period = period, connectedOnly = true)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Conversation time", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Call, null, tint = Color.White)
                        }
                    }
                    Text(Fmt.duration(d.talkSec), style = MaterialTheme.typography.displayLarge, color = Color.White)
                    d.talkChangePct?.let { Text("%+.0f%% vs the previous equal period".format(it), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f)) }
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.25f))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        HeroStat("${d.events}", "calls", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.25f)))
                        HeroStat("$contactsCount", "contacts", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.25f)))
                        HeroStat(Fmt.duration(d.avgConnectedSec), "average", Modifier.weight(1f))
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionRow(Icons.Outlined.EventNote, "Pending callbacks", openChains.size.takeIf { it > 0 }, tones.brand) { vm.open(Screen.FollowUps) }
                    if (overdue > 0) ActionRow(Icons.Outlined.ErrorOutline, "Overdue follow-ups", overdue, tones.missed) { vm.open(Screen.FollowUps) }
                    if (inactiveVip.isNotEmpty()) ActionRow(Icons.Outlined.StarOutline, "VIPs past their check-in", inactiveVip.size, tones.warn) { vm.selectTab(Tab.PEOPLE) }
                    if (unclassified + pendingRecordings + review.size > 0) ActionRow(Icons.Outlined.FactCheck, "Smart Review", unclassified + pendingRecordings + review.size, tones.indigo) { vm.open(Screen.Review) }
                }
            }
            item {
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val cols = when {
                    scale > 1.45f -> 1
                    wide && scale <= 1.1f -> 4
                    else -> 2
                }
                val recorded = inPeriod.count { it.hasRecording }
                val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> StatTile(Icons.AutoMirrored.Outlined.CallReceived, "Incoming", "${d.incomingAttempts}", tones.incoming, m, "${d.answeredIncoming} answered") { vm.drill(FactFilter(period = period, direction = Direction.INCOMING)) } },
                    { m -> StatTile(Icons.AutoMirrored.Outlined.CallMade, "Outgoing", "${d.outgoingEvents}", tones.outgoing, m, "${d.outgoingConnected} connected") { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.OUTGOING))) } },
                    { m -> StatTile(Icons.Outlined.PhoneMissed, "Missed", "${d.missed}", tones.missed, m, "${Fmt.pct(d.missedRate)} of incoming") { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.MISSED))) } },
                    { m -> StatTile(Icons.Outlined.Mic, "Recordings", "$recorded", tones.brand, m, "calls with audio") { if (recorded > 0) vm.drill(FactFilter(period = period, hasRecording = true)) else vm.open(Screen.Recordings) } },
                )
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiles.chunked(cols).forEach { row -> Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { it(Modifier.weight(1f).fillMaxHeight()) } } }
                }
            }
            item {
                SectionCard("Top contacts", Modifier.padding(horizontal = 16.dp)) {
                    Segmented(listOf(RankBy.DURATION to "Talk time", RankBy.ATTEMPTS to "Calls", RankBy.MISSED to "Missed"), rank, Modifier.padding(bottom = 6.dp)) { rank = it }
                    top.forEach { s ->
                        Row(Modifier.fillMaxWidth().clickable { val pid = s.personId; if (pid != null) vm.openPerson(pid, false) else vm.openIdentity(s.identity, false) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name, 40.dp); Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${Taxonomy.label(s.category)} · ${s.events} calls", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            }
                            Text(when (rank) { RankBy.DURATION -> Fmt.duration(s.talkSec); RankBy.MISSED -> "${s.missed} missed"; else -> "${s.events}" }, style = MaterialTheme.typography.labelLarge, color = tones.brand)
                        }
                    }
                    if (top.isEmpty()) Text("No calls in this period", color = tones.muted)
                }
            }
            item {
                SectionCard("Call activity", Modifier.padding(horizontal = 16.dp), action = {
                    Row { FilterChip(byWeekday, { byWeekday = true }, label = { Text("Weekday") }); Spacer(Modifier.width(6.dp)); FilterChip(!byWeekday, { byWeekday = false }, label = { Text("Day") }) }
                }) {
                    if (byWeekday) {
                        val buckets = DayOfWeek.values().map { dow -> inPeriod.filter { Periods.zoned(it.startedAt, zone).dayOfWeek == dow } }
                        StackedBars(buckets.map { l -> listOf(l.filter { it.direction == Direction.INCOMING }.sumOf { it.talkSec } / 3600f, l.filter { it.outcome == Outcome.OUTGOING }.sumOf { it.talkSec } / 3600f) },
                            DayOfWeek.values().map { it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }, listOf(tones.brand, tones.sage),
                            "Talk hours by weekday in ${period.label}", legend = listOf("Incoming", "Outgoing"), unit = "h")
                    } else {
                        val days = d.daily.takeLast(if (wide) 45 else 21)
                        StackedBars(days.map { (day, _) -> inPeriod.filter { it.startedAt in day until day + 86_400_000L }.let { l ->
                            listOf(l.filter { it.direction == Direction.INCOMING }.sumOf { it.talkSec } / 3600f, l.filter { it.outcome == Outcome.OUTGOING }.sumOf { it.talkSec } / 3600f) } },
                            emptyList(), listOf(tones.brand, tones.sage), "Talk hours per day, ${days.size} days", legend = listOf("Incoming", "Outgoing"), unit = "h") { i ->
                            val day = days[i].first
                            vm.drill(FactFilter(period = Period(day, day + 86_400_000L, Dates.day(day, zone))))
                        }
                        Text("Tap a bar to open that day's calls.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                    Text("Peak hour ${d.peakHour?.let { "%02d:00".format(it) } ?: "–"} · busiest day ${d.peakDay?.getDisplayName(TextStyle.FULL, Locale.ENGLISH) ?: "–"}",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item {
                SectionCard(null, Modifier.padding(horizontal = 16.dp)) {
                    val cb = missedInPeriod.count { it.status == CallbackStatus.RESOLVED_INFERRED || it.status == CallbackStatus.RESOLVED_MANUAL }
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = tones.brand, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                        Text("${d.events} call events in ${period.label.lowercase()}, ${Fmt.duration(d.talkSec)} across ${d.connectedCalls} connected calls. ${d.missed} missed" +
                            (if (missedInPeriod.isNotEmpty()) "; $cb of ${missedInPeriod.size} missed-call chains have a callback." else ".") +
                            " After hours: ${Fmt.duration(d.afterHoursTalkSec)}.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { SectionCard("Call activity by hour", Modifier.padding(horizontal = 16.dp)) { Heatmap(d.heatmap) } }
            item {
                SectionCard("Calls by category", Modifier.padding(horizontal = 16.dp), action = {
                    FilterChip(byTime, { byTime = !byTime }, label = { Text(if (byTime) "Talk time" else "Calls") })
                }) {
                    BreakdownList(d.byCategoryTop.let { l -> if (byTime) l else l.sortedByDescending { it.events } }, byTime, iconFor = { categoryIcon(it) }) { b -> vm.drill(FactFilter(period = period, categories = setOf(b.key))) }
                    Text("Each call counts once, under the contact's primary category.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            if (d.byOrganisation.any { it.key != "–" }) item {
                SectionCard("Top organisations", Modifier.padding(horizontal = 16.dp), action = { TextButton(onClick = { vm.open(Screen.Organisations) }) { Text("All") } }) {
                    BreakdownList(d.byOrganisation.filter { it.key != "–" }, true, 5, iconFor = { Icons.Outlined.Business }) { b -> b.key.toLongOrNull()?.let { vm.open(Screen.Organisation(it)) } }
                }
            }
            if (d.bySim.size > 1) item {
                SectionCard("By SIM / account", Modifier.padding(horizontal = 16.dp)) {
                    BreakdownList(d.bySim, false, iconFor = { Icons.Outlined.SimCard }) { b -> vm.drill(FactFilter(period = period, sim = b.label)) }
                    Text("Name your SIMs in Settings; carrier names are not guessed.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            if (hints.isNotEmpty()) item {
                SectionCard("Patterns worth a look", Modifier.padding(horizontal = 16.dp)) {
                    hints.forEach { h ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = h.factIds.isNotEmpty()) { if (h.factIds.size == 1) vm.open(Screen.CallDetail(h.factIds.first())) else vm.drill(FactFilter(period = period)) }.padding(vertical = 6.dp)) {
                            Icon(Icons.Outlined.Insights, null, tint = tones.brand, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                            Column { Text(h.title, style = MaterialTheme.typography.titleSmall); Text(h.detail, style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        }
                    }
                    Text("Frequency and duration describe activity, not how important or close anyone is.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text("Coverage: ${facts.minOfOrNull { it.startedAt }?.let { Dates.day(it, zone) } ?: "–"} to ${facts.maxOfOrNull { it.startedAt }?.let { Dates.day(it, zone) } ?: "–"}. " +
                        "Only what Android still keeps (or you imported) can be shown.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    TextButton(onClick = { vm.open(Screen.DataSources) }, contentPadding = PaddingValues(0.dp)) { Text("Sources and coverage") }
                }
            }
        }
    }
    if (customPicker) CustomRangeDialog(vm) { customPicker = false }
}

fun coverageLine(state: Map<String, String>, facts: List<CallFact>, zone: java.time.ZoneId): String {
    val last = state["lastSyncAt"]?.toLongOrNull()
    val err = state["lastError"]?.takeIf { it.isNotBlank() }
    return err ?: if (last != null) "Synced ${Dates.relative(last)} at ${Dates.time(last, zone)} · ${facts.size} events" else "${facts.size} events in ledger"
}

@Composable
fun CustomRangeDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Custom range") }, text = {
        DateRangePicker(state = state, modifier = Modifier.heightIn(max = 480.dp), title = null, headline = null, showModeToggle = true)
    }, confirmButton = {
        TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
            vm.prefs.customStart = state.selectedStartDateMillis!!
            vm.prefs.customEnd = state.selectedEndDateMillis ?: state.selectedStartDateMillis!!
            vm.prefs.period = PeriodPreset.CUSTOM; onDismiss()
        }) { Text("Apply") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
