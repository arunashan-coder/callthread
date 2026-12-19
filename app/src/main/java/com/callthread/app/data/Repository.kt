package com.callthread.app.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.callthread.app.sync.CallLogReader
import com.callthread.app.sync.ContactsReader
import com.callthread.app.sync.LibPhoneNormalizer
import com.callthread.app.sync.ProviderCall
import com.callthread.app.sync.granted
import com.callthread.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.ZoneId

data class SyncReport(val added: Int, val duplicates: Int, val flagged: Int, val markedMissing: Int, val peopleLinked: Int, val error: String? = null, val at: Long = System.currentTimeMillis())
data class ImportReport(val added: Int, val duplicates: Int, val flagged: Int, val problems: List<ImportProblem>, val mapping: Map<String, String>)
data class RecordingImportReport(val imported: Int, val duplicates: Int, val unsupported: Int, val autoLinked: Int, val candidates: Int, val errors: List<String>)

/**
 * Single source of truth for the UI, workers and the share-sheet entry point. All analytics are
 * computed from [facts], which is one query over the ledger, so every surface reconciles.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Repository(private val app: Context, val db: AppDatabase, val prefs: Prefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val syncMutex = Mutex()
    private val callLog = CallLogReader(app)
    private val contacts = ContactsReader(app)

    fun normalizer(): PhoneNormalizer = LibPhoneNormalizer(prefs.defaultAreaCode.ifBlank { null })
    fun zone(): ZoneId = prefs.zone()

    private val demoFlow = prefs.version.map { prefs.demoMode }.distinctUntilChanged()

    val facts: StateFlow<List<CallFact>> = demoFlow.flatMapLatest { demo -> db.calls().observeFacts(demo) }
        .combine(prefs.version) { rows, _ -> val norm = normalizer(); val sims = prefs.simLabelMap(); rows.map { toFact(it, norm, sims) } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val people: StateFlow<List<PersonEntity>> = demoFlow.flatMapLatest { db.people().observeAll(it) }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val organisations: StateFlow<List<OrganisationEntity>> = db.people().observeOrgs().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val rules: StateFlow<List<RuleEntity>> = db.rules().observe().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val audit: StateFlow<List<AuditEntity>> = db.rules().observeAudit().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val recordings: StateFlow<List<RecordingEntity>> = demoFlow.flatMapLatest { db.recordings().observeAll(it) }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val links: StateFlow<List<RecordingLinkEntity>> = db.recordings().observeLinks().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val notes: StateFlow<List<CallNoteEntity>> = db.work().observeNotes().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val flags: StateFlow<List<CallFlagEntity>> = db.work().observeFlags().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val followUps: StateFlow<List<FollowUpEntity>> = db.work().observeFollowUps().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val decisions: StateFlow<List<CallbackDecisionEntity>> = db.work().observeDecisions().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val review: StateFlow<List<ReviewItemEntity>> = db.work().observeOpenReview().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val batches: StateFlow<List<ImportBatchEntity>> = db.work().observeBatches().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val syncState: StateFlow<Map<String, String>> = db.work().observeState().map { l -> l.associate { it.key to it.value } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    val savedFilters: StateFlow<List<SavedFilterEntity>> = db.work().observeSavedFilters().stateIn(scope, SharingStarted.Eagerly, emptyList())

    val chains: StateFlow<List<MissedChain>> = combine(facts, decisions, prefs.version) { f, d, _ ->
        val manual = d.associate { it.chainKey to (runCatching { CallbackStatus.valueOf(it.status) }.getOrNull() ?: CallbackStatus.DISMISSED) }
        Callbacks.chains(f, System.currentTimeMillis(), prefs.callbackRules(), manual)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy

    private fun toFact(r: FactRow, norm: PhoneNormalizer, sims: Map<String, String>): CallFact {
        val name = r.personName ?: r.cachedName?.takeIf { it.isNotBlank() } ?: norm.format(r.identityKey)
        return CallFact(
            id = r.id, startedAt = r.startedAt, durationSec = r.durationSec,
            outcome = runCatching { Outcome.valueOf(r.outcome) }.getOrDefault(Outcome.OTHER),
            identityKey = r.identityKey, personId = r.personId, displayName = name,
            category = r.category ?: if (r.identityKey.startsWith("short:")) "other.service" else "other.unsaved",
            organisationId = r.organisationId, organisation = r.orgName,
            simLabel = r.phoneAccountId?.let { sims[it] ?: "Account …${it.takeLast(4)}" },
            source = runCatching { Source.valueOf(r.source) }.getOrDefault(Source.CALL_LOG),
            hasRecording = r.hasRecording, isVip = r.vip == true, video = (r.features ?: 0) and 1 != 0,
        )
    }

    fun entityIndex(): EntityIndex = EntityIndex(
        people = people.value.associate { it.id to it.displayName },
        organisations = organisations.value.associate { it.id to it.name },
        personOrganisation = people.value.mapNotNull { p -> p.organisationId?.let { p.id to it } }.toMap(),
    )

    private suspend fun putState(k: String, v: String) = db.work().putState(SyncStateEntity(k, v))
    private suspend fun state(k: String) = db.work().state(k)

    // ------------------------------------------------------------------ Sync

    /** Incremental, idempotent sync. Safe to call from the UI, the observer or WorkManager at any time. */
    suspend fun syncNow(reason: String): SyncReport = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            _busy.value = "Syncing call history"
            try {
                var added = 0; var dups = 0; var flagged = 0; var missing = 0; var linked = 0
                val now = System.currentTimeMillis()
                if (prefs.callLogEnabled && callLog.hasPermission()) {
                    val batchId = db.work().insertBatch(ImportBatchEntity(source = Source.CALL_LOG.name, label = "Call log sync ($reason)", startedAt = now, finishedAt = null, added = 0, duplicates = 0, flagged = 0, problems = 0, note = null))
                    val after = db.calls().maxNativeRowId() ?: 0L
                    val norm = normalizer()
                    var maxLm = state("lastModified")?.toLongOrNull() ?: 0L
                    callLog.read(after, prefs.importFrom) { row ->
                        val r = kotlinx.coroutines.runBlocking { insertProviderRow(row, norm, batchId, now) }
                        when (r) { 0 -> added++; 1 -> dups++; 2 -> { added++; flagged++ } }
                        row.lastModified?.let { if (it > maxLm) maxLm = it }
                    }
                    callLog.modifiedSince(state("lastModified")?.toLongOrNull() ?: 0L) { row ->
                        kotlinx.coroutines.runBlocking {
                            db.calls().refreshFromProvider(Dedup.callLogKey(row.id), row.duration, Outcome.fromProviderType(row.type).name, row.type, row.lastModified, row.cachedName)
                        }
                        row.lastModified?.let { if (it > maxLm) maxLm = it }
                    }
                    // Rows deleted from the system log stay archived here, marked "missing from source".
                    val providerIds = callLog.allIds()
                    val gone = db.calls().presentNativeIds().filter { it !in providerIds }
                    gone.chunked(500).forEach { db.calls().markMissing(it, now) }
                    missing = gone.size
                    putState("lastModified", maxLm.toString())
                    putState("lastSyncAt", now.toString())
                    putState("lastSyncReason", reason)
                    putState("providerRows", providerIds.size.toString())
                    putState("lastError", "")
                    db.work().updateBatch(ImportBatchEntity(batchId, Source.CALL_LOG.name, "Call log sync ($reason)", now, System.currentTimeMillis(), added, dups, flagged, 0, if (missing > 0) "$missing rows no longer in system log" else null))
                }
                if (prefs.contactsEnabled && contacts.hasPermission()) linked = resolveContacts()
                reclassifyAll()
                matchUnlinkedRecordings()
                SyncReport(added, dups, flagged, missing, linked)
            } catch (e: SecurityException) {
                putState("lastError", "Permission revoked: reading stopped. Your archived ledger is kept.")
                SyncReport(0, 0, 0, 0, 0, "Permission was revoked. CallThread stopped reading and kept your existing ledger.")
            } catch (e: Exception) {
                putState("lastError", e.javaClass.simpleName)
                SyncReport(0, 0, 0, 0, 0, "Sync failed: ${e.javaClass.simpleName}")
            } finally { _busy.value = null }
        }
    }

    /** @return 0 inserted, 1 duplicate, 2 inserted and flagged for review */
    private suspend fun insertProviderRow(row: ProviderCall, norm: PhoneNormalizer, batchId: Long, now: Long): Int {
        val presentation = Presentation.fromProvider(row.presentation)
        val n = norm.normalize(row.number, presentation)
        val outcome = Outcome.fromProviderType(row.type)
        val key = Dedup.callLogKey(row.id)
        val fp = Dedup.fingerprint(n.key, row.date, outcome, row.duration)
        return insertCandidate(Dedup.Candidate(key, fp, Source.CALL_LOG, n.key, row.date, outcome, row.duration)) {
            CallEventEntity(
                sourceKey = key, fingerprint = fp, source = Source.CALL_LOG.name, nativeRowId = row.id, numberRaw = row.number ?: "",
                identityKey = n.key, numberKind = n.kind.name, extension = n.extension, presentation = presentation.name,
                startedAt = row.date, durationSec = row.duration, providerType = row.type, outcome = outcome.name,
                phoneAccountId = row.accountId, phoneAccountComponent = row.accountComponent, features = row.features,
                missedReason = row.missedReason, blockReason = row.blockReason, viaNumber = row.viaNumber, cachedName = row.cachedName,
                countryIso = row.countryIso, providerLastModified = row.lastModified, importBatchId = batchId, importedAt = now,
            )
        }
    }

    private suspend fun insertCandidate(c: Dedup.Candidate, build: () -> CallEventEntity): Int {
        val existsKey = db.calls().hasSourceKey(c.sourceKey)
        val existsFp = !existsKey && db.calls().hasFingerprint(c.fingerprint)
        val nearby = if (existsKey || existsFp) emptyList() else db.calls().nearby(c.identityKey, c.startedAt - 120_000, c.startedAt + 120_000).map {
            Dedup.Candidate(it.sourceKey, it.fingerprint, runCatching { Source.valueOf(it.source) }.getOrDefault(Source.CALL_LOG), it.identityKey, it.startedAt,
                runCatching { Outcome.valueOf(it.outcome) }.getOrDefault(Outcome.OTHER), it.durationSec)
        }
        return when (val d = Dedup.decide(c, if (existsKey) setOf(c.sourceKey) else emptySet(), if (existsFp) setOf(c.fingerprint) else emptySet(), nearby)) {
            is Dedup.Decision.Duplicate -> 1
            is Dedup.Decision.Insert -> { db.calls().insert(build()); 0 }
            is Dedup.Decision.InsertAndReview -> {
                val id = db.calls().insert(build())
                db.work().insertReview(ReviewItemEntity(kind = "DUPLICATE_EVENT", refA = id.toString(), refB = d.existingSourceKey, reason = d.reason, status = "OPEN", createdAt = System.currentTimeMillis()))
                2
            }
        }
    }

    private fun normOrg(name: String) = name.lowercase().replace(Regex("""[.,]"""), " ")
        .replace(Regex("""\b(pvt|private|ltd|limited|llp|inc|co|company|corp|corporation)\b"""), " ").replace(Regex("""\s+"""), " ").trim()

    private suspend fun orgIdFor(company: String?): Long? {
        val c = company?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val n = normOrg(c).ifEmpty { return null }
        db.people().orgByName(n)?.let { return it.id }
        val id = db.people().insertOrg(OrganisationEntity(name = c, normalizedName = n, origin = "CONTACT_COMPANY", createdAt = System.currentTimeMillis()))
        return if (id > 0) id else db.people().orgByName(n)?.id
    }

    /** Links ledger numbers to saved contacts. Numbers saved on two different contacts are not guessed; they go to review. */
    private suspend fun resolveContacts(): Int {
        val index = contacts.index(normalizer())
        val now = System.currentTimeMillis()
        var linked = 0
        val seenPeople = HashSet<Long>()
        for (key in db.calls().identityKeys(false)) {
            if (key.startsWith("private") || key.startsWith("unknown")) continue
            val existing = db.people().phone(key)
            if (existing?.origin == "MANUAL") {
                // A profile you created for an unsaved number adopts the contact once you save the number, keeping your category, VIP flag and notes.
                val mp = db.people().byId(existing.personId)
                val r1 = index[key]?.singleOrNull()
                if (mp != null && mp.contactId == null && r1 != null && db.people().byContactId(r1.contactId) == null &&
                    (r1.lookupKey == null || db.people().byLookupKey(r1.lookupKey) == null)) {
                    db.people().update(mp.copy(contactId = r1.contactId, contactLookupKey = r1.lookupKey, displayName = r1.name, company = r1.company, title = r1.title,
                        contactGroups = r1.groups.joinToString("\n").ifEmpty { null }, labels = r1.label, organisationId = orgIdFor(r1.company), updatedAt = now))
                    db.people().snapshot(ContactSnapshotEntity(personId = mp.id, takenAt = now, displayName = r1.name, company = r1.company, title = r1.title))
                    db.people().upsertPhone(PersonPhoneEntity(key, mp.id, "CONTACT", r1.label, now)); linked++
                }
                seenPeople += existing.personId; continue
            }
            val refs = index[key].orEmpty()
            if (refs.size > 1) {
                if (db.work().allReview().none { it.kind == "SHARED_NUMBER" && it.refA == key && it.status == "OPEN" })
                    db.work().insertReview(ReviewItemEntity(kind = "SHARED_NUMBER", refA = key, refB = refs.joinToString(" / ") { it.name }, reason = "This number is saved on ${refs.size} different contacts", status = "OPEN", createdAt = now))
                continue
            }
            val ref = refs.firstOrNull() ?: continue
            val orgId = orgIdFor(ref.company)
            val groups = ref.groups.joinToString("\n").ifEmpty { null }
            var person = ref.lookupKey?.let { db.people().byLookupKey(it) } ?: db.people().byContactId(ref.contactId)
            if (person == null) {
                val id = db.people().insert(PersonEntity(contactId = ref.contactId, contactLookupKey = ref.lookupKey, displayName = ref.name, company = ref.company, title = ref.title,
                    contactGroups = groups, labels = ref.label, organisationId = orgId, manualCategory = null, category = Taxonomy.UNCLASSIFIED, categorySource = ClassSource.NONE.name,
                    categoryConfidence = 0.0, categoryReasons = "", categoryRuleId = null, vip = ref.starred, createdAt = now, updatedAt = now))
                db.people().snapshot(ContactSnapshotEntity(personId = id, takenAt = now, displayName = ref.name, company = ref.company, title = ref.title))
                person = db.people().byId(id)
            } else if (person.displayName != ref.name || person.company != ref.company || person.title != ref.title || person.contactGroups != groups || person.contactDeleted) {
                db.people().snapshot(ContactSnapshotEntity(personId = person.id, takenAt = now, displayName = ref.name, company = ref.company, title = ref.title))
                db.people().update(person.copy(displayName = ref.name, company = ref.company, title = ref.title, contactGroups = groups, labels = ref.label, organisationId = orgId, contactDeleted = false, updatedAt = now))
            }
            val pp = person ?: continue
            seenPeople += pp.id
            if (existing?.personId != pp.id) { db.people().upsertPhone(PersonPhoneEntity(key, pp.id, "CONTACT", ref.label, now)); linked++ }
        }
        // Contacts that disappeared keep their last known name (history is not rewritten) but are marked.
        for (p in db.people().all(false)) if (p.contactId != null && p.id !in seenPeople && !p.contactDeleted) {
            val stillThere = index.values.any { l -> l.any { it.contactId == p.contactId || (p.contactLookupKey != null && it.lookupKey == p.contactLookupKey) } }
            if (!stillThere) db.people().update(p.copy(contactDeleted = true, updatedAt = now))
        }
        db.people().pruneOrgs()
        return linked
    }

    // ------------------------------------------------------------------ Classification

    private fun RuleEntity.toCore() = ClassificationRule(id, runCatching { RuleField.valueOf(field) }.getOrDefault(RuleField.COMPANY),
        runCatching { RuleOp.valueOf(op) }.getOrDefault(RuleOp.CONTAINS), value, category, priority, enabled, version,
        excludePersonIds.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet())

    fun evidenceOf(p: PersonEntity, keys: List<String> = emptyList()) = ContactEvidence(
        name = p.displayName, company = p.company, title = p.title, groups = p.contactGroups?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
        labels = p.labels?.split('\n')?.filter { it.isNotBlank() }.orEmpty(), notes = null, numberKeys = keys, isSaved = p.contactId != null || p.manualCategory != null,
    )

    suspend fun reclassifyAll() = withContext(Dispatchers.IO) {
        val rules = db.rules().all().map { it.toCore() }
        val settings = prefs.classifierSettings()
        val phones = db.people().allPhones().groupBy { it.personId }
        for (p in db.people().everything()) {
            val s = Classifier.classify(evidenceOf(p, phones[p.id].orEmpty().map { it.identityKey }), rules, p.manualCategory, settings, p.id)
            val reasons = s.reasons.joinToString("\n")
            if (s.category != p.category || s.source.name != p.categorySource || reasons != p.categoryReasons || s.confidence != p.categoryConfidence)
                db.people().update(p.copy(category = s.category, categorySource = s.source.name, categoryConfidence = s.confidence, categoryReasons = reasons, categoryRuleId = s.ruleId, updatedAt = System.currentTimeMillis()))
        }
    }

    /** Ensures a person row exists for an unsaved number, so you can categorise, VIP or annotate it. */
    suspend fun personForIdentity(identityKey: String): Long = withContext(Dispatchers.IO) {
        db.people().phone(identityKey)?.let { return@withContext it.personId }
        val now = System.currentTimeMillis()
        val latest = db.calls().latestFor(identityKey)
        val name = latest?.cachedName?.takeIf { it.isNotBlank() } ?: normalizer().format(identityKey)
        val id = db.people().insert(PersonEntity(contactId = null, contactLookupKey = null, displayName = name, company = null, title = null, contactGroups = null, labels = null,
            organisationId = null, manualCategory = null, category = "other.unsaved", categorySource = ClassSource.DEFAULT.name, categoryConfidence = 1.0,
            categoryReasons = "Number is not saved in your contacts", categoryRuleId = null, createdAt = now, updatedAt = now, isDemo = prefs.demoMode))
        db.people().upsertPhone(PersonPhoneEntity(identityKey, id, "MANUAL", null, now))
        id
    }

    suspend fun setCategory(personIds: Collection<Long>, category: String?) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val before = JSONObject()
        for (id in personIds) {
            val p = db.people().byId(id) ?: continue
            before.put(id.toString(), p.manualCategory ?: JSONObject.NULL)
            db.people().update(p.copy(manualCategory = category, updatedAt = now))
        }
        db.rules().audit(AuditEntity(at = now, kind = if (personIds.size > 1) "BULK_CATEGORY" else "CATEGORY_SET", subject = personIds.joinToString(","),
            before = before.toString(), after = category ?: "(automatic)"))
        reclassifyAll()
    }

    suspend fun updatePerson(p: PersonEntity) = withContext(Dispatchers.IO) { db.people().update(p.copy(updatedAt = System.currentTimeMillis())) }

    suspend fun addRule(r: ClassificationRule): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val id = db.rules().insert(RuleEntity(field = r.field.name, op = r.op.name, value = r.value.trim(), category = r.category, priority = r.priority, enabled = true, version = 1, createdAt = now, updatedAt = now))
        db.rules().audit(AuditEntity(at = now, kind = "RULE_ADDED", subject = id.toString(), before = null, after = r.describe()))
        reclassifyAll(); id
    }

    suspend fun setRuleEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        val r = db.rules().byId(id) ?: return@withContext
        db.rules().update(r.copy(enabled = enabled, version = r.version + 1, updatedAt = System.currentTimeMillis()))
        db.rules().audit(AuditEntity(at = System.currentTimeMillis(), kind = if (enabled) "RULE_CHANGED" else "RULE_DISABLED", subject = id.toString(), before = "enabled=${r.enabled}", after = "enabled=$enabled"))
        reclassifyAll()
    }

    suspend fun deleteRule(id: Long) = withContext(Dispatchers.IO) {
        val r = db.rules().byId(id) ?: return@withContext
        db.rules().delete(id)
        db.rules().audit(AuditEntity(at = System.currentTimeMillis(), kind = "RULE_DELETED", subject = id.toString(), before = r.toCore().describe(), after = null))
        reclassifyAll()
    }

    fun previewRule(r: ClassificationRule): List<Classifier.Change> {
        val rulesNow = rules.value.map { it.toCore() }
        val settings = prefs.classifierSettings()
        val list = people.value.map { p ->
            val s = Classifier.classify(evidenceOf(p), rulesNow, p.manualCategory, settings, p.id)
            Triple(p.id, evidenceOf(p), s)
        }
        return Classifier.preview(r, list, rulesNow, settings)
    }

    /** Undo the most recent category change or rule change. Returns a description, or null if nothing to undo. */
    suspend fun undoLast(): String? = withContext(Dispatchers.IO) {
        val a = db.rules().lastUndoable() ?: return@withContext null
        when (a.kind) {
            "CATEGORY_SET", "BULK_CATEGORY" -> {
                val before = JSONObject(a.before ?: "{}")
                before.keys().forEach { k -> db.people().byId(k.toLong())?.let { p -> db.people().update(p.copy(manualCategory = if (before.isNull(k)) null else before.getString(k))) } }
            }
            "RULE_ADDED" -> db.rules().delete(a.subject.toLong())
            "RULE_DISABLED", "RULE_CHANGED" -> db.rules().byId(a.subject.toLong())?.let { db.rules().update(it.copy(enabled = a.before == "enabled=true", version = it.version + 1)) }
        }
        db.rules().markUndone(a.id)
        reclassifyAll()
        "Undid: ${a.kind.lowercase().replace('_', ' ')}"
    }

    // ------------------------------------------------------------------ Imports

    suspend fun importHistoryFile(uri: Uri): ImportReport = withContext(Dispatchers.IO) {
        _busy.value = "Importing file"
        try {
            val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            val name = displayName(uri) ?: "file"
            val parsed = if (text.trimStart().startsWith("[") || text.trimStart().startsWith("{")) parseJsonHistory(text) else CallImport.fromCsv(text, zone())
            val now = System.currentTimeMillis()
            val batchId = db.work().insertBatch(ImportBatchEntity(source = Source.MANUAL_IMPORT.name, label = name, startedAt = now, finishedAt = null, added = 0, duplicates = 0, flagged = 0, problems = parsed.problems.size, note = null))
            var added = 0; var dups = 0; var flagged = 0
            val norm = normalizer()
            for (c in parsed.calls) {
                val n = norm.normalize(c.numberRaw)
                val fp = Dedup.fingerprint(n.key, c.startedAt, c.outcome, c.durationSec)
                // Source key from content, so re-importing the same file (or an overlapping export) stays idempotent.
                val key = "file:$fp"
                when (insertCandidate(Dedup.Candidate(key, fp, Source.MANUAL_IMPORT, n.key, c.startedAt, c.outcome, c.durationSec)) {
                    CallEventEntity(sourceKey = key, fingerprint = fp, source = Source.MANUAL_IMPORT.name, nativeRowId = null, numberRaw = c.numberRaw, identityKey = n.key,
                        numberKind = n.kind.name, extension = n.extension, presentation = Presentation.ALLOWED.name, startedAt = c.startedAt, durationSec = c.durationSec,
                        providerType = null, outcome = c.outcome.name, phoneAccountId = c.sim, phoneAccountComponent = null, features = null, missedReason = null,
                        blockReason = null, viaNumber = null, cachedName = c.name, countryIso = null, providerLastModified = null, importBatchId = batchId, importedAt = now)
                }) { 0 -> added++; 1 -> dups++; else -> { added++; flagged++ } }
            }
            db.work().updateBatch(ImportBatchEntity(batchId, Source.MANUAL_IMPORT.name, name, now, System.currentTimeMillis(), added, dups, flagged, parsed.problems.size, null))
            if (prefs.contactsEnabled && contacts.hasPermission()) resolveContacts()
            reclassifyAll()
            ImportReport(added, dups, flagged, parsed.problems, parsed.mapping)
        } finally { _busy.value = null }
    }

    private fun parseJsonHistory(text: String): ImportParse {
        val arr = text.trim().let { if (it.startsWith("{")) JSONObject(it).optJSONArray("calls") ?: JSONArray() else JSONArray(it) }
        val keys = LinkedHashSet<String>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.keys()?.forEach { keys.add(it) }
        val header = keys.toList()
        val rows = (0 until arr.length()).map { i -> val o = arr.optJSONObject(i); header.map { k -> o?.opt(k)?.takeIf { it != JSONObject.NULL }?.toString() ?: "" } }
        return CallImport.fromRows(header, rows, zone())
    }

    suspend fun addManualCall(number: String, startedAt: Long, durationSec: Long, outcome: Outcome, note: String?): Boolean = withContext(Dispatchers.IO) {
        val n = normalizer().normalize(number)
        val fp = Dedup.fingerprint(n.key, startedAt, outcome, durationSec)
        val key = "manual:${java.util.UUID.randomUUID()}"
        val r = insertCandidate(Dedup.Candidate(key, fp, Source.MANUAL_ENTRY, n.key, startedAt, outcome, durationSec)) {
            CallEventEntity(sourceKey = key, fingerprint = fp, source = Source.MANUAL_ENTRY.name, nativeRowId = null, numberRaw = number, identityKey = n.key, numberKind = n.kind.name,
                extension = n.extension, presentation = Presentation.ALLOWED.name, startedAt = startedAt, durationSec = durationSec, providerType = null, outcome = outcome.name,
                phoneAccountId = null, phoneAccountComponent = null, features = null, missedReason = null, blockReason = null, viaNumber = null, cachedName = null,
                countryIso = null, providerLastModified = null, importBatchId = null, importedAt = System.currentTimeMillis(), isDemo = prefs.demoMode)
        }
        if (r != 1 && !note.isNullOrBlank()) db.calls().nearby(n.key, startedAt, startedAt).firstOrNull()?.let { addNote(it.id, null, note) }
        r != 1
    }

    suspend fun resolveReview(item: ReviewItemEntity, action: String) = withContext(Dispatchers.IO) {
        if (action == "DELETE_NEW" && item.kind == "DUPLICATE_EVENT") item.refA.toLongOrNull()?.let { id ->
            db.calls().byId(id)?.let { if (it.source != Source.CALL_LOG.name) db.calls().delete(id) }
        }
        db.work().setReviewStatus(item.id, when (action) { "DELETE_NEW" -> "MERGED"; "KEEP_BOTH" -> "KEPT_BOTH"; else -> "DISMISSED" })
    }

    // ------------------------------------------------------------------ Notes, flags, follow-ups, callbacks

    suspend fun addNote(callId: Long?, personId: Long?, text: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis(); db.work().insertNote(CallNoteEntity(callId = callId, personId = personId, text = text.trim(), createdAt = now, updatedAt = now))
    }
    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) { db.work().deleteNote(id) }
    suspend fun setBookmark(callId: Long, on: Boolean) = withContext(Dispatchers.IO) {
        val f = flags.value.firstOrNull { it.callId == callId }
        db.work().upsertFlag(CallFlagEntity(callId, on, f?.tags))
    }

    suspend fun saveFollowUp(f: FollowUpEntity): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (f.id == 0L) db.work().insertFollowUp(f.copy(createdAt = now, updatedAt = now)) else { db.work().updateFollowUp(f.copy(updatedAt = now)); f.id }
    }
    suspend fun deleteFollowUp(id: Long) = withContext(Dispatchers.IO) { db.work().deleteFollowUp(id) }

    suspend fun decideChain(chainKey: String, status: CallbackStatus?) = withContext(Dispatchers.IO) {
        if (status == null) db.work().undecide(chainKey) else db.work().decide(CallbackDecisionEntity(chainKey, status.name, System.currentTimeMillis()))
    }

    suspend fun saveFilter(name: String, json: String) = withContext(Dispatchers.IO) { db.work().insertSavedFilter(SavedFilterEntity(name = name, json = json, createdAt = System.currentTimeMillis())) }
    suspend fun deleteSavedFilter(id: Long) = withContext(Dispatchers.IO) { db.work().deleteSavedFilter(id) }

    // ------------------------------------------------------------------ Recordings

    private fun displayName(uri: Uri): String? = try {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) { null } ?: uri.lastPathSegment

    private fun sizeOf(uri: Uri): Long? = try {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    } catch (e: Exception) { null }

    private fun modifiedOf(uri: Uri): Long? = try {
        app.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    } catch (e: Exception) { null }

    private fun sha256(uri: Uri): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val ins = app.contentResolver.openInputStream(uri) ?: return null
            ins.use { val buf = ByteArray(64 * 1024); while (true) { val n = it.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { null }
    }

    private fun audioDurationSec(uri: Uri): Long? = try {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(app, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { it / 1000 } } finally { r.release() }
    } catch (e: Exception) { null }

    /**
     * Imports audio you picked or shared. Share-sheet grants are temporary, so shared files are copied into
     * private app storage; picked files keep a persistent read grant to the original unless you chose copies.
     */
    suspend fun importRecordings(uris: List<Uri>, source: String): RecordingImportReport = withContext(Dispatchers.IO) {
        _busy.value = "Importing recordings"
        var imported = 0; var dups = 0; var unsupported = 0; var auto = 0; var cand = 0
        val errors = mutableListOf<String>()
        try {
            for (uri in uris) {
                val name = displayName(uri) ?: "recording"
                val mime = app.contentResolver.getType(uri)
                if (!RecordingMatcher.isSupportedAudio(name) && mime?.startsWith("audio/") != true) { unsupported++; continue }
                if (source == "PICKER" || source == "FOLDER") runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val hash = sha256(uri)
                if (hash == null) { errors += "$name: could not be read"; continue }
                if (db.recordings().bySha(hash) != null) { dups++; continue }
                val copy = if (source == "SHARE" || prefs.keepRecordingCopies) copyPrivately(uri, hash, name) else null
                if ((source == "SHARE") && copy == null) { errors += "$name: could not be copied"; continue }
                val rec = RecordingEntity(uri = uri.toString(), displayName = name, mimeType = mime, sizeBytes = sizeOf(uri), sha256 = hash,
                    audioDurationSec = audioDurationSec(uri), fileModifiedAt = modifiedOf(uri), importedAt = System.currentTimeMillis(), importSource = source,
                    localCopyPath = copy, status = "AVAILABLE", isDemo = prefs.demoMode)
                val id = db.recordings().insert(rec)
                if (id <= 0) { dups++; continue }
                imported++
                when (matchRecording(rec.copy(id = id))) { 2 -> auto++; 1 -> cand++ }
            }
        } finally { _busy.value = null }
        RecordingImportReport(imported, dups, unsupported, auto, cand, errors)
    }

    private fun copyPrivately(uri: Uri, hash: String, name: String): String? = try {
        val dir = File(app.filesDir, "recordings").apply { mkdirs() }
        val f = File(dir, hash.take(24) + "." + name.substringAfterLast('.', "audio").lowercase().take(5))
        app.contentResolver.openInputStream(uri)?.use { ins -> f.outputStream().use { ins.copyTo(it) } }
        f.absolutePath
    } catch (e: Exception) { null }

    /** Lists audio files in the folder you granted (Storage Access Framework) and imports new ones. */
    suspend fun scanRecordingsFolder(): RecordingImportReport = withContext(Dispatchers.IO) {
        val tree = prefs.recordingsTreeUri?.let { Uri.parse(it) } ?: return@withContext RecordingImportReport(0, 0, 0, 0, 0, listOf("No folder chosen"))
        val known = db.recordings().all().map { it.uri }.toSet()
        val found = mutableListOf<Uri>()
        fun walk(docId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            app.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0); val name = c.getString(1) ?: ""; val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (depth < 3) walk(id, depth + 1) }
                    else if (RecordingMatcher.isSupportedAudio(name) || mime.startsWith("audio/")) {
                        val u = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        if (u.toString() !in known) found += u
                    }
                }
            }
        }
        try { walk(DocumentsContract.getTreeDocumentId(tree), 0) } catch (e: Exception) {
            return@withContext RecordingImportReport(0, 0, 0, 0, 0, listOf("Folder access was lost. Choose the folder again."))
        }
        importRecordings(found, "FOLDER")
    }

    /** @return 2 auto-linked, 1 candidates created, 0 nothing */
    private suspend fun matchRecording(rec: RecordingEntity): Int {
        val result = RecordingMatcher.match(RecordingInfo(rec.displayName, rec.audioDurationSec, rec.fileModifiedAt), facts.value, zone(), prefs.matchTolerance())
        val now = System.currentTimeMillis()
        result.autoLink?.let { a ->
            db.recordings().insertLink(RecordingLinkEntity(recordingId = rec.id, callId = a.callId, status = "AUTO", confidence = a.confidence, reasons = a.reasons.joinToString("\n"), at = now))
            return 2
        }
        for (c in result.candidates) db.recordings().insertLink(RecordingLinkEntity(recordingId = rec.id, callId = c.callId, status = "CANDIDATE", confidence = c.confidence, reasons = c.reasons.joinToString("\n"), at = now))
        return if (result.candidates.isNotEmpty()) 1 else 0
    }

    private suspend fun matchUnlinkedRecordings() {
        val linked = db.recordings().allLinks().map { it.recordingId }.toSet()
        db.recordings().all().filter { it.id !in linked && it.isDemo == prefs.demoMode }.forEach { matchRecording(it) }
    }

    suspend fun confirmLink(linkId: Long, recordingId: Long, exclusive: Boolean) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        db.recordings().setLinkStatus(linkId, "CONFIRMED", now)
        if (exclusive) db.recordings().rejectOthers(recordingId, linkId, now)
    }
    suspend fun rejectLink(linkId: Long) = withContext(Dispatchers.IO) { db.recordings().setLinkStatus(linkId, "REJECTED", System.currentTimeMillis()) }
    suspend fun manualLink(recordingId: Long, callId: Long) = withContext(Dispatchers.IO) {
        db.recordings().insertLink(RecordingLinkEntity(recordingId = recordingId, callId = callId, status = "CONFIRMED", confidence = 1.0, reasons = "Linked by you", at = System.currentTimeMillis()))
    }
    suspend fun saveResume(recordingId: Long, pos: Long) = withContext(Dispatchers.IO) { db.recordings().savePosition(recordingId, pos) }
    suspend fun addBookmark(recordingId: Long, pos: Long, label: String) = withContext(Dispatchers.IO) { db.recordings().addBookmark(RecordingBookmarkEntity(recordingId = recordingId, positionMs = pos, label = label, createdAt = System.currentTimeMillis())) }
    fun bookmarks(recordingId: Long) = db.recordings().observeBookmarks(recordingId)
    suspend fun deleteBookmark(id: Long) = withContext(Dispatchers.IO) { db.recordings().deleteBookmark(id) }

    /** Playable URI: the private copy if one exists, else the original. Marks the recording missing if it cannot be opened. */
    suspend fun playableUri(rec: RecordingEntity): Uri? = withContext(Dispatchers.IO) {
        rec.localCopyPath?.let { p -> val f = File(p); if (f.exists()) return@withContext Uri.fromFile(f) }
        val u = Uri.parse(rec.uri)
        val ok = try { app.contentResolver.openFileDescriptor(u, "r")?.use { true } ?: false } catch (e: Exception) { false }
        if (!ok) { db.recordings().setStatus(rec.id, "MISSING"); null } else { if (rec.status != "AVAILABLE") db.recordings().setStatus(rec.id, "AVAILABLE"); u }
    }

    /** Removes the recording from CallThread (and its private copy). The original file is not touched. */
    suspend fun deleteRecordingLocal(rec: RecordingEntity) = withContext(Dispatchers.IO) {
        rec.localCopyPath?.let { File(it).delete() }
        db.recordings().deleteLinksFor(rec.id)
        db.recordings().delete(rec.id)
        runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(rec.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Deletes the ORIGINAL file through the document provider. Only called after an explicit second confirmation. */
    suspend fun deleteRecordingOriginal(rec: RecordingEntity): Boolean = withContext(Dispatchers.IO) {
        val ok = try { DocumentsContract.deleteDocument(app.contentResolver, Uri.parse(rec.uri)) } catch (e: Exception) { false }
        if (ok) deleteRecordingLocal(rec)
        ok
    }

    fun recordingStorageBytes(): Long = File(app.filesDir, "recordings").listFiles()?.sumOf { it.length() } ?: 0L

    // ------------------------------------------------------------------ Export, backup, wipe

    suspend fun exportCsv(uri: Uri, facts: List<CallFact>, opt: LedgerExport.Options) = withContext(Dispatchers.IO) {
        val notesByCall = notes.value.filter { it.callId != null }.groupBy { it.callId!! }.mapValues { e -> e.value.joinToString(" | ") { it.text } }
        val csv = LedgerExport.csv(facts, zone(), opt, notesByCall)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray(Charsets.UTF_8)) } ?: error("Could not open destination")
    }

    private val backupTables = listOf("call_events", "people", "person_phones", "contact_snapshots", "organisations", "classification_rules", "audit_log",
        "recordings", "recording_links", "recording_bookmarks", "call_notes", "call_flags", "follow_ups", "callback_decisions", "import_batches",
        "review_items", "saved_filters", "transcripts", "transcript_segments", "action_items")

    /** Encrypted backup of the whole ledger and your work (not the audio files). */
    suspend fun backup(uri: Uri, passphrase: CharArray): Int = withContext(Dispatchers.IO) {
        _busy.value = "Creating encrypted backup"
        try {
            val sdb = db.openHelper.readableDatabase
            val root = JSONObject().put("format", "callthread-backup").put("schema", 1).put("createdAt", System.currentTimeMillis())
            val tables = JSONObject()
            var rows = 0
            for (t in backupTables) {
                val arr = JSONArray()
                sdb.query("SELECT * FROM `$t`").use { c ->
                    while (c.moveToNext()) {
                        val o = JSONObject()
                        for (i in 0 until c.columnCount) o.put(c.getColumnName(i), when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL; Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i); else -> c.getString(i) })
                        arr.put(o); rows++
                    }
                }
                tables.put(t, arr)
            }
            root.put("tables", tables)
            val blob = BackupCodec.encrypt(root.toString().toByteArray(Charsets.UTF_8), passphrase)
            app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(blob) } ?: error("Could not open destination")
            // Verify by reading it back.
            val check = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not verify")
            BackupCodec.decrypt(check, passphrase)
            rows
        } finally { _busy.value = null }
    }

    /** Replaces local data with the backup in one transaction. Wrong passphrase or damage fails before anything changes. */
    suspend fun restore(uri: Uri, passphrase: CharArray): Int = withContext(Dispatchers.IO) {
        _busy.value = "Restoring backup"
        try {
            val blob = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read file")
            val root = JSONObject(BackupCodec.decrypt(blob, passphrase).toString(Charsets.UTF_8))
            require(root.optString("format") == "callthread-backup") { "Not a CallThread backup" }
            require(root.optInt("schema") <= 1) { "This backup was made by a newer version of CallThread" }
            val tables = root.getJSONObject("tables")
            var rows = 0
            db.runInTransaction(Runnable {
                val w = db.openHelper.writableDatabase
                for (t in backupTables.reversed()) w.execSQL("DELETE FROM `$t`")
                w.execSQL("DELETE FROM sync_state")
                for (t in backupTables) {
                    val arr = tables.optJSONArray(t) ?: continue
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val cv = ContentValues()
                        o.keys().forEach { k ->
                            when (val v = o.get(k)) {
                                JSONObject.NULL -> cv.putNull(k); is Int -> cv.put(k, v.toLong()); is Long -> cv.put(k, v)
                                is Double -> cv.put(k, v); is Boolean -> cv.put(k, if (v) 1L else 0L); else -> cv.put(k, v.toString())
                            }
                        }
                        // Call-log row ids belong to the original phone: keep the event, detach it from this phone's provider ids.
                        if (t == "call_events" && cv.getAsString("source") == "CALL_LOG") {
                            cv.put("sourceKey", "restored:" + cv.getAsString("sourceKey")); cv.putNull("nativeRowId")
                        }
                        w.insert(t, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv); rows++
                    }
                }
            })
            // Recording files may not exist on this phone; check each and mark missing ones.
            db.recordings().all().forEach { r -> playableUri(r) }
            rows
        } finally { _busy.value = null }
    }

    suspend fun wipeRecordingsAndTranscripts() = withContext(Dispatchers.IO) {
        File(app.filesDir, "recordings").deleteRecursively()
        db.recordings().all().forEach { runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(it.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        db.work().wipeLinks(); db.work().wipeBookmarks(); db.work().wipeRecordings(); db.work().wipeSegments(); db.work().wipeActionItems(); db.work().wipeTranscripts()
        prefs.recordingsTreeUri?.let { runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        prefs.recordingsTreeUri = null
    }

    /** Deletes CallThread's own records. The system call log and your contacts are never touched. */
    suspend fun wipeLedger() = withContext(Dispatchers.IO) {
        with(db.work()) { wipeNotes(); wipeFlags(); wipeFollowUps(); wipeDecisions(); wipeBatches(); wipeReview(); wipeState(); wipeSavedFilters(); wipeLinks(); wipeSnapshots(); wipePhones(); wipePeople(); wipeOrgs(); wipeAudit(); wipeCalls() }
    }

    suspend fun wipeEverything() = withContext(Dispatchers.IO) {
        wipeRecordingsAndTranscripts(); wipeLedger(); db.work().wipeRules(); prefs.clearAll()
    }

    suspend fun purgeMissingFromSource(): Int = withContext(Dispatchers.IO) { db.calls().deleteMissingFromSource() }

    // ------------------------------------------------------------------ Demo data (fictional, separate)

    suspend fun loadDemo() = withContext(Dispatchers.IO) { DemoData.load(db, normalizer()); reclassifyAll() }
    suspend fun clearDemo() = withContext(Dispatchers.IO) {
        db.people().deleteDemoPhones(); db.people().deleteDemo(); db.calls().deleteDemo(); db.recordings().deleteDemo(); db.recordings().pruneLinks(); db.people().pruneOrgs()
    }

    fun permissionSummary(): Map<String, Boolean> = mapOf(
        "callLog" to app.granted(Manifest.permission.READ_CALL_LOG),
        "contacts" to app.granted(Manifest.permission.READ_CONTACTS),
        "notifications" to (android.os.Build.VERSION.SDK_INT < 33 || app.granted(Manifest.permission.POST_NOTIFICATIONS)),
    )
}
