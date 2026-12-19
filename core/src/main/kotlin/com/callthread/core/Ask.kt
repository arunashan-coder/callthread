package com.callthread.core

import java.time.ZoneId

/**
 * Ask CallThread. A question is parsed locally into a typed, allowlisted [AskQuery]; figures are then
 * computed by the same deterministic code as the dashboard (no SQL is ever generated from text, and no
 * model invents numbers). If the parser is unsure it says what it assumed, or asks you to rephrase.
 */
enum class AskIntent { TOP_CONTACTS, COUNT_WITH, LIST_CALLS, INACTIVE, PENDING_CALLBACKS, TALK_TIME, COMPARE_CATEGORIES, SEARCH_TEXT, FOLLOWUPS_FOR, UNSUPPORTED }

data class AskQuery(
    val intent: AskIntent,
    val preset: PeriodPreset? = null,
    val lastNDays: Int? = null,
    val filter: FactFilter = FactFilter(),
    val rankBy: RankBy = RankBy.ATTEMPTS,
    val limit: Int = 10,
    val inactiveDays: Int? = null,
    val minAttempts: Int = 1,
    val compare: Pair<String, String>? = null,
    val entityName: String? = null,
    val searchText: String? = null,
    val assumptions: List<String> = emptyList(),
)

/** Names the parser may recognise. Only names already in your ledger; nothing is looked up elsewhere. */
data class EntityIndex(
    val people: Map<Long, String> = emptyMap(),
    val organisations: Map<Long, String> = emptyMap(),
    val personOrganisation: Map<Long, Long> = emptyMap(),
)

data class AskTable(val header: List<String>, val rows: List<List<String>>)

data class AskAnswer(
    val headline: String,
    val window: String,
    val definition: String,
    val assumptions: List<String>,
    val facts: List<CallFact> = emptyList(),
    val table: AskTable? = null,
    val chart: List<Breakdown> = emptyList(),
    val query: AskQuery,
    /** For SEARCH_TEXT / FOLLOWUPS_FOR the app completes the answer from notes/transcripts/follow-ups. */
    val needsAppData: Boolean = false,
)

object AskParser {
    private val numberWords = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "twice" to 2, "thrice" to 3)

    val categoryWords: List<Pair<Regex, String>> = listOf(
        Regex("""\bprospects?\b""") to "business.prospect",
        Regex("""\b(customers?|clients?)\b""") to "business.customer",
        Regex("""\b(government|govt|bureaucra\w*|officials?)\b""") to "business.government",
        Regex("""\bpartners?\b""") to "business.partner",
        Regex("""\b(vendors?|suppliers?)\b""") to "business.vendor",
        Regex("""\b(investors?)\b""") to "business.investor",
        Regex("""\b(associations?)\b""") to "business.association",
        Regex("""\b(banks?|banking)\b""") to "business.banking",
        Regex("""\b(colleagues?|employees?|internal|team|staff)\b""") to Taxonomy.INTERNAL,
        Regex("""\b(management)\b""") to "internal.management",
        Regex("""\b(family)\b""") to "personal.family",
        Regex("""\b(relatives?)\b""") to "personal.extended",
        Regex("""\bfriends?\b""") to "personal.friend",
        Regex("""\b(kvf|karuna vriksha|foundation)\b""") to "social.kvf",
        Regex("""\b(ngos?)\b""") to "social.ngo",
        Regex("""\b(business)\b""") to Taxonomy.BUSINESS,
        Regex("""\b(personal)\b""") to Taxonomy.PERSONAL,
    )

    fun parse(question: String, entities: EntityIndex = EntityIndex()): AskQuery {
        val q = " " + question.lowercase().replace(Regex("""[?!.,]"""), " ").replace(Regex("""\s+"""), " ").trim() + " "
        val assumptions = mutableListOf<String>()

        // Period
        var preset: PeriodPreset? = null
        var lastN: Int? = null
        Regex("""(?:last|past|previous) (\d{1,4}|\w+) days?""").find(q)?.let { m -> lastN = m.groupValues[1].toIntOrNull() ?: numberWords[m.groupValues[1]] }
        Regex("""(?:last|past) (\d{1,2}|\w+) months?""").find(q)?.let { m -> (m.groupValues[1].toIntOrNull() ?: numberWords[m.groupValues[1]])?.let { lastN = it * 30; assumptions += "\"${m.value.trim()}\" read as the last ${it * 30} days" } }
        if (lastN == null) preset = when {
            q.contains(" today ") -> PeriodPreset.TODAY
            q.contains(" yesterday ") -> PeriodPreset.YESTERDAY
            q.contains("this week") -> PeriodPreset.THIS_WEEK
            q.contains("last week") -> PeriodPreset.LAST_WEEK
            q.contains("this month") -> PeriodPreset.THIS_MONTH
            q.contains("last month") -> PeriodPreset.LAST_MONTH
            q.contains("this quarter") -> PeriodPreset.THIS_QUARTER
            q.contains("last quarter") -> PeriodPreset.LAST_QUARTER
            q.contains("this financial year") || q.contains("this fy ") || q.contains("current fy") -> PeriodPreset.THIS_FY
            q.contains("last financial year") || q.contains("last fy ") -> PeriodPreset.LAST_FY
            q.contains("this year") -> PeriodPreset.THIS_YEAR
            q.contains(" ever ") || q.contains("all time") || q.contains("all history") -> PeriodPreset.ALL
            else -> null
        }

        // Categories, in order of appearance (needed for comparisons)
        val cats = categoryWords.mapNotNull { (re, key) -> re.find(q)?.let { it.range.first to key } }.sortedBy { it.first }.map { it.second }.distinct()

        // Entities: longest organisation or person name present in the question.
        val org = entities.organisations.entries.filter { it.value.length >= 3 && q.contains(" " + it.value.lowercase()) }.maxByOrNull { it.value.length }
        val person = entities.people.entries.filter { it.value.length >= 3 && nameInQuestion(it.value, q) }.maxByOrNull { it.value.length }

        // Durations
        var minDur: Long? = null; var maxDur: Long? = null
        Regex("""(?:longer than|more than|over|above|at least) (\d+) ?(minutes?|mins?|hours?|hrs?|seconds?|secs?)""").find(q)?.let { minDur = toSec(it.groupValues[1].toLong(), it.groupValues[2]) }
        Regex("""(?:shorter than|less than|under|below) (\d+) ?(minutes?|mins?|hours?|hrs?|seconds?|secs?)""").find(q)?.let { maxDur = toSec(it.groupValues[1].toLong(), it.groupValues[2]) - 1 }

        val afterHours = q.contains("after hours") || q.contains("outside my work") || q.contains("outside work") || q.contains("after-hours") || q.contains("outside office")
        val workHours = !afterHours && (q.contains("during work") || q.contains("work hours") || q.contains("office hours"))
        val withRecording = q.contains("recording") && !q.contains("recording where") && !q.contains("recording in which")

        var filter = FactFilter(
            categories = cats.toSet(),
            minDurationSec = minDur, maxDurationSec = maxDur,
            afterHoursOnly = afterHours, workHoursOnly = workHours,
            hasRecording = if (withRecording) true else null,
            organisationIds = org?.let { setOf(it.key) } ?: emptySet(),
            personIds = if (org == null && person != null) setOf(person.key) else emptySet(),
        )
        val entityName = org?.value ?: person?.value
        val outcomeWords = mutableSetOf<Outcome>()
        if (Regex("""\bmissed\b""").containsMatchIn(q)) outcomeWords += Outcome.MISSED
        if (Regex("""\brejected\b|\bdeclined\b""").containsMatchIn(q)) outcomeWords += Outcome.REJECTED
        if (Regex("""\boutgoing\b""").containsMatchIn(q)) outcomeWords += Outcome.OUTGOING
        if (Regex("""\bincoming\b""").containsMatchIn(q)) outcomeWords += Outcome.INCOMING

        fun period(default: PeriodPreset): Pair<PeriodPreset?, Int?> =
            if (preset == null && lastN == null) { assumptions += "No time period given; used ${default.label.lowercase()}"; default to null } else preset to lastN

        // Intent
        val search = Regex("""(?:recording|call|conversation|transcript|note)s? (?:where|in which|about) (?:we )?(?:discussed|talked about|mentioned|spoke about)? ?(.+)""").find(q.trim())
        if (search != null && (q.contains("recording where") || q.contains("discussed") || q.contains("talked about"))) {
            val term = search.groupValues[1].trim().removePrefix("the ").trim()
            val (p, n) = if (preset == null && lastN == null) PeriodPreset.ALL to null else preset to lastN
            return AskQuery(AskIntent.SEARCH_TEXT, p, n, filter, searchText = term, entityName = entityName, assumptions = assumptions + "Searches only your notes and permitted transcripts")
        }
        if (q.contains("follow-up") || q.contains("follow up") || q.contains("followups") || q.contains("action items")) {
            return AskQuery(AskIntent.FOLLOWUPS_FOR, PeriodPreset.ALL, null, filter, entityName = entityName, assumptions = assumptions)
        }
        if ((q.contains(" vs ") || q.contains("versus") || q.contains("compare")) && cats.size >= 2) {
            val (p, n) = period(PeriodPreset.LAST_30)
            return AskQuery(AskIntent.COMPARE_CATEGORIES, p, n, filter.copy(categories = emptySet()), compare = cats[0] to cats[1], assumptions = assumptions)
        }
        Regex("""(?:haven't|have not|havent|not) (?:i )?(?:spoken|talked|called|spoke)(?: to| with)?.*?(?:for|in|since) (\d+|\w+) (days?|weeks?|months?)""").find(q)?.let { m ->
            val n = (m.groupValues[1].toIntOrNull() ?: numberWords[m.groupValues[1]] ?: 30)
            val days = when { m.groupValues[2].startsWith("week") -> n * 7; m.groupValues[2].startsWith("month") -> n * 30; else -> n }
            return AskQuery(AskIntent.INACTIVE, PeriodPreset.ALL, null, filter, inactiveDays = days, assumptions = assumptions + "Inactive = no call event of any kind in the last $days days")
        }
        if (q.contains("awaiting") || q.contains("still waiting") || q.contains("not called back") || q.contains("haven't called back") || q.contains("pending callback") || q.contains("need to call back") || q.contains("still pending")) {
            val atLeast = Regex("""at least (\d+|\w+) times""").find(q)?.let { it.groupValues[1].toIntOrNull() ?: numberWords[it.groupValues[1]] }
                ?: Regex("""(\d+|\w+) (?:or more )?times""").find(q)?.let { it.groupValues[1].toIntOrNull() ?: numberWords[it.groupValues[1]] } ?: 1
            val (p, n) = period(PeriodPreset.LAST_7)
            return AskQuery(AskIntent.PENDING_CALLBACKS, p, n, filter, minAttempts = atLeast, assumptions = assumptions + "Awaiting response = missed-call chain with no qualifying callback yet")
        }
        if (q.contains("how much time") || q.contains("total time") || q.contains("talk time") || (q.contains("how long") && entityName == null)) {
            val (p, n) = period(PeriodPreset.THIS_WEEK)
            return AskQuery(AskIntent.TALK_TIME, p, n, filter, assumptions = assumptions)
        }
        if (entityName != null && (q.contains("how many") || q.contains("how often") || q.contains("how long") || q.contains("speak") || q.contains("spoke") || q.contains("talk"))) {
            val (p, n) = period(PeriodPreset.LAST_30)
            val speak = q.contains("speak") || q.contains("spoke") || q.contains("talk")
            if (speak) assumptions += "\"Spoke\" counts connected calls only (duration above 0 s)"
            return AskQuery(AskIntent.COUNT_WITH, p, n, filter.copy(connectedOnly = speak), entityName = entityName, assumptions = assumptions)
        }
        if (q.contains(" who ") || q.contains("which contact") || q.contains("top ") || q.contains(" most ")) {
            val (p, n) = period(PeriodPreset.LAST_30)
            val rank = when {
                q.contains("longest") || q.contains("most time") || q.contains("talk time") || q.contains("duration") -> RankBy.DURATION
                outcomeWords.contains(Outcome.MISSED) -> RankBy.MISSED
                q.contains("spoke") || q.contains("speak") || q.contains("connected") -> RankBy.CONNECTED
                q.contains("recent") -> RankBy.RECENCY
                else -> RankBy.ATTEMPTS
            }
            val dir = when {
                q.contains("called me") || q.contains("calls me") || q.contains("rang me") -> Direction.INCOMING
                q.contains("did i call") || q.contains("i called") || q.contains("i call ") -> Direction.OUTGOING
                else -> null
            }
            if (dir == Direction.INCOMING) assumptions += "\"Called me\" counts every incoming attempt (answered, missed or rejected)"
            val limit = Regex("""top (\d+)""").find(q)?.groupValues?.get(1)?.toIntOrNull() ?: 10
            return AskQuery(AskIntent.TOP_CONTACTS, p, n, filter.copy(direction = dir, outcomes = if (rank == RankBy.MISSED) emptySet() else outcomeWords), rankBy = rank, limit = limit, entityName = entityName, assumptions = assumptions)
        }
        if (q.contains("list") || q.contains("find") || q.contains("show") || q.contains("which calls") || q.contains(" calls ") || entityName != null || cats.isNotEmpty()) {
            val (p, n) = period(PeriodPreset.LAST_30)
            return AskQuery(AskIntent.LIST_CALLS, p, n, filter.copy(outcomes = outcomeWords), entityName = entityName, assumptions = assumptions)
        }
        return AskQuery(AskIntent.UNSUPPORTED, preset, lastN, filter, assumptions = assumptions)
    }

    private fun nameInQuestion(name: String, q: String): Boolean {
        val n = name.lowercase().trim()
        if (q.contains(" $n ")) return true
        // First name only, when it is distinctive enough (4+ letters).
        val first = n.substringBefore(' ')
        return first.length >= 4 && first != n && q.contains(" $first ")
    }

    private fun toSec(v: Long, unit: String) = when { unit.startsWith("h") -> v * 3600; unit.startsWith("s") -> v; else -> v * 60 }
}

object AskEngine {
    fun periodOf(q: AskQuery, now: Long, zone: ZoneId, allFrom: Long): Period =
        if (q.lastNDays != null) {
            val today = Periods.zoned(now, zone).toLocalDate()
            Periods.resolve(PeriodPreset.CUSTOM, now, zone, customStart = today.minusDays((q.lastNDays - 1).toLong()), customEndInclusive = today)
                .copy(label = "Last ${q.lastNDays} days")
        } else Periods.resolve(q.preset ?: PeriodPreset.LAST_30, now, zone, allFrom = allFrom)

    fun answer(q: AskQuery, facts: List<CallFact>, now: Long, zone: ZoneId, work: WorkHours,
               chains: List<MissedChain> = emptyList(), allFrom: Long = facts.minOfOrNull { it.startedAt } ?: 0L): AskAnswer {
        val period = periodOf(q, now, zone, allFrom)
        val f = q.filter.copy(period = period)
        val who = q.entityName?.let { " with $it" } ?: ""
        return when (q.intent) {
            AskIntent.TOP_CONTACTS -> {
                val rows = f.apply(facts, work, zone)
                val top = Analytics.top(Analytics.contacts(rows), q.rankBy, q.limit)
                val table = AskTable(listOf("Contact", "Events", "Connected", "Missed", "Talk time", "Last call"),
                    top.map { listOf(it.name, "${it.events}", "${it.connected}", "${it.missed}", Fmt.duration(it.talkSec), Periods.zoned(it.lastAt, zone).toLocalDate().toString()) })
                val lead = top.firstOrNull()
                AskAnswer(
                    headline = if (lead == null) "No matching calls in ${period.label.lowercase()}." else
                        "${lead.name} leads by ${q.rankBy.label.lowercase()}: " + when (q.rankBy) {
                            RankBy.DURATION -> Fmt.duration(lead.talkSec); RankBy.CONNECTED -> "${lead.connected} connected calls"
                            RankBy.MISSED -> "${lead.missed} missed calls"; RankBy.RECENCY -> "last call ${Periods.zoned(lead.lastAt, zone).toLocalDate()}"
                            else -> "${lead.events} call events" },
                    window = period.label, definition = "Ranked by ${q.rankBy.label.lowercase()} within ${f.describe()}. A person with several numbers is counted once.",
                    assumptions = q.assumptions, facts = rows, table = table,
                    chart = top.map { Breakdown(it.identity, it.name, it.events, it.talkSec) }, query = q)
            }
            AskIntent.COUNT_WITH, AskIntent.TALK_TIME, AskIntent.LIST_CALLS -> {
                val rows = f.apply(facts, work, zone).sortedByDescending { it.startedAt }
                val connected = rows.count { it.isConnected }
                val talk = rows.sumOf { it.talkSec }
                val headline = when (q.intent) {
                    AskIntent.COUNT_WITH -> "${rows.size} ${if (q.filter.connectedOnly) "connected calls" else "call events"}$who, ${Fmt.duration(talk)} in total."
                    AskIntent.TALK_TIME -> "${Fmt.duration(talk)} of talk time across $connected connected calls."
                    else -> "${rows.size} calls$who${if (rows.isNotEmpty()) ", ${Fmt.duration(talk)} talk time" else ""}."
                }
                AskAnswer(headline, period.label, "Filter: ${f.describe()}. Talk time counts connected calls only.", q.assumptions, rows,
                    chart = Analytics.dashboard(facts, period, work, zone, q.filter).byCategoryTop, query = q)
            }
            AskIntent.INACTIVE -> {
                val days = q.inactiveDays ?: 30
                val scope = q.filter.copy(period = null).apply(facts, work, zone)
                val stats = Analytics.inactive(Analytics.contacts(scope), now, days.toLong())
                AskAnswer(
                    if (stats.isEmpty()) "Everyone in scope has had a call in the last $days days." else "${stats.size} contacts with no call in the last $days days.",
                    "All available history", "Contacts in ${q.filter.describe()} whose most recent call event is older than $days days.",
                    q.assumptions, scope.filter { s -> stats.any { it.identity == Callbacks.identityOf(s) } },
                    AskTable(listOf("Contact", "Last call", "Days since", "Lifetime events"), stats.map {
                        listOf(it.name, Periods.zoned(it.lastAt, zone).toLocalDate().toString(), "${(now - it.lastAt) / 86_400_000L}", "${it.events}") }), query = q)
            }
            AskIntent.PENDING_CALLBACKS -> {
                val scopeIds = f.apply(facts, work, zone).map { it.id }.toSet()
                val open = chains.filter { c -> c.isOpen && c.count >= q.minAttempts && c.attempts.any { it.id in scopeIds } }
                AskAnswer(
                    if (open.isEmpty()) "No one in ${period.label.lowercase()} is awaiting a callback${if (q.minAttempts > 1) " after ${q.minAttempts}+ attempts" else ""}."
                    else "${open.size} awaiting a response${if (q.minAttempts > 1) " after ${q.minAttempts}+ attempts" else ""}.",
                    period.label, "Missed/rejected attempts grouped per person or number, with no later connected call in the callback window.",
                    q.assumptions, open.flatMap { it.attempts },
                    AskTable(listOf("Caller", "Attempts", "Last attempt", "Status"), open.map {
                        listOf(it.displayName, "${it.count}", Periods.zoned(it.last.startedAt, zone).toLocalDateTime().toString().replace('T', ' ').take(16), it.status.label) }), query = q)
            }
            AskIntent.COMPARE_CATEGORIES -> {
                val (a, b) = q.compare!!
                val da = Analytics.dashboard(facts, period, work, zone, q.filter.copy(categories = setOf(a)))
                val db = Analytics.dashboard(facts, period, work, zone, q.filter.copy(categories = setOf(b)))
                AskAnswer("${Taxonomy.label(a)}: ${da.events} events, ${Fmt.duration(da.talkSec)}. ${Taxonomy.label(b)}: ${db.events} events, ${Fmt.duration(db.talkSec)}.",
                    period.label, "Each call is counted under the contact's primary category, so the two groups never double count.",
                    q.assumptions, f.copy(categories = setOf(a, b)).apply(facts, work, zone),
                    AskTable(listOf("Metric", Taxonomy.label(a), Taxonomy.label(b)), listOf(
                        listOf("Call events", "${da.events}", "${db.events}"),
                        listOf("Connected calls", "${da.connectedCalls}", "${db.connectedCalls}"),
                        listOf("Talk time", Fmt.duration(da.talkSec), Fmt.duration(db.talkSec)),
                        listOf("Missed", "${da.missed}", "${db.missed}"),
                        listOf("Unique people", "${da.uniquePeople}", "${db.uniquePeople}"))),
                    chart = listOf(Breakdown(a, Taxonomy.label(a), da.events, da.talkSec), Breakdown(b, Taxonomy.label(b), db.events, db.talkSec)), query = q)
            }
            AskIntent.SEARCH_TEXT, AskIntent.FOLLOWUPS_FOR -> AskAnswer("", period.label, "", q.assumptions, query = q, needsAppData = true)
            AskIntent.UNSUPPORTED -> AskAnswer(
                "I can't answer that reliably yet. Try one of the suggested questions, or name a person, category, outcome or period.",
                "", "No query was run.", q.assumptions, query = q)
        }
    }
}
