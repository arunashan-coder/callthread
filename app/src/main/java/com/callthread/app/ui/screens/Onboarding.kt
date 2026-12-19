package com.callthread.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.callthread.app.sync.granted
import com.callthread.app.ui.AppViewModel
import com.callthread.app.ui.components.InfoBanner
import com.callthread.app.ui.components.SectionCard
import com.callthread.app.ui.theme.LocalTones

/**
 * First run. Nothing is requested until you choose a feature, and each request says why.
 * You can finish with no permissions at all (manual import or demo data).
 */
@Composable
fun OnboardingScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val tones = LocalTones.current
    var callLog by remember { mutableStateOf(ctx.granted(Manifest.permission.READ_CALL_LOG)) }
    var contacts by remember { mutableStateOf(ctx.granted(Manifest.permission.READ_CONTACTS)) }
    var denied by remember { mutableStateOf<String?>(null) }
    var range by remember { mutableStateOf(0) }
    var org by remember { mutableStateOf(vm.prefs.myOrganisations) }
    var name by remember { mutableStateOf(vm.prefs.userName) }
    val callLogLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> callLog = ok; if (!ok) denied = "call history" }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> contacts = ok; if (!ok) denied = "contacts" }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.pendingHistoryFile = uri }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.systemBars).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { com.callthread.app.ui.components.BrandMark(44.dp); Spacer(Modifier.width(12.dp)); Text("CallThread", style = MaterialTheme.typography.displaySmall, color = tones.brand) }
        Text("Every call has a story. Know whom you spoke to, when, for how long, why, and what needs your attention next.", style = MaterialTheme.typography.bodyLarge)
        InfoBanner("Private by design: this app has no internet permission. Your call history, contacts details and recordings stay on this phone, encrypted.")

        SectionCard("1. Call history from this phone") {
            Text("Reads Android's call log (read-only) to build your ledger. CallThread never edits or deletes the system call log, never places calls and does not replace your phone app.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            if (callLog) Text("Access granted", color = tones.ok) else Button(onClick = { callLogLauncher.launch(Manifest.permission.READ_CALL_LOG) }) { Text("Allow call history access") }
            Spacer(Modifier.height(8.dp))
            Text("Import from", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Everything available", "Last 12 months", "Last 3 months").forEachIndexed { i, l -> FilterChip(selected = range == i, onClick = { range = i }, label = { Text(l) }) }
            }
        }
        SectionCard("2. Names from your contacts") {
            Text("Matches numbers to saved names, company, job title and contact groups, which CallThread uses to suggest categories. Contact notes are not read. Nothing is sent anywhere.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            if (contacts) Text("Access granted", color = tones.ok) else OutlinedButton(onClick = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }) { Text("Allow contacts access") }
        }
        if (denied != null) InfoBanner(
            "Android did not grant $denied access. If no dialog appeared, this phone may treat CallThread as a sideloaded app: open App info, tap ⋮ › \"Allow restricted settings\", then allow the permission. You can also continue without it and import an exported history file.",
            color = tones.warn, action = "App info",
            onAction = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) })
        SectionCard("3. You and your organisation (optional)") {
            OutlinedTextField(name, { name = it }, label = { Text("Your first name, for the greeting") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Contacts whose company matches this are suggested as Internal. Separate several names with commas.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(org, { org = it }, label = { Text("e.g. Softlink") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        SectionCard("Other ways to start") {
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/*", "application/json", "text/csv", "text/comma-separated-values")) }, modifier = Modifier.fillMaxWidth()) { Text("Import a call-history file (CSV/JSON)") }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = {
                vm.prefs.demoMode = true; vm.prefs.onboarded = true
                vm.launch { vm.repo.loadDemo() }
            }, modifier = Modifier.fillMaxWidth()) { Text("Explore with fictional demo data") }
            Text("Demo data is clearly labelled and kept completely separate from your real ledger.", style = MaterialTheme.typography.bodySmall, color = tones.muted)
        }
        Button(onClick = {
            vm.prefs.callLogEnabled = callLog; vm.prefs.contactsEnabled = contacts; vm.prefs.myOrganisations = org; vm.prefs.userName = name.trim()
            vm.prefs.importFrom = when (range) { 1 -> System.currentTimeMillis() - 365L * 86_400_000L; 2 -> System.currentTimeMillis() - 92L * 86_400_000L; else -> 0L }
            vm.prefs.onboarded = true
            if (callLog || contacts) vm.syncNow("first import")
        }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(if (callLog) "Build my ledger" else "Continue") }
        Spacer(Modifier.height(20.dp))
    }
}
