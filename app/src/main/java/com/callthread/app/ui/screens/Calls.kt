package com.callthread.app.ui.screens

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.sync.granted
import com.callthread.app.ui.*
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object FilterJson {
    fun encode(f: FactFilter): String = JSONObject().apply {
        put("outcomes", JSONArray(f.outcomes.map { it.name })); put("categories", JSONArray(f.categories.toList()))
        put("connectedOnly", f.connectedOnly); put("afterHoursOnly", f.afterHoursOnly); put("workHoursOnly", f.workHoursOnly)
        f.direction?.let { put("direction", it.name) }; f.hasRecording?.let { put("hasRecording", it) }; f.text?.let { put("text", it) }
        f.minDurationSec?.let { put("min", it) }; f.maxDurationSec?.let { put("max", it) }; put("vipOnly", f.vipOnly)
    }.toString()

    fun decode(s: String): FactFilter = try {
        val o = JSONObject(s)
        fun arr(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        FactFilter(
            outcomes = arr("outcomes").mapNotNull { runCatching { Outcome.valueOf(it) }.getOrNull() }.toSet(), categories = arr("categories").toSet(),
            connectedOnly = o.optBoolean("connectedOnly"), afterHoursOnly = o.optBoolean("afterHoursOnly"), workHoursOnly = o.optBoolean("workHoursOnly"),
            direction = o.optString("direction").takeIf { it.isNotEmpty() }?.let { runCatching { Direction.valueOf(it) }.getOrNull() },
            hasRecording = if (o.has("hasRecording")) o.getBoolean("hasRecording") else null, text = o.optString("text").takeIf { it.isNotEmpty() },
            minDurationSec = if (o.has("min")) o.getLong("min") else null, maxDurationSec = if (o.has("max")) o.getLong("max") else null, vipOnly = o.optBoolean("vipOnly"),
        )
    } catch (e: Exception) { FactFilter() }
}

@Composable
fun CallsScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val flags by vm.repo.flags.collectAsStateWithLifecycle()
    val saved by vm.repo.savedFilters.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    val zone = vm.zone()
    val work = remember(pv) { vm.prefs.workHours() }
    val filter = remember(vm.callsFilter, vm.callsUseGlobalPeriod, pv, facts.size) { vm.effectiveCallsFilter() }
    var bookmarksOnly by remember { mutableStateOf(false) }
    val bookmarked = remember(flags) { flags.filter { it.bookmarked }.map { it.callId }.toSet() }
    val rows by produceState(emptyList<CallFact>(), facts, filter, vm.callSort, bookmarksOnly, bookmarked) {
        value = withContext(Dispatchers.Default) {
            val l = filter.apply(facts, work, zone).let { if (bookmarksOnly) it.filter { f -> f.id in bookmarked } else it }
            when (vm.callSort) { CallSort.NEWEST -> l.sortedByDescending { it.startedAt }; CallSort.OLDEST -> l.sortedBy { it.startedAt }
                CallSort.LONGEST -> l.sortedByDescending { it.durationSec }; CallSort.SHORTEST -> l.sortedBy { it.durationSec } }
        }
    }
    var showSort by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showCategory by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(if (wide) 0.46f else 1f).fillMaxHeight()) {
            ScreenHeader("Calls", subtitle = "${rows.size} events · ${Fmt.duration(rows.sumOf { it.talkSec })} talk time · ${filter.describe()}", actions = {
                Box { TextButton(onClick = { showSort = true }) { Text("Sort") }
                    DropdownMenu(showSort, { showSort = false }) {
                        CallSort.values().forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.callSort = s; showSort = false }) }
                        HorizontalDivider()
                        CallGrouping.values().forEach { g -> DropdownMenuItem(text = { Text(g.label) }, onClick = { vm.callGrouping = g; showSort = false }) }
                    }
                }
                Box { TextButton(onClick = { showSaved = true }) { Text("Saved") }
                    DropdownMenu(showSaved, { showSaved = false }) {
                        DropdownMenuItem(text = { Text("Save current filter…") }, onClick = { saveName = true; showSaved = false })
                        DropdownMenuItem(text = { Text("Export these calls (CSV)…") }, onClick = { showExport = true; showSaved = false })
                        if (saved.isNotEmpty()) HorizontalDivider()
                        saved.forEach { sf -> DropdownMenuItem(text = { Text(sf.name) }, onClick = { vm.callsFilter = FilterJson.decode(sf.json); showSaved = false },
                            trailingIcon = { TextButton(onClick = { vm.launch { vm.repo.deleteSavedFilter(sf.id) } }) { Text("✕") } }) }
                    }
                }
            })
            OutlinedTextField(vm.callsFilter.text ?: "", { vm.callsFilter = vm.callsFilter.copy(text = it.ifBlank { null }) },
                placeholder = { Text("Search name, number, company, category") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            val f = vm.callsFilter
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                item { FilterChip(vm.callsUseGlobalPeriod, { vm.callsUseGlobalPeriod = !vm.callsUseGlobalPeriod; if (!vm.callsUseGlobalPeriod) vm.callsFilter = vm.callsFilter.copy(period = null) },
                    label = { Text(if (vm.callsUseGlobalPeriod) vm.period().label else (f.period?.label ?: "All history")) }) }
                items(listOf(Outcome.MISSED, Outcome.INCOMING, Outcome.OUTGOING, Outcome.REJECTED, Outcome.BLOCKED)) { o ->
                    FilterChip(o in f.outcomes, { vm.callsFilter = f.copy(outcomes = if (o in f.outcomes) f.outcomes - o else f.outcomes + o) }, label = { Text(o.label) })
                }
                item { FilterChip(f.connectedOnly, { vm.callsFilter = f.copy(connectedOnly = !f.connectedOnly) }, label = { Text("Connected") }) }
                item { FilterChip(f.categories.isNotEmpty(), { showCategory = true }, label = { Text(if (f.categories.isEmpty()) "Category" else f.categories.joinToString { Taxonomy.label(it) }) }) }
                item { FilterChip(f.hasRecording == true, { vm.callsFilter = f.copy(hasRecording = if (f.hasRecording == true) null else true) }, label = { Text("Recorded") }) }
                item { FilterChip(f.afterHoursOnly, { vm.callsFilter = f.copy(afterHoursOnly = !f.afterHoursOnly, workHoursOnly = false) }, label = { Text("After hours") }) }
                item { FilterChip(f.vipOnly, { vm.callsFilter = f.copy(vipOnly = !f.vipOnly) }, label = { Text("VIP") }) }
                item { FilterChip(bookmarksOnly, { bookmarksOnly = !bookmarksOnly }, label = { Text("Bookmarked") }) }
                item { FilterChip((f.minDurationSec ?: 0) >= 1200, { vm.callsFilter = f.copy(minDurationSec = if ((f.minDurationSec ?: 0) >= 1200) null else 1200) }, label = { Text("20 min +") }) }
                if (f != FactFilter() || !vm.callsUseGlobalPeriod || bookmarksOnly) item { AssistChip({ vm.callsFilter = FactFilter(); vm.callsUseGlobalPeriod = true; bookmarksOnly = false }, label = { Text("Clear") }) }
            }
            Spacer(Modifier.height(4.dp))
            if (rows.isEmpty()) EmptyState("No calls match", if (facts.isEmpty()) "Your ledger is empty. Sync or import history from More › Data sources." else "Try a wider period or remove a filter.")
            val listState = rememberLazyListState()
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                if (vm.callGrouping == CallGrouping.DATE) {
                    val byDay = rows.groupBy { Dates.day(it.startedAt, zone) }
                    byDay.forEach { (day, list) ->
                        stickyHeader(key = "h$day") {
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Text(day, style = MaterialTheme.typography.labelLarge, color = tones.muted, modifier = Modifier.weight(1f))
                                Text("${list.size} · ${Fmt.duration(list.sumOf { it.talkSec })}", style = MaterialTheme.typography.labelMedium, color = tones.muted)
                            }
                        }
                        items(list, key = { it.id }) { c -> CallRow(c, zone, selected = wide && vm.selectedCallId == c.id) { vm.openCall(c.id, wide) } }
                    }
                } else {
                    val byContact = Analytics.contacts(rows).sortedByDescending { it.lastAt }
                    items(byContact, key = { it.identity }) { s ->
                        Row(Modifier.fillMaxWidth().clickable { val pid = s.personId; if (pid != null) vm.openPerson(pid, false) else vm.openIdentity(s.identity, false) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(s.name); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${s.events} events · ${s.missed} missed · last ${Dates.relative(s.lastAt)}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            }
                            Text(Fmt.duration(s.talkSec), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (wide) {
            VerticalDivider()
            Box(Modifier.weight(0.54f).fillMaxHeight()) {
                val id = vm.selectedCallId
                if (id == null) EmptyState("Select a call", "Details, source and actions appear here.") else CallDetailScreen(vm, id, onBack = null)
            }
        }
    }
    if (saveName) TextInputDialog("Save filter", label = "Name", onDismiss = { saveName = false }) { n -> vm.launch { vm.repo.saveFilter(n, FilterJson.encode(vm.callsFilter)) } }
    if (showExport) ExportDialog(vm, rows) { showExport = false }
    if (showCategory) CategoryFilterDialog(vm.callsFilter.categories, onDismiss = { showCategory = false }) { vm.callsFilter = vm.callsFilter.copy(categories = it) }
}

@Composable
fun CategoryFilterDialog(current: Set<String>, onDismiss: () -> Unit, onApply: (Set<String>) -> Unit) {
    var sel by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Filter by category") }, text = {
        LazyColumn(Modifier.heightIn(max = 460.dp)) {
            items(Taxonomy.all) { c ->
                Row(Modifier.fillMaxWidth().clickable { sel = if (c.key in sel) sel - c.key else sel + c.key }.padding(start = if (c.parent == null) 0.dp else 20.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.key in sel, { sel = if (c.key in sel) sel - c.key else sel + c.key })
                    Text(c.label, style = if (c.parent == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { onApply(sel); onDismiss() }) { Text("Apply") } }, dismissButton = { TextButton(onClick = { onApply(emptySet()); onDismiss() }) { Text("Clear") } })
}

/** Export only after explicit confirmation. Numbers are masked and notes left out unless you tick them. */
@Composable
fun ExportDialog(vm: AppViewModel, rows: List<CallFact>, onDismiss: () -> Unit) {
    var mask by remember { mutableStateOf(true) }
    var names by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf(false) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.launch { vm.repo.exportCsv(uri, rows, LedgerExport.Options(mask, names, notes)); vm.say("Exported ${rows.size} calls") }
        onDismiss()
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Export ${rows.size} calls") }, text = {
        Column {
            Text("Creates a CSV file where you choose. It contains only the calls currently shown.", style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(mask, { mask = it }); Text("Mask phone numbers (last 4 digits only)") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(names, { names = it }); Text("Include names") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(notes, { notes = it }); Text("Include your notes (sensitive)") }
            Text("Recordings and transcripts are never included in exports.", style = MaterialTheme.typography.bodySmall, color = LocalTones.current.muted)
        }
    }, confirmButton = { TextButton(enabled = rows.isNotEmpty(), onClick = { launcher.launch("callthread-calls.csv") }) { Text("Choose location") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun CallDetailScreen(vm: AppViewModel, id: Long, onBack: (() -> Unit)?) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val notes by vm.repo.notes.collectAsStateWithLifecycle()
    val flags by vm.repo.flags.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val raw by remember(id) { vm.repo.db.calls().observe(id) }.collectAsStateWithLifecycle(null)
    val zone = vm.zone()
    val f = facts.firstOrNull { it.id == id }
    if (f == null) { Column { ScreenHeader("Call", onBack = onBack); EmptyState("Call not found", "It may have been removed or belongs to the other (demo/real) ledger.") }; return }
    val person = people.firstOrNull { it.id == f.personId }
    var noteDialog by remember { mutableStateOf(false) }
    var followDialog by remember { mutableStateOf(false) }
    var catDialog by remember { mutableStateOf(false) }
    var linkDialog by remember { mutableStateOf(false) }
    var shareDialog by remember { mutableStateOf(false) }
    val chain = chains.firstOrNull { c -> c.attempts.any { it.id == id } }
    val bookmarked = flags.any { it.callId == id && it.bookmarked }
    val callLinks = links.filter { it.callId == id && it.status != "REJECTED" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(f.displayName, subtitle = vm.repo.normalizer().format(f.identityKey), onBack = onBack)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutcomeBadge(f.outcome, 48.dp); Spacer(Modifier.width(12.dp))
                Column {
                    Text(f.outcome.label + if (f.video) " · video" else "", style = MaterialTheme.typography.titleMedium, color = tones.outcome(f.outcome))
                    Text(Dates.full(f.startedAt, zone), style = MaterialTheme.typography.bodyMedium)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!f.identityKey.startsWith("private") && !f.identityKey.startsWith("unknown")) FilledTonalButton(onClick = { dial(ctx, f.identityKey) }) { Text("Call back") }
                if (person?.contactId != null) OutlinedButton(onClick = { openContact(ctx, person.contactId, person.contactLookupKey) }) { Text("Open contact") }
                else if (!f.identityKey.startsWith("private")) OutlinedButton(onClick = { addToContacts(ctx, f.identityKey) }) { Text("Save to contacts") }
                OutlinedButton(onClick = { vm.launch { vm.repo.setBookmark(id, !bookmarked) } }) { Text(if (bookmarked) "Bookmarked ★" else "Bookmark") }
                OutlinedButton(onClick = { noteDialog = true }) { Text("Add note") }
                OutlinedButton(onClick = { followDialog = true }) { Text("Follow-up / reminder") }
                OutlinedButton(onClick = { linkDialog = true }) { Text("Link recording") }
                OutlinedButton(onClick = { shareDialog = true }) { Text("Share…") }
            }
            SectionCard("Details") {
                KeyValue("Duration", when (f.connection) {
                    Connection.CONNECTED -> Fmt.duration(f.durationSec)
                    Connection.NOT_CONNECTED -> "Not connected"
                    Connection.AMBIGUOUS -> "${f.durationSec} s"
                }, when (f.connection) {
                    Connection.AMBIGUOUS -> "Android reports a duration, not whether the call connected. A 0 s call may have been unanswered, cancelled or cut at once."
                    Connection.NOT_CONNECTED -> if (f.durationSec > 0) "Android listed ${f.durationSec} s for a ${f.outcome.label.lowercase()} call; it is not counted as talk time." else null
                    else -> null
                })
                KeyValue("Category", Taxonomy.label(f.category), person?.let { "${runCatching { ClassSource.valueOf(it.categorySource).label }.getOrDefault("")}. ${it.categoryReasons.lines().firstOrNull() ?: ""}" } ?: "Unsaved number")
                TextButton(onClick = { catDialog = true }) { Text("Change category") }
                f.organisation?.let { KeyValue("Organisation", it, "From the contact's current company") }
                f.simLabel?.let { KeyValue("SIM / account", it, "As reported by Android; rename it in Settings") }
                KeyValue("Number", raw?.numberRaw?.ifEmpty { "(none)" } ?: "", raw?.let { r -> listOfNotNull("Identity ${f.identityKey}", r.extension?.let { "ext. $it" }, r.presentation.takeIf { it != "ALLOWED" }?.lowercase()).joinToString(" · ") })
                KeyValue("Source", f.source.label, raw?.let { r -> listOfNotNull(r.nativeRowId?.let { "Android row $it" }, "imported ${Dates.full(r.importedAt, zone)}",
                    r.missingFromSourceSince?.let { "no longer in the system call log since ${Dates.day(it, zone)}; kept in your archive" }).joinToString(" · ") })
                raw?.cachedName?.let { if (it != f.displayName) KeyValue("Name in call log", it, "Android's cached name at the time") }
                raw?.missedReason?.let { if (it != 0L) KeyValue("Missed reason", "code $it", "Raw value from Android; meaning varies by device") }
            }
            if (chain != null) SectionCard("Callback") {
                Text("${chain.count} missed attempt${if (chain.count > 1) "s" else ""}. ${chain.status.label}.", style = MaterialTheme.typography.bodyMedium)
                chain.resolvingCallId?.let { rid -> TextButton(onClick = { vm.open(Screen.CallDetail(rid)) }) { Text("Open the matching call") } }
                Row {
                    if (chain.isOpen) {
                        TextButton(onClick = { vm.launch { vm.repo.decideChain(chain.chainKey, CallbackStatus.RESOLVED_MANUAL) } }) { Text("Mark resolved") }
                        TextButton(onClick = { vm.launch { vm.repo.decideChain(chain.chainKey, CallbackStatus.DISMISSED) } }) { Text("Dismiss") }
                    } else TextButton(onClick = { vm.launch { vm.repo.decideChain(chain.chainKey, null) } }) { Text("Undo my decision") }
                }
            }
            val callNotes = notes.filter { it.callId == id }
            if (callNotes.isNotEmpty()) SectionCard("Notes") {
                callNotes.forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.launch { vm.repo.deleteNote(n.id) } }) { Text("Delete") }
                    }
                }
            }
            if (callLinks.isNotEmpty()) SectionCard("Recordings") {
                callLinks.forEach { l ->
                    val r = recs.firstOrNull { it.id == l.recordingId } ?: return@forEach
                    Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.Recording(r.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${r.audioDurationSec?.let { Fmt.duration(it) } ?: "length unknown"} · ${l.status.lowercase()} · ${(l.confidence * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        }
                        Text("▶")
                    }
                }
            }
            val pid = f.personId
            val history = facts.filter { if (pid != null) it.personId == pid else it.identityKey == f.identityKey }.sortedByDescending { it.startedAt }
            SectionCard("History with ${f.displayName}", action = {
                TextButton(onClick = { if (pid != null) vm.open(Screen.Person(pid)) else vm.openIdentity(f.identityKey, false) }) { Text("Profile") }
            }) {
                Text("${history.size} events · ${Fmt.duration(history.sumOf { it.talkSec })} talk time · first ${history.lastOrNull()?.let { Dates.day(it.startedAt, zone) } ?: "–"}",
                    style = MaterialTheme.typography.bodySmall, color = tones.muted)
                history.take(12).forEach { h -> CallRow(h, zone, showDate = true, selected = h.id == id) { if (h.id != id) vm.open(Screen.CallDetail(h.id)) } }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (noteDialog) TextInputDialog("Note for this call", multiline = true, onDismiss = { noteDialog = false }) { t -> vm.launch { vm.repo.addNote(id, f.personId, t) } }
    if (followDialog) FollowUpDialog(vm, null, f.personId, id, chain?.chainKey, "Follow up with ${f.displayName}") { followDialog = false }
    if (catDialog) CategoryPicker(person?.manualCategory, { catDialog = false }) { c ->
        vm.launch { val p = f.personId ?: vm.repo.personForIdentity(f.identityKey); vm.repo.setCategory(listOf(p), c) }
    }
    if (linkDialog) LinkRecordingDialog(vm, f) { linkDialog = false }
    if (shareDialog) ShareCallDialog(f, zone, vm.repo.normalizer()) { shareDialog = false }
}

@Composable
fun LinkRecordingDialog(vm: AppViewModel, call: CallFact, onDismiss: () -> Unit) {
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val zone = vm.zone()
    val near = recs.sortedBy { kotlin.math.abs((it.fileModifiedAt ?: it.importedAt) - call.startedAt) }.take(20)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Link a recording") }, text = {
        if (near.isEmpty()) Text("Your recordings library is empty. Import recordings from More › Recordings.")
        else LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(near) { r ->
                Column(Modifier.fillMaxWidth().clickable { vm.launch { vm.repo.manualLink(r.id, call.id) }; onDismiss() }.padding(vertical = 8.dp)) {
                    Text(r.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${(r.fileModifiedAt ?: r.importedAt).let { Dates.full(it, zone) }} · ${r.audioDurationSec?.let { Fmt.duration(it) } ?: "?"}", style = MaterialTheme.typography.bodySmall, color = LocalTones.current.muted)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

/** Shares one call as text. Redacted by default: masked number, no notes. Sent only through the share sheet you pick. */
@Composable
fun ShareCallDialog(f: CallFact, zone: java.time.ZoneId, norm: PhoneNormalizer, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var showNumber by remember { mutableStateOf(false) }
    var showName by remember { mutableStateOf(true) }
    val text = buildString {
        append(if (showName) f.displayName else "Contact"); append(" · ")
        append(if (showNumber) norm.format(f.identityKey) else PhoneFormat.mask(f.identityKey)); append("\n")
        append("${f.outcome.label}, ${Dates.full(f.startedAt, zone)}, ${if (f.isConnected) Fmt.duration(f.durationSec) else "not connected"}")
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Share this call") }, text = {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showName, { showName = it }); Text("Include name") }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showNumber, { showNumber = it }); Text("Include full number") }
            Spacer(Modifier.height(8.dp)); Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = { shareText(ctx, "Share call", text); onDismiss() }) { Text("Share…") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
