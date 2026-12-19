package com.callthread.core

import java.time.DayOfWeek
import java.time.ZoneId

/**
 * One filter model shared by the ledger, dashboard drill-downs, reports and Ask CallThread.
 * Because every surface filters the same [CallFact] list with the same code, a number on the
 * dashboard always equals the row count you see when you tap it.
 */
data class FactFilter(
    val period: Period? = null,
    val outcomes: Set<Outcome> = emptySet(),
    val direction: Direction? = null,
    val connectedOnly: Boolean = false,
    val categories: Set<String> = emptySet(),      // leaf or top-level keys
    val personIds: Set<Long> = emptySet(),
    val identityKeys: Set<String> = emptySet(),
    val organisationIds: Set<Long> = emptySet(),
    val minDurationSec: Long? = null,
    val maxDurationSec: Long? = null,
    val afterHoursOnly: Boolean = false,
    val workHoursOnly: Boolean = false,
    val hasRecording: Boolean? = null,
    val sources: Set<Source> = emptySet(),
    val sim: String? = null,
    val text: String? = null,
    val knownOnly: Boolean? = null,
    val vipOnly: Boolean = false,
) {
    fun matches(f: CallFact, work: WorkHours, zone: ZoneId): Boolean {
        if (period != null && f.startedAt !in period) return false
        if (outcomes.isNotEmpty() && f.outcome !in outcomes) return false
        if (direction != null && f.direction != direction) return false
        if (connectedOnly && !f.isConnected) return false
        if (categories.isNotEmpty() && categories.none { c -> f.category == c || Taxonomy.topOf(f.category) == c }) return false
        if (personIds.isNotEmpty() && f.personId !in personIds) return false
        if (identityKeys.isNotEmpty() && f.identityKey !in identityKeys) return false
        if (organisationIds.isNotEmpty() && f.organisationId !in organisationIds) return false
        if (minDurationSec != null && f.durationSec < minDurationSec) return false
        if (maxDurationSec != null && f.durationSec > maxDurationSec) return false
        if (afterHoursOnly && work.isWorkTime(f.startedAt, zone)) return false
        if (workHoursOnly && !work.isWorkTime(f.startedAt, zone)) return false
        if (hasRecording != null && f.hasRecording != hasRecording) return false
        if (sources.isNotEmpty() && f.source !in sources) return false
        if (sim != null && f.simLabel != sim) return false
        if (knownOnly != null && f.isKnown != knownOnly) return false
        if (vipOnly && !f.isVip) return false
        if (!text.isNullOrBlank()) {
            val q = text.trim().lowercase()
            val digits = q.filter { it.isDigit() }
            val hit = f.displayName.lowercase().contains(q) || (f.organisation?.lowercase()?.contains(q) == true) ||
                (digits.length >= 3 && f.identityKey.contains(digits)) || Taxonomy.label(f.category).lowercase().contains(q)
            if (!hit) return false
        }
        return true
    }

    fun apply(facts: List<CallFact>, work: WorkHours, zone: ZoneId) = facts.filter { matches(it, work, zone) }

    fun describe(): String {
        val parts = mutableListOf<String>()
        period?.let { parts += it.label }
        if (outcomes.isNotEmpty()) parts += outcomes.joinToString("/") { it.label }
        direction?.let { parts += it.name.lowercase() }
        if (connectedOnly) parts += "connected"
        if (categories.isNotEmpty()) parts += categories.joinToString("/") { Taxonomy.label(it) }
        if (afterHoursOnly) parts += "after hours"
        if (workHoursOnly) parts += "work hours"
        minDurationSec?.let { parts += "≥ ${Fmt.duration(it)}" }
        maxDurationSec?.let { parts += "≤ ${Fmt.duration(it)}" }
        if (hasRecording == true) parts += "with recording"
        if (!text.isNullOrBlank()) parts += "\"$text\""
        if (vipOnly) parts += "VIP"
        return parts.joinToString(" · ").ifEmpty { "All calls" }
    }
}

enum class RankBy(val label: String) { ATTEMPTS("Call events"), CONNECTED("Connected calls"), MISSED("Missed calls"), DURATION("Talk time"), RECENCY("Most recent") }

data class ContactStat(
    val identity: String, val personId: Long?, val name: String, val category: String,
    val events: Int, val connected: Int, val missed: Int, val incoming: Int, val outgoing: Int,
    val talkSec: Long, val lastAt: Long, val firstAt: Long, val longestSec: Long,
)

data class Breakdown(val key: String, val label: String, val events: Int, val talkSec: Long)

data class Dashboard(
    val period: Period,
    val events: Int,
    val incomingAttempts: Int,
    val answeredIncoming: Int,
    val incomingZeroDuration: Int,
    val outgoingEvents: Int,
    val outgoingConnected: Int,
    val outgoingZeroDuration: Int,
    val missed: Int,
    val rejected: Int,
    val blocked: Int,
    val voicemail: Int,
    val otherOutcome: Int,
    val connectedCalls: Int,
    val talkSec: Long,
    val avgConnectedSec: Long,
    val longest: CallFact?,
    val uniqueNumbers: Int,
    val uniquePeople: Int,
    val firstObservedNumbers: Int,
    val knownEvents: Int,
    val unknownEvents: Int,
    /** missed ÷ incoming attempts (missed + rejected + answered + voicemail + other incoming). */
    val missedRate: Double,
    val prevEvents: Int,
    val prevTalkSec: Long,
    val workTalkSec: Long,
    val afterHoursTalkSec: Long,
    val workEvents: Int,
    val afterHoursEvents: Int,
    val hourly: IntArray,                 // 24 buckets, events
    val heatmap: Array<IntArray>,         // [dayOfWeek 0=Mon][hour] events
    val daily: List<Pair<Long, Long>>,    // day start → talk seconds
    val dailyEvents: List<Pair<Long, Int>>,
    val peakHour: Int?,
    val peakDay: DayOfWeek?,
    val byCategoryTop: List<Breakdown>,
    val byCategoryLeaf: List<Breakdown>,
    val byOrganisation: List<Breakdown>,
    val bySim: List<Breakdown>,
    val durationBuckets: List<Breakdown>,
) {
    val eventsChangePct: Double? get() = if (prevEvents == 0) null else (events - prevEvents) * 100.0 / prevEvents
    val talkChangePct: Double? get() = if (prevTalkSec == 0L) null else (talkSec - prevTalkSec) * 100.0 / prevTalkSec
}

object Analytics {
    val durationBucketDefs: List<Triple<String, Long, Long>> = listOf(
        Triple("Under 1 min", 1L, 59L), Triple("1–5 min", 60L, 299L), Triple("5–15 min", 300L, 899L),
        Triple("15–30 min", 900L, 1799L), Triple("30 min +", 1800L, Long.MAX_VALUE),
    )

    /**
     * Computes the dashboard for [period]. [all] is the full ledger (needed for previous-period
     * comparison and first-observed detection); nothing outside [period] is mixed into period figures.
     */
    fun dashboard(all: List<CallFact>, period: Period, work: WorkHours, zone: ZoneId, base: FactFilter = FactFilter()): Dashboard {
        val inP = base.copy(period = period).apply(all, work, zone)
        val prevP = Periods.previous(period)
        val inPrev = base.copy(period = prevP).apply(all, work, zone)
        val firstSeen = HashMap<String, Long>()
        for (f in all) { val c = firstSeen[f.identityKey]; if (c == null || f.startedAt < c) firstSeen[f.identityKey] = f.startedAt }

        val incoming = inP.filter { it.direction == Direction.INCOMING }
        val outgoing = inP.filter { it.outcome == Outcome.OUTGOING }
        val connected = inP.filter { it.isConnected }
        val talk = connected.sumOf { it.durationSec }
        val hourly = IntArray(24)
        val heat = Array(7) { IntArray(24) }
        val dailyTalk = sortedMapOf<Long, Long>()
        val dailyEv = sortedMapOf<Long, Int>()
        var workTalk = 0L; var afterTalk = 0L; var workEv = 0; var afterEv = 0
        for (f in inP) {
            val z = Periods.zoned(f.startedAt, zone)
            hourly[z.hour]++
            heat[z.dayOfWeek.value - 1][z.hour]++
            val day = Periods.startOf(z.toLocalDate(), zone)
            dailyTalk[day] = (dailyTalk[day] ?: 0L) + f.talkSec
            dailyEv[day] = (dailyEv[day] ?: 0) + 1
            if (work.isWorkTime(f.startedAt, zone)) { workTalk += f.talkSec; workEv++ } else { afterTalk += f.talkSec; afterEv++ }
        }
        val dayTotals = IntArray(7) { d -> heat[d].sum() }
        val peakHour = if (inP.isEmpty()) null else hourly.indices.maxByOrNull { hourly[it] }
        val peakDay = if (inP.isEmpty()) null else DayOfWeek.of((dayTotals.indices.maxByOrNull { dayTotals[it] } ?: 0) + 1)

        fun breakdown(keyOf: (CallFact) -> String?, labelOf: (String) -> String) =
            inP.groupBy { keyOf(it) ?: "–" }.map { (k, l) -> Breakdown(k, if (k == "–") "Not set" else labelOf(k), l.size, l.sumOf { it.talkSec }) }
                .sortedWith(compareByDescending<Breakdown> { it.talkSec }.thenByDescending { it.events })

        val buckets = durationBucketDefs.map { (label, lo, hi) ->
            val l = connected.filter { it.durationSec in lo..hi }
            Breakdown(label, label, l.size, l.sumOf { it.durationSec })
        }

        return Dashboard(
            period = period,
            events = inP.size,
            incomingAttempts = incoming.size,
            answeredIncoming = incoming.count { it.outcome == Outcome.INCOMING && it.isConnected },
            incomingZeroDuration = incoming.count { it.outcome == Outcome.INCOMING && it.durationSec == 0L },
            outgoingEvents = outgoing.size,
            outgoingConnected = outgoing.count { it.isConnected },
            outgoingZeroDuration = outgoing.count { it.durationSec == 0L },
            missed = inP.count { it.outcome == Outcome.MISSED },
            rejected = inP.count { it.outcome == Outcome.REJECTED },
            blocked = inP.count { it.outcome == Outcome.BLOCKED },
            voicemail = inP.count { it.outcome == Outcome.VOICEMAIL },
            otherOutcome = inP.count { it.outcome == Outcome.OTHER || it.outcome == Outcome.ANSWERED_EXTERNALLY },
            connectedCalls = connected.size,
            talkSec = talk,
            avgConnectedSec = if (connected.isEmpty()) 0 else talk / connected.size,
            longest = connected.maxByOrNull { it.durationSec },
            uniqueNumbers = inP.map { it.identityKey }.filter { !it.startsWith("private") && !it.startsWith("unknown") }.toSet().size,
            uniquePeople = inP.mapNotNull { it.personId }.toSet().size,
            firstObservedNumbers = inP.map { it.identityKey }.toSet().count { k -> (firstSeen[k] ?: Long.MAX_VALUE) in period },
            knownEvents = inP.count { it.isKnown },
            unknownEvents = inP.count { !it.isKnown },
            missedRate = if (incoming.isEmpty()) 0.0 else inP.count { it.outcome == Outcome.MISSED } * 1.0 / incoming.size,
            prevEvents = inPrev.size,
            prevTalkSec = inPrev.sumOf { it.talkSec },
            workTalkSec = workTalk, afterHoursTalkSec = afterTalk, workEvents = workEv, afterHoursEvents = afterEv,
            hourly = hourly, heatmap = heat,
            daily = dailyTalk.entries.map { it.key to it.value },
            dailyEvents = dailyEv.entries.map { it.key to it.value },
            peakHour = peakHour, peakDay = peakDay,
            byCategoryTop = breakdown({ Taxonomy.topOf(it.category) }, { Taxonomy.label(it) }),
            byCategoryLeaf = breakdown({ it.category }, { Taxonomy.label(it) }),
            byOrganisation = breakdown({ it.organisationId?.toString() }, { k -> inP.firstOrNull { it.organisationId?.toString() == k }?.organisation ?: k }),
            bySim = breakdown({ it.simLabel }, { it }),
            durationBuckets = buckets,
        )
    }

    /** Per-contact statistics; identity is the person when known, otherwise the number. */
    fun contacts(facts: List<CallFact>): List<ContactStat> =
        facts.groupBy { Callbacks.identityOf(it) }.map { (id, l) ->
            val latest = l.maxByOrNull { it.startedAt }!!
            ContactStat(
                identity = id, personId = latest.personId, name = latest.displayName, category = latest.category,
                events = l.size, connected = l.count { it.isConnected }, missed = l.count { it.outcome == Outcome.MISSED },
                incoming = l.count { it.direction == Direction.INCOMING }, outgoing = l.count { it.outcome == Outcome.OUTGOING },
                talkSec = l.sumOf { it.talkSec }, lastAt = latest.startedAt, firstAt = l.minOf { it.startedAt },
                longestSec = l.filter { it.isConnected }.maxOfOrNull { it.durationSec } ?: 0,
            )
        }

    fun top(stats: List<ContactStat>, by: RankBy, n: Int = 10): List<ContactStat> = when (by) {
        RankBy.ATTEMPTS -> stats.sortedWith(compareByDescending<ContactStat> { it.events }.thenByDescending { it.talkSec })
        RankBy.CONNECTED -> stats.sortedWith(compareByDescending<ContactStat> { it.connected }.thenByDescending { it.talkSec })
        RankBy.MISSED -> stats.filter { it.missed > 0 }.sortedWith(compareByDescending<ContactStat> { it.missed }.thenByDescending { it.lastAt })
        RankBy.DURATION -> stats.sortedWith(compareByDescending<ContactStat> { it.talkSec }.thenByDescending { it.events })
        RankBy.RECENCY -> stats.sortedByDescending { it.lastAt }
    }.take(n)

    /**
     * Contacts whose last call is older than [thresholdDays] among [candidates] (VIPs, prospects...).
     * Neutral by design: it reports elapsed time, not relationship quality.
     */
    fun inactive(stats: List<ContactStat>, now: Long, thresholdDays: Long): List<ContactStat> =
        stats.filter { now - it.lastAt > thresholdDays * 86_400_000L }.sortedBy { it.lastAt }

    /** Transparent anomaly hints with minimum samples. Every hint says what baseline it used. */
    data class Hint(val title: String, val detail: String, val factIds: List<Long>)

    fun hints(all: List<CallFact>, period: Period, zone: ZoneId, minSamples: Int = 20): List<Hint> {
        val out = mutableListOf<Hint>()
        val inP = all.filter { it.startedAt in period }
        // Repeated attempts: 3+ missed from one identity within 24h inside the period.
        inP.filter { it.outcome == Outcome.MISSED }.groupBy { Callbacks.identityOf(it) }.forEach { (_, l) ->
            val s = l.sortedBy { it.startedAt }
            for (i in s.indices) {
                val win = s.filter { it.startedAt >= s[i].startedAt && it.startedAt - s[i].startedAt <= 86_400_000L }
                if (win.size >= 3) {
                    out += Hint("Repeated attempts", "${s[i].displayName} tried ${win.size} times within 24 hours (missed).", win.map { it.id }); break
                }
            }
        }
        // Unusually long calls: longer than the 95th percentile of your connected calls (needs minSamples).
        val history = all.filter { it.isConnected && it.startedAt < period.start }.map { it.durationSec }.sorted()
        if (history.size >= minSamples) {
            val p95 = history[(history.size * 95 / 100).coerceAtMost(history.size - 1)]
            inP.filter { it.isConnected && it.durationSec > p95 && it.durationSec >= 600 }.take(5).forEach {
                out += Hint("Unusually long call", "${it.displayName}: ${Fmt.duration(it.durationSec)} (95% of your earlier connected calls were under ${Fmt.duration(p95)}).", listOf(it.id))
            }
        }
        // Volume: this period vs previous equal-length period, only with enough samples.
        val prev = all.count { it.startedAt in Periods.previous(period) }
        if (prev >= minSamples && inP.size >= minSamples) {
            val ch = (inP.size - prev) * 100 / prev
            if (ch >= 50 || ch <= -50) out += Hint("Call volume changed", "${inP.size} events vs $prev in the previous equal period (${if (ch > 0) "+" else ""}$ch%).", emptyList())
        }
        return out
    }
}

object Fmt {
    fun duration(sec: Long): String {
        if (sec <= 0) return "0s"
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return when { h > 0 -> "${h}h ${m}m"; m > 0 -> if (s == 0L) "${m}m" else "${m}m ${s}s"; else -> "${s}s" }
    }
    fun clock(sec: Long): String { val m = sec / 60; val s = sec % 60; return if (m >= 60) "%d:%02d:%02d".format(m / 60, m % 60, s) else "%d:%02d".format(m, s) }
    fun pct(v: Double) = "%.0f%%".format(v * 100)
    fun bytes(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024L * 1024 -> "%.0f KB".format(b / 1024.0)
        b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
        else -> "%.2f GB".format(b / 1073741824.0)
    }
}
