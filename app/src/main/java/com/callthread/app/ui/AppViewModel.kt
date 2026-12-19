package com.callthread.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callthread.app.AppGraph
import com.callthread.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

enum class Tab(val label: String) { HOME("Home"), CALLS("Calls"), PEOPLE("People"), ASK("Ask"), MORE("More") }

sealed class Screen {
    data class CallDetail(val id: Long) : Screen()
    data class Person(val id: Long) : Screen()
    object Organisations : Screen()
    data class Organisation(val id: Long) : Screen()
    object Recordings : Screen()
    data class Recording(val id: Long) : Screen()
    object FollowUps : Screen()
    object Reports : Screen()
    object Review : Screen()
    object Rules : Screen()
    object Settings : Screen()
    object Diagnostics : Screen()
    object Privacy : Screen()
    object Backup : Screen()
    object DataSources : Screen()
}

enum class CallSort(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), LONGEST("Longest first"), SHORTEST("Shortest first") }
enum class CallGrouping(val label: String) { DATE("By date"), CONTACT("By contact") }

data class AskTurn(val question: String, val answer: AskAnswer, val extra: List<String> = emptyList())

/**
 * UI state that must survive rotation and fold/unfold (the Activity is recreated, the ViewModel is not):
 * selected tab, navigation stack, filters, selections, Ask history.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    val graph = AppGraph.get(application)
    val repo = graph.repo
    val prefs = graph.prefs

    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Screen>()
    var callsFilter by mutableStateOf(FactFilter())
    var callsUseGlobalPeriod by mutableStateOf(true)
    var callSort by mutableStateOf(CallSort.NEWEST)
    var callGrouping by mutableStateOf(CallGrouping.DATE)
    var selectedCallId by mutableStateOf<Long?>(null)
    var selectedPersonId by mutableStateOf<Long?>(null)
    var selectedRecordingId by mutableStateOf<Long?>(null)
    var peopleQuery by mutableStateOf("")
    var peopleSort by mutableStateOf(RankBy.RECENCY)
    var peopleCategory by mutableStateOf<String?>(null)
    val askTurns = mutableStateListOf<AskTurn>()
    var pendingShare: List<Uri> = emptyList()
    var pendingHistoryFile: Uri? = null

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    fun say(m: String) { _message.value = m }
    fun consumeMessage() { _message.value = null }

    val current: Screen? get() = stack.lastOrNull()

    fun open(s: Screen) { stack.add(s) }
    fun back(): Boolean = if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); true } else if (tab != Tab.HOME) { tab = Tab.HOME; true } else false
    fun selectTab(t: Tab) { stack.clear(); tab = t }

    fun zone(): ZoneId = prefs.zone()

    fun period(preset: PeriodPreset = prefs.period): Period {
        val zone = zone()
        val now = System.currentTimeMillis()
        val allFrom = repo.facts.value.minOfOrNull { it.startedAt } ?: now
        return Periods.resolve(preset, now, zone, prefs.weekStart,
            customStart = prefs.customStart.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() },
            customEndInclusive = prefs.customEnd.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() },
            allFrom = allFrom)
    }

    /** Filter actually applied in the Calls ledger. */
    fun effectiveCallsFilter(): FactFilter = if (callsUseGlobalPeriod) callsFilter.copy(period = period()) else callsFilter

    /** Dashboard tiles and charts drill into the ledger with exactly the filter that produced the number. */
    fun drill(filter: FactFilter) {
        val p = filter.period
        if (p == null || p == period()) { callsUseGlobalPeriod = true; callsFilter = filter.copy(period = null) }
        else { callsUseGlobalPeriod = false; callsFilter = filter }
        selectedCallId = null
        stack.clear(); tab = Tab.CALLS
    }

    fun openCall(id: Long, wide: Boolean) { if (wide && tab == Tab.CALLS && stack.isEmpty()) selectedCallId = id else open(Screen.CallDetail(id)) }
    fun openPerson(id: Long, wide: Boolean) { if (wide && tab == Tab.PEOPLE && stack.isEmpty()) selectedPersonId = id else open(Screen.Person(id)) }

    fun openIdentity(identityKey: String, wide: Boolean) = viewModelScope.launch {
        val id = repo.personForIdentity(identityKey)
        openPerson(id, wide)
    }

    fun syncNow(reason: String = "manual") = viewModelScope.launch {
        val r = repo.syncNow(reason)
        say(r.error ?: buildString {
            append(if (r.added == 0) "Up to date" else "${r.added} new call${if (r.added == 1) "" else "s"}")
            if (r.duplicates > 0) append(", ${r.duplicates} already present")
            if (r.flagged > 0) append(", ${r.flagged} to review")
            if (r.markedMissing > 0) append(", ${r.markedMissing} no longer in system log (kept)")
        })
    }

    fun ask(question: String) {
        val q0 = AskParser.parse(question, repo.entityIndex())
        // Follow-up questions inherit the previous period when they do not name one.
        val prev = askTurns.lastOrNull()?.answer?.query
        val q = if (prev != null && q0.preset == null && q0.lastNDays == null && q0.intent != AskIntent.UNSUPPORTED && q0.assumptions.any { it.startsWith("No time period") })
            q0.copy(preset = prev.preset, lastNDays = prev.lastNDays, assumptions = q0.assumptions.filterNot { it.startsWith("No time period") } + "Same period as your previous question")
        else q0
        val facts = repo.facts.value
        val a = AskEngine.answer(q, facts, System.currentTimeMillis(), zone(), prefs.workHours(), repo.chains.value)
        val extra = mutableListOf<String>()
        val answer = when (q.intent) {
            AskIntent.SEARCH_TEXT -> {
                val term = q.searchText?.lowercase()?.trim().orEmpty()
                val notes = repo.notes.value.filter { term.isNotEmpty() && it.text.lowercase().contains(term) }
                notes.forEach { n -> extra += "Note: “${n.text.take(160)}”" }
                val ids = notes.mapNotNull { it.callId }.toSet()
                a.copy(headline = if (notes.isEmpty()) "No notes mention “${q.searchText}”. Transcripts are not enabled in this version, so only your notes were searched."
                    else "${notes.size} note${if (notes.size > 1) "s" else ""} mention “${q.searchText}”.",
                    definition = "Exact text match in your call and contact notes. No transcripts exist yet (Phase 3).", facts = facts.filter { it.id in ids })
            }
            AskIntent.FOLLOWUPS_FOR -> {
                val pid = q.filter.personIds.firstOrNull()
                val lastConnected = facts.filter { pid != null && it.personId == pid && it.isConnected }.maxByOrNull { it.startedAt }
                val list = repo.followUps.value.filter { f -> (pid == null || f.personId == pid) && (lastConnected == null || f.createdAt >= lastConnected.startedAt) }
                list.forEach { extra += "${it.title} · ${it.status.lowercase()}" + (it.dueAt?.let { d -> " · due ${Instant.ofEpochMilli(d).atZone(zone()).toLocalDate()}" } ?: "") }
                a.copy(headline = when {
                    pid == null -> "Name a person to see the follow-ups after your last conversation with them."
                    list.isEmpty() -> "No follow-ups recorded after your last connected call with ${q.entityName}."
                    else -> "${list.size} follow-up${if (list.size > 1) "s" else ""} recorded after your last connected call with ${q.entityName}."
                }, definition = "Follow-ups you created (or approved) since the most recent connected call. AI-drafted actions are not enabled in this version.",
                    facts = listOfNotNull(lastConnected))
            }
            else -> a
        }
        askTurns.add(AskTurn(question, answer, extra))
    }

    fun importShared(uris: List<Uri>) = viewModelScope.launch {
        val r = repo.importRecordings(uris, "SHARE")
        say("Recordings: ${r.imported} imported, ${r.duplicates} already in library" + (if (r.autoLinked > 0) ", ${r.autoLinked} linked" else "") +
            (if (r.candidates > 0) ", ${r.candidates} need your review" else "") + (if (r.unsupported > 0) ", ${r.unsupported} not audio" else ""))
    }

    fun importHistory(uri: Uri) = viewModelScope.launch {
        try {
            val r = repo.importHistoryFile(uri)
            say("Imported ${r.added} calls, ${r.duplicates} duplicates skipped" + (if (r.flagged > 0) ", ${r.flagged} to review" else "") + (if (r.problems.isNotEmpty()) ", ${r.problems.size} rows could not be read" else ""))
        } catch (e: Exception) { say("Could not import this file: ${e.javaClass.simpleName}") }
    }

    fun launch(block: suspend () -> Unit) = viewModelScope.launch { try { block() } catch (e: Exception) { say("Something went wrong: ${e.message ?: e.javaClass.simpleName}") } }
}
