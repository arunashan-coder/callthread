package com.callthread.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.callthread.app.data.ContactSnapshotEntity
import com.callthread.app.data.PersonPhoneEntity
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.YearMonth

private data class PersonRow(val personId: Long?, val identity: String, val name: String, val category: String, val vip: Boolean, val stat: ContactStat?, val badges: List<String>)

@Composable
fun PeopleScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    var vipOnly by remember { mutableStateOf(false) }
    val rows by produceState(emptyList<PersonRow>(), facts, people, vm.peopleQuery, vm.peopleSort, vm.peopleCategory, vipOnly, pv) {
        value = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis(); val day = 86_400_000L
            val stats = Analytics.contacts(facts)
            val byPerson = stats.filter { it.personId != null }.associateBy { it.personId }
            val list = people.map { p ->
                val s = byPerson[p.id]
                val badges = buildList {
                    if (s != null) {
                        if (now - s.lastAt < 7 * day) add("active")
                        if (now - s.firstAt < 30 * day) add("first seen")
                        val threshold = p.cadenceDays ?: if (p.vip) vm.prefs.inactiveDays else null
                        if (threshold != null && now - s.lastAt > threshold * day) add("inactive")
                        val ts = facts.filter { it.personId == p.id }.map { it.startedAt }.sorted()
                        if (ts.size >= 2 && now - ts.last() < 14 * day && ts.zipWithNext().lastOrNull()?.let { (a, b) -> b - a > 60 * day } == true) add("reactivated")
                    }
                    if (p.contactDeleted) add("contact deleted")
                }
                PersonRow(p.id, "p:${p.id}", p.displayName, p.category, p.vip, s, badges)
            } + stats.filter { it.personId == null && !it.identity.startsWith("private") && !it.identity.startsWith("unknown") }.map {
                PersonRow(null, it.identity, it.name, it.category, false, it, listOf("unsaved"))
            }
            val q = vm.peopleQuery.trim().lowercase()
            list.filter { r -> (q.isEmpty() || r.name.lowercase().contains(q) || r.identity.contains(q.filter { it.isDigit() }.takeIf { it.length >= 3 } ?: "\u0000")) &&
                (vm.peopleCategory == null || r.category == vm.peopleCategory || Taxonomy.topOf(r.category) == vm.peopleCategory) && (!vipOnly || r.vip) }
                .sortedWith(when (vm.peopleSort) {
                    RankBy.RECENCY -> compareByDescending<PersonRow> { it.stat?.lastAt ?: 0L }
                    RankBy.DURATION -> compareByDescending<PersonRow> { it.stat?.talkSec ?: 0L }
                    RankBy.ATTEMPTS -> compareByDescending<PersonRow> { it.stat?.events ?: 0 }
                    RankBy.MISSED -> compareByDescending<PersonRow> { it.stat?.missed ?: 0 }
                    RankBy.CONNECTED -> compareByDescending<PersonRow> { it.stat?.connected ?: 0 }
                })
        }
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(if (wide) 0.44f else 1f)) {
            ScreenHeader("People", subtitle = "${rows.size} people and numbers", actions = {
                IconButton(onClick = { vm.open(Screen.Organisations) }) { Icon(Icons.Outlined.Business, "Organisations") }
            })
            OutlinedTextField(vm.peopleQuery, { vm.peopleQuery = it }, placeholder = { Text("Search people or numbers") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = tones.card, focusedContainerColor = tones.card, unfocusedBorderColor = tones.stroke),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                item { FilterChip(vipOnly, { vipOnly = !vipOnly }, label = { Text("VIP") }) }
                items(Taxonomy.tops()) { t -> FilterChip(vm.peopleCategory == t.key, { vm.peopleCategory = if (vm.peopleCategory == t.key) null else t.key }, label = { Text(t.label) }) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                items(listOf(RankBy.RECENCY, RankBy.DURATION, RankBy.ATTEMPTS, RankBy.MISSED)) { r -> FilterChip(vm.peopleSort == r, { vm.peopleSort = r }, label = { Text("Sort: " + r.label.lowercase()) }) }
            }
            if (rows.isEmpty()) EmptyState("No people yet", "People appear as soon as calls are synced or imported. Allow contacts access to see saved names.")
            LazyColumn(Modifier.weight(1f)) {
                items(rows, key = { it.identity }) { r ->
                    Row(Modifier.fillMaxWidth().clickable { val pid = r.personId; if (pid != null) vm.openPerson(pid, wide) else vm.openIdentity(r.identity, wide) }
                        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.name); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(r.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (r.vip) { Spacer(Modifier.width(6.dp)); Pill("VIP", tones.warn) }
                            }
                            Text(Taxonomy.label(r.category) + (r.stat?.let { " · last ${Dates.relative(it.lastAt)}" } ?: " · no calls in ledger"), style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 1)
                            if (r.badges.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { r.badges.forEach { Pill(it, if (it == "inactive") tones.missed else tones.indigo) } }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(r.stat?.let { Fmt.duration(it.talkSec) } ?: "–", style = MaterialTheme.typography.labelLarge)
                            Text("${r.stat?.events ?: 0} events", style = MaterialTheme.typography.labelSmall, color = tones.muted)
                        }
                    }
                }
            }
        }
        if (wide) {
            VerticalDivider()
            Box(Modifier.weight(0.56f)) { val id = vm.selectedPersonId; if (id == null) EmptyState("Select a person", "Their unified history across all numbers appears here.") else PersonScreen(vm, id, onBack = null) }
        }
    }
}

private val profilePeriods = listOf(PeriodPreset.THIS_WEEK, PeriodPreset.THIS_MONTH, PeriodPreset.THIS_QUARTER, PeriodPreset.THIS_YEAR, PeriodPreset.LAST_90, PeriodPreset.ALL)

@Composable
fun PersonScreen(vm: AppViewModel, personId: Long, onBack: (() -> Unit)?) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val person by remember(personId) { vm.repo.db.people().observe(personId) }.collectAsStateWithLifecycle(null)
    val phones by remember(personId) { vm.repo.db.people().observePhonesOf(personId) }.collectAsStateWithLifecycle(emptyList<PersonPhoneEntity>())
    val notes by vm.repo.notes.collectAsStateWithLifecycle()
    val followUps by vm.repo.followUps.collectAsStateWithLifecycle()
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    val zone = vm.zone()
    val p = person ?: run { Column { ScreenHeader("Person", onBack = onBack); EmptyState("Not found", "This profile no longer exists.") }; return }
    val mine = remember(facts, personId) { facts.filter { it.personId == personId }.sortedByDescending { it.startedAt } }
    var preset by remember { mutableStateOf(PeriodPreset.THIS_QUARTER) }
    val period = remember(preset, pv) { vm.period(preset) }
    val work = remember(pv) { vm.prefs.workHours() }
    val d = remember(mine, period) { Analytics.dashboard(mine, period, work, zone) }
    var showAll by remember { mutableStateOf(false) }
    var catDialog by remember { mutableStateOf(false) }
    var noteDialog by remember { mutableStateOf(false) }
    var followDialog by remember { mutableStateOf(false) }
    var cadenceDialog by remember { mutableStateOf(false) }
    var tagDialog by remember { mutableStateOf(false) }
    var snapshots by remember { mutableStateOf(emptyList<ContactSnapshotEntity>()) }
    LaunchedEffect(personId, p.updatedAt) { snapshots = vm.repo.db.people().snapshots(personId) }
    val lastConnected = mine.firstOrNull { it.isConnected }

    val ids = mine.map { it.id }.toSet()
    val personRecs = links.filter { it.callId in ids && (it.status == "CONFIRMED" || it.status == "AUTO") }.mapNotNull { l -> recs.firstOrNull { it.id == l.recordingId }?.let { r -> r to l.callId } }.distinctBy { it.first.id }
    var tab by remember(personId) { mutableStateOf(0) }
    val callNotes = remember(notes) { notes.filter { it.callId != null }.groupBy { it.callId!! } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.launch { vm.repo.updatePerson(p.copy(vip = !p.vip)) } }) {
                Icon(if (p.vip) Icons.Outlined.Star else Icons.Outlined.StarOutline, if (p.vip) "Remove VIP" else "Mark VIP", tint = if (p.vip) tones.warn else LocalContentColor.current)
            }
            OverflowMenu(listOfNotNull(
                if (p.contactId != null) "Open contact" to { openContact(ctx, p.contactId, p.contactLookupKey) }
                else phones.firstOrNull()?.let { ph -> "Save to contacts" to { addToContacts(ctx, ph.identityKey) } },
                "Change category" to { catDialog = true },
                (p.cadenceDays?.let { "Check in every $it days" } ?: "Set check-in reminder") to { cadenceDialog = true },
                "Tags" to { tagDialog = true },
            ))
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.displayName, 84.dp); Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.displayName, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    listOfNotNull(p.title, p.company).joinToString(" • ").takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Spacer(Modifier.height(6.dp))
                    Pill(Taxonomy.label(p.category), tones.brand, Modifier.clickable { catDialog = true }, icon = categoryIcon(p.category))
                }
            }
            if (p.contactDeleted) InfoBanner("This contact was deleted or changed on your phone. History keeps the last known name.", tones.warn)
            if (p.isDemo) InfoBanner("Fictional demo profile.", tones.warn)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(20.dp)).padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProfileStat("${mine.size}", "Calls", Modifier.weight(1f)) { vm.drill(FactFilter(period = Period(0L, Long.MAX_VALUE, "All history"), personIds = setOf(personId))) }
                Box(Modifier.width(1.dp).height(36.dp).background(tones.stroke))
                ProfileStat(Fmt.duration(mine.sumOf { it.talkSec }), "Talk time", Modifier.weight(1f)) { tab = 3 }
                Box(Modifier.width(1.dp).height(36.dp).background(tones.stroke))
                ProfileStat("${personRecs.size}", "Recordings", Modifier.weight(1f)) { tab = 1 }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                phones.firstOrNull()?.let { ph -> SoftAction(Icons.Outlined.Call, "Call", Modifier.weight(1f), primary = true) { dial(ctx, ph.identityKey) } }
                SoftAction(Icons.Outlined.Description, "Note", Modifier.weight(1f)) { noteDialog = true }
                SoftAction(Icons.Outlined.EventAvailable, "Follow-up", Modifier.weight(1.15f)) { followDialog = true }
            }
            TabStrip(listOf("History", "Recordings", "Notes", "Insights"), tab) { tab = it }
            when (tab) {
                0 -> SectionCard(null) {
                    if (mine.isEmpty()) Text("No calls in your ledger yet.", color = tones.muted)
                    val shown = if (showAll) mine.take(500) else mine.take(30)
                    shown.forEachIndexed { i, f -> TimelineItem(f, zone, callNotes[f.id].orEmpty().map { it.text }, last = i == shown.lastIndex) { vm.open(Screen.CallDetail(f.id)) } }
                    if (mine.size > 30 && !showAll) TextButton(onClick = { showAll = true }) { Text("Show more") }
                    if (showAll && mine.size > 500) TextButton(onClick = { vm.drill(FactFilter(period = Period(0L, Long.MAX_VALUE, "All history"), personIds = setOf(personId))) }) { Text("Open all ${mine.size} in Calls") }
                }
                1 -> SectionCard(null) {
                    if (personRecs.isEmpty()) Text("No recordings linked to calls with ${p.displayName}.", color = tones.muted)
                    personRecs.forEach { (r, cid) ->
                        val c = mine.firstOrNull { it.id == cid }
                        Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.Recording(r.id)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(tones.brandSoft), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.GraphicEq, null, tint = tones.onBrandSoft) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c?.let { Dates.dayLabel(it.startedAt, zone) + " • " + Dates.time(it.startedAt, zone) } ?: r.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(r.audioDurationSec?.let { Fmt.duration(it) } ?: "length unknown", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            }
                            Icon(Icons.Outlined.PlayCircleOutline, "Play", tint = tones.brand)
                        }
                    }
                }
                2 -> {
                    val pf = followUps.filter { it.personId == personId && (it.status == "PENDING" || it.status == "SNOOZED") }
                    val pn = notes.filter { it.personId == personId }.sortedByDescending { it.createdAt }
                    SectionCard("Open follow-ups", action = { TextButton(onClick = { followDialog = true }) { Text("Add") } }) {
                        if (pf.isEmpty()) Text("None", color = tones.muted)
                        pf.forEach { f -> Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.FollowUps) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CheckBoxOutlineBlank, null, tint = tones.muted); Spacer(Modifier.width(8.dp))
                            Text(f.title + (f.dueAt?.let { " · due ${Dates.short(it, zone)}" } ?: ""), style = MaterialTheme.typography.bodyMedium) } }
                    }
                    SectionCard("Notes", action = { TextButton(onClick = { noteDialog = true }) { Text("Add") } }) {
                        if (pn.isEmpty()) Text("No notes yet.", color = tones.muted)
                        pn.forEach { n -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(tones.cardHigh).padding(12.dp)) {
                            Text(n.text, style = MaterialTheme.typography.bodyMedium)
                            Text(Dates.full(n.createdAt, zone) + if (n.callId != null) " · on a call" else "", style = MaterialTheme.typography.labelSmall, color = tones.muted) } }
                    }
                }
                else -> {
                    SectionCard("Activity") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(profilePeriods) { pp -> FilterChip(preset == pp, { preset = pp }, label = { Text(pp.label) }) } }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Kpi("Calls", "${d.events}", d.eventsChangePct?.let { "%+.0f%% vs prev".format(it) }, Modifier.weight(1f)) { vm.drill(FactFilter(period = period, personIds = setOf(personId))) }
                            Kpi("Talk time", Fmt.duration(d.talkSec), "avg ${Fmt.duration(d.avgConnectedSec)}", Modifier.weight(1f), tones.brand) { vm.drill(FactFilter(period = period, personIds = setOf(personId), connectedOnly = true)) }
                            Kpi("Missed", "${d.missed}", null, Modifier.weight(1f), tones.missed) { vm.drill(FactFilter(period = period, personIds = setOf(personId), outcomes = setOf(Outcome.MISSED))) }
                        }
                        Spacer(Modifier.height(8.dp))
                        val inc = d.incomingAttempts; val out = d.outgoingEvents
                        Text("Direction: $inc incoming · $out outgoing" + if (inc + out > 0) " (you initiated ${out * 100 / (inc + out)}%)" else "", style = MaterialTheme.typography.bodySmall)
                        d.longest?.let { l -> Text("Longest: ${Fmt.duration(l.durationSec)} on ${Dates.day(l.startedAt, zone)}", style = MaterialTheme.typography.bodySmall) }
                        Text("Lifetime within coverage: first ${mine.lastOrNull()?.let { Dates.day(it.startedAt, zone) } ?: "–"} · last connected ${lastConnected?.let { Dates.relative(it.startedAt) } ?: "never"}",
                            style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                    if (mine.isNotEmpty()) SectionCard("Cadence, last 12 months") {
                        val nowYm = YearMonth.now(zone)
                        val months = (11 downTo 0).map { nowYm.minusMonths(it.toLong()) }
                        StackedBars(months.map { ym -> mine.filter { YearMonth.from(Periods.zoned(it.startedAt, zone)) == ym }.let { l -> listOf(l.count { it.direction == Direction.INCOMING }.toFloat(), l.count { it.outcome == Outcome.OUTGOING }.toFloat()) } },
                            months.map { it.month.name.take(1) }, listOf(tones.brand, tones.sage), "Calls per month for the last 12 months", legend = listOf("Incoming", "Outgoing"))
                        val hours = IntArray(24).also { a -> mine.forEach { a[Periods.zoned(it.startedAt, zone).hour]++ } }
                        val usual = hours.indices.sortedByDescending { hours[it] }.take(3).filter { hours[it] > 0 }.sorted()
                        if (usual.isNotEmpty()) Text("Usually at ${usual.joinToString { "%02d:00".format(it) }}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                    val openChains = chains.filter { it.personId == personId && it.isOpen }
                    if (openChains.isNotEmpty()) SectionCard("Unanswered") {
                        openChains.forEach { c -> Text("${c.count} missed attempt${if (c.count > 1) "s" else ""} on ${Dates.short(c.last.startedAt, zone)} · ${c.status.label}", Modifier.clickable { vm.open(Screen.CallDetail(c.last.id)) }.padding(vertical = 4.dp)) }
                    }
                    SectionCard("Classification") {
                        KeyValue("Category", Taxonomy.label(p.category), runCatching { ClassSource.valueOf(p.categorySource).label }.getOrDefault(p.categorySource) +
                            (if (p.manualCategory == null) " · confidence ${(p.categoryConfidence * 100).toInt()}%" else ""))
                        p.categoryReasons.lines().filter { it.isNotBlank() }.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        TextButton(onClick = { catDialog = true }) { Text("Change category") }
                        p.tags?.takeIf { it.isNotBlank() }?.let { KeyValue("Tags", it) }
                        p.contactGroups?.let { KeyValue("Contact groups", it.replace("\n", ", "), "From your contacts") }
                        p.cadenceDays?.let { KeyValue("Check-in", "Every $it days", "Shown as inactive after that") }
                    }
                    SectionCard("Numbers") {
                        if (phones.isEmpty()) Text("No numbers linked", color = tones.muted)
                        phones.forEach { ph -> KeyValue(ph.label ?: "Number", vm.repo.normalizer().format(ph.identityKey), if (ph.origin == "CONTACT") "Linked from contacts" else "Linked by you") }
                    }
                    if (snapshots.size > 1) SectionCard("Contact history") {
                        snapshots.forEach { s -> Text("${Dates.short(s.takenAt, zone)}: ${s.displayName}${s.company?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (catDialog) CategoryPicker(p.manualCategory, { catDialog = false }) { c -> vm.launch { vm.repo.setCategory(listOf(personId), c) } }
    if (noteDialog) TextInputDialog("Note about ${p.displayName}", multiline = true, onDismiss = { noteDialog = false }) { t -> vm.launch { vm.repo.addNote(null, personId, t) } }
    if (followDialog) FollowUpDialog(vm, null, personId, lastConnected?.id, null, "Follow up with ${p.displayName}") { followDialog = false }
    if (cadenceDialog) TextInputDialog("Check in every N days", p.cadenceDays?.toString() ?: "", "Days (leave 0 to turn off)", onDismiss = { cadenceDialog = false }) { t ->
        vm.launch { vm.repo.updatePerson(p.copy(cadenceDays = t.toIntOrNull()?.takeIf { it > 0 })) }
    }
    if (tagDialog) TextInputDialog("Tags (comma separated)", p.tags ?: "", "e.g. warehouse project, 2027 renewal", onDismiss = { tagDialog = false }) { t -> vm.launch { vm.repo.updatePerson(p.copy(tags = t)) } }
}

@Composable
fun OrganisationsScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val orgs by vm.repo.organisations.collectAsStateWithLifecycle()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val rows = remember(orgs, people, facts) {
        orgs.map { o ->
            val members = people.filter { it.organisationId == o.id }
            val calls = facts.filter { it.organisationId == o.id }
            Triple(o, members.size, calls)
        }.filter { it.second > 0 }.sortedByDescending { t -> t.third.maxOfOrNull { it.startedAt } ?: 0L }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Organisations", subtitle = "Call insights grouped by organisation", onBack = { vm.back() })
        if (rows.isEmpty()) EmptyState("No organisations yet", "Organisations come from the Company field of your saved contacts.")
        var q by remember { mutableStateOf("") }
        OutlinedTextField(q, { q = it }, placeholder = { Text("Search organisations") }, singleLine = true, shape = RoundedCornerShape(18.dp),
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = tones.card, focusedContainerColor = tones.card, unfocusedBorderColor = tones.stroke),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows.filter { q.isBlank() || it.first.name.contains(q.trim(), ignoreCase = true) }, key = { it.first.id }) { (o, n, calls) ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(20.dp))
                    .clickable { vm.open(Screen.Organisation(o.id)) }.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tones.brandSoft), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Business, null, tint = tones.onBrandSoft) }
                        Spacer(Modifier.width(12.dp))
                        Text(o.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.ChevronRight, null, tint = tones.muted)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OrgStat(Icons.Outlined.Group, "$n", "People", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(30.dp).background(tones.stroke))
                        OrgStat(Icons.Outlined.Call, "${calls.size}", "Calls", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(30.dp).background(tones.stroke))
                        OrgStat(Icons.Outlined.Schedule, Fmt.duration(calls.sumOf { it.talkSec }), "Conversation time", Modifier.weight(1.4f))
                    }
                    calls.maxOfOrNull { it.startedAt }?.let { Text("Last call ${Dates.relative(it)}", style = MaterialTheme.typography.labelSmall, color = tones.muted, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
}

@Composable
private fun OrgStat(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String, modifier: Modifier) {
    val tones = LocalTones.current
    Row(modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tones.brand, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp))
        Column { Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1); Text(label, style = MaterialTheme.typography.labelSmall, color = tones.muted, maxLines = 1) }
    }
}

@Composable
fun OrganisationScreen(vm: AppViewModel, orgId: Long) {
    val tones = LocalTones.current
    val orgs by vm.repo.organisations.collectAsStateWithLifecycle()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val followUps by vm.repo.followUps.collectAsStateWithLifecycle()
    val zone = vm.zone()
    val o = orgs.firstOrNull { it.id == orgId } ?: run { EmptyState("Not found", ""); return }
    val members = people.filter { it.organisationId == orgId }
    val calls = facts.filter { it.organisationId == orgId }.sortedByDescending { it.startedAt }
    val memberIds = members.map { it.id }.toSet()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(o.name, subtitle = "${members.size} people · ${calls.size} calls · ${Fmt.duration(calls.sumOf { it.talkSec })}", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoBanner("Association uses each contact's current company. Earlier companies are kept in each person's contact history, but past calls are not re-attributed.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kpi("Calls", "${calls.size}", "unique events", Modifier.weight(1f)) { vm.drill(FactFilter(organisationIds = setOf(orgId))) }
                Kpi("Open follow-ups", "${followUps.count { it.personId in memberIds && it.status == "PENDING" }}", null, Modifier.weight(1f)) { vm.open(Screen.FollowUps) }
                Kpi("Recorded", "${calls.count { it.hasRecording }}", "calls", Modifier.weight(1f)) { vm.drill(FactFilter(organisationIds = setOf(orgId), hasRecording = true)) }
            }
            SectionCard("Activity trend") {
                val nowYm = YearMonth.now(zone); val months = (11 downTo 0).map { nowYm.minusMonths(it.toLong()) }
                BarChart(months.map { ym -> calls.count { YearMonth.from(Periods.zoned(it.startedAt, zone)) == ym }.toFloat() }, months.map { it.month.name.take(1) }, tones.teal, "Calls per month with ${o.name}")
            }
            SectionCard("People") {
                members.forEach { m ->
                    val mc = calls.filter { it.personId == m.id }
                    Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.Person(m.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(m.displayName, 32.dp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(m.displayName, maxLines = 1); Text(m.title ?: Taxonomy.label(m.category), style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        Text("${mc.size}", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            SectionCard("Recent calls") { calls.take(20).forEach { f -> CallRow(f, zone, showDate = true) { vm.open(Screen.CallDetail(f.id)) } } }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = LocalTones.current.muted)
    }
}

/** One call on a person's timeline: dot and rail, day and time, outcome and duration, and any notes on that call. */
@Composable
fun TimelineItem(f: CallFact, zone: java.time.ZoneId, notes: List<String>, last: Boolean, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)) {
        Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.size(11.dp).clip(CircleShape).border(2.dp, tones.brand, CircleShape))
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(tones.stroke))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
            Text(Dates.dayLabel(f.startedAt, zone) + " • " + Dates.time(f.startedAt, zone), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                OutcomeIcon(f.outcome); Spacer(Modifier.width(6.dp))
                Text(when (f.outcome) { Outcome.INCOMING -> "Incoming call"; Outcome.OUTGOING -> "Outgoing call"; else -> f.outcome.label } +
                    (if (f.isConnected) " • " + Fmt.duration(f.durationSec) else ""), style = MaterialTheme.typography.bodyMedium)
                if (f.hasRecording) { Spacer(Modifier.width(6.dp)); Icon(Icons.Outlined.Mic, "Recorded", tint = tones.brand, modifier = Modifier.size(16.dp)) }
            }
            notes.forEach { n ->
                Text(n, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tones.cardHigh).padding(12.dp))
            }
        }
    }
}
