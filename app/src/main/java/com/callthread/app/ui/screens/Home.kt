package com.callthread.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    var customPicker by remember { mutableStateOf(false) }

    val dash by produceState<Dashboard?>(null, facts, period, work) { value = withContext(Dispatchers.Default) { Analytics.dashboard(facts, period, work, zone) } }
    val top by produceState(emptyList<ContactStat>(), facts, period, rank) {
        value = withContext(Dispatchers.Default) { Analytics.top(Analytics.contacts(FactFilter(period = period).apply(facts, work, zone)), rank, 8) }
    }
    val hints by produceState(emptyList<Analytics.Hint>(), facts, period) { value = withContext(Dispatchers.Default) { Analytics.hints(facts, period, zone) } }
    val now = System.currentTimeMillis()
    val openChains = chains.filter { it.isOpen && now - it.last.startedAt <= 30L * 86_400_000L }
    val overdue = followUps.count { (it.status == "PENDING" || it.status == "SNOOZED") && it.dueAt != null && it.dueAt < now }
    val unclassified = people.count { it.manualCategory == null && (it.categoryConfidence < 0.7) && it.contactId != null }
    val inactiveVip = remember(facts, people, pv) {
        val stats = Analytics.contacts(facts).associateBy { it.personId }
        people.filter { p -> p.vip && (stats[p.id]?.lastAt ?: 0L) < now - (p.cadenceDays ?: vm.prefs.inactiveDays) * 86_400_000L }
    }
    val pendingRecordings = links.filter { it.status == "CANDIDATE" }.map { it.recordingId }.toSet().size
    val missedInPeriod = chains.filter { c -> c.attempts.any { it.startedAt in period } }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader("CallThread", subtitle = coverageLine(state, facts, zone), actions = { TextButton(onClick = { vm.syncNow() }) { Text("Sync") } })
            if (vm.prefs.demoMode) Box(Modifier.padding(horizontal = 16.dp)) { InfoBanner("Demo mode: you are looking at fictional data only. Your real ledger is hidden, not mixed in.", tones.warn, "Exit demo") { vm.prefs.demoMode = false } }
        }
        item { PeriodBar(vm.prefs.period) { p -> if (p == PeriodPreset.CUSTOM) customPicker = true else vm.prefs.period = p } }
        val d = dash
        if (facts.isEmpty()) item {
            EmptyState("No calls yet", if (vm.prefs.callLogEnabled) "Pull down or tap Sync. If this stays empty, open Diagnostics to see what Android allows CallThread to read."
                else "Turn on call-history access, import an exported history file, or explore the demo data.", "Data sources") { vm.open(Screen.DataSources) }
        }
        else if (d != null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    val cb = missedInPeriod.count { it.status == CallbackStatus.RESOLVED_INFERRED || it.status == CallbackStatus.RESOLVED_MANUAL }
                    Text("${d.events} call events in ${period.label.lowercase()}, ${Fmt.duration(d.talkSec)} of talk time across ${d.connectedCalls} connected calls. " +
                        "${d.missed} missed" + (if (missedInPeriod.isNotEmpty()) "; ${missedInPeriod.size} missed-call chain${if (missedInPeriod.size == 1) "" else "s"}, $cb with a callback." else "."),
                        style = MaterialTheme.typography.bodyLarge)
                }
            }
            item {
                SectionCard("Needs attention", Modifier.padding(horizontal = 16.dp)) {
                    AttentionRow("Missed calls awaiting callback", openChains.size, tones.missed) { vm.open(Screen.FollowUps) }
                    AttentionRow("Overdue follow-ups", overdue, tones.warn) { vm.open(Screen.FollowUps) }
                    AttentionRow("VIPs past your check-in threshold", inactiveVip.size, tones.indigo) { vm.peopleCategory = null; vm.selectTab(Tab.PEOPLE) }
                    AttentionRow("Contacts to classify", unclassified, tones.indigo) { vm.open(Screen.Review) }
                    AttentionRow("Recordings to match", pendingRecordings, tones.voicemail) { vm.open(Screen.Review) }
                    AttentionRow("Possible duplicates / shared numbers", review.size, tones.muted) { vm.open(Screen.Review) }
                }
            }
            item {
                val cols = if (wide) 3 else 2
                val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                    { m -> Kpi("Call events", "${d.events}", d.eventsChangePct?.let { "%+.0f%% vs previous".format(it) } ?: "no earlier data", m) { vm.drill(FactFilter(period = period)) } },
                    { m -> Kpi("Talk time", Fmt.duration(d.talkSec), d.talkChangePct?.let { "%+.0f%% vs previous".format(it) } ?: "connected calls only", m, tones.teal) { vm.drill(FactFilter(period = period, connectedOnly = true)) } },
                    { m -> Kpi("Connected calls", "${d.connectedCalls}", "avg ${Fmt.duration(d.avgConnectedSec)}", m) { vm.drill(FactFilter(period = period, connectedOnly = true)) } },
                    { m -> Kpi("Missed", "${d.missed}", "${Fmt.pct(d.missedRate)} of ${d.incomingAttempts} incoming attempts", m, tones.missed) { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.MISSED))) } },
                    { m -> Kpi("People", "${d.uniquePeople}", "${d.uniqueNumbers} numbers · ${d.unknownEvents} unsaved events", m) { vm.selectTab(Tab.PEOPLE) } },
                    { m -> Kpi("First seen", "${d.firstObservedNumbers}", "numbers first observed in period", m) { vm.drill(FactFilter(period = period, knownOnly = false)) } },
                )
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.chunked(cols).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { it(Modifier.weight(1f)) }; repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } }
                }
            }
            item {
                SectionCard("Direction and outcomes", Modifier.padding(horizontal = 16.dp)) {
                    OutcomeLine("Incoming attempts", d.incomingAttempts, "all incoming events") { vm.drill(FactFilter(period = period, direction = Direction.INCOMING)) }
                    OutcomeLine("Answered incoming", d.answeredIncoming, "duration above 0 s") { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.INCOMING), connectedOnly = true)) }
                    OutcomeLine("Outgoing", d.outgoingEvents, "${d.outgoingConnected} connected, ${d.outgoingZeroDuration} at 0 s (unclear)") { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.OUTGOING))) }
                    OutcomeLine("Missed", d.missed, null) { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.MISSED))) }
                    if (d.rejected > 0) OutcomeLine("Rejected", d.rejected, null) { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.REJECTED))) }
                    if (d.blocked > 0) OutcomeLine("Blocked", d.blocked, null) { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.BLOCKED))) }
                    if (d.voicemail > 0) OutcomeLine("Voicemail", d.voicemail, null) { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.VOICEMAIL))) }
                    if (d.otherOutcome > 0) OutcomeLine("Other / answered elsewhere", d.otherOutcome, "type not distinguishable") { vm.drill(FactFilter(period = period, outcomes = setOf(Outcome.OTHER, Outcome.ANSWERED_EXTERNALLY))) }
                    if (d.incomingZeroDuration > 0) Text("${d.incomingZeroDuration} incoming calls show 0 s: Android does not say whether they connected.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            item {
                SectionCard("Talk time by day", Modifier.padding(horizontal = 16.dp)) {
                    val days = d.daily.takeLast(if (wide) 60 else 31)
                    BarChart(days.map { it.second / 60f }, emptyList(), tones.teal, "Daily talk time over ${days.size} days; busiest ${days.maxByOrNull { it.second }?.let { Dates.short(it.first, zone) + " " + Fmt.duration(it.second) } ?: "none"}") { i ->
                        val day = days[i].first
                        vm.drill(FactFilter(period = Period(day, day + 86_400_000L, Dates.day(day, zone))))
                    }
                    Text("Tap a bar to see that day's calls. Peak hour: ${d.peakHour?.let { "%02d:00".format(it) } ?: "–"} · Peak day: ${d.peakDay?.getDisplayName(TextStyle.FULL, Locale.ENGLISH) ?: "–"}",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            item {
                SectionCard("When you talk", Modifier.padding(horizontal = 16.dp)) {
                    Heatmap(d.heatmap)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Kpi("Work hours", Fmt.duration(d.workTalkSec), "${d.workEvents} events", Modifier.weight(1f)) { vm.drill(FactFilter(period = period, workHoursOnly = true)) }
                        Spacer(Modifier.width(10.dp))
                        Kpi("After hours", Fmt.duration(d.afterHoursTalkSec), "${d.afterHoursEvents} events", Modifier.weight(1f), tones.indigo) { vm.drill(FactFilter(period = period, afterHoursOnly = true)) }
                    }
                }
            }
            item {
                SectionCard("By category", Modifier.padding(horizontal = 16.dp), action = {
                    FilterChip(byTime, { byTime = !byTime }, label = { Text(if (byTime) "Talk time" else "Events") })
                }) {
                    BreakdownList(d.byCategoryTop.let { l -> if (byTime) l else l.sortedByDescending { it.events } }, byTime) { b -> vm.drill(FactFilter(period = period, categories = setOf(b.key))) }
                    Text("Each call counts once, under the contact's primary category.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            if (d.byOrganisation.any { it.key != "–" }) item {
                SectionCard("Top organisations", Modifier.padding(horizontal = 16.dp)) {
                    BreakdownList(d.byOrganisation.filter { it.key != "–" }, true, 6) { b -> b.key.toLongOrNull()?.let { vm.open(Screen.Organisation(it)) } }
                }
            }
            item {
                SectionCard("Top contacts", Modifier.padding(horizontal = 16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(RankBy.DURATION, RankBy.ATTEMPTS, RankBy.CONNECTED, RankBy.MISSED).forEach { r ->
                            FilterChip(rank == r, { rank = r }, label = { Text(r.label) })
                        }
                    }
                    top.forEach { s ->
                        Row(Modifier.fillMaxWidth().clickable { val pid = s.personId; if (pid != null) vm.openPerson(pid, false) else vm.openIdentity(s.identity, false) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name, 34.dp); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Taxonomy.label(s.category), style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            }
                            Text(when (rank) { RankBy.DURATION -> Fmt.duration(s.talkSec); RankBy.CONNECTED -> "${s.connected}"; RankBy.MISSED -> "${s.missed}"; else -> "${s.events}" }, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (top.isEmpty()) Text("No calls in this period", color = tones.muted)
                }
            }
            if (d.bySim.size > 1) item {
                SectionCard("By SIM / account", Modifier.padding(horizontal = 16.dp)) {
                    BreakdownList(d.bySim, false) { b -> vm.drill(FactFilter(period = period, sim = b.label)) }
                    Text("Name your SIMs in Settings; carrier names are not guessed.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            if (hints.isNotEmpty()) item {
                SectionCard("Patterns worth a look", Modifier.padding(horizontal = 16.dp)) {
                    hints.forEach { h ->
                        Column(Modifier.fillMaxWidth().clickable(enabled = h.factIds.isNotEmpty()) { if (h.factIds.size == 1) vm.open(Screen.CallDetail(h.factIds.first())) else vm.drill(FactFilter(period = period)) }.padding(vertical = 6.dp)) {
                            Text(h.title, style = MaterialTheme.typography.titleSmall); Text(h.detail, style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        }
                    }
                    Text("Frequency and duration describe activity, not how important or close anyone is.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Coverage: ${facts.minOfOrNull { it.startedAt }?.let { Dates.day(it, zone) } ?: "–"} to ${facts.maxOfOrNull { it.startedAt }?.let { Dates.day(it, zone) } ?: "–"}. " +
                        "Only what Android still keeps (or you imported) can be shown; deleted history cannot be recovered. Active filter: ${period.label}.",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    TextButton(onClick = { vm.open(Screen.DataSources) }) { Text("Sources and coverage") }
                }
            }
        }
    }
    if (customPicker) CustomRangeDialog(vm) { customPicker = false }
}

@Composable
private fun AttentionRow(label: String, n: Int, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    if (n == 0) return
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill("$n", color); Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("›", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun OutcomeLine(label: String, n: Int, note: String?, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = tones.muted)
        }
        Text("$n", style = MaterialTheme.typography.titleSmall)
    }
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
            // Picker returns UTC midnight; store as local dates.
            vm.prefs.customStart = state.selectedStartDateMillis!!
            vm.prefs.customEnd = state.selectedEndDateMillis ?: state.selectedStartDateMillis!!
            vm.prefs.period = PeriodPreset.CUSTOM; onDismiss()
        }) { Text("Apply") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
