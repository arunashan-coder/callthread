package com.callthread.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val chains by vm.repo.chains.collectAsStateWithLifecycle()
    val items by vm.repo.followUps.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var tab by remember { mutableStateOf(1) }
    var edit by remember { mutableStateOf<FollowUpEntity?>(null) }
    var create by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val startToday = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
    val open = com.callthread.core.Callbacks.open(chains, now, vm.prefs.callbackRules())
    val active = items.filter { it.status == "PENDING" || (it.status == "SNOOZED" && (it.snoozeUntil ?: 0) <= now) }
    val snoozed = items.filter { it.status == "SNOOZED" && (it.snoozeUntil ?: 0) > now }
    val closed = items.filter { it.status == "DONE" || it.status == "DISMISSED" }
    val overdue = active.filter { (it.dueAt ?: Long.MAX_VALUE) < startToday }
    val resolvedChains = chains.filter { !it.isOpen && it.status != CallbackStatus.NOT_CALLABLE }.take(50)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            GreenHeader("Follow-ups", onBack = { vm.back() })
            LazyColumn(Modifier.weight(1f).offset(y = (-14).dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(tones.canvas),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MiniTile(Icons.Outlined.Checklist, "${active.size}", "open tasks", tones.brand, Modifier.weight(1f)) { tab = 1 }
                        MiniTile(Icons.Outlined.ErrorOutline, "${overdue.size}", "overdue", tones.missed, Modifier.weight(1f)) { tab = 1 }
                        MiniTile(Icons.Outlined.CheckCircleOutline, "${closed.count { it.status == "DONE" }}", "completed", tones.ok, Modifier.weight(1f)) { tab = 3 }
                    }
                }
                item { Segmented(listOf(0 to "Callbacks (${open.size})", 1 to "Pending", 2 to "Snoozed", 3 to "Done"), tab) { tab = it } }
                when (tab) {
                    0 -> {
                        item { Text("Missed or rejected attempts with no connected call to the same person within ${vm.prefs.callbackWindowHours} h. A missed call is not automatically urgent.", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        if (open.isEmpty()) item { EmptyState("Nothing waiting", "No missed calls in the last 30 days are awaiting a callback.") }
                        items(open, key = { it.chainKey }) { c ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp)).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Avatar(c.displayName, 44.dp, tones.missed); Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).clickable { vm.open(Screen.CallDetail(c.last.id)) }) {
                                    Text(c.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${c.count} attempt${if (c.count > 1) "s" else ""} · ${Dates.dayLabel(c.last.startedAt, zone)} ${Dates.time(c.last.startedAt, zone)}", style = MaterialTheme.typography.bodyMedium, color = tones.muted)
                                    Text(c.status.label, style = MaterialTheme.typography.labelSmall, color = tones.missed)
                                }
                                if (c.status != CallbackStatus.NOT_CALLABLE) FilledIconButton(onClick = { dial(ctx, c.last.identityKey) }) { Icon(Icons.Outlined.Call, "Call back") }
                                OverflowMenu(listOf(
                                    "Mark resolved" to { vm.launch { vm.repo.decideChain(c.chainKey, CallbackStatus.RESOLVED_MANUAL) } },
                                    "Dismiss" to { vm.launch { vm.repo.decideChain(c.chainKey, CallbackStatus.DISMISSED) } },
                                    "Make a follow-up task" to { edit = FollowUpEntity(title = "Return missed call", note = null, personId = c.personId, callId = c.last.id, recordingId = null, chainKey = c.chainKey,
                                        dueAt = null, priority = 1, status = "PENDING", snoozeUntil = null, remind = false, origin = "CALLBACK", createdAt = 0, updatedAt = 0) },
                                ))
                            }
                        }
                        if (resolvedChains.isNotEmpty()) {
                            item { Text("Recently resolved", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                            items(resolvedChains, key = { "r" + it.chainKey }) { c ->
                                Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.CallDetail(c.last.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(c.displayName, Modifier.weight(1f), maxLines = 1)
                                    Pill(when (c.status) { CallbackStatus.RESOLVED_INFERRED -> "called back"; CallbackStatus.RESOLVED_MANUAL -> "by you"; CallbackStatus.DISMISSED -> "dismissed"; else -> c.status.label },
                                        if (c.status == CallbackStatus.RESOLVED_INFERRED) tones.ok else tones.muted)
                                }
                            }
                        }
                    }
                    1 -> {
                        if (active.isEmpty()) item { EmptyState("No open tasks", "Add follow-ups from any call, person or recording, or with the + button.") }
                        items(active.sortedWith(compareBy<FollowUpEntity> { it.dueAt ?: Long.MAX_VALUE }.thenByDescending { it.priority }), key = { "f${it.id}" }) { f -> TaskCard(vm, f, startToday) { edit = f } }
                    }
                    2 -> { if (snoozed.isEmpty()) item { EmptyState("Nothing snoozed", "Snoozed tasks come back when their time is up.") }; items(snoozed, key = { "s${it.id}" }) { f -> TaskCard(vm, f, startToday) { edit = f } } }
                    else -> { if (closed.isEmpty()) item { EmptyState("Nothing completed yet", "Ticked tasks appear here.") }; items(closed.take(100), key = { "d${it.id}" }) { f -> TaskCard(vm, f, startToday) { edit = f } } }
                }
            }
        }
        FloatingActionButton(onClick = { create = true }, containerColor = tones.brand, contentColor = Color.White, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).size(64.dp)) { Icon(Icons.Outlined.Add, "New follow-up", modifier = Modifier.size(30.dp)) }
    }
    if (create) FollowUpDialog(vm, null, null, null, null, "") { create = false }
    edit?.let { e -> FollowUpDialog(vm, e.takeIf { it.id != 0L }, e.personId, e.callId, e.chainKey, e.title) { edit = null } }
}

@Composable
private fun TaskCard(vm: AppViewModel, f: FollowUpEntity, startToday: Long, onEdit: () -> Unit) {
    val tones = LocalTones.current
    val zone = vm.zone()
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val isOverdue = (f.status == "PENDING" || f.status == "SNOOZED") && (f.dueAt ?: Long.MAX_VALUE) < startToday
    val done = f.status == "DONE"
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(18.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(18.dp))) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(if (isOverdue) tones.missed else Color.Transparent))
        Row(Modifier.weight(1f).clickable(onClick = onEdit).padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(done, { on -> vm.launch { vm.repo.saveFollowUp(f.copy(status = if (on) "DONE" else "PENDING", snoozeUntil = null)) } })
            Column(Modifier.weight(1f)) {
                Text(f.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                people.firstOrNull { it.id == f.personId }?.displayName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = tones.muted) }
                f.dueAt?.let { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(Icons.Outlined.Event, null, tint = if (isOverdue) tones.missed else tones.muted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                        Text(Dates.short(d, zone) + if (isOverdue) " (Overdue)" else "", style = MaterialTheme.typography.labelLarge, color = if (isOverdue) tones.missed else tones.muted)
                        if (f.remind) { Spacer(Modifier.width(8.dp)); Icon(Icons.Outlined.NotificationsNone, "Reminder on", tint = tones.muted, modifier = Modifier.size(16.dp)) }
                    }
                }
                f.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 2) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Pill(if (f.priority > 0) "High" else "Normal", if (f.priority > 0) tones.missed else tones.warn)
                OverflowMenu(listOfNotNull(
                    "Edit" to onEdit,
                    if (f.status == "PENDING") "Snooze 1 day" to { vm.launch { vm.repo.saveFollowUp(f.copy(status = "SNOOZED", snoozeUntil = System.currentTimeMillis() + 86_400_000L)) } } else null,
                    if (f.status != "PENDING") "Reopen" to { vm.launch { vm.repo.saveFollowUp(f.copy(status = "PENDING", snoozeUntil = null)) } } else null,
                    if (f.status == "PENDING") "Dismiss" to { vm.launch { vm.repo.saveFollowUp(f.copy(status = "DISMISSED")) } } else null,
                    f.callId?.let { cid -> "Open call" to { vm.open(Screen.CallDetail(cid)) } },
                ))
            }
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
