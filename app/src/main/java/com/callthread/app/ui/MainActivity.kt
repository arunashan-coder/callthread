package com.callthread.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.callthread.app.security.AppLock
import com.callthread.app.ui.screens.*
import com.callthread.app.ui.theme.CallThreadTheme
import com.callthread.app.ui.theme.LocalTones
import androidx.compose.material.icons.outlined.*
import com.callthread.app.work.CallLogWatcher

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private lateinit var watcher: CallLogWatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        applySecureFlag()
        watcher = CallLogWatcher(applicationContext)
        handleIntent(intent)
        setContent {
            val prefsVersion by vm.prefs.version.collectAsStateWithLifecycle()
            val unlocked by AppLock.unlocked.collectAsStateWithLifecycle()
            LaunchedEffect(prefsVersion) { applySecureFlag() }
            CallThreadTheme(mode = vm.prefs.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        vm.prefs.lockEnabled && !unlocked -> LockScreen(onUnlock = { authenticate() }, onDisable = { vm.prefs.lockEnabled = false })
                        !vm.prefs.onboarded -> OnboardingScreen(vm)
                        else -> {
                            LaunchedEffect(Unit) {
                                if (vm.pendingShare.isNotEmpty()) { vm.importShared(vm.pendingShare); vm.pendingShare = emptyList() }
                                vm.pendingHistoryFile?.let { vm.importHistory(it); vm.pendingHistoryFile = null }
                            }
                            AppShell(vm)
                        }
                    }
                }
            }
        }
    }

    private fun applySecureFlag() {
        if (vm.prefs.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
        if (AppLock.unlocked.value || !vm.prefs.lockEnabled) {
            if (vm.pendingShare.isNotEmpty()) { vm.importShared(vm.pendingShare); vm.pendingShare = emptyList() }
            vm.pendingHistoryFile?.let { vm.importHistory(it); vm.pendingHistoryFile = null }
        }
    }

    /** Files shared into CallThread are queued until the app is unlocked; nothing is imported behind the lock. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val type = intent.type ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))?.toList() ?: emptyList()
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        if (type.startsWith("audio/")) vm.pendingShare = vm.pendingShare + uris
        else vm.pendingHistoryFile = uris.first()
        setIntent(Intent(this, MainActivity::class.java))
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground(vm.prefs.lockTimeoutSec)
        if (!vm.prefs.lockEnabled) AppLock.unlock()
        if (vm.prefs.onboarded && (vm.prefs.callLogEnabled || vm.prefs.contactsEnabled)) vm.syncNow("app opened")
        if (vm.prefs.callLogEnabled) watcher.start()
    }

    override fun onStop() {
        super.onStop()
        AppLock.onBackground()
        watcher.stop()
    }

    private fun authenticators(): Int =
        if (Build.VERSION.SDK_INT >= 30) BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        else BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticate(): Boolean = BiometricManager.from(this).canAuthenticate(authenticators()) == BiometricManager.BIOMETRIC_SUCCESS

    private fun authenticate() {
        if (!canAuthenticate()) { vm.say("Set a screen lock (PIN, pattern or fingerprint) in Android settings to protect CallThread."); return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { AppLock.unlock() }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock CallThread").setSubtitle("Your call history is private")
            .setAllowedAuthenticators(authenticators()).build())
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit, onDisable: () -> Unit) {
    val tones = LocalTones.current
    var askDisable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { onUnlock() }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        com.callthread.app.ui.components.BrandMark(64.dp)
        Spacer(Modifier.height(16.dp))
        Text("CallThread", style = MaterialTheme.typography.displaySmall, color = tones.brand)
        Spacer(Modifier.height(8.dp))
        Text("Locked. Your call history stays private until you unlock.", textAlign = TextAlign.Center, color = tones.muted)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Unlock") }
        TextButton(onClick = { askDisable = true }) { Text("No screen lock on this phone?") }
    }
    if (askDisable) AlertDialog(onDismissRequest = { askDisable = false }, title = { Text("Turn off the app lock?") },
        text = { Text("CallThread uses your phone's own screen lock (fingerprint, face or PIN). If none is set, you can turn the app lock off. Anyone holding your unlocked phone could then open your call history.") },
        confirmButton = { TextButton(onClick = { askDisable = false; onDisable() }) { Text("Turn off lock") } },
        dismissButton = { TextButton(onClick = { askDisable = false }) { Text("Keep it on") } })
}

/** Navigation shell. Cover screen: bottom bar, single pane. Unfolded (≥ 700 dp): navigation rail and list-detail panes. */
@Composable
fun AppShell(vm: AppViewModel) {
    val msg by vm.message.collectAsStateWithLifecycle()
    val busy by vm.repo.busy.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.consumeMessage() } }
    BackHandler(enabled = vm.stack.isNotEmpty() || vm.tab != Tab.HOME) { vm.back() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = { if (!wide) NavigationBar(containerColor = LocalTones.current.card, tonalElevation = 0.dp) { Tab.values().forEach { t -> NavigationBarItem(selected = vm.tab == t, onClick = { vm.selectTab(t) }, icon = { TabGlyph(t) }, label = { Text(t.label, textAlign = TextAlign.Center, maxLines = 2) },
                colors = NavigationBarItemDefaults.colors(selectedIconColor = LocalTones.current.brand, selectedTextColor = LocalTones.current.brand, unselectedIconColor = LocalTones.current.muted, unselectedTextColor = LocalTones.current.muted, indicatorColor = LocalTones.current.brandSoft)) } } },
        ) { pad ->
            Row(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).windowInsetsPadding(WindowInsets.statusBars)) {
                if (wide) NavigationRail(Modifier.fillMaxHeight(), containerColor = LocalTones.current.card, header = { com.callthread.app.ui.components.BrandMark(36.dp) }) {
                    Spacer(Modifier.height(8.dp))
                    Tab.values().forEach { t -> NavigationRailItem(selected = vm.tab == t, onClick = { vm.selectTab(t) }, icon = { TabGlyph(t) }, label = { Text(t.label, textAlign = TextAlign.Center, maxLines = 2) },
                        colors = NavigationRailItemDefaults.colors(selectedIconColor = LocalTones.current.brand, selectedTextColor = LocalTones.current.brand, unselectedIconColor = LocalTones.current.muted, unselectedTextColor = LocalTones.current.muted, indicatorColor = LocalTones.current.brandSoft)) }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (busy != null) LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = busy ?: "" })
                    Box(Modifier.weight(1f)) {
                        when (val s = vm.current) {
                            null -> when (vm.tab) {
                                Tab.HOME -> HomeScreen(vm, wide)
                                Tab.CALLS -> CallsScreen(vm, wide)
                                Tab.PEOPLE -> PeopleScreen(vm, wide)
                                Tab.ASK -> AskScreen(vm, wide)
                                Tab.MORE -> MoreScreen(vm)
                            }
                            is Screen.CallDetail -> CallDetailScreen(vm, s.id, onBack = { vm.back() })
                            is Screen.Person -> PersonScreen(vm, s.id, onBack = { vm.back() })
                            Screen.Organisations -> OrganisationsScreen(vm)
                            is Screen.Organisation -> OrganisationScreen(vm, s.id)
                            Screen.Recordings -> RecordingsScreen(vm, wide)
                            is Screen.Recording -> RecordingScreen(vm, s.id, onBack = { vm.back() })
                            Screen.FollowUps -> FollowUpsScreen(vm)
                            Screen.Reports -> ReportsScreen(vm)
                            Screen.Review -> ReviewScreen(vm)
                            Screen.Rules -> RulesScreen(vm)
                            Screen.Settings -> SettingsScreen(vm)
                            Screen.Diagnostics -> DiagnosticsScreen(vm)
                            Screen.Privacy -> PrivacyScreen(vm)
                            Screen.Backup -> BackupScreen(vm)
                            Screen.DataSources -> DataSourcesScreen(vm)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TabGlyph(t: Tab) {
    val icon = when (t) {
        Tab.HOME -> androidx.compose.material.icons.Icons.Outlined.Home
        Tab.CALLS -> androidx.compose.material.icons.Icons.Outlined.Call
        Tab.PEOPLE -> androidx.compose.material.icons.Icons.Outlined.Group
        Tab.ASK -> androidx.compose.material.icons.Icons.Outlined.AutoAwesome
        Tab.MORE -> androidx.compose.material.icons.Icons.Outlined.Menu
    }
    Icon(icon, contentDescription = null)
}
