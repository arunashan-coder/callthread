package com.callthread.app.data

import android.content.Context
import com.callthread.core.CallbackRules
import com.callthread.core.ClassifierSettings
import com.callthread.core.MatchTolerance
import com.callthread.core.PeriodPreset
import com.callthread.core.WorkHours
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId

/**
 * Non-sensitive preferences only (period choice, work hours, toggles). No names, numbers or call data
 * are stored here. Excluded from Android backup by data_extraction_rules.xml.
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("callthread_prefs", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    /** Bumps on every change so Compose screens recompose. */
    val version: StateFlow<Int> = _version

    private fun bump() { _version.value = _version.value + 1 }
    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String?) { sp.edit().putString(k, v).apply(); bump() }
    private fun putB(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply(); bump() }
    private fun putI(k: String, v: Int) { sp.edit().putInt(k, v).apply(); bump() }
    private fun putL(k: String, v: Long) { sp.edit().putLong(k, v).apply(); bump() }

    var userName: String get() = str("user_name", ""); set(v) = put("user_name", v)
    var onboarded: Boolean get() = sp.getBoolean("onboarded", false); set(v) = putB("onboarded", v)
    var demoMode: Boolean get() = sp.getBoolean("demo", false); set(v) = putB("demo", v)
    var callLogEnabled: Boolean get() = sp.getBoolean("calllog_enabled", false); set(v) = putB("calllog_enabled", v)
    var contactsEnabled: Boolean get() = sp.getBoolean("contacts_enabled", false); set(v) = putB("contacts_enabled", v)
    /** Earliest date to import from (epoch ms); 0 = everything Android still has. */
    var importFrom: Long get() = sp.getLong("import_from", 0L); set(v) = putL("import_from", v)

    var period: PeriodPreset
        get() = runCatching { PeriodPreset.valueOf(str("period", PeriodPreset.LAST_30.name)) }.getOrDefault(PeriodPreset.LAST_30)
        set(v) = put("period", v.name)
    var customStart: Long get() = sp.getLong("custom_start", 0L); set(v) = putL("custom_start", v)
    var customEnd: Long get() = sp.getLong("custom_end", 0L); set(v) = putL("custom_end", v)

    var workStartMin: Int get() = sp.getInt("work_start", 9 * 60 + 30); set(v) = putI("work_start", v)
    var workEndMin: Int get() = sp.getInt("work_end", 18 * 60 + 30); set(v) = putI("work_end", v)
    /** Bitmask Mon=1 ... Sun=64. Default Monday–Saturday. */
    var workdaysMask: Int get() = sp.getInt("workdays", 0b0111111); set(v) = putI("workdays", v)
    var holidays: String get() = str("holidays", ""); set(v) = put("holidays", v)
    var weekStart: DayOfWeek get() = DayOfWeek.of(sp.getInt("week_start", 1)); set(v) = putI("week_start", v.value)
    var zoneId: String get() = str("zone", ZoneId.systemDefault().id); set(v) = put("zone", v)

    var myOrganisations: String get() = str("my_orgs", ""); set(v) = put("my_orgs", v)
    var defaultAreaCode: String get() = str("area_code", ""); set(v) = put("area_code", v)
    var callbackWindowHours: Int get() = sp.getInt("cb_window", 24); set(v) = putI("cb_window", v)
    var inactiveDays: Int get() = sp.getInt("inactive_days", 45); set(v) = putI("inactive_days", v)
    var matchToleranceSec: Int get() = sp.getInt("match_tol", 120); set(v) = putI("match_tol", v)
    var recordingsTreeUri: String? get() = sp.getString("rec_tree", null); set(v) = put("rec_tree", v)
    var keepRecordingCopies: Boolean get() = sp.getBoolean("rec_copy", false); set(v) = putB("rec_copy", v)
    var simLabels: String get() = str("sim_labels", ""); set(v) = put("sim_labels", v)

    var lockEnabled: Boolean get() = sp.getBoolean("lock", true); set(v) = putB("lock", v)
    var lockTimeoutSec: Int get() = sp.getInt("lock_timeout", 60); set(v) = putI("lock_timeout", v)
    var secureScreen: Boolean get() = sp.getBoolean("secure_screen", true); set(v) = putB("secure_screen", v)
    var theme: String get() = str("theme", "system"); set(v) = put("theme", v)
    var notifyFollowUps: Boolean get() = sp.getBoolean("notify_followups", false); set(v) = putB("notify_followups", v)
    var notifyDigest: Boolean get() = sp.getBoolean("notify_digest", false); set(v) = putB("notify_digest", v)
    var quietStartMin: Int get() = sp.getInt("quiet_start", 21 * 60); set(v) = putI("quiet_start", v)
    var quietEndMin: Int get() = sp.getInt("quiet_end", 8 * 60); set(v) = putI("quiet_end", v)
    var transcriptionFlag: Boolean get() = sp.getBoolean("flag_transcription", false); set(v) = putB("flag_transcription", v)

    fun zone(): ZoneId = runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())

    fun workHours(): WorkHours = WorkHours(
        start = LocalTime.of(workStartMin / 60, workStartMin % 60),
        end = LocalTime.of((workEndMin / 60).coerceAtMost(23), if (workEndMin / 60 > 23) 59 else workEndMin % 60),
        workdays = DayOfWeek.values().filter { workdaysMask and (1 shl (it.value - 1)) != 0 }.toSet(),
        holidays = holidays.split(',', '\n').mapNotNull { runCatching { java.time.LocalDate.parse(it.trim()) }.getOrNull() }.toSet(),
    )

    fun classifierSettings() = ClassifierSettings(myOrganisations = myOrganisations.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() })
    fun callbackRules() = CallbackRules(windowHours = callbackWindowHours.toLong())
    fun matchTolerance() = MatchTolerance(startToleranceSec = matchToleranceSec.toLong())

    /** "phoneAccountId=Label" lines you entered; SIM names are shown only when you confirm them. */
    fun simLabelMap(): Map<String, String> = simLabels.lines().mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()

    fun clearAll() { sp.edit().clear().apply(); bump() }
}
