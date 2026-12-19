package com.callthread.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Flat projection used to build core.CallFact. One query, so every screen reconciles to the same rows. */
data class FactRow(
    val id: Long,
    val startedAt: Long,
    val durationSec: Long,
    val outcome: String,
    val identityKey: String,
    val source: String,
    val phoneAccountId: String?,
    val features: Int?,
    val cachedName: String?,
    val numberRaw: String,
    val personId: Long?,
    val personName: String?,
    val category: String?,
    val organisationId: Long?,
    val orgName: String?,
    val vip: Boolean?,
    val hasRecording: Boolean,
)

data class CountRow(val k: String, val n: Int)

@Dao
interface CallDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: CallEventEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM call_events WHERE sourceKey = :key)")
    suspend fun hasSourceKey(key: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM call_events WHERE fingerprint = :fp)")
    suspend fun hasFingerprint(fp: String): Boolean

    @Query("SELECT * FROM call_events WHERE identityKey = :key AND startedAt BETWEEN :from AND :to")
    suspend fun nearby(key: String, from: Long, to: Long): List<CallEventEntity>

    @Query("SELECT * FROM call_events WHERE id = :id")
    suspend fun byId(id: Long): CallEventEntity?

    @Query("SELECT * FROM call_events WHERE id = :id")
    fun observe(id: Long): Flow<CallEventEntity?>

    @Query("""SELECT c.id, c.startedAt, c.durationSec, c.outcome, c.identityKey, c.source, c.phoneAccountId, c.features, c.cachedName, c.numberRaw,
        pp.personId AS personId, p.displayName AS personName, p.category AS category, p.organisationId AS organisationId, o.name AS orgName, p.vip AS vip,
        EXISTS(SELECT 1 FROM recording_links l WHERE l.callId = c.id AND l.status IN ('CONFIRMED','AUTO')) AS hasRecording
        FROM call_events c
        LEFT JOIN person_phones pp ON pp.identityKey = c.identityKey
        LEFT JOIN people p ON p.id = pp.personId
        LEFT JOIN organisations o ON o.id = p.organisationId
        WHERE (:demo = 1 AND c.isDemo = 1) OR (:demo = 0 AND c.isDemo = 0)
        ORDER BY c.startedAt DESC""")
    fun observeFacts(demo: Boolean): Flow<List<FactRow>>

    @Query("SELECT MAX(nativeRowId) FROM call_events WHERE source = 'CALL_LOG'")
    suspend fun maxNativeRowId(): Long?

    @Query("SELECT nativeRowId FROM call_events WHERE source = 'CALL_LOG' AND nativeRowId IS NOT NULL AND missingFromSourceSince IS NULL")
    suspend fun presentNativeIds(): List<Long>

    @Query("UPDATE call_events SET missingFromSourceSince = :at WHERE source = 'CALL_LOG' AND nativeRowId IN (:ids)")
    suspend fun markMissing(ids: List<Long>, at: Long)

    @Query("UPDATE call_events SET durationSec = :dur, outcome = :outcome, providerType = :type, providerLastModified = :lm, cachedName = :name WHERE sourceKey = :key")
    suspend fun refreshFromProvider(key: String, dur: Long, outcome: String, type: Int, lm: Long?, name: String?)

    @Query("SELECT COUNT(*) FROM call_events WHERE isDemo = 0")
    suspend fun countReal(): Int

    @Query("SELECT MIN(startedAt) FROM call_events WHERE isDemo = :demo")
    suspend fun oldest(demo: Boolean): Long?

    @Query("SELECT source AS k, COUNT(*) AS n FROM call_events WHERE isDemo = 0 GROUP BY source")
    suspend fun countBySource(): List<CountRow>

    @Query("SELECT COUNT(*) FROM call_events WHERE missingFromSourceSince IS NOT NULL")
    suspend fun countMissingFromSource(): Int

    @Query("SELECT DISTINCT identityKey FROM call_events WHERE isDemo = :demo")
    suspend fun identityKeys(demo: Boolean): List<String>

    @Query("SELECT DISTINCT phoneAccountId FROM call_events WHERE phoneAccountId IS NOT NULL")
    suspend fun phoneAccounts(): List<String>

    @Query("SELECT * FROM call_events WHERE identityKey = :key ORDER BY startedAt DESC LIMIT 1")
    suspend fun latestFor(key: String): CallEventEntity?

    @Query("DELETE FROM call_events WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM call_events WHERE missingFromSourceSince IS NOT NULL")
    suspend fun deleteMissingFromSource(): Int

    @Query("DELETE FROM call_events WHERE isDemo = 1")
    suspend fun deleteDemo()

    @Query("DELETE FROM call_events WHERE isDemo = 0")
    suspend fun deleteReal()

    @Query("SELECT * FROM call_events WHERE isDemo = 0")
    suspend fun allReal(): List<CallEventEntity>

    @Insert
    suspend fun insertAll(list: List<CallEventEntity>)
}

@Dao
interface PeopleDao {
    @Insert suspend fun insert(p: PersonEntity): Long
    @Update suspend fun update(p: PersonEntity)
    @Query("SELECT * FROM people WHERE id = :id") suspend fun byId(id: Long): PersonEntity?
    @Query("SELECT * FROM people WHERE id = :id") fun observe(id: Long): Flow<PersonEntity?>
    @Query("SELECT * FROM people WHERE contactLookupKey = :key LIMIT 1") suspend fun byLookupKey(key: String): PersonEntity?
    @Query("SELECT * FROM people WHERE contactId = :cid LIMIT 1") suspend fun byContactId(cid: Long): PersonEntity?
    @Query("SELECT * FROM people WHERE isDemo = :demo ORDER BY displayName COLLATE NOCASE") fun observeAll(demo: Boolean): Flow<List<PersonEntity>>
    @Query("SELECT * FROM people WHERE isDemo = :demo") suspend fun all(demo: Boolean): List<PersonEntity>
    @Query("SELECT * FROM people") suspend fun everything(): List<PersonEntity>
    @Query("DELETE FROM people WHERE isDemo = 1") suspend fun deleteDemo()
    @Query("DELETE FROM people WHERE isDemo = 0") suspend fun deleteReal()
    @Insert suspend fun insertAll(list: List<PersonEntity>)

    @Upsert suspend fun upsertPhone(p: PersonPhoneEntity)
    @Query("SELECT * FROM person_phones WHERE identityKey = :key") suspend fun phone(key: String): PersonPhoneEntity?
    @Query("SELECT * FROM person_phones WHERE personId = :pid") suspend fun phonesOf(pid: Long): List<PersonPhoneEntity>
    @Query("SELECT * FROM person_phones WHERE personId = :pid") fun observePhonesOf(pid: Long): Flow<List<PersonPhoneEntity>>
    @Query("SELECT * FROM person_phones") suspend fun allPhones(): List<PersonPhoneEntity>
    @Query("DELETE FROM person_phones WHERE identityKey = :key") suspend fun unlinkPhone(key: String)
    @Query("DELETE FROM person_phones WHERE personId IN (SELECT id FROM people WHERE isDemo = 1)") suspend fun deleteDemoPhones()
    @Query("DELETE FROM person_phones WHERE personId IN (SELECT id FROM people WHERE isDemo = 0)") suspend fun deleteRealPhones()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPhones(list: List<PersonPhoneEntity>)

    @Insert suspend fun snapshot(s: ContactSnapshotEntity)
    @Query("SELECT * FROM contact_snapshots WHERE personId = :pid ORDER BY takenAt DESC") suspend fun snapshots(pid: Long): List<ContactSnapshotEntity>
    @Query("SELECT * FROM contact_snapshots") suspend fun allSnapshots(): List<ContactSnapshotEntity>
    @Insert suspend fun insertSnapshots(list: List<ContactSnapshotEntity>)

    @Query("SELECT * FROM organisations WHERE normalizedName = :n") suspend fun orgByName(n: String): OrganisationEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertOrg(o: OrganisationEntity): Long
    @Query("SELECT * FROM organisations ORDER BY name COLLATE NOCASE") fun observeOrgs(): Flow<List<OrganisationEntity>>
    @Query("SELECT * FROM organisations") suspend fun allOrgs(): List<OrganisationEntity>
    @Query("DELETE FROM organisations WHERE id NOT IN (SELECT organisationId FROM people WHERE organisationId IS NOT NULL)") suspend fun pruneOrgs()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertOrgs(list: List<OrganisationEntity>)
}

@Dao
interface RuleDao {
    @Insert suspend fun insert(r: RuleEntity): Long
    @Update suspend fun update(r: RuleEntity)
    @Query("SELECT * FROM classification_rules ORDER BY priority DESC, id") fun observe(): Flow<List<RuleEntity>>
    @Query("SELECT * FROM classification_rules") suspend fun all(): List<RuleEntity>
    @Query("SELECT * FROM classification_rules WHERE id = :id") suspend fun byId(id: Long): RuleEntity?
    @Query("DELETE FROM classification_rules WHERE id = :id") suspend fun delete(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(list: List<RuleEntity>)

    @Insert suspend fun audit(a: AuditEntity): Long
    @Query("SELECT * FROM audit_log ORDER BY at DESC LIMIT 200") fun observeAudit(): Flow<List<AuditEntity>>
    @Query("SELECT * FROM audit_log WHERE undone = 0 AND kind IN ('CATEGORY_SET','RULE_ADDED','RULE_CHANGED','RULE_DISABLED','BULK_CATEGORY') ORDER BY at DESC LIMIT 1") suspend fun lastUndoable(): AuditEntity?
    @Query("UPDATE audit_log SET undone = 1 WHERE id = :id") suspend fun markUndone(id: Long)
    @Query("SELECT * FROM audit_log") suspend fun allAudit(): List<AuditEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAudit(list: List<AuditEntity>)
}

@Dao
interface RecordingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(r: RecordingEntity): Long
    @Update suspend fun update(r: RecordingEntity)
    @Query("SELECT * FROM recordings WHERE sha256 = :h") suspend fun bySha(h: String): RecordingEntity?
    @Query("SELECT * FROM recordings WHERE id = :id") suspend fun byId(id: Long): RecordingEntity?
    @Query("SELECT * FROM recordings WHERE isDemo = :demo ORDER BY COALESCE(fileModifiedAt, importedAt) DESC") fun observeAll(demo: Boolean): Flow<List<RecordingEntity>>
    @Query("SELECT * FROM recordings") suspend fun all(): List<RecordingEntity>
    @Query("DELETE FROM recordings WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM recordings WHERE isDemo = 1") suspend fun deleteDemo()
    @Query("DELETE FROM recordings") suspend fun deleteAll()
    @Query("UPDATE recordings SET resumePositionMs = :pos WHERE id = :id") suspend fun savePosition(id: Long, pos: Long)
    @Query("UPDATE recordings SET status = :status WHERE id = :id") suspend fun setStatus(id: Long, status: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(list: List<RecordingEntity>)

    @Insert suspend fun insertLink(l: RecordingLinkEntity): Long
    @Query("SELECT * FROM recording_links WHERE recordingId = :rid ORDER BY confidence DESC") suspend fun linksFor(rid: Long): List<RecordingLinkEntity>
    @Query("SELECT * FROM recording_links") fun observeLinks(): Flow<List<RecordingLinkEntity>>
    @Query("SELECT * FROM recording_links") suspend fun allLinks(): List<RecordingLinkEntity>
    @Query("UPDATE recording_links SET status = :status, at = :at WHERE id = :id") suspend fun setLinkStatus(id: Long, status: String, at: Long)
    @Query("UPDATE recording_links SET status = 'REJECTED', at = :at WHERE recordingId = :rid AND id != :keep AND status IN ('CANDIDATE','AUTO','CONFIRMED')") suspend fun rejectOthers(rid: Long, keep: Long, at: Long)
    @Query("DELETE FROM recording_links WHERE recordingId = :rid") suspend fun deleteLinksFor(rid: Long)
    @Query("DELETE FROM recording_links WHERE recordingId NOT IN (SELECT id FROM recordings)") suspend fun pruneLinks()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLinks(list: List<RecordingLinkEntity>)

    @Insert suspend fun addBookmark(b: RecordingBookmarkEntity): Long
    @Query("SELECT * FROM recording_bookmarks WHERE recordingId = :rid ORDER BY positionMs") fun observeBookmarks(rid: Long): Flow<List<RecordingBookmarkEntity>>
    @Query("DELETE FROM recording_bookmarks WHERE id = :id") suspend fun deleteBookmark(id: Long)
    @Query("SELECT * FROM recording_bookmarks") suspend fun allBookmarks(): List<RecordingBookmarkEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBookmarks(list: List<RecordingBookmarkEntity>)
}

@Dao
interface WorkDao {
    // Notes
    @Insert suspend fun insertNote(n: CallNoteEntity): Long
    @Update suspend fun updateNote(n: CallNoteEntity)
    @Query("DELETE FROM call_notes WHERE id = :id") suspend fun deleteNote(id: Long)
    @Query("SELECT * FROM call_notes ORDER BY createdAt DESC") fun observeNotes(): Flow<List<CallNoteEntity>>
    @Query("SELECT * FROM call_notes") suspend fun allNotes(): List<CallNoteEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNotes(list: List<CallNoteEntity>)

    // Flags
    @Upsert suspend fun upsertFlag(f: CallFlagEntity)
    @Query("SELECT * FROM call_flags") fun observeFlags(): Flow<List<CallFlagEntity>>
    @Query("SELECT * FROM call_flags") suspend fun allFlags(): List<CallFlagEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFlags(list: List<CallFlagEntity>)

    // Follow-ups
    @Insert suspend fun insertFollowUp(f: FollowUpEntity): Long
    @Update suspend fun updateFollowUp(f: FollowUpEntity)
    @Query("SELECT * FROM follow_ups WHERE id = :id") suspend fun followUp(id: Long): FollowUpEntity?
    @Query("SELECT * FROM follow_ups ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt, createdAt DESC") fun observeFollowUps(): Flow<List<FollowUpEntity>>
    @Query("SELECT * FROM follow_ups") suspend fun allFollowUps(): List<FollowUpEntity>
    @Query("SELECT * FROM follow_ups WHERE status IN ('PENDING','SNOOZED') AND remind = 1 AND dueAt IS NOT NULL AND dueAt <= :until") suspend fun dueReminders(until: Long): List<FollowUpEntity>
    @Query("DELETE FROM follow_ups WHERE id = :id") suspend fun deleteFollowUp(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFollowUps(list: List<FollowUpEntity>)

    // Callback decisions
    @Upsert suspend fun decide(d: CallbackDecisionEntity)
    @Query("DELETE FROM callback_decisions WHERE chainKey = :key") suspend fun undecide(key: String)
    @Query("SELECT * FROM callback_decisions") fun observeDecisions(): Flow<List<CallbackDecisionEntity>>
    @Query("SELECT * FROM callback_decisions") suspend fun allDecisions(): List<CallbackDecisionEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDecisions(list: List<CallbackDecisionEntity>)

    // Imports, review, sync state, saved filters
    @Insert suspend fun insertBatch(b: ImportBatchEntity): Long
    @Update suspend fun updateBatch(b: ImportBatchEntity)
    @Query("SELECT * FROM import_batches ORDER BY startedAt DESC LIMIT 50") fun observeBatches(): Flow<List<ImportBatchEntity>>
    @Query("SELECT * FROM import_batches") suspend fun allBatches(): List<ImportBatchEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBatches(list: List<ImportBatchEntity>)

    @Insert suspend fun insertReview(r: ReviewItemEntity): Long
    @Query("UPDATE review_items SET status = :status WHERE id = :id") suspend fun setReviewStatus(id: Long, status: String)
    @Query("SELECT * FROM review_items WHERE status = 'OPEN' ORDER BY createdAt DESC") fun observeOpenReview(): Flow<List<ReviewItemEntity>>
    @Query("SELECT * FROM review_items") suspend fun allReview(): List<ReviewItemEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReviews(list: List<ReviewItemEntity>)

    @Upsert suspend fun putState(s: SyncStateEntity)
    @Query("SELECT value FROM sync_state WHERE `key` = :key") suspend fun state(key: String): String?
    @Query("SELECT * FROM sync_state") fun observeState(): Flow<List<SyncStateEntity>>

    @Insert suspend fun insertSavedFilter(f: SavedFilterEntity): Long
    @Query("DELETE FROM saved_filters WHERE id = :id") suspend fun deleteSavedFilter(id: Long)
    @Query("SELECT * FROM saved_filters ORDER BY name") fun observeSavedFilters(): Flow<List<SavedFilterEntity>>
    @Query("SELECT * FROM saved_filters") suspend fun allSavedFilters(): List<SavedFilterEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSavedFilters(list: List<SavedFilterEntity>)

    @Query("DELETE FROM call_notes") suspend fun wipeNotes()
    @Query("DELETE FROM call_flags") suspend fun wipeFlags()
    @Query("DELETE FROM follow_ups") suspend fun wipeFollowUps()
    @Query("DELETE FROM callback_decisions") suspend fun wipeDecisions()
    @Query("DELETE FROM import_batches") suspend fun wipeBatches()
    @Query("DELETE FROM review_items") suspend fun wipeReview()
    @Query("DELETE FROM sync_state") suspend fun wipeState()
    @Query("DELETE FROM saved_filters") suspend fun wipeSavedFilters()
    @Query("DELETE FROM transcripts") suspend fun wipeTranscripts()
    @Query("DELETE FROM transcript_segments") suspend fun wipeSegments()
    @Query("DELETE FROM action_items") suspend fun wipeActionItems()
    @Query("DELETE FROM recording_bookmarks") suspend fun wipeBookmarks()
    @Query("DELETE FROM recording_links") suspend fun wipeLinks()
    @Query("DELETE FROM contact_snapshots") suspend fun wipeSnapshots()
    @Query("DELETE FROM person_phones") suspend fun wipePhones()
    @Query("DELETE FROM people") suspend fun wipePeople()
    @Query("DELETE FROM organisations") suspend fun wipeOrgs()
    @Query("DELETE FROM classification_rules") suspend fun wipeRules()
    @Query("DELETE FROM audit_log") suspend fun wipeAudit()
    @Query("DELETE FROM call_events") suspend fun wipeCalls()
    @Query("DELETE FROM recordings") suspend fun wipeRecordings()
}

@Database(
    entities = [
        CallEventEntity::class, PersonPhoneEntity::class, PersonEntity::class, ContactSnapshotEntity::class, OrganisationEntity::class,
        RuleEntity::class, AuditEntity::class, RecordingEntity::class, RecordingLinkEntity::class, RecordingBookmarkEntity::class,
        CallNoteEntity::class, CallFlagEntity::class, FollowUpEntity::class, CallbackDecisionEntity::class, ImportBatchEntity::class,
        ReviewItemEntity::class, SyncStateEntity::class, SavedFilterEntity::class,
        TranscriptEntity::class, TranscriptSegmentEntity::class, ActionItemEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun calls(): CallDao
    abstract fun people(): PeopleDao
    abstract fun rules(): RuleDao
    abstract fun recordings(): RecordingDao
    abstract fun work(): WorkDao

    companion object {
        const val NAME = "callthread.db"

        /**
         * Opens the SQLCipher-encrypted database. Future schema changes must ship explicit migrations;
         * destructive fallback is never enabled, so an upgrade cannot silently wipe your history.
         */
        fun build(context: Context): AppDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = DatabaseKey.getOrCreate(context)
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
        }
    }
}

/**
 * The database passphrase is 32 random bytes, stored only in wrapped (AES-GCM) form in no-backup storage.
 * The wrapping key lives in the Android Keystore and cannot be exported, so a copied database file is unreadable.
 */
object DatabaseKey {
    private const val ALIAS = "callthread_db_wrap_v1"
    private const val FILE = "db.key.enc"

    fun getOrCreate(context: Context): ByteArray {
        val file = File(context.noBackupFilesDir, FILE)
        val key = wrappingKey()
        return if (file.exists()) {
            val bytes = file.readBytes()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            c.doFinal(bytes, 12, bytes.size - 12)
        } else {
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val hex = raw.joinToString("") { "%02x".format(it) }.toByteArray()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key)
            val tmp = File(context.noBackupFilesDir, "$FILE.tmp")
            tmp.writeBytes(c.iv + c.doFinal(hex))
            tmp.renameTo(file)
            hex
        }
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun securityLevel(): String = try {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(ALIAS, null) as? SecretKey
        if (key == null) "Key not created yet" else {
            val info = javax.crypto.SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore").getKeySpec(key, android.security.keystore.KeyInfo::class.java) as android.security.keystore.KeyInfo
            if (android.os.Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "Trusted Execution Environment"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "Software only"
                else -> "Unknown"
            } else {
                @Suppress("DEPRECATION")
                if (info.isInsideSecureHardware) "Secure hardware" else "Software only"
            }
        }
    } catch (e: Exception) { "Could not be verified" }
}
