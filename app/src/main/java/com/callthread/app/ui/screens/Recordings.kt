package com.callthread.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.callthread.app.data.RecordingBookmarkEntity
import com.callthread.app.data.RecordingEntity
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.Screen
import com.callthread.app.ui.components.*
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.Fmt
import kotlinx.coroutines.delay

@Composable
fun RecordingsScreen(vm: AppViewModel, wide: Boolean) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val zone = vm.zone()
    var tab by remember { mutableStateOf(0) }
    var q by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.launch {
        val r = vm.repo.importRecordings(uris, "PICKER")
        vm.say("${r.imported} imported, ${r.duplicates} duplicates, ${r.autoLinked} linked, ${r.candidates} to review" + if (r.unsupported > 0) ", ${r.unsupported} not audio" else "")
    } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        vm.prefs.recordingsTreeUri = uri.toString()
        vm.launch { val r = vm.repo.scanRecordingsFolder(); vm.say("Folder scanned: ${r.imported} new, ${r.autoLinked} linked, ${r.candidates} to review" + (r.errors.firstOrNull()?.let { ". $it" } ?: "")) }
    } }
    val linkedIds = links.filter { it.status == "CONFIRMED" || it.status == "AUTO" }.map { it.recordingId }.toSet()
    val candidateIds = links.filter { it.status == "CANDIDATE" }.map { it.recordingId }.toSet() - linkedIds
    fun callFor(r: RecordingEntity) = links.firstOrNull { it.recordingId == r.id && (it.status == "CONFIRMED" || it.status == "AUTO") }?.let { l -> facts.firstOrNull { it.id == l.callId } }
    val shown = when (tab) { 1 -> recs.filter { it.id in linkedIds }; 2 -> recs.filter { it.id in candidateIds }; 3 -> recs.filter { it.id !in linkedIds && it.id !in candidateIds }; 4 -> recs.filter { it.status != "AVAILABLE" }; else -> recs }
        .filter { r -> q.isBlank() || r.displayName.contains(q.trim(), true) || (callFor(r)?.displayName?.contains(q.trim(), true) == true) }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(if (wide) 0.45f else 1f).fillMaxHeight()) {
            GreenHeader("Recordings", onBack = { vm.back() }) {
                OverflowMenu(listOfNotNull(
                    (if (vm.prefs.recordingsTreeUri == null) "Choose recordings folder" else "Change recordings folder") to { folder.launch(null) },
                    if (vm.prefs.recordingsTreeUri != null) "Rescan folder" to { vm.launch { val r = vm.repo.scanRecordingsFolder(); vm.say("${r.imported} new recordings" + (r.errors.firstOrNull()?.let { ". $it" } ?: "")) } } else null,
                ))
            }
            Column(Modifier.weight(1f).offset(y = (-14).dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(tones.canvas)) {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedTextField(q, { q = it }, placeholder = { Text("Search recordings or people") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = tones.card, focusedContainerColor = tones.card, unfocusedBorderColor = tones.stroke),
                            modifier = Modifier.fillMaxWidth())
                    }
                    item { Segmented(listOf(0 to "All", 1 to "Linked", 2 to "Review", 3 to "Unlinked", 4 to "Missing"), tab) { tab = it } }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MiniTile(Icons.Outlined.Mic, "${recs.size}", "recordings", tones.brand, Modifier.weight(1f)) { tab = 0 }
                            MiniTile(Icons.Outlined.Link, "${linkedIds.size}", "linked", tones.ok, Modifier.weight(1f)) { tab = 1 }
                            MiniTile(Icons.Outlined.LinkOff, "${recs.size - linkedIds.size}", "unmatched", tones.missed, Modifier.weight(1f)) { tab = 3 }
                        }
                    }
                    if (shown.isEmpty()) item { EmptyState("No recordings here", "Share recordings to CallThread from your phone app or file manager, import files, or choose the folder where your phone saves call recordings.") }
                    items(shown, key = { it.id }) { r ->
                        val call = callFor(r)
                        val (label, color) = when { r.status != "AVAILABLE" -> "Missing" to tones.muted; call != null -> "Linked" to tones.ok; r.id in candidateIds -> "Review" to tones.missed; else -> "Unlinked" to tones.warn }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (wide && vm.selectedRecordingId == r.id) tones.brandSoft else tones.card)
                            .border(1.dp, tones.stroke, RoundedCornerShape(18.dp))
                            .clickable { if (wide) vm.selectedRecordingId = r.id else vm.open(Screen.Recording(r.id)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(tones.brandSoft), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.GraphicEq, null, tint = tones.onBrandSoft) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(call?.displayName ?: r.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(Dates.short(call?.startedAt ?: r.fileModifiedAt ?: r.importedAt, zone), r.audioDurationSec?.let { Fmt.duration(it) }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, color = tones.muted, maxLines = 1)
                            }
                            Pill(label, color)
                        }
                    }
                    item { Text("Importing organises recordings your phone app already made; it does not record calls. Record only where the law and the other person's consent allow.",
                        style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                }
                Button(onClick = { pick.launch(arrayOf("audio/*")) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(54.dp)) {
                    Icon(Icons.Outlined.FileUpload, null); Spacer(Modifier.width(10.dp)); Text("Import audio", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (wide) {
            VerticalDivider()
            Box(Modifier.weight(0.55f)) { val id = vm.selectedRecordingId; if (id == null) EmptyState("Select a recording", "The player and matching details appear here.") else RecordingScreen(vm, id, onBack = null) }
        }
    }
}

@Composable
fun RecordingScreen(vm: AppViewModel, id: Long, onBack: (() -> Unit)?) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val recs by vm.repo.recordings.collectAsStateWithLifecycle()
    val links by vm.repo.links.collectAsStateWithLifecycle()
    val facts by vm.repo.facts.collectAsStateWithLifecycle()
    val notes by vm.repo.notes.collectAsStateWithLifecycle()
    val zone = vm.zone()
    val rec = recs.firstOrNull { it.id == id } ?: run { Column { ScreenHeader("Recording", onBack = onBack); EmptyState("Not found", "It may have been removed.") }; return }
    val bookmarks by remember(id) { vm.repo.bookmarks(id) }.collectAsStateWithLifecycle(emptyList<RecordingBookmarkEntity>())
    var uri by remember(id) { mutableStateOf<Uri?>(null) }
    var checked by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) { uri = vm.repo.playableUri(rec); checked = true }
    var confirmLocal by remember { mutableStateOf(false) }
    var confirmOriginal by remember { mutableStateOf(false) }
    var followDialog by remember { mutableStateOf(false) }
    var tab by remember(id) { mutableStateOf(0) }
    val recLinks = links.filter { it.recordingId == id && it.status != "REJECTED" }.sortedByDescending { it.confidence }
    val linked = recLinks.firstOrNull { it.status == "CONFIRMED" || it.status == "AUTO" }?.let { l -> facts.firstOrNull { it.id == l.callId } }

    Column(Modifier.fillMaxSize().background(tones.canvas)) {
        Column(Modifier.fillMaxWidth().background(if (tones.dark) tones.brandDeep else tones.brand)) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
                Text("Recording", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f).padding(start = if (onBack == null) 16.dp else 0.dp))
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    OverflowMenu(listOfNotNull(
                        "Follow-up" to { followDialog = true },
                        if (rec.localCopyPath == null) "Share…" to {
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(rec.mimeType ?: "audio/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(rec.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share recording"))
                        } else null,
                        "Remove from CallThread" to { confirmLocal = true },
                        if (rec.localCopyPath == null && rec.importSource != "SHARE") "Delete original file…" to { confirmOriginal = true } else null,
                    ))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        Column(Modifier.fillMaxSize().offset(y = (-16).dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(tones.canvas).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).border(1.dp, tones.stroke, RoundedCornerShape(20.dp))
                .clickable(enabled = linked != null) { linked?.let { vm.open(Screen.CallDetail(it.id)) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(linked?.displayName ?: rec.displayName, 52.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(linked?.displayName ?: rec.displayName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(Dates.short(linked?.startedAt ?: rec.fileModifiedAt ?: rec.importedAt, zone), rec.audioDurationSec?.let { Fmt.duration(it) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = tones.muted)
                }
                if (linked == null) Pill("Not linked", tones.warn)
            }
            val u = uri
            if (u != null) Player(vm, rec, u)
            else if (checked) InfoBanner("This file can no longer be opened (moved, deleted or access revoked). Re-import it or choose the folder again. Its links and notes are kept.", tones.warn)
            TabStrip(listOf("Notes", "Transcript", "Details"), tab) { tab = it }
            when (tab) {
                0 -> {
                    SectionCard("Bookmarks") {
                        if (bookmarks.isEmpty()) Text("Use “Bookmark” in the player to mark a moment.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        bookmarks.forEach { b ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.BookmarkBorder, null, tint = tones.brand, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                Text(Fmt.clock(b.positionMs / 1000), style = MaterialTheme.typography.labelLarge, color = tones.brand); Spacer(Modifier.width(10.dp))
                                Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { vm.launch { vm.repo.deleteBookmark(b.id) } }) { Icon(Icons.Outlined.Close, "Delete bookmark", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                    val callNotes = notes.filter { linked != null && it.callId == linked.id }
                    SectionCard("Notes on this call") {
                        if (callNotes.isEmpty()) Text(if (linked == null) "Link this recording to a call to keep notes with it." else "No notes yet. Add one from the call.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        callNotes.forEach { n -> Text(n.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tones.cardHigh).padding(10.dp)) }
                    }
                }
                1 -> SectionCard(null) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Description, null, tint = tones.muted); Spacer(Modifier.width(10.dp))
                        Text("Transcripts, summaries and action items are not enabled in this version. When added, they will be optional and on-device first, and every draft will need your approval before it counts.",
                            style = MaterialTheme.typography.bodyMedium, color = tones.muted)
                    }
                }
                else -> {
                    SectionCard("Linked call") {
                        if (recLinks.isEmpty()) Text("Not linked. Open a call and use “Link a recording”, or wait for the next match.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                        recLinks.forEach { l ->
                            val c = facts.firstOrNull { it.id == l.callId }
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(c?.let { "${it.displayName} · ${Dates.full(it.startedAt, zone)} · ${Fmt.duration(it.durationSec)}" } ?: "Call no longer in ledger", style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.clickable { if (c != null) vm.open(Screen.CallDetail(c.id)) })
                                Text("${when (l.status) { "AUTO" -> "Linked automatically"; "CONFIRMED" -> "Confirmed"; else -> "Suggested" }} · confidence ${(l.confidence * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                                l.reasons.lines().forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                                Row {
                                    if (l.status != "CONFIRMED") TextButton(onClick = { vm.launch { vm.repo.confirmLink(l.id, id, exclusive = true) } }) { Text("Confirm") }
                                    TextButton(onClick = { vm.launch { vm.repo.rejectLink(l.id) } }) { Text(if (l.status == "CANDIDATE") "Not this call" else "Unlink") }
                                }
                            }
                        }
                    }
                    SectionCard("File") {
                        KeyValue("Name", rec.displayName)
                        KeyValue("Imported", Dates.full(rec.importedAt, zone), when (rec.importSource) { "SHARE" -> "Shared into CallThread"; "FOLDER" -> "From your chosen folder"; else -> "Picked by you" })
                        KeyValue("Size", rec.sizeBytes?.let { Fmt.bytes(it) } ?: "unknown")
                        KeyValue("Storage", if (rec.localCopyPath != null) "Private copy inside CallThread" else "Original file (CallThread keeps a reference)", "Protected by Android's device encryption")
                        KeyValue("Checksum", rec.sha256.take(16) + "…", "Used to detect exact duplicates")
                        KeyValue("Status", rec.status.lowercase())
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmLocal) ConfirmDialog("Remove from CallThread?", "Removes the recording, its links and any private copy from CallThread. The original file on your phone is not touched.", "Remove", onDismiss = { confirmLocal = false }) {
        vm.launch { vm.repo.deleteRecordingLocal(rec); vm.back() }
    }
    if (confirmOriginal) ConfirmDialog("Delete the original file?", "This permanently deletes \"${rec.displayName}\" from your phone's storage, not just from CallThread. It cannot be undone.", "Delete permanently", danger = true, onDismiss = { confirmOriginal = false }) {
        vm.launch { if (vm.repo.deleteRecordingOriginal(rec)) { vm.say("Original deleted"); vm.back() } else vm.say("This storage location does not allow CallThread to delete the file") }
    }
    if (followDialog) FollowUpDialog(vm, null, linked?.personId, linked?.id, null, "Follow up on recording") { followDialog = false }
}

/** Green player card: position slider, ±15 s, play/pause, speed, bookmark. Playback never starts on its own. */
@Composable
private fun Player(vm: AppViewModel, rec: RecordingEntity, uri: Uri) {
    val ctx = LocalContext.current
    val tones = LocalTones.current
    val player = remember(uri) {
        ExoPlayer.Builder(ctx).setHandleAudioBecomingNoisy(true)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true).build().apply {
                setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = false
                if (rec.resumePositionMs > 0) seekTo(rec.resumePositionMs)
            }
    }
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var speedMenu by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(player) { onDispose { val p = player.currentPosition; vm.launch { vm.repo.saveResume(rec.id, p) }; player.release() } }
    LaunchedEffect(player) { while (true) { pos = player.currentPosition; dur = player.duration.coerceAtLeast(0); playing = player.isPlaying; delay(250) } }
    val bg = if (tones.dark) Color(0xFF1E6B4C) else tones.brand
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg).padding(18.dp)) {
        Slider(value = dragging ?: if (dur > 0) pos.toFloat() / dur else 0f, onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seekTo((it * dur).toLong()) }; dragging = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
            modifier = Modifier.semantics { contentDescription = "Playback position" })
        Row(Modifier.fillMaxWidth()) {
            Text(Fmt.clock(pos / 1000), style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.weight(1f))
            Text(Fmt.clock(dur / 1000), style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { val p = player.currentPosition; vm.launch { vm.repo.addBookmark(rec.id, p, "Mark at ${Fmt.clock(p / 1000)}") }; vm.say("Bookmarked ${Fmt.clock(p / 1000)}") }) {
                Icon(Icons.Outlined.BookmarkAdd, "Bookmark this moment", tint = Color.White)
            }
            IconButton(onClick = { player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0)) }) { Icon(Icons.Outlined.FastRewind, "Back 15 seconds", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0xFFDCEEE2)).clickable {
                if (player.isPlaying) { player.pause(); vm.launch { vm.repo.saveResume(rec.id, player.currentPosition) } } else player.play()
            }.semantics { contentDescription = if (playing) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
                Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, tint = Color(0xFF134A34), modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { player.seekTo(player.currentPosition + 15_000) }) { Icon(Icons.Outlined.FastForward, "Forward 15 seconds", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Box {
                OutlinedButton(onClick = { speedMenu = true }, contentPadding = PaddingValues(horizontal = 10.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.6f))) {
                    Text("${if (speed % 1f == 0f) speed.toInt() else speed}×", color = Color.White)
                }
                DropdownMenu(speedMenu, { speedMenu = false }) {
                    listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s -> DropdownMenuItem(text = { Text("${s}×") }, onClick = { speed = s; player.setPlaybackSpeed(s); speedMenu = false }) }
                }
            }
        }
        Text("Plays through your current output (speaker, headphones or Bluetooth).", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 6.dp))
    }
}
