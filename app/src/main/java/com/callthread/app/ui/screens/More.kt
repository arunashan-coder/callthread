package com.callthread.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.BuildConfig
import com.callthread.app.data.DatabaseKey
import com.callthread.app.sync.CallLogProbe
import com.callthread.app.sync.CallLogReader
import com.callthread.app.sync.granted
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun MoreScreen(vm: AppViewModel) {
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val review by vm.repo.review.collectAsStateWithLifecycle()
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val open = Callbacks.open(chains, System.currentTimeMillis(), vm.prefs.callbackRules()).size
    val entries = listOf(
        Triple("Follow-ups", "$open callbacks awaiting · tasks and reminders", Screen.FollowUps),
        Triple("Recordings", "${recs.size} imported · import, match and play", Screen.Recordings),
        Triple("Organisations", "Companies and institutions from your contacts", Screen.Organisations),
        Triple("Analytics", "Weekly to financial-year insights and CSV export", Screen.Reports),
        Triple("Smart Review", "Classify, match and resolve uncertainties" + if (review.isNotEmpty()) " · ${review.size} open" else "", Screen.Review),
        Triple("Data sources and import", "Call log, contacts, files, demo data, coverage", Screen.DataSources),
        Triple("Settings", "Work hours, rules, notifications, lock", Screen.Settings),
        Triple("Backup and restore", "Encrypted backup to a place you choose", Screen.Backup),
        Triple("Diagnostics", "What this phone allows, feature matrix", Screen.Diagnostics),
        Triple("Privacy", "What CallThread does and never does", Screen.Privacy),
    )
    LazyColumn {
        item { BrandBar(); ScreenHeader("More") }
        items(entries) { (t, s, screen) ->
            val tones = LocalTones.current
            val icon = when (screen) {
                Screen.FollowUps -> Icons.Outlined.EventNote; Screen.Recordings -> Icons.Outlined.Mic; Screen.Organisations -> Icons.Outlined.Business
                Screen.Reports -> Icons.Outlined.Insights; Screen.Review -> Icons.Outlined.FactCheck; Screen.DataSources -> Icons.Outlined.Storage
                Screen.Settings -> Icons.Outlined.Settings; Screen.Backup -> Icons.Outlined.Backup; Screen.Diagnostics -> Icons.Outlined.Troubleshoot
                else -> Icons.Outlined.PrivacyTip
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp))
                .clickable { vm.open(screen) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(tones.brandSoft), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tones.onBrandSoft) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) { Text(t, style = MaterialTheme.typography.titleMedium); Text(s, style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                Icon(Icons.Outlined.ChevronRight, null, tint = tones.muted)
            }
        }
        item { Text("CallThread ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = LocalTones.current.muted, modifier = Modifier.padding(16.dp)) }
    }
}

@Composable
fun DataSourcesScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val state by vm.repo.syncState.collectAsStateWithLifecycle()
    val batches by vm.repo.batches.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var callLogOk by remember { mutableStateOf(ctx.granted(Manifest.permission.READ_CALL_LOG)) }
    var contactsOk by remember { mutableStateOf(ctx.granted(Manifest.permission.READ_CONTACTS)) }
    var missing by remember { mutableStateOf(0) }
    var confirmPurge by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(pv, facts.size) { missing = withContext(Dispatchers.IO) { vm.repo.db.calls().countMissingFromSource() } }
    val clLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> callLogOk = ok; if (ok) { vm.prefs.callLogEnabled = true; vm.syncNow("enabled") } }
    val ctLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> contactsOk = ok; if (ok) { vm.prefs.contactsEnabled = true; vm.syncNow("contacts enabled") } }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importHistory(uri) }
    fun appSettings() = ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Data sources", subtitle = "Where every number in CallThread comes from", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.prefs.demoMode) InfoBanner("Demo mode is on: only fictional data is shown.", tones.warn, "Exit demo") { vm.prefs.demoMode = false }
            SectionCard("Android call log") {
                KeyValue("Access", if (callLogOk) "Granted (read-only)" else "Not granted")
                KeyValue("Reading", if (vm.prefs.callLogEnabled && callLogOk) "On" else "Off")
                KeyValue("Last sync", state["lastSyncAt"]?.toLongOrNull()?.let { Dates.full(it, zone) } ?: "never", state["lastError"]?.takeIf { it.isNotBlank() })
                KeyValue("Rows Android keeps now", state["providerRows"] ?: "–", "Android and vivo may trim old history; CallThread keeps its own archive")
                KeyValue("Import from", if (vm.prefs.importFrom == 0L) "Everything available" else Dates.day(vm.prefs.importFrom, zone))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!callLogOk) Button(onClick = { clLauncher.launch(Manifest.permission.READ_CALL_LOG) }) { Text("Allow access") }
                    else if (!vm.prefs.callLogEnabled) Button(onClick = { vm.prefs.callLogEnabled = true; vm.syncNow("enabled") }) { Text("Turn on") }
                    else { Button(onClick = { vm.syncNow() }) { Text("Sync now") }; OutlinedButton(onClick = { vm.prefs.callLogEnabled = false }) { Text("Stop reading") } }
                    TextButton(onClick = { appSettings() }) { Text("App permissions") }
                }
                if (missing > 0) {
                    Text("$missing archived calls are no longer in the system call log. They are kept here unless you remove them.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    TextButton(onClick = { confirmPurge = true }) { Text("Remove those archived calls") }
                }
                Text("If Android refuses access without a dialog, open App permissions, tap ⋮ › \"Allow restricted settings\", then allow Call logs. This happens for apps installed outside Play.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            }
            SectionCard("Contacts") {
                KeyValue("Access", if (contactsOk) "Granted (read-only)" else "Not granted", "Names, company, title and groups. Notes are not read.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!contactsOk) Button(onClick = { ctLauncher.launch(Manifest.permission.READ_CONTACTS) }) { Text("Allow access") }
                    else if (!vm.prefs.contactsEnabled) Button(onClick = { vm.prefs.contactsEnabled = true; vm.syncNow("contacts enabled") }) { Text("Turn on") }
                    else OutlinedButton(onClick = { vm.prefs.contactsEnabled = false }) { Text("Stop using contacts") }
                }
                Text("If you revoke access, CallThread stops reading immediately and keeps names it already resolved. Wipe the ledger in Settings to remove them.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            }
            SectionCard("Files and manual entries") {
                Text("Import a call-history export (CSV or JSON with number, date, type and duration columns). Use this for calls from other phones or apps. Each imported call is labelled with its source.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { fileLauncher.launch(arrayOf("text/*", "application/json", "text/csv", "text/comma-separated-values")) }) { Text("Import file") }
                    OutlinedButton(onClick = { manual = true }) { Text("Add a call") }
                }
                Text("WhatsApp, Teams, Signal and other internet calls usually do not appear in Android's call log, and CallThread does not read other apps' data or notifications. Add them by file or by hand.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            }
            SectionCard("Demo data") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show fictional demo data only", Modifier.weight(1f))
                    Switch(vm.prefs.demoMode, { on -> vm.prefs.demoMode = on; if (on) vm.launch { if (vm.repo.db.calls().oldest(true) == null) vm.repo.loadDemo() } })
                }
                TextButton(onClick = { vm.launch { vm.repo.clearDemo(); vm.say("Demo data deleted") } }) { Text("Delete demo data") }
            }
            if (batches.isNotEmpty()) SectionCard("Import history") {
                batches.take(15).forEach { b -> Text("${Dates.short(b.startedAt, zone)} ${Dates.time(b.startedAt, zone)} · ${b.label}: ${b.added} added, ${b.duplicates} duplicates" +
                    (if (b.flagged > 0) ", ${b.flagged} flagged" else "") + (if (b.problems > 0) ", ${b.problems} unreadable rows" else "") + (b.note?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmPurge) ConfirmDialog("Remove archived calls?", "Deletes $missing calls from CallThread that Android no longer has. This cannot be undone (unless you have a backup). The system call log is not affected.", "Remove", danger = true, onDismiss = { confirmPurge = false }) {
        vm.launch { val n = vm.repo.purgeMissingFromSource(); vm.say("Removed $n archived calls") }
    }
    if (manual) ManualCallDialog(vm) { manual = false }
}

@Composable
fun ManualCallDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    var number by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf(Outcome.OUTGOING) }
    var note by remember { mutableStateOf("") }
    var daysAgo by remember { mutableStateOf(0) }
    var hour by remember { mutableStateOf(java.time.LocalTime.now().hour) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add a call by hand") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(number, { number = it }, label = { Text("Number") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(Outcome.OUTGOING, Outcome.INCOMING, Outcome.MISSED).forEach { o -> FilterChip(outcome == o, { outcome = o }, label = { Text(o.label) }) } }
            OutlinedTextField(minutes, { minutes = it.filter { c -> c.isDigit() } }, label = { Text("Duration (minutes)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (daysAgo == 0) "Today" else "$daysAgo days ago", Modifier.weight(1f))
                TextButton(onClick = { daysAgo++ }) { Text("−1 day") }; TextButton(onClick = { if (daysAgo > 0) daysAgo-- }) { Text("+1 day") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("At %02d:00".format(hour), Modifier.weight(1f))
                TextButton(onClick = { hour = (hour + 23) % 24 }) { Text("−") }; TextButton(onClick = { hour = (hour + 1) % 24 }) { Text("+") }
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note, e.g. \"WhatsApp call\"") })
        }
    }, confirmButton = {
        TextButton(enabled = number.count { it.isDigit() } >= 3, onClick = {
            val zone = vm.zone()
            val t = LocalDate.now(zone).minusDays(daysAgo.toLong()).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
            val dur = if (outcome == Outcome.MISSED) 0L else (minutes.toLongOrNull() ?: 0L) * 60
            vm.launch { val ok = vm.repo.addManualCall(number, t, dur, outcome, note.ifBlank { null }); vm.say(if (ok) "Call added (source: added by you)" else "An identical call already exists") }
            onDismiss()
        }) { Text("Add") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    val prefs = vm.prefs
    var accounts by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) { accounts = withContext(Dispatchers.IO) { vm.repo.db.calls().phoneAccounts() } }
    var confirm by remember { mutableStateOf<String?>(null) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
    key(pv) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenHeader("Settings", onBack = { vm.back() })
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionCard("You") {
                    SettingText("Your first name (for the greeting)", prefs.userName) { prefs.userName = it }
                }
                SectionCard("Reporting") {
                    Stepper("Work starts", hm(prefs.workStartMin), { prefs.workStartMin = (prefs.workStartMin - 30).coerceAtLeast(0) }, { prefs.workStartMin = (prefs.workStartMin + 30).coerceAtMost(prefs.workEndMin - 30) })
                    Stepper("Work ends", hm(prefs.workEndMin), { prefs.workEndMin = (prefs.workEndMin - 30).coerceAtLeast(prefs.workStartMin + 30) }, { prefs.workEndMin = (prefs.workEndMin + 30).coerceAtMost(24 * 60 - 1) })
                    Text("Working days", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(DayOfWeek.values().toList()) { d ->
                            val bit = 1 shl (d.value - 1)
                            FilterChip(prefs.workdaysMask and bit != 0, { prefs.workdaysMask = prefs.workdaysMask xor bit }, label = { Text(d.name.take(3).lowercase().replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Week starts on", Modifier.weight(1f))
                        listOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY).forEach { d -> FilterChip(prefs.weekStart == d, { prefs.weekStart = d }, label = { Text(d.name.take(3).lowercase().replaceFirstChar { it.uppercase() }) }) }
                    }
                    SettingText("Holidays (YYYY-MM-DD, comma separated)", prefs.holidays) { prefs.holidays = it }
                    SettingText("Reporting time zone", prefs.zoneId) { v -> if (runCatching { ZoneId.of(v) }.isSuccess) prefs.zoneId = v else vm.say("Unknown time zone, e.g. Asia/Kolkata") }
                }
                SectionCard("Classification") {
                    SettingText("Your organisation(s), comma separated", prefs.myOrganisations) { prefs.myOrganisations = it; vm.launch { vm.repo.reclassifyAll() } }
                    SettingText("Default STD code for local landlines (e.g. 22)", prefs.defaultAreaCode) { prefs.defaultAreaCode = it.filter { c -> c.isDigit() }.take(4) }
                    TextButton(onClick = { vm.open(Screen.Rules) }) { Text("Classification rules") }
                }
                SectionCard("Follow-ups and alerts") {
                    Text("A missed call counts as called back if a connected call with the same person follows within:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(6, 12, 24, 48, 72).forEach { h -> FilterChip(prefs.callbackWindowHours == h, { prefs.callbackWindowHours = h }, label = { Text("${h}h") }) } }
                    Text("Flag VIPs as inactive after (unless a person has their own check-in):", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(14, 30, 45, 60, 90).forEach { d -> FilterChip(prefs.inactiveDays == d, { prefs.inactiveDays = d }, label = { Text("${d}d") }) } }
                    SwitchRow("Follow-up reminders", prefs.notifyFollowUps) { on -> prefs.notifyFollowUps = on; if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    SwitchRow("Weekly digest notification", prefs.notifyDigest) { on -> prefs.notifyDigest = on; if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    Stepper("Quiet hours from", hm(prefs.quietStartMin), { prefs.quietStartMin = (prefs.quietStartMin + 23 * 60) % (24 * 60) }, { prefs.quietStartMin = (prefs.quietStartMin + 60) % (24 * 60) })
                    Stepper("Quiet hours until", hm(prefs.quietEndMin), { prefs.quietEndMin = (prefs.quietEndMin + 23 * 60) % (24 * 60) }, { prefs.quietEndMin = (prefs.quietEndMin + 60) % (24 * 60) })
                    Text("Notifications show no names on the lock screen.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
                SectionCard("Recordings") {
                    Text("Match a recording to a call when its time is within:", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(60, 120, 300, 600).forEach { s -> FilterChip(prefs.matchToleranceSec == s, { prefs.matchToleranceSec = s }, label = { Text(if (s < 120) "${s}s" else "${s / 60} min") }) } }
                    SwitchRow("Keep a private copy of picked files", prefs.keepRecordingCopies) { prefs.keepRecordingCopies = it }
                    Text("Copies survive if the original is moved or deleted, and use storage. Shared files are always copied because their access is temporary.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
                if (accounts.isNotEmpty()) SectionCard("SIM / phone accounts") {
                    Text("Android gives an account id, not a carrier name. Name them yourself if you like.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    val map = prefs.simLabelMap()
                    accounts.forEach { a ->
                        SettingText("Account …${a.takeLast(4)}", map[a] ?: "") { v ->
                            prefs.simLabels = (map + (a to v)).filterValues { it.isNotBlank() }.entries.joinToString("\n") { "${it.key}=${it.value}" }
                        }
                    }
                }
                SectionCard("Security and display") {
                    SwitchRow("App lock (fingerprint, face or phone PIN)", prefs.lockEnabled) { prefs.lockEnabled = it }
                    Text("Lock again after leaving the app for", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0 to "At once", 30 to "30 s", 60 to "1 min", 300 to "5 min").forEach { (s, l) -> FilterChip(prefs.lockTimeoutSec == s, { prefs.lockTimeoutSec = s }, label = { Text(l) }) } }
                    SwitchRow("Hide content in recent apps and block screenshots", prefs.secureScreen) { prefs.secureScreen = it }
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (k, l) -> FilterChip(prefs.theme == k, { prefs.theme = k }, label = { Text(l) }) } }
                }
                SectionCard("Conversation intelligence") {
                    Text("Transcription, summaries and action extraction are planned for a later phase. They will be off by default, on-device first, and any cloud option will ask per recording and show the provider, cost and retention.", style = MaterialTheme.typography.bodySmall)
                    SwitchRow("Feature flag (no effect in this version)", prefs.transcriptionFlag, enabled = false) { }
                }
                SectionCard("Your data") {
                    OutlinedButton(onClick = { confirm = "ledger" }, modifier = Modifier.fillMaxWidth()) { Text("Wipe ledger, people and notes") }
                    OutlinedButton(onClick = { confirm = "recordings" }, modifier = Modifier.fillMaxWidth()) { Text("Wipe recordings and transcripts") }
                    OutlinedButton(onClick = { confirm = "all" }, modifier = Modifier.fillMaxWidth()) { Text("Wipe everything and reset", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Revoke permissions in Android settings") }
                    Text("These remove CallThread's own copies only. Your system call log, contacts and original recording files are never changed.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    when (confirm) {
        "ledger" -> ConfirmDialog("Wipe the ledger?", "Deletes CallThread's call archive, people, organisations, notes, follow-ups and import history. Rules and settings stay. Calls still in Android's log will be imported again on the next sync.", "Wipe", true, { confirm = null }) { vm.launch { vm.repo.wipeLedger(); vm.say("Ledger wiped") } }
        "recordings" -> ConfirmDialog("Wipe recordings?", "Removes all recordings, private copies, bookmarks and transcripts from CallThread and releases folder access. Original files are not deleted.", "Wipe", true, { confirm = null }) { vm.launch { vm.repo.wipeRecordingsAndTranscripts(); vm.say("Recordings wiped") } }
        "all" -> ConfirmDialog("Wipe everything?", "Deletes all CallThread data and settings on this phone. Make an encrypted backup first if you may want it back.", "Wipe everything", true, { confirm = null }) { vm.launch { vm.repo.wipeEverything(); vm.say("Everything wiped") } }
    }
}

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); TextButton(onClick = minus) { Text("−") }; Text(value, style = MaterialTheme.typography.titleSmall); TextButton(onClick = plus) { Text("+") }
    }
}

@Composable
fun SwitchRow(label: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Switch(value, onChange, enabled = enabled) }
}

@Composable
private fun SettingText(label: String, value: String, onSave: (String) -> Unit) {
    var t by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(t, { t = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.weight(1f))
        if (t != value) TextButton(onClick = { onSave(t.trim()) }) { Text("Save") }
    }
}

enum class Support(val label: String) { CONFIRMED("Confirmed on this phone"), CONDITIONAL("Conditional"), UNSUPPORTED("Not supported"), NOT_BUILT("Not in this version") }
data class FeatureRow(val feature: String, val status: Support, val detail: String)

@Composable
fun DiagnosticsScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    var probe by remember { mutableStateOf<CallLogProbe?>(null) }
    var accounts by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { probe = withContext(Dispatchers.IO) { CallLogReader(ctx).probe() }; accounts = withContext(Dispatchers.IO) { vm.repo.db.calls().phoneAccounts().size } }
    val p = probe
    val dialer = runCatching { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
    val battery = runCatching { ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) }.getOrNull()
    val callLogGranted = ctx.granted(Manifest.permission.READ_CALL_LOG)
    val types = facts.filter { it.source == Source.CALL_LOG }.map { it.outcome }.toSet()
    val cols = p?.columns.orEmpty()
    val matrix = listOf(
        FeatureRow("Read call history (companion mode, keeps your phone app)", if (callLogGranted && (p?.rows ?: 0) > 0) Support.CONFIRMED else Support.CONDITIONAL,
            if (callLogGranted) "${p?.rows ?: 0} rows readable" else "Needs Call logs permission; sideloaded apps may first need \"Allow restricted settings\""),
        FeatureRow("Call types seen", if (types.isNotEmpty()) Support.CONFIRMED else Support.CONDITIONAL, types.joinToString { it.label }.ifEmpty { "None yet" }),
        FeatureRow("Rejected / blocked distinguished", if (types.contains(Outcome.REJECTED) || types.contains(Outcome.BLOCKED)) Support.CONFIRMED else Support.CONDITIONAL,
            "Reported only if this phone's dialer writes those types"),
        FeatureRow("SIM / phone account", if (cols.contains("subscription_id") && accounts > 0) Support.CONFIRMED else Support.CONDITIONAL, "$accounts account id(s); carrier names are not inferred"),
        FeatureRow("Missed-call reason", if (cols.contains("missed_reason")) Support.CONDITIONAL else Support.UNSUPPORTED, "Raw code only; meaning varies"),
        FeatureRow("Video call flag", if (cols.contains("features")) Support.CONFIRMED else Support.UNSUPPORTED, "From the features column"),
        FeatureRow("Contact names, company, groups", if (ctx.granted(Manifest.permission.READ_CONTACTS)) Support.CONFIRMED else Support.CONDITIONAL, "Contacts permission"),
        FeatureRow("Import recordings by share or file picker", Support.CONFIRMED, "Standard Android Storage Access Framework"),
        FeatureRow("Read the phone app's recording folder", if (recs.any { it.importSource == "FOLDER" }) Support.CONFIRMED else Support.CONDITIONAL,
            "Works only if the folder is visible in the system picker; private app storage is never accessed"),
        FeatureRow("Record calls directly", Support.UNSUPPORTED, "No public Android API lets a third-party app capture both sides of a call"),
        FeatureRow("Default phone app mode", Support.NOT_BUILT, "Deferred until telephony safety is proven; would also risk losing vivo's native recording"),
        FeatureRow("WhatsApp / Teams / Signal calls", Support.UNSUPPORTED, "Not in the call log; add by file or by hand"),
        FeatureRow("Background sync", if (battery == true) Support.CONFIRMED else Support.CONDITIONAL, if (battery == true) "Battery optimisation off" else "Battery optimisation may delay background sync; the app always syncs when opened"),
        FeatureRow("Transcription and summaries", Support.NOT_BUILT, "Phase 3, opt-in"),
    )
    val report = buildString {
        appendLine("CallThread ${BuildConfig.VERSION_NAME} diagnostics (no personal data)")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · build ${Build.DISPLAY}")
        appendLine("Default dialer: ${dialer ?: "unknown"}")
        appendLine("Call log: permission=$callLogGranted rows=${p?.rows} oldest=${p?.oldest?.let { Dates.day(it, vm.zone()) }} error=${p?.error}")
        appendLine("Columns: ${cols.joinToString()}")
        appendLine("Battery optimisation ignored: $battery · DB key: ${DatabaseKey.securityLevel()}")
        matrix.forEach { appendLine("- ${it.feature}: ${it.status.label} (${it.detail})") }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Diagnostics", subtitle = "What this phone actually allows. Nothing here is guessed.", onBack = { vm.back() }, actions = {
            TextButton(onClick = { shareText(ctx, "Diagnostics", report) }) { Text("Share") }
        })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard("Device") {
                KeyValue("Phone", "${Build.MANUFACTURER} ${Build.MODEL}")
                KeyValue("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", Build.DISPLAY)
                KeyValue("Default phone app", dialer ?: "unknown", "CallThread runs alongside it")
                KeyValue("Database key", DatabaseKey.securityLevel())
                KeyValue("Battery optimisation", when (battery) { true -> "Off for CallThread"; false -> "On (background sync may be delayed)"; null -> "unknown" })
                if (battery == false) TextButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }) { Text("Battery settings") }
            }
            SectionCard("Call log provider") {
                if (p == null) Text("Checking…") else {
                    KeyValue("Permission", if (p.permission) "Granted" else "Not granted")
                    KeyValue("Rows", "${p.rows}", p.error)
                    KeyValue("Oldest / newest", "${p.oldest?.let { Dates.day(it, vm.zone()) } ?: "–"} / ${p.newest?.let { Dates.day(it, vm.zone()) } ?: "–"}")
                    KeyValue("Columns exposed", "${cols.size}", cols.joinToString())
                }
            }
            SectionCard("Feature matrix") {
                matrix.forEach { r ->
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.feature, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Pill(r.status.label, when (r.status) { Support.CONFIRMED -> tones.ok; Support.CONDITIONAL -> tones.warn; Support.UNSUPPORTED -> tones.missed; Support.NOT_BUILT -> tones.muted })
                        }
                        Text(r.detail, style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                }
            }
        }
    }
}

@Composable
fun PrivacyScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Privacy", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "What it reads" to "Android's call log (read-only) and, if you allow, your contacts' names, company, job title, phone labels and groups. Contact notes are not read. Recordings only when you share, pick or choose a folder.",
                "Where it keeps data" to "Only on this phone, in a database encrypted with a key held by Android Keystore. Recordings stay where they are unless you choose private copies. Android cloud backup and device transfer are switched off for CallThread.",
                "What it never does" to "No internet permission at all: no ads, analytics, trackers, caller-ID lookups or uploads. It never edits or deletes your system call log or contacts, never places calls or sends messages, never records calls, and never reads other apps' data or notifications.",
                "Other people's privacy" to "Your calls involve other people. Recordings and notes about them are sensitive. Exports mask numbers and leave out notes and recordings unless you choose otherwise. Record calls only where the law and their consent allow.",
                "How figures are worded" to "Counts and durations describe communication activity, not how important, loyal or close anyone is. CallThread does not infer religion, politics, caste, health, sexuality or character.",
                "Your controls" to "App lock, hidden content in recents, encrypted backups you create, and separate wipe options for the ledger and for recordings. Revoking a permission stops reading at once; what was already imported stays until you wipe it.",
                "Future AI features" to "Any transcription or AI feature will be optional and on-device first. A cloud option would ask each time and say exactly what is sent, to whom, at what cost and for how long.",
            ).forEach { (t, b) -> SectionCard(t) { Text(b, style = MaterialTheme.typography.bodyMedium) } }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun BackupScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var restorePass by remember { mutableStateOf("") }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val problem = BackupCodec.passphraseProblem(pass.toCharArray())
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) { val pw = pass.toCharArray(); vm.launch { val n = vm.repo.backup(uri, pw); pw.fill(' '); vm.say("Encrypted backup saved and verified ($n records)") }; pass = ""; pass2 = "" }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreUri = uri }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Backup and restore", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard("Create an encrypted backup") {
                Text("Includes your call archive, people, categories, rules, notes, follow-ups and recording links (not the audio files). Encrypted with AES-256-GCM using a key derived from your passphrase. Without the passphrase nobody, including you, can open it.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(pass, { pass = it }, label = { Text("Passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pass2, { pass2 = it }, label = { Text("Repeat passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                if (pass.isNotEmpty() && problem != null) Text(problem, color = tones.warn, style = MaterialTheme.typography.bodySmall)
                if (pass2.isNotEmpty() && pass != pass2) Text("Passphrases differ", color = tones.warn, style = MaterialTheme.typography.bodySmall)
                Button(enabled = problem == null && pass == pass2, onClick = { create.launch("callthread-${LocalDate.now()}.ctbackup") }) { Text("Choose where to save") }
            }
            SectionCard("Restore") {
                Text("Replaces CallThread's data on this phone with the backup, in one step. Works on another phone with the same passphrase. Recordings whose files are not on this phone are marked missing.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }) { Text(if (restoreUri == null) "Choose backup file" else "File chosen") }
                if (restoreUri != null) {
                    OutlinedTextField(restorePass, { restorePass = it }, label = { Text("Backup passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = restorePass.isNotEmpty(), onClick = {
                        val u = restoreUri!!; val pw = restorePass.toCharArray()
                        vm.launch {
                            try { val n = vm.repo.restore(u, pw); vm.say("Restored $n records") }
                            catch (e: BackupCodec.WrongPassphraseOrCorrupt) { vm.say("Wrong passphrase or damaged file. Nothing was changed.") }
                            finally { pw.fill(' ') }
                        }
                        restorePass = ""; restoreUri = null
                    }) { Text("Replace my data with this backup") }
                }
            }
            Text("Recovery: keep the backup file and its passphrase in two different safe places. The passphrase cannot be recovered or reset.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
        }
    }
}

@Composable
fun ReportsScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val pv by vm.prefs.version.collectAsStateWithLifecycle()
    var preset by remember { mutableStateOf(PeriodPreset.LAST_WEEK) }
    val zone = vm.zone()
    val work = remember(pv) { vm.prefs.workHours() }
    val period = remember(preset, pv) { vm.period(preset) }
    val d by produceState<Dashboard?>(null, facts, period, work) { value = withContext(Dispatchers.Default) { Analytics.dashboard(facts, period, work, zone) } }
    val rows = remember(facts, period) { FactFilter(period = period).apply(facts, work, zone) }
    var export by remember { mutableStateOf(false) }
    val presets = listOf(PeriodPreset.LAST_WEEK, PeriodPreset.THIS_WEEK, PeriodPreset.LAST_MONTH, PeriodPreset.THIS_MONTH, PeriodPreset.LAST_QUARTER, PeriodPreset.THIS_QUARTER, PeriodPreset.THIS_FY, PeriodPreset.LAST_FY, PeriodPreset.THIS_YEAR)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader("Analytics", subtitle = "Your call insights at a glance", onBack = { vm.back() }, actions = {
            PeriodDropdown(preset, period.label, presets) { preset = it }
            OverflowMenu(listOf("Export calls (CSV)…" to { export = true }))
        })
        val x = d
        if (x == null) Text("Calculating…", Modifier.padding(16.dp)) else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(tones.brand).clickable { vm.drill(FactFilter(period = period)) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Call, null, tint = Color.White) }
                    Spacer(Modifier.width(12.dp))
                    Column { Text("${x.events}", style = MaterialTheme.typography.headlineMedium, color = Color.White); Text("Calls", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f)) }
                }
                Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(tones.brandSoft).clickable { vm.drill(FactFilter(period = period, connectedOnly = true)) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Schedule, null, tint = tones.onBrandSoft) }
                    Spacer(Modifier.width(12.dp))
                    Column { Text(Fmt.duration(x.talkSec), style = MaterialTheme.typography.headlineSmall, color = tones.onBrandSoft, maxLines = 1); Text("Talk time", style = MaterialTheme.typography.bodyMedium, color = tones.onBrandSoft) }
                }
            }
            SectionCard("Calls over time") {
                val days = (period.lengthMs / 86_400_000L).coerceAtLeast(1)
                val bucketDays = when { days <= 14 -> 1L; days <= 120 -> 7L; else -> 30L }
                val buckets = generateSequence(period.start) { it + bucketDays * 86_400_000L }.takeWhile { it < period.end }.toList().takeLast(16)
                val fmt = java.time.format.DateTimeFormatter.ofPattern(if (bucketDays == 30L) "MMM" else "d MMM")
                StackedBars(buckets.map { b -> rows.filter { it.startedAt >= b && it.startedAt < b + bucketDays * 86_400_000L }.let { l ->
                    listOf(l.count { it.outcome == Outcome.OUTGOING }.toFloat(), l.count { it.direction == Direction.INCOMING }.toFloat()) } },
                    buckets.map { Periods.zoned(it, zone).format(fmt) }.let { l -> if (l.size > 6) l.mapIndexed { i, s -> if (i % (l.size / 5 + 1) == 0) s else "" } else l },
                    listOf(tones.brand, tones.sage), "Calls per ${if (bucketDays == 1L) "day" else if (bucketDays == 7L) "week" else "month"}", legend = listOf("Outgoing", "Incoming"))
            }
            SectionCard("Calls by category", action = { Text("Calls (share)", style = MaterialTheme.typography.labelMedium, color = tones.muted) }) {
                BreakdownList(x.byCategoryTop.sortedByDescending { it.events }, false, 8, iconFor = { categoryIcon(it) }) { b -> vm.drill(FactFilter(period = period, categories = setOf(b.key))) }
            }
            SectionCard("Call activity by hour") { Heatmap(x.heatmap) }
            val periodChains = chains.filter { c -> c.attempts.any { it.startedAt in period } }
            val resolved = periodChains.count { it.status == CallbackStatus.RESOLVED_INFERRED || it.status == CallbackStatus.RESOLVED_MANUAL }
            val summary = listOf(
                Triple("Call events", "${x.events}", x.eventsChangePct?.let { "%+.0f%%".format(it) }),
                Triple("Connected calls", "${x.connectedCalls}", null),
                Triple("Talk time", Fmt.duration(x.talkSec), x.talkChangePct?.let { "%+.0f%%".format(it) }),
                Triple("Average connected call", Fmt.duration(x.avgConnectedSec), null),
                Triple("Incoming / outgoing", "${x.incomingAttempts} / ${x.outgoingEvents}", null),
                Triple("Missed (rate of incoming)", "${x.missed} (${Fmt.pct(x.missedRate)})", null),
                Triple("Missed-call chains resolved", "$resolved of ${periodChains.size}", "inferred or marked"),
                Triple("After-hours talk time", Fmt.duration(x.afterHoursTalkSec), "${x.afterHoursEvents} events"),
                Triple("People / numbers", "${x.uniquePeople} / ${x.uniqueNumbers}", null),
                Triple("Numbers first observed", "${x.firstObservedNumbers}", "first seen in your ledger, not necessarily new relationships"),
            )
            SectionCard("Summary vs previous ${period.label.lowercase()}") { summary.forEach { (k, v, s) -> KeyValue(k, v, s) } }
            SectionCard("Time by detailed category") { BreakdownList(x.byCategoryLeaf, true, 12, iconFor = { categoryIcon(it) }) { b -> vm.drill(FactFilter(period = period, categories = setOf(b.key))) } }
            SectionCard("Top people") {
                Analytics.top(Analytics.contacts(rows), RankBy.DURATION, 10).forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) { Text(s.name, Modifier.weight(1f), maxLines = 1); Text("${s.events} · ${Fmt.duration(s.talkSec)}", style = MaterialTheme.typography.labelLarge) }
                }
            }
            if (x.byOrganisation.any { it.key != "–" }) SectionCard("Organisations") { BreakdownList(x.byOrganisation.filter { it.key != "–" }, true, 8) }
            SectionCard("Call length") { BreakdownList(x.durationBuckets, false, 6) }
            SectionCard("Inactive VIPs and contacts") {
                val stats = Analytics.contacts(facts)
                val inactive = Analytics.inactive(stats.filter { s -> facts.any { it.personId == s.personId && it.isVip } }, System.currentTimeMillis(), vm.prefs.inactiveDays.toLong())
                if (inactive.isEmpty()) Text("No VIP is past ${vm.prefs.inactiveDays} days", color = tones.muted)
                inactive.take(10).forEach { s -> Text("${s.name} · last call ${Dates.relative(s.lastAt)}", style = MaterialTheme.typography.bodySmall) }
            }
            OutlinedButton(onClick = {
                shareText(ctx, "Share summary", "CallThread summary, ${period.label}\n" + summary.joinToString("\n") { (k, v, _) -> "$k: $v" } + "\n(Generated on my phone; no numbers included.)")
            }) { Text("Share summary text…") }
            Text("Reports are generated on this phone and never emailed or uploaded automatically.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
        }
    }
    if (export) ExportDialog(vm, rows) { export = false }
}
