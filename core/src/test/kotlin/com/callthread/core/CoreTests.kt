package com.callthread.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** All fixtures are fictional. Numbers use the 98200 0xxxx block and invented names. */
private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) = LocalDateTime.of(y, mo, d, h, mi, s).atZone(IST).toInstant().toEpochMilli()
private var nextId = 1L
private fun fact(t: Long, out: Outcome, dur: Long, key: String = "+919820000001", person: Long? = 1, name: String = "Asha Demo",
                 cat: String = "business.customer", org: Long? = null, orgName: String? = null, rec: Boolean = false, vip: Boolean = false) =
    CallFact(nextId++, t, dur, out, key, person, name, cat, org, orgName, hasRecording = rec, isVip = vip)

class PhoneTests {
    private val n = IndiaFallbackNormalizer()

    @Test fun indianVariantsShareOneKey() {
        val variants = listOf("+91 98200 00001", "09820000001", "9820000001", "919820000001", "+91-98200-00001", "0091 98200 00001", "(+91) 982 000 0001")
        val keys = variants.map { n.normalize(it).key }.toSet()
        assertEquals(setOf("+919820000001"), keys)
    }

    @Test fun keepsOriginalAndExtension() {
        val r = n.normalize("022 2580 1234 ext. 45")
        assertEquals("+912225801234", r.key)
        assertEquals("45", r.extension)
        assertEquals("022 2580 1234 ext. 45", r.original)
    }

    @Test fun privateAndShortCodesAreNotPeople() {
        assertEquals(NumberKind.PRIVATE, n.normalize("", Presentation.ALLOWED).kind)
        assertEquals(NumberKind.PRIVATE, n.normalize("-2").kind)
        assertEquals(NumberKind.PRIVATE, n.normalize("9820000001", Presentation.RESTRICTED).kind)
        assertEquals("short:121", n.normalize("121").key)
        assertEquals(NumberKind.SHORT_CODE, n.normalize("56767").kind)
    }

    @Test fun localLandlineIsAmbiguousUnlessAreaCodeSet() {
        assertEquals(NumberKind.LOCAL_AMBIGUOUS, n.normalize("25801234").kind)
        assertEquals("+912225801234", IndiaFallbackNormalizer("22").normalize("25801234").key)
    }

    @Test fun internationalKept() {
        assertEquals("+14165550100", n.normalize("+1 416 555 0100").key)
        assertEquals("+6012345678", n.normalize("0060 12345678").key)
    }

    @Test fun maskShowsLastFour() = assertEquals("••••••0001", PhoneFormat.mask("+919820000001"))
}

class DedupTests {
    private val n = IndiaFallbackNormalizer()

    private fun candidatesFor12(source: Source): List<Dedup.Candidate> {
        val raws = listOf("+919820000001", "09820000001", "9820000001")
        return (0 until 12).map { i ->
            val key = n.normalize(raws[i % 3]).key
            val t = at(2026, 11, 1 + i, 10, 0)
            Dedup.Candidate("file:$i", Dedup.fingerprint(key, t, Outcome.OUTGOING, 60L + i), source, key, t, Outcome.OUTGOING, 60L + i)
        }
    }

    private fun importAll(batch: List<Dedup.Candidate>, keys: MutableSet<String>, fps: MutableSet<String>, ledger: MutableList<Dedup.Candidate>) {
        for (c in batch) when (Dedup.decide(c, keys, fps, ledger)) {
            is Dedup.Decision.Duplicate -> {}
            else -> { keys += c.sourceKey; fps += c.fingerprint; ledger += c }
        }
    }

    @Test fun twelveCallsAcrossNumberFormatsStayTwelveAndReimportIsIdempotent() {
        val keys = mutableSetOf<String>(); val fps = mutableSetOf<String>(); val ledger = mutableListOf<Dedup.Candidate>()
        importAll(candidatesFor12(Source.MANUAL_IMPORT), keys, fps, ledger)
        assertEquals(12, ledger.size)
        assertEquals(1, ledger.map { it.identityKey }.toSet().size)
        importAll(candidatesFor12(Source.MANUAL_IMPORT), keys, fps, ledger)
        assertEquals(12, ledger.size)
    }

    @Test fun callsOneMinuteApartRemainDistinct() {
        val key = "+919820000001"
        val a = at(2026, 12, 1, 10, 0); val b = at(2026, 12, 1, 10, 1)
        val ca = Dedup.Candidate("calllog:1", Dedup.fingerprint(key, a, Outcome.OUTGOING, 30), Source.CALL_LOG, key, a, Outcome.OUTGOING, 30)
        val cb = Dedup.Candidate("calllog:2", Dedup.fingerprint(key, b, Outcome.OUTGOING, 30), Source.CALL_LOG, key, b, Outcome.OUTGOING, 30)
        assertTrue(Dedup.decide(cb, setOf(ca.sourceKey), setOf(ca.fingerprint), listOf(ca)) is Dedup.Decision.Insert)
    }

    @Test fun similarEventFromOtherSourceIsFlaggedNotMerged() {
        val key = "+919820000001"; val t = at(2026, 12, 1, 10, 0)
        val log = Dedup.Candidate("calllog:9", Dedup.fingerprint(key, t, Outcome.INCOMING, 120), Source.CALL_LOG, key, t, Outcome.INCOMING, 120)
        val file = Dedup.Candidate("file:1", Dedup.fingerprint(key, t + 20_000, Outcome.INCOMING, 121), Source.MANUAL_IMPORT, key, t + 20_000, Outcome.INCOMING, 121)
        assertTrue(Dedup.decide(file, setOf(log.sourceKey), setOf(log.fingerprint), listOf(log)) is Dedup.Decision.InsertAndReview)
        val exact = file.copy(fingerprint = log.fingerprint)
        assertTrue(Dedup.decide(exact, setOf(log.sourceKey), setOf(log.fingerprint), listOf(log)) is Dedup.Decision.Duplicate)
    }
}

class SemanticsTests {
    @Test fun providerTypesMapExactly() {
        assertEquals(Outcome.INCOMING, Outcome.fromProviderType(1)); assertEquals(Outcome.OUTGOING, Outcome.fromProviderType(2))
        assertEquals(Outcome.MISSED, Outcome.fromProviderType(3)); assertEquals(Outcome.VOICEMAIL, Outcome.fromProviderType(4))
        assertEquals(Outcome.REJECTED, Outcome.fromProviderType(5)); assertEquals(Outcome.BLOCKED, Outcome.fromProviderType(6))
        assertEquals(Outcome.ANSWERED_EXTERNALLY, Outcome.fromProviderType(7)); assertEquals(Outcome.OTHER, Outcome.fromProviderType(99))
    }

    @Test fun zeroDurationIsAmbiguousAndMissedNeverCountsTalk() {
        assertEquals(Connection.AMBIGUOUS, connectionOf(Outcome.OUTGOING, 0))
        assertEquals(Connection.CONNECTED, connectionOf(Outcome.OUTGOING, 1))
        val missedWithStrayDuration = fact(at(2026, 12, 1, 9, 0), Outcome.MISSED, 5)
        assertEquals(0L, missedWithStrayDuration.talkSec)
    }
}

class AnalyticsTests {
    private val work = WorkHours()
    private val now = at(2026, 12, 19, 18, 0)

    private fun sample(): List<CallFact> = listOf(
        fact(at(2026, 12, 15, 10, 0), Outcome.INCOMING, 600, person = 1, name = "Asha Demo"),
        fact(at(2026, 12, 15, 21, 0), Outcome.OUTGOING, 300, key = "+919820000002", person = 1, name = "Asha Demo"), // 2nd number, same person
        fact(at(2026, 12, 16, 11, 0), Outcome.MISSED, 0, key = "+919820000003", person = 2, name = "Ravi Sample", cat = "internal.employee"),
        fact(at(2026, 12, 16, 11, 5), Outcome.MISSED, 0, key = "+919820000003", person = 2, name = "Ravi Sample", cat = "internal.employee"),
        fact(at(2026, 12, 16, 12, 0), Outcome.OUTGOING, 0, key = "+919820000003", person = 2, name = "Ravi Sample", cat = "internal.employee"),
        fact(at(2026, 12, 17, 9, 45), Outcome.REJECTED, 0, key = "+919820000009", person = null, name = "+91 98200 00009", cat = "other.unsaved"),
        fact(at(2026, 12, 17, 23, 30), Outcome.INCOMING, 1800, key = "+919820000004", person = 3, name = "Meera Fictional", cat = "personal.family"),
        fact(at(2026, 11, 20, 10, 0), Outcome.OUTGOING, 120, person = 1, name = "Asha Demo"),
    )

    @Test fun totalsReconcileWithDrillDowns() {
        val all = sample()
        val p = Periods.resolve(PeriodPreset.LAST_7, now, IST)
        val d = Analytics.dashboard(all, p, work, IST)
        val inP = FactFilter(period = p).apply(all, work, IST)
        assertEquals(inP.size, d.events)
        assertEquals(7, d.events)
        assertEquals(inP.filter { it.isConnected }.sumOf { it.durationSec }, d.talkSec)
        assertEquals(2700L, d.talkSec)
        assertEquals(FactFilter(period = p, outcomes = setOf(Outcome.MISSED)).apply(all, work, IST).size, d.missed)
        assertEquals(d.byCategoryTop.sumOf { it.events }, d.events)
        assertEquals(d.byCategoryTop.sumOf { it.talkSec }, d.talkSec)
        assertEquals(d.durationBuckets.sumOf { it.events }, d.connectedCalls)
        assertEquals(1, d.outgoingZeroDuration)
        assertEquals(5, d.incomingAttempts)
        assertEquals(2.0 / 5.0, d.missedRate, 1e-9)
        assertEquals(3, d.uniquePeople)
        assertEquals(4, d.firstObservedNumbers)
        assertEquals(d.workEvents + d.afterHoursEvents, d.events)
        assertEquals(d.workTalkSec + d.afterHoursTalkSec, d.talkSec)
        assertEquals(d.heatmap.sumOf { it.sum() }, d.events)
    }

    @Test fun personWithTwoNumbersHasUnifiedHistory() {
        val stats = Analytics.contacts(sample())
        val asha = stats.single { it.personId == 1L }
        assertEquals(3, asha.events)
        assertEquals(1020L, asha.talkSec)
    }

    @Test fun sharedUnsavedNumberIsNotMergedIntoAPerson() {
        val shared = listOf(
            fact(at(2026, 12, 1, 10, 0), Outcome.INCOMING, 60, key = "+912225801234", person = null, name = "Office line"),
            fact(at(2026, 12, 1, 11, 0), Outcome.INCOMING, 60, key = "+912225801234", person = null, name = "Office line"),
            fact(at(2026, 12, 1, 12, 0), Outcome.INCOMING, 60, key = "+919820000001", person = 1),
        )
        val stats = Analytics.contacts(shared)
        assertEquals(2, stats.size)
        assertNull(stats.single { it.identity == "+912225801234" }.personId)
    }

    @Test fun afterHoursFilterUsesWorkHours() {
        val all = sample()
        val p = Periods.resolve(PeriodPreset.LAST_7, now, IST)
        val after = FactFilter(period = p, afterHoursOnly = true).apply(all, work, IST)
        assertEquals(setOf(at(2026, 12, 15, 21, 0), at(2026, 12, 17, 23, 30)), after.map { it.startedAt }.toSet())
    }

    @Test fun previousPeriodIsEqualLength() {
        val p = Periods.resolve(PeriodPreset.LAST_30, now, IST)
        val prev = Periods.previous(p)
        assertEquals(p.lengthMs, prev.lengthMs)
        assertEquals(p.start, prev.end)
    }
}

class PeriodTests {
    @Test fun financialYearAprilToMarch() {
        val p = Periods.resolve(PeriodPreset.THIS_FY, at(2026, 2, 10, 12, 0), IST)
        assertEquals(at(2025, 4, 1, 0, 0), p.start); assertEquals(at(2026, 4, 1, 0, 0), p.end); assertEquals("FY 2025-26", p.label)
        val q = Periods.resolve(PeriodPreset.THIS_FY, at(2026, 4, 1, 0, 0), IST)
        assertEquals(at(2026, 4, 1, 0, 0), q.start)
    }

    @Test fun weekStartsOnChosenDay() {
        val sat = at(2026, 12, 19, 12, 0)
        assertEquals(at(2026, 12, 14, 0, 0), Periods.resolve(PeriodPreset.THIS_WEEK, sat, IST).start)
        assertEquals(at(2026, 12, 13, 0, 0), Periods.resolve(PeriodPreset.THIS_WEEK, sat, IST, DayOfWeek.SUNDAY).start)
    }

    @Test fun reportingTimeZoneChangesDayBoundaries() {
        val t = at(2026, 12, 19, 2, 0) // 02:00 IST = 20:30 UTC previous day
        val ist = Periods.resolve(PeriodPreset.TODAY, t, IST)
        val utc = Periods.resolve(PeriodPreset.TODAY, t, ZoneId.of("UTC"))
        assertTrue(t in ist); assertTrue(t in utc); assertTrue(ist.start != utc.start)
    }
}

class CallbackTests {
    private val now = at(2026, 12, 19, 18, 0)

    @Test fun repeatedMissedAttemptsGroupAndResolveByLaterConnectedCall() {
        val f = listOf(
            fact(at(2026, 12, 18, 10, 0), Outcome.MISSED, 0, person = 5, name = "Karan Test"),
            fact(at(2026, 12, 18, 10, 2), Outcome.MISSED, 0, person = 5, name = "Karan Test"),
            fact(at(2026, 12, 18, 10, 4), Outcome.REJECTED, 0, person = 5, name = "Karan Test"),
            fact(at(2026, 12, 18, 15, 0), Outcome.OUTGOING, 240, key = "+919820000055", person = 5, name = "Karan Test"),
        )
        val chains = Callbacks.chains(f, now)
        assertEquals(1, chains.size)
        assertEquals(3, chains[0].count)
        assertEquals(CallbackStatus.RESOLVED_INFERRED, chains[0].status)
        assertEquals(f[3].id, chains[0].resolvingCallId)
    }

    @Test fun zeroDurationCallbackIsAttemptNotResolution() {
        val f = listOf(fact(at(2026, 12, 19, 9, 0), Outcome.MISSED, 0, person = 6), fact(at(2026, 12, 19, 9, 30), Outcome.OUTGOING, 0, person = 6))
        assertEquals(CallbackStatus.ATTEMPTED, Callbacks.chains(f, now).single().status)
    }

    @Test fun lateCallbackIsOutsideWindowAndManualWins() {
        val f = listOf(fact(at(2026, 12, 10, 9, 0), Outcome.MISSED, 0, person = 7), fact(at(2026, 12, 12, 9, 30), Outcome.OUTGOING, 90, person = 7))
        val c = Callbacks.chains(f, now).single()
        assertEquals(CallbackStatus.NO_CALLBACK_IN_WINDOW, c.status)
        assertEquals(CallbackStatus.RESOLVED_MANUAL, Callbacks.chains(f, now, manual = mapOf(c.chainKey to CallbackStatus.RESOLVED_MANUAL)).single().status)
    }

    @Test fun privateNumbersCannotBeCalledBack() {
        val f = listOf(fact(at(2026, 12, 19, 9, 0), Outcome.MISSED, 0, key = "private:restricted", person = null, name = "Private number"))
        assertEquals(CallbackStatus.NOT_CALLABLE, Callbacks.chains(f, now).single().status)
    }
}

class ClassifierTests {
    private val settings = ClassifierSettings(myOrganisations = listOf("Softlink"))

    @Test fun manualOverrideWinsOverRules() {
        val e = ContactEvidence("Asha Demo", company = "Acme Freight")
        val r = ClassificationRule(1, RuleField.COMPANY, RuleOp.EQUALS, "acme freight", "business.prospect")
        assertEquals("business.prospect", Classifier.classify(e, listOf(r), null, settings).category)
        assertEquals("personal.friend", Classifier.classify(e, listOf(r), "personal.friend", settings).category)
    }

    @Test fun priorityThenSpecificity() {
        val e = ContactEvidence("X", company = "Acme Freight Pvt Ltd")
        val a = ClassificationRule(1, RuleField.COMPANY, RuleOp.CONTAINS, "acme", "business.customer", priority = 0)
        val b = ClassificationRule(2, RuleField.COMPANY, RuleOp.STARTS_WITH, "acme freight", "business.partner", priority = 0)
        val c = ClassificationRule(3, RuleField.COMPANY, RuleOp.CONTAINS, "freight", "business.vendor", priority = 5)
        assertEquals("business.partner", Classifier.classify(e, listOf(a, b), null).category)
        assertEquals("business.vendor", Classifier.classify(e, listOf(a, b, c), null).category)
    }

    @Test fun evidenceBasedSuggestionsCarryReasons() {
        val s = Classifier.classify(ContactEvidence("Y", company = "Softlink Global", title = "Director"), emptyList(), null, settings)
        assertEquals("internal.management", s.category); assertTrue(s.reasons.isNotEmpty())
        assertEquals("personal.family", Classifier.classify(ContactEvidence("Z", groups = listOf("Family")), emptyList(), null).category)
        assertEquals("other.unsaved", Classifier.classify(ContactEvidence(null, isSaved = false), emptyList(), null).category)
        val weak = Classifier.classify(ContactEvidence("W", company = "Some Company"), emptyList(), null)
        assertTrue(weak.needsReview)
    }

    @Test fun previewDoesNotTouchManual() {
        val people = listOf(
            Triple(1L, ContactEvidence("A", company = "Acme"), Classifier.classify(ContactEvidence("A", company = "Acme"), emptyList(), null)),
            Triple(2L, ContactEvidence("B", company = "Acme"), Classifier.classify(ContactEvidence("B", company = "Acme"), emptyList(), "personal.friend")),
        )
        val changes = Classifier.preview(ClassificationRule(9, RuleField.COMPANY, RuleOp.EQUALS, "acme", "business.vendor"), people, emptyList(), ClassifierSettings())
        assertEquals(listOf(1L), changes.map { it.personId })
    }
}

class AskTests {
    private val work = WorkHours()
    private val now = at(2026, 12, 19, 18, 0)
    private val entities = EntityIndex(people = mapOf(1L to "Asha Demo", 2L to "Ravi Sample", 3L to "Meera Fictional"),
        organisations = mapOf(10L to "Softlink", 11L to "Acme Freight"))

    private fun ledger() = listOf(
        fact(at(2026, 12, 18, 10, 0), Outcome.INCOMING, 1500, person = 1, name = "Asha Demo", org = 11, orgName = "Acme Freight"),
        fact(at(2026, 12, 18, 11, 0), Outcome.INCOMING, 60, person = 1, name = "Asha Demo", org = 11, orgName = "Acme Freight", rec = true),
        fact(at(2026, 12, 18, 12, 0), Outcome.MISSED, 0, person = 1, name = "Asha Demo", org = 11, orgName = "Acme Freight"),
        fact(at(2026, 12, 18, 9, 0), Outcome.MISSED, 0, key = "+919820000002", person = 2, name = "Ravi Sample", cat = "internal.employee", org = 10, orgName = "Softlink"),
        fact(at(2026, 12, 18, 9, 10), Outcome.MISSED, 0, key = "+919820000002", person = 2, name = "Ravi Sample", cat = "internal.employee", org = 10, orgName = "Softlink"),
        fact(at(2026, 12, 18, 9, 20), Outcome.MISSED, 0, key = "+919820000002", person = 2, name = "Ravi Sample", cat = "internal.employee", org = 10, orgName = "Softlink"),
        fact(at(2026, 12, 14, 22, 0), Outcome.OUTGOING, 1300, key = "+919820000002", person = 2, name = "Ravi Sample", cat = "internal.employee", org = 10, orgName = "Softlink"),
        fact(at(2026, 9, 1, 10, 0), Outcome.OUTGOING, 200, key = "+919820000005", person = 4, name = "Old Prospect", cat = "business.prospect"),
    )

    private fun ask(q: String): AskAnswer {
        val all = ledger()
        return AskEngine.answer(AskParser.parse(q, entities), all, now, IST, work, Callbacks.chains(all, now))
    }

    @Test fun whoCalledMostMatchesDirectQuery() {
        val a = ask("Who called me most frequently in the last 90 days?")
        assertEquals(AskIntent.TOP_CONTACTS, a.query.intent)
        assertEquals(Direction.INCOMING, a.query.filter.direction)
        assertEquals("Asha Demo", a.table!!.rows.first()[0])
        val direct = ledger().filter { it.direction == Direction.INCOMING && it.startedAt >= at(2026, 9, 21, 0, 0) }.groupBy { it.personId }
        assertEquals(direct.values.maxOf { it.size }.toString(), a.table!!.rows.first()[1])
    }

    @Test fun countWithNamedPersonUsesConnectedCalls() {
        val a = ask("How many times did I speak to Asha Demo this month, and for how long?")
        assertEquals(AskIntent.COUNT_WITH, a.query.intent)
        assertEquals(2, a.facts.size)
        assertTrue(a.headline.startsWith("2 connected calls"))
        assertEquals(1560L, a.facts.sumOf { it.talkSec })
    }

    @Test fun inactiveProspects() {
        val a = ask("Which prospects haven't I spoken to for 60 days?")
        assertEquals(AskIntent.INACTIVE, a.query.intent)
        assertEquals(listOf("Old Prospect"), a.table!!.rows.map { it[0] })
    }

    @Test fun threeAttemptsAwaitingResponse() {
        val a = ask("Who called at least three times yesterday and is still awaiting a response?")
        assertEquals(AskIntent.PENDING_CALLBACKS, a.query.intent)
        assertEquals(3, a.query.minAttempts)
        assertEquals(listOf("Ravi Sample"), a.table!!.rows.map { it[0] })
    }

    @Test fun afterHoursTalkTimeThisWeek() {
        val a = ask("How much time did I spend on calls outside my work hours this week?")
        assertEquals(AskIntent.TALK_TIME, a.query.intent)
        val p = Periods.resolve(PeriodPreset.THIS_WEEK, now, IST)
        val direct = ledger().filter { it.startedAt in p && !work.isWorkTime(it.startedAt, IST) }.sumOf { it.talkSec }
        assertEquals(direct, a.facts.sumOf { it.talkSec })
    }

    @Test fun longCallsWithOrganisation() {
        val a = ask("Find calls longer than 20 minutes with Softlink contacts this month")
        assertEquals(setOf(10L), a.query.filter.organisationIds)
        assertEquals(1200L, a.query.filter.minDurationSec)
        assertEquals(1, a.facts.size)
    }

    @Test fun compareCategories() {
        val a = ask("Compare communication with my customers versus colleagues this month")
        assertEquals(AskIntent.COMPARE_CATEGORIES, a.query.intent)
        assertEquals("business.customer" to Taxonomy.INTERNAL, a.query.compare)
        assertEquals(listOf("Call events", "3", "4"), a.table!!.rows[0])
    }

    @Test fun recordingsWithOrganisation() {
        val a = ask("Which calls with Acme Freight have recordings?")
        assertEquals(true, a.query.filter.hasRecording)
        assertEquals(1, a.facts.size)
    }

    @Test fun searchAndFollowupsHandOffToApp() {
        assertEquals(AskIntent.SEARCH_TEXT, AskParser.parse("Find the recording where we discussed the warehouse project").intent)
        assertEquals("warehouse project", AskParser.parse("Find the recording where we discussed the warehouse project").searchText)
        assertEquals(AskIntent.FOLLOWUPS_FOR, AskParser.parse("What follow-ups did I approve after my last conversation with Asha Demo?", entities).intent)
    }

    @Test fun unsupportedSaysSoAndMissingPeriodIsStated() {
        assertEquals(AskIntent.UNSUPPORTED, AskParser.parse("bake me a cake").intent)
        assertTrue(AskParser.parse("Who called me most?").assumptions.any { it.contains("No time period") })
    }

    @Test fun governmentCallsThisFinancialYear() {
        val q = AskParser.parse("List all calls with government contacts this financial year")
        assertEquals(AskIntent.LIST_CALLS, q.intent); assertEquals(PeriodPreset.THIS_FY, q.preset); assertEquals(setOf("business.government"), q.filter.categories)
    }
}

class RecordingTests {
    private val calls = listOf(
        fact(at(2026, 12, 18, 10, 0, 5), Outcome.INCOMING, 300, person = 1, name = "Asha Demo"),
        fact(at(2026, 12, 18, 10, 1, 0), Outcome.OUTGOING, 280, key = "+919820000002", person = 2, name = "Ravi Sample"),
        fact(at(2026, 12, 18, 15, 0, 0), Outcome.MISSED, 0, person = 1),
    )

    @Test fun strongMatchAutoLinks() {
        val r = RecordingMatcher.match(RecordingInfo("Asha Demo 9820000001_20261218100006.m4a", 298, null), calls, IST)
        assertNotNull(r.autoLink); assertEquals(calls[0].id, r.autoLink!!.callId)
    }

    @Test fun ambiguousTimeOnlyMatchIsNotAutoLinked() {
        val r = RecordingMatcher.match(RecordingInfo("Call_20261218_100030.m4a", 290, null), calls, IST)
        assertNull(r.autoLink)
        assertTrue(r.candidates.size >= 2)
    }

    @Test fun missedCallsAreNeverCandidates() {
        val r = RecordingMatcher.match(RecordingInfo("rec_20261218_150000.m4a", 20, null), calls, IST)
        assertTrue(r.candidates.none { it.callId == calls[2].id })
    }

    @Test fun parsesCommonNames() {
        val p = RecordingMatcher.parseName("+91 98200 00002 2026-12-18 10-01-00.mp3", IST)
        assertEquals(at(2026, 12, 18, 10, 1, 0), p.timestamp); assertEquals("919820000002", p.digits)
        assertTrue(RecordingMatcher.isSupportedAudio("x.AMR")); assertFalse(RecordingMatcher.isSupportedAudio("x.pdf"))
    }
}

class ImportExportTests {
    @Test fun csvImportReportsBadRowsAndParsesFormats() {
        val csv = "Number,Name,Date,Type,Duration\n" +
            "+91 98200 00001,Asha Demo,2026-12-18 10:00:00,Incoming,125\n" +
            "09820000001,\"Demo, Asha\",18/12/2026 11:30,outgoing,2:05\n" +
            "9820000001,,not a date,missed,0\n" +
            "9820000001,,1766040000000,3,\n"
        val r = CallImport.fromCsv(csv, IST)
        assertEquals(3, r.calls.size)
        assertEquals(1, r.problems.size); assertEquals(4, r.problems[0].rowNumber)
        assertEquals("Demo, Asha", r.calls[1].name); assertEquals(125L, r.calls[1].durationSec)
        assertEquals(Outcome.MISSED, r.calls[2].outcome)
    }

    @Test fun semicolonCsvAndDurations() {
        val r = CallImport.fromCsv("phone;date;type;duration\n9820000001;2026-12-18 10:00;in;1h 2m 3s\n", IST)
        assertEquals(3723L, r.calls.single().durationSec)
    }

    @Test fun exportMasksAndNeutralisesFormulas() {
        val f = fact(at(2026, 12, 18, 10, 0), Outcome.INCOMING, 60, name = "=HYPERLINK(\"x\")")
        val out = LedgerExport.csv(listOf(f), IST, LedgerExport.Options())
        assertTrue(out.contains("••••••0001")); assertFalse(out.contains("9820000001"))
        assertTrue(out.contains("\"'=HYPERLINK(\"\"x\"\")\""))
    }

    @Test fun backupRoundTripAndWrongPassphraseFailsClosed() {
        val data = "{\"calls\":12}".toByteArray()
        val blob = BackupCodec.encrypt(data, "correct horse battery".toCharArray(), iterations = 20_000)
        assertTrue(BackupCodec.decrypt(blob, "correct horse battery".toCharArray()).contentEquals(data))
        try { BackupCodec.decrypt(blob, "wrong passphrase!!".toCharArray()); fail("should fail") } catch (e: BackupCodec.WrongPassphraseOrCorrupt) {}
        val tampered = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        try { BackupCodec.decrypt(tampered, "correct horse battery".toCharArray()); fail("should fail") } catch (e: BackupCodec.WrongPassphraseOrCorrupt) {}
        assertNotNull(BackupCodec.passphraseProblem("short".toCharArray()))
    }

    @Test fun fyLabelPads() = assertEquals("FY 2008-09", Periods.fyLabel(LocalDate.of(2008, 4, 1)))
}

class ScaleTests {
    @Test fun hundredThousandEventsComputeQuickly() {
        val rnd = java.util.Random(42)
        val start = at(2023, 1, 1, 0, 0)
        val facts = (0 until 100_000).map { i ->
            val person = rnd.nextInt(20_000).toLong()
            val out = Outcome.fromProviderType(1 + rnd.nextInt(6))
            CallFact(i.toLong(), start + i * 900_000L, if (out == Outcome.INCOMING || out == Outcome.OUTGOING) rnd.nextInt(1800).toLong() else 0,
                out, "+9198${"%08d".format(person)}", person, "Person $person", Taxonomy.leaves()[rnd.nextInt(Taxonomy.leaves().size)].key)
        }
        val now = facts.last().startedAt
        val t0 = System.nanoTime()
        val d = Analytics.dashboard(facts, Periods.resolve(PeriodPreset.ALL, now, IST, allFrom = start), WorkHours(), IST)
        val stats = Analytics.contacts(facts)
        val chains = Callbacks.chains(facts, now)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("100k events: dashboard + contacts + callback chains in $ms ms (JVM, 2 cores)")
        assertEquals(100_000, d.events)
        assertTrue(stats.size <= 20_000)
        assertTrue(chains.isNotEmpty())
        assertTrue("took $ms ms", ms < 15_000)
    }
}
