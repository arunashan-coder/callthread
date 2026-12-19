package com.callthread.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.callthread.app.ui.components.OutcomeBadge
import com.callthread.app.ui.components.Pill
import com.callthread.app.ui.theme.LocalTones
import com.callthread.core.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Dates {
    private val time = DateTimeFormatter.ofPattern("h:mm a")
    private val day = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
    private val short = DateTimeFormatter.ofPattern("d MMM")
    private val full = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm:ss a")
    fun time(t: Long, z: ZoneId): String = Instant.ofEpochMilli(t).atZone(z).format(time)
    fun day(t: Long, z: ZoneId): String = Instant.ofEpochMilli(t).atZone(z).format(day)
    fun short(t: Long, z: ZoneId): String = Instant.ofEpochMilli(t).atZone(z).format(short)
    fun full(t: Long, z: ZoneId): String = Instant.ofEpochMilli(t).atZone(z).format(full)
    fun relative(t: Long, now: Long = System.currentTimeMillis()): String {
        val d = (now - t) / 86_400_000L
        return when { d <= 0 -> "today"; d == 1L -> "yesterday"; d < 30 -> "$d days ago"; d < 365 -> "${d / 30} months ago"; else -> "${d / 365} years ago" }
    }
}

/** Opens the system dialer with the number filled in. CallThread never places a call itself. */
fun dial(context: Context, identityKey: String) {
    if (identityKey.startsWith("private") || identityKey.startsWith("unknown")) return
    val number = identityKey.removePrefix("short:").removePrefix("local:")
    try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))) } catch (e: ActivityNotFoundException) { }
}

fun openContact(context: Context, contactId: Long?, lookupKey: String?) {
    if (contactId == null) return
    val uri = if (lookupKey != null) ContactsContract.Contacts.getLookupUri(contactId, lookupKey) else Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, contactId.toString())
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (e: Exception) { }
}

/** Hands an unsaved number to the system contacts app to save. CallThread does not write contacts itself. */
fun addToContacts(context: Context, identityKey: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE)
            .putExtra(ContactsContract.Intents.Insert.PHONE, identityKey))
    } catch (e: Exception) { }
}

fun shareText(context: Context, title: String, text: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))
}

@Composable
fun CallRow(f: CallFact, zone: ZoneId, showDate: Boolean = false, selected: Boolean = false, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).then(if (selected) Modifier.padding(0.dp) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutcomeBadge(f.outcome)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, color = if (f.outcome == Outcome.MISSED) tones.missed else MaterialTheme.colorScheme.onSurface)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(f.outcome.label, f.organisation ?: Taxonomy.label(f.category).takeIf { f.isKnown }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (f.hasRecording) { Spacer(Modifier.width(6.dp)); Pill("● rec", tones.voicemail) }
                if (f.isVip) { Spacer(Modifier.width(6.dp)); Pill("VIP", tones.warn) }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(if (showDate) Dates.short(f.startedAt, zone) + " " + Dates.time(f.startedAt, zone) else Dates.time(f.startedAt, zone), style = MaterialTheme.typography.labelMedium, color = tones.muted)
            Text(when (f.connection) { Connection.CONNECTED -> Fmt.duration(f.durationSec); Connection.AMBIGUOUS -> "0s ?"; Connection.NOT_CONNECTED -> "–" },
                style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Category chooser (hierarchical). Passing null means "let rules and contact details decide". */
@Composable
fun CategoryPicker(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Choose category") }, text = {
        LazyColumn(Modifier.heightIn(max = 460.dp)) {
            item {
                Text("Automatic (rules and contact details)", Modifier.fillMaxWidth().clickable { onPick(null); onDismiss() }.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = if (current == null) FontWeight.Bold else FontWeight.Normal)
            }
            items(Taxonomy.tops()) { top ->
                Column {
                    Text(top.label, style = MaterialTheme.typography.labelLarge, color = LocalTones.current.teal, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    Taxonomy.leaves().filter { it.parent == top.key }.forEach { c ->
                        Text(c.label, Modifier.fillMaxWidth().clickable { onPick(c.key); onDismiss() }.padding(vertical = 9.dp, horizontal = 8.dp),
                            style = MaterialTheme.typography.bodyLarge, fontWeight = if (c.key == current) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
fun TextInputDialog(title: String, initial: String = "", label: String = "", multiline: Boolean = false, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(label) }, singleLine = !multiline, minLines = if (multiline) 3 else 1, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onDone(text.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
