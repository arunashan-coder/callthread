package com.callthread.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val shown = when (tab) { 1 -> recs.filter { it.id in linkedIds }; 2 -> recs.filter { it.id !in linkedIds }; 3 -> recs.filter { it.id in candidateIds }; 4 -> recs.filter { it.status != "AVAILABLE" }; else -> recs }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(if (wide) 0.45f else 1f)) {
            ScreenHeader("Recordings", subtitle = "${recs.size} files · ${linkedIds.size} linked · private copies ${Fmt.bytes(vm.repo.recordingStorageBytes())}", onBack = { vm.back() })
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoBanner("Importing organises recordings your phone app already made. It does not record future calls. Record only where the law and the other person's consent allow.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pick.launch(arrayOf("audio/*")) }) { Text("Add files") }
                    OutlinedButton(onClick = { folder.launch(null) }) { Text(if (vm.prefs.recordingsTreeUri == null) "Choose folder" else "Change folder") }
                    if (vm.prefs.recordingsTreeUri != null) TextButton(onClick = { vm.launch { val r = vm.repo.scanRecordingsFolder(); vm.say("${r.imported} new recordings" + (r.errors.firstOrNull()?.let { ". $it" } ?: "")) } }) { Text("Rescan") }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(16.dp, 8.dp)) {
                items(listOf("All", "Linked", "Unlinked", "Needs review", "Missing").withIndex().toList()) { (i, l) -> FilterChip(tab == i, { tab = i }, label = { Text(l) }) }
            }
            if (shown.isEmpty()) EmptyState("No recordings here", "Share recordings to CallThread from your phone app or file manager, add files, or choose the folder where your phone saves call recordings.")
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { r ->
                    val link = links.firstOrNull { it.recordingId == r.id && (it.status == "CONFIRMED" || it.status == "AUTO") }
                    val call = link?.let { l -> facts.firstOrNull { it.id == l.callId } }
                    Row(Modifier.fillMaxWidth().clickable { if (wide) vm.selectedRecordingId = r.id else vm.open(Screen.Recording(r.id)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("▶", color = if (r.status == "AVAILABLE") tones.voicemail else tones.muted, fontSize = 18.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(call?.displayName ?: r.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(Dates.full(r.fileModifiedAt ?: r.importedAt, zone), r.audioDurationSec?.let { Fmt.duration(it) },
                                when { call != null -> null; r.id in candidateIds -> "needs review"; else -> "unlinked" }, r.status.takeIf { it != "AVAILABLE" }?.lowercase()).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 1)
                        }
                    }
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
    val zone = vm.zone()
    val rec = recs.firstOrNull { it.id == id } ?: run { Column { ScreenHeader("Recording", onBack = onBack); EmptyState("Not found", "It may have been removed.") }; return }
    val bookmarks by remember(id) { vm.repo.bookmarks(id) }.collectAsStateWithLifecycle(emptyList<RecordingBookmarkEntity>())
    var uri by remember(id) { mutableStateOf<Uri?>(null) }
    var checked by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) { uri = vm.repo.playableUri(rec); checked = true }
    var confirmLocal by remember { mutableStateOf(false) }
    var confirmOriginal by remember { mutableStateOf(false) }
    var followDialog by remember { mutableStateOf(false) }
    val recLinks = links.filter { it.recordingId == id && it.status != "REJECTED" }.sortedByDescending { it.confidence }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(rec.displayName, subtitle = "${rec.audioDurationSec?.let { Fmt.duration(it) } ?: "Length unknown"} · ${rec.sizeBytes?.let { Fmt.bytes(it) } ?: ""}", onBack = onBack)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val u = uri
            if (u != null) Player(vm, rec, u, bookmarks)
            else if (checked) InfoBanner("This file can no longer be opened (moved, deleted or access revoked). Re-import it or choose the folder again. Its links and notes are kept.", tones.warn)
            SectionCard("Linked call") {
                if (recLinks.isEmpty()) Text("Not linked. Use \"Link to a call\" from the call's detail screen, or wait for the next match.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                recLinks.forEach { l ->
                    val c = facts.firstOrNull { it.id == l.callId }
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { if (c != null) vm.open(Screen.CallDetail(c.id)) }) {
                                Text(c?.let { "${it.displayName} · ${Dates.full(it.startedAt, zone)} · ${Fmt.duration(it.durationSec)}" } ?: "Call no longer in ledger", style = MaterialTheme.typography.bodyMedium)
                                Text("${when (l.status) { "AUTO" -> "Linked automatically"; "CONFIRMED" -> "Confirmed"; else -> "Suggested" }} · confidence ${(l.confidence * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = tones.muted)
                            }
                        }
                        l.reasons.lines().forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = tones.muted) }
                        Row {
                            if (l.status != "CONFIRMED") TextButton(onClick = { vm.launch { vm.repo.confirmLink(l.id, id, exclusive = true) } }) { Text("Confirm") }
                            TextButton(onClick = { vm.launch { vm.repo.rejectLink(l.id) } }) { Text(if (l.status == "CANDIDATE") "Not this call" else "Unlink") }
                        }
                    }
                }
            }
            SectionCard("File") {
                KeyValue("Imported", Dates.full(rec.importedAt, zone), when (rec.importSource) { "SHARE" -> "Shared into CallThread"; "FOLDER" -> "From your chosen folder"; else -> "Picked by you" })
                KeyValue("Storage", if (rec.localCopyPath != null) "Private copy inside CallThread" else "Original file (CallThread keeps a reference)", "Protected by Android's device encryption")
                KeyValue("Checksum", rec.sha256.take(16) + "…", "Used to detect exact duplicates")
                KeyValue("Status", rec.status.lowercase())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { followDialog = true }) { Text("Follow-up") }
                if (rec.localCopyPath == null) OutlinedButton(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(rec.mimeType ?: "audio/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(rec.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share recording"))
                }) { Text("Share…") }
                OutlinedButton(onClick = { confirmLocal = true }) { Text("Remove from CallThread") }
                if (rec.localCopyPath == null && rec.importSource != "SHARE") TextButton(onClick = { confirmOriginal = true }) { Text("Delete original file", color = MaterialTheme.colorScheme.error) }
            }
            Text("Transcription and summaries are not enabled in this version. When added, they will be optional, on-device first, and every draft will need your approval.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmLocal) ConfirmDialog("Remove from CallThread?", "Removes the recording, its links and any private copy from CallThread. The original file on your phone is not touched.", "Remove", onDismiss = { confirmLocal = false }) {
        vm.launch { vm.repo.deleteRecordingLocal(rec); vm.back() }
    }
    if (confirmOriginal) ConfirmDialog("Delete the original file?", "This permanently deletes \"${rec.displayName}\" from your phone's storage, not just from CallThread. It cannot be undone.", "Delete permanently", danger = true, onDismiss = { confirmOriginal = false }) {
        vm.launch { if (vm.repo.deleteRecordingOriginal(rec)) { vm.say("Original deleted"); vm.back() } else vm.say("This storage location does not allow CallThread to delete the file") }
    }
    if (followDialog) FollowUpDialog(vm, null, recLinks.firstOrNull()?.let { l -> facts.firstOrNull { it.id == l.callId }?.personId }, recLinks.firstOrNull()?.callId, null, "Follow up on recording") { followDialog = false }
}

@Composable
private fun Player(vm: AppViewModel, rec: RecordingEntity, uri: Uri, bookmarks: List<RecordingBookmarkEntity>) {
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
    var dragging by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(player) { onDispose { val p = player.currentPosition; vm.launch { vm.repo.saveResume(rec.id, p) }; player.release() } }
    LaunchedEffect(player) { while (true) { pos = player.currentPosition; dur = player.duration.coerceAtLeast(0); playing = player.isPlaying; delay(250) } }
    SectionCard(null) {
        Slider(value = dragging ?: if (dur > 0) pos.toFloat() / dur else 0f, onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seekTo((it * dur).toLong()) }; dragging = null },
            modifier = Modifier.semantics { contentDescription = "Playback position" })
        Row(Modifier.fillMaxWidth()) {
            Text(Fmt.clock(pos / 1000), style = MaterialTheme.typography.labelMedium, color = tones.muted, modifier = Modifier.weight(1f))
            Text("-" + Fmt.clock(((dur - pos).coerceAtLeast(0)) / 1000), style = MaterialTheme.typography.labelMedium, color = tones.muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }) { Text("−10s") }
            FilledIconButton(onClick = { if (player.isPlaying) { player.pause(); vm.launch { vm.repo.saveResume(rec.id, player.currentPosition) } } else player.play() },
                modifier = Modifier.size(60.dp).semantics { contentDescription = if (playing) "Pause" else "Play" }) { Text(if (playing) "❚❚" else "▶", fontSize = 22.sp) }
            TextButton(onClick = { player.seekTo(player.currentPosition + 10_000) }) { Text("+10s") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s -> FilterChip(speed == s, { speed = s; player.setPlaybackSpeed(s) }, label = { Text("${s}×") }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bookmarks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { val p = player.currentPosition; vm.launch { vm.repo.addBookmark(rec.id, p, "Mark at ${Fmt.clock(p / 1000)}") } }) { Text("+ Bookmark here") }
        }
        bookmarks.forEach { b ->
            Row(Modifier.fillMaxWidth().clickable { player.seekTo(b.positionMs) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.clock(b.positionMs / 1000), style = MaterialTheme.typography.labelLarge, color = tones.teal); Spacer(Modifier.width(10.dp))
                Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.launch { vm.repo.deleteBookmark(b.id) } }) { Text("✕") }
            }
        }
        Text("Plays through your current output (speaker, headphones or Bluetooth). Playback never starts on its own.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
    }
}
