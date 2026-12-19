package com.callthread.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.data.PersonEntity
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*

/** Smart Review: everything CallThread is unsure about, in one queue, with bulk actions and undo. */
@Composable
fun ReviewScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val people by vm.repo.people.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val review by vm.repo.review.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var bulkPick by remember { mutableStateOf(false) }
    var ruleFor by remember { mutableStateOf<PersonEntity?>(null) }
    val toClassify = people.filter { it.manualCategory == null && it.categoryConfidence < 0.7 && it.contactId != null }.sortedBy { it.displayName }
    val now = System.currentTimeMillis()
    val unknown = remember(facts) {
        Analytics.contacts(facts.filter { it.personId == null && now - it.startedAt < 90L * 86_400_000L && !it.identityKey.startsWith("private") && !it.identityKey.startsWith("unknown") })
            .filter { it.events >= 2 }.sortedByDescending { it.events }.take(30)
    }
    val linkedRecs = links.filter { it.status == "CONFIRMED" || it.status == "AUTO" }.map { it.recordingId }.toSet()
    val candidates = links.filter { it.status == "CANDIDATE" && it.recordingId !in linkedRecs }.groupBy { it.recordingId }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader("Smart Review", subtitle = "${toClassify.size} to classify · ${unknown.size} frequent unknown numbers · ${candidates.size} recordings · ${review.size} other", onBack = { vm.back() }, actions = {
                TextButton(onClick = { vm.launch { vm.say(vm.repo.undoLast() ?: "Nothing to undo") } }) { Text("Undo") }
                TextButton(onClick = { vm.open(Screen.Rules) }) { Text("Rules") }
            })
        }
        if (toClassify.isEmpty() && unknown.isEmpty() && candidates.isEmpty() && review.isEmpty()) item { EmptyState("All clear", "Nothing needs your decision right now.") }
        if (toClassify.isNotEmpty()) item {
            SectionCard("Contacts to classify (${toClassify.size})", Modifier.padding(horizontal = 16.dp), action = {
                if (selected.isNotEmpty()) TextButton(onClick = { bulkPick = true }) { Text("Set ${selected.size}…") }
            }) {
                Text("Suggestions use only details you saved (company, title, groups) and your rules. Correct once, then make a rule to apply it everywhere.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                toClassify.take(60).forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(p.id in selected, { selected = if (it) selected + p.id else selected - p.id })
                        Column(Modifier.weight(1f).clickable { vm.open(Screen.Person(p.id)) }) {
                            Text(p.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${Taxonomy.label(p.category)} · ${(p.categoryConfidence * 100).toInt()}% · ${p.categoryReasons.lines().firstOrNull() ?: ""}", style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 2)
                        }
                        if (p.category != Taxonomy.UNCLASSIFIED) TextButton(onClick = { vm.launch { vm.repo.setCategory(listOf(p.id), p.category) } }) { Text("Accept") }
                        if (p.company != null || p.contactGroups != null) TextButton(onClick = { ruleFor = p }) { Text("Rule") }
                    }
                }
                Row {
                    TextButton(onClick = { selected = toClassify.take(60).map { it.id }.toSet() }) { Text("Select all") }
                    if (selected.isNotEmpty()) TextButton(onClick = { selected = emptySet() }) { Text("Clear") }
                }
            }
        }
        if (unknown.isNotEmpty()) item {
            SectionCard("Frequent unknown numbers", Modifier.padding(horizontal = 16.dp)) {
                Text("Unsaved numbers with 2+ calls in 90 days. CallThread does not look them up anywhere.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                unknown.forEach { s ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text("${s.name} · ${s.events} calls · last ${Dates.relative(s.lastAt)}", style = MaterialTheme.typography.bodyMedium)
                        Row {
                            TextButton(onClick = { addToContacts(ctx, s.identity) }) { Text("Save to contacts") }
                            TextButton(onClick = { vm.openIdentity(s.identity, false) }) { Text("Profile") }
                            TextButton(onClick = { vm.launch { val id = vm.repo.personForIdentity(s.identity); vm.repo.setCategory(listOf(id), "other.spam") } }) { Text("Mark unsolicited") }
                        }
                    }
                }
            }
        }
        if (candidates.isNotEmpty()) item {
            SectionCard("Recordings to match", Modifier.padding(horizontal = 16.dp)) {
                candidates.entries.take(30).forEach { (rid, ls) ->
                    val r = recs.firstOrNull { it.id == rid } ?: return@forEach
                    val best = ls.maxByOrNull { it.confidence } ?: return@forEach
                    val c = facts.firstOrNull { it.id == best.callId }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(r.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Best guess: ${c?.let { "${it.displayName}, ${Dates.full(it.startedAt, zone)}" } ?: "call removed"} · ${(best.confidence * 100).toInt()}%" +
                            if (ls.size > 1) " · ${ls.size - 1} other candidate${if (ls.size > 2) "s" else ""}" else "", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        best.reasons.lines().take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        Row {
                            TextButton(onClick = { vm.launch { vm.repo.confirmLink(best.id, rid, exclusive = true) } }) { Text("Confirm") }
                            TextButton(onClick = { vm.launch { vm.repo.rejectLink(best.id) } }) { Text("Not this call") }
                            TextButton(onClick = { vm.open(Screen.Recording(rid)) }) { Text("Open") }
                        }
                    }
                }
            }
        }
        if (review.isNotEmpty()) item {
            SectionCard("Possible duplicates and shared numbers", Modifier.padding(horizontal = 16.dp)) {
                review.forEach { it2 ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        if (it2.kind == "DUPLICATE_EVENT") {
                            val a = it2.refA.toLongOrNull()?.let { id -> facts.firstOrNull { f -> f.id == id } }
                            Text("${a?.displayName ?: "Event"} · ${a?.let { Dates.full(it.startedAt, zone) } ?: ""}", style = MaterialTheme.typography.titleSmall)
                            Text("${it2.reason}. Similar events are never merged automatically.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            Row {
                                TextButton(onClick = { vm.launch { vm.repo.resolveReview(it2, "KEEP_BOTH") } }) { Text("Keep both") }
                                TextButton(onClick = { vm.launch { vm.repo.resolveReview(it2, "DELETE_NEW") } }) { Text("Remove imported copy") }
                                a?.let { f -> TextButton(onClick = { vm.open(Screen.CallDetail(f.id)) }) { Text("Open") } }
                            }
                        } else {
                            Text("${vm.repo.normalizer().format(it2.refA)} is saved on: ${it2.refB ?: "several contacts"}", style = MaterialTheme.typography.titleSmall)
                            Text("A shared number is not linked to anyone automatically. Keep one contact per number, or leave it unlinked.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            Row {
                                TextButton(onClick = { vm.openIdentity(it2.refA, false) }) { Text("Create separate profile") }
                                TextButton(onClick = { vm.launch { vm.repo.resolveReview(it2, "DISMISS") } }) { Text("Dismiss") }
                            }
                        }
                    }
                }
            }
        }
    }
    if (bulkPick) CategoryPicker(null, { bulkPick = false }) { c -> vm.launch { vm.repo.setCategory(selected, c); selected = emptySet() } }
    ruleFor?.let { p -> RuleDialog(vm, prefill = p) { ruleFor = null } }
}

@Composable
fun RulesScreen(vm: AppViewModel) {
    val tones = LocalTones.current
    val rules by vm.repo.rules.collectAsStateWithLifecycle()
    val audit by vm.repo.audit.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var add by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenHeader("Classification rules", subtitle = "Your choice on a person always wins. Then rules by priority, then saved details.", onBack = { vm.back() }, actions = {
                TextButton(onClick = { add = true }) { Text("Add") }
            })
        }
        if (rules.isEmpty()) item { EmptyState("No rules yet", "Example: Company contains \"Acme\" → Existing customer. Rules apply to all history and can be undone.", "Add a rule") { add = true } }
        items(rules, key = { it.id }) { r ->
            SectionCard(null, Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${runCatching { RuleField.valueOf(r.field).label }.getOrDefault(r.field)} ${runCatching { RuleOp.valueOf(r.op).label }.getOrDefault(r.op)} \"${r.value}\"", style = MaterialTheme.typography.titleSmall)
                        Text("→ ${Taxonomy.label(r.category)} · priority ${r.priority} · v${r.version}", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                    }
                    Switch(r.enabled, { on -> vm.launch { vm.repo.setRuleEnabled(r.id, on) } })
                }
                TextButton(onClick = { vm.launch { vm.repo.deleteRule(r.id) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            SectionCard("Change history", Modifier.padding(horizontal = 16.dp), action = { TextButton(onClick = { vm.launch { vm.say(vm.repo.undoLast() ?: "Nothing to undo") } }) { Text("Undo last") } }) {
                if (audit.isEmpty()) Text("No changes yet", color = tones.muted)
                audit.take(40).forEach { a ->
                    Text("${Dates.short(a.at, zone)} ${Dates.time(a.at, zone)} · ${a.kind.lowercase().replace('_', ' ')}${a.after?.let { ": $it" } ?: ""}${if (a.undone) " (undone)" else ""}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
    if (add) RuleDialog(vm, null) { add = false }
}

@Composable
fun RuleDialog(vm: AppViewModel, prefill: PersonEntity?, onDismiss: () -> Unit) {
    val initialField = if (prefill?.company != null) RuleField.COMPANY else if (prefill?.contactGroups != null) RuleField.GROUP else RuleField.COMPANY
    var field by remember { mutableStateOf(initialField) }
    var op by remember { mutableStateOf(RuleOp.EQUALS) }
    var value by remember { mutableStateOf(prefill?.company ?: prefill?.contactGroups?.lines()?.firstOrNull() ?: "") }
    var category by remember { mutableStateOf(prefill?.category?.takeIf { it != Taxonomy.UNCLASSIFIED } ?: "business.customer") }
    var priority by remember { mutableStateOf(0) }
    var pickCat by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<Classifier.Change>?>(null) }
    var fieldMenu by remember { mutableStateOf(false) }
    var opMenu by remember { mutableStateOf(false) }
    fun rule() = ClassificationRule(0, field, op, value, category, priority)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("New rule") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box { OutlinedButton(onClick = { fieldMenu = true }) { Text(field.label) }
                    DropdownMenu(fieldMenu, { fieldMenu = false }) { RuleField.values().forEach { f -> DropdownMenuItem(text = { Text(f.label) }, onClick = { field = f; fieldMenu = false; preview = null }) } } }
                Box { OutlinedButton(onClick = { opMenu = true }) { Text(op.label) }
                    DropdownMenu(opMenu, { opMenu = false }) { RuleOp.values().forEach { o -> DropdownMenuItem(text = { Text(o.label) }, onClick = { op = o; opMenu = false; preview = null }) } } }
            }
            OutlinedTextField(value, { value = it; preview = null }, label = { Text("Value") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { pickCat = true }, modifier = Modifier.fillMaxWidth()) { Text("→ ${Taxonomy.label(category)}") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Priority $priority", Modifier.weight(1f))
                TextButton(onClick = { priority--; preview = null }) { Text("−") }; TextButton(onClick = { priority++; preview = null }) { Text("+") }
            }
            val pv = preview
            if (pv != null) {
                Text(if (pv.isEmpty()) "No one would change." else "${pv.size} people would change:", style = MaterialTheme.typography.titleSmall)
                pv.take(8).forEach { c -> Text("${c.name}: ${Taxonomy.label(c.from)} → ${Taxonomy.label(c.to)}", style = MaterialTheme.typography.bodySmall) }
                if (pv.size > 8) Text("…and ${pv.size - 8} more", style = MaterialTheme.typography.bodySmall)
                Text("People you classified by hand are never changed by rules.", style = MaterialTheme.typography.bodySmall, color = LocalTones.current.muted)
            }
        }
    }, confirmButton = {
        if (preview == null) TextButton(enabled = value.isNotBlank(), onClick = { preview = vm.repo.previewRule(rule()) }) { Text("Preview") }
        else TextButton(onClick = { vm.launch { vm.repo.addRule(rule()); vm.say("Rule saved and applied to all history") }; onDismiss() }) { Text("Save and apply") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (pickCat) CategoryPicker(category, { pickCat = false }) { c -> if (c != null) { category = c; preview = null } }
}
