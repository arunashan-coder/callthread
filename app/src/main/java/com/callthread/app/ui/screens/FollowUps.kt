package com.callthread.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.data.FollowUpEntity
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.CallbackStatus
import com.callthread.core.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun FollowUpsScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val items by vm.repo.followUps.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var tab by remember { mutableStateOf(0) }
    var edit by remember { mutableStateOf<FollowUpEntity?>(null) }
    var create by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val startToday = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
    val endToday = startToday + 86_400_000L
    val open = com.callthread.core.Callbacks.open(chains, now, vm.prefs.callbackRules())
    val active = items.filter { it.status == "PENDING" || (it.status == "SNOOZED" && (it.snoozeUntil ?: 0) <= now) }
    val snoozed = items.filter { it.status == "SNOOZED" && (it.snoozeUntil ?: 0) > now }
    val closed = items.filter { it.status == "DONE" || it.status == "DISMISSED" }
    val resolvedChains = chains.filter { !it.isOpen && it.status != CallbackStatus.NOT_CALLABLE }.take(50)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Follow-ups", subtitle = "${open.size} callbacks · ${active.size} tasks open", onBack = { vm.back() }, actions = { TextButton(onClick = { create = true }) { Text("New") } })
        TabRow(selectedTabIndex = tab) {
            listOf("Callbacks", "Tasks", "Snoozed", "Done").forEachIndexed { i, l -> Tab(tab == i, { tab = i }, text = { Text(l) }) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (tab) {
                0 -> {
                    item { Text("Missed or rejected attempts with no qualifying callback within ${vm.prefs.callbackWindowHours} h (a later connected call to the same person or number). A missed call is not automatically urgent.", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                    if (open.isEmpty()) item { EmptyState("Nothing waiting", "No missed calls in the last 30 days are awaiting a callback.") }
                    items(open, key = { it.chainKey }) { c ->
                        SectionCard(null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(c.displayName, 36.dp); Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f).clickable { vm.open(Screen.CallDetail(c.last.id)) }) {
                                    Text(c.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${c.count} attempt${if (c.count > 1) "s" else ""} · last ${Dates.short(c.last.startedAt, zone)} ${Dates.time(c.last.startedAt, zone)} · ${c.status.label}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                                }
                            }
                            val ctx = androidx.compose.ui.platform.LocalContext.current
                            Row {
                                if (c.status != CallbackStatus.NOT_CALLABLE) TextButton(onClick = { dial(ctx, c.last.identityKey) }) { Text("Call back") }
                                TextButton(onClick = { vm.launch { vm.repo.decideChain(c.chainKey, CallbackStatus.RESOLVED_MANUAL) } }) { Text("Resolved") }
                                TextButton(onClick = { vm.launch { vm.repo.decideChain(c.chainKey, CallbackStatus.DISMISSED) } }) { Text("Dismiss") }
                            }
                        }
                    }
                    if (resolvedChains.isNotEmpty()) {
                        item { Text("Recently resolved", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp)) }
                        items(resolvedChains, key = { "r" + it.chainKey }) { c ->
                            Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.CallDetail(c.last.id)) }.padding(vertical = 6.dp)) {
                                Text(c.displayName, Modifier.weight(1f), maxLines = 1)
                                Pill(when (c.status) { CallbackStatus.RESOLVED_INFERRED -> "inferred"; CallbackStatus.RESOLVED_MANUAL -> "by you"; CallbackStatus.DISMISSED -> "dismissed"; else -> c.status.label },
                                    if (c.status == CallbackStatus.RESOLVED_INFERRED) tones.ok else tones.muted)
                            }
                        }
                    }
                }
                1 -> {
                    val overdue = active.filter { (it.dueAt ?: Long.MAX_VALUE) < startToday }
                    val today = active.filter { val d = it.dueAt; d != null && d in startToday until endToday }
                    val upcoming = active.filter { (it.dueAt ?: Long.MAX_VALUE) >= endToday }
                    if (active.isEmpty()) item { EmptyState("No open tasks", "Add follow-ups from any call, person or recording.", "New follow-up") { create = true } }
                    listOf("Overdue" to overdue, "Due today" to today, "Upcoming / no date" to upcoming).forEach { (label, list) ->
                        if (list.isNotEmpty()) {
                            item { Text(label, style = MaterialTheme.typography.titleSmall, color = if (label == "Overdue") tones.missed else MaterialTheme.colorScheme.onSurface) }
                            items(list, key = { "f${it.id}" }) { f -> FollowUpCard(vm, f) { edit = f } }
                        }
                    }
                }
                2 -> { if (snoozed.isEmpty()) item { EmptyState("Nothing snoozed", "") }; items(snoozed, key = { "s${it.id}" }) { f -> FollowUpCard(vm, f) { edit = f } } }
                else -> { if (closed.isEmpty()) item { EmptyState("Nothing completed yet", "") }; items(closed.take(100), key = { "d${it.id}" }) { f -> FollowUpCard(vm, f) { edit = f } } }
            }
        }
    }
    if (create) FollowUpDialog(vm, null, null, null, null, "") { create = false }
    edit?.let { e -> FollowUpDialog(vm, e, e.personId, e.callId, e.chainKey, e.title) { edit = null } }
}

@Composable
private fun FollowUpCard(vm: AppViewModel, f: FollowUpEntity, onEdit: () -> Unit) {
    val tones = LocalTones.current
    val zone = vm.zone()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    SectionCard(null) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onEdit), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.title, style = MaterialTheme.typography.titleSmall)
                val who = people.firstOrNull { it.id == f.personId }?.displayName
                Text(listOfNotNull(who, f.dueAt?.let { "due ${Dates.day(it, zone)}" }, if (f.priority > 0) "high priority" else null, if (f.remind) "reminder on" else null,
                    f.origin.takeIf { it == "CALLBACK" }?.let { "from missed call" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = tones.muted)
                f.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
        Row {
            if (f.status != "DONE") TextButton(onClick = { vm.launch { vm.repo.saveFollowUp(f.copy(status = "DONE")) } }) { Text("Done") }
            if (f.status == "PENDING") TextButton(onClick = { vm.launch { vm.repo.saveFollowUp(f.copy(status = "SNOOZED", snoozeUntil = System.currentTimeMillis() + 86_400_000L)) } }) { Text("Snooze 1 day") }
            if (f.status == "DONE" || f.status == "DISMISSED" || f.status == "SNOOZED") TextButton(onClick = { vm.launch { vm.repo.saveFollowUp(f.copy(status = "PENDING", snoozeUntil = null)) } }) { Text("Reopen") }
            if (f.status == "PENDING") TextButton(onClick = { vm.launch { vm.repo.saveFollowUp(f.copy(status = "DISMISSED")) } }) { Text("Dismiss") }
            f.callId?.let { cid -> TextButton(onClick = { vm.open(Screen.CallDetail(cid)) }) { Text("Call") } }
        }
    }
}

@Composable
fun FollowUpDialog(vm: AppViewModel, existing: FollowUpEntity?, personId: Long?, callId: Long?, chainKey: String?, initialTitle: String, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(existing?.title ?: initialTitle) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var high by remember { mutableStateOf((existing?.priority ?: 0) > 0) }
    var remind by remember { mutableStateOf(existing?.remind ?: false) }
    var due by remember { mutableStateOf(existing?.dueAt) }
    var pickDate by remember { mutableStateOf(false) }
    val zone = vm.zone()
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.prefs.notifyFollowUps = true else remind = false }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "New follow-up" else "Edit follow-up") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("What needs doing") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(due?.let { "Due ${Dates.day(it, zone)}" } ?: "No due date", Modifier.weight(1f))
                TextButton(onClick = { pickDate = true }) { Text("Set date") }
                if (due != null) TextButton(onClick = { due = null }) { Text("Clear") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(high, { high = it }); Text("High priority") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(remind, { on -> remind = on
                    if (on) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.prefs.notifyFollowUps = true } })
                Text("Remind me (private on lock screen)")
            }
        }
    }, confirmButton = {
        TextButton(enabled = title.isNotBlank(), onClick = {
            vm.launch {
                vm.repo.saveFollowUp((existing ?: FollowUpEntity(title = "", note = null, personId = personId, callId = callId, recordingId = null, chainKey = chainKey, dueAt = null,
                    priority = 0, status = "PENDING", snoozeUntil = null, remind = false, origin = if (chainKey != null) "CALLBACK" else "MANUAL", createdAt = 0, updatedAt = 0))
                    .copy(title = title.trim(), note = note.trim().ifEmpty { null }, priority = if (high) 1 else 0, remind = remind, dueAt = due))
            }
            onDismiss()
        }) { Text("Save") }
    }, dismissButton = {
        Row {
            if (existing != null) TextButton(onClick = { vm.launch { vm.repo.deleteFollowUp(existing.id) }; onDismiss() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    })
    if (pickDate) {
        val st = rememberDatePickerState(initialSelectedDateMillis = due?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() })
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = {
            TextButton(onClick = {
                // Picker gives UTC midnight; convert to 9:00 local on that date.
                st.selectedDateMillis?.let { ms -> due = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().atTime(9, 0).atZone(zone).toInstant().toEpochMilli() }
                pickDate = false
            }) { Text("OK") }
        }) { DatePicker(st) }
    }
}
