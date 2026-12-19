package com.callthread.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Schema v1. Raw source values are stored separately from derived and user-confirmed values:
 * call_events keeps what Android (or the imported file) said; people/phone links/categories are
 * derived; manual choices live in their own columns and always win. Lineage: every event records its
 * source, native row id, import batch and import time.
 */

@Entity(
    tableName = "call_events",
    indices = [Index(value = ["sourceKey"], unique = true), Index("fingerprint"), Index("identityKey"), Index("startedAt"), Index("importBatchId")],
)
data class CallEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceKey: String,            // "calllog:<_ID>" or "file:<batch>:<row>" or "manual:<uuid>"
    val fingerprint: String,
    val source: String,               // core.Source name
    val nativeRowId: Long?,
    val numberRaw: String,            // exactly as provided
    val identityKey: String,          // normalised key
    val numberKind: String,
    val extension: String?,
    val presentation: String,
    val startedAt: Long,
    val durationSec: Long,
    val providerType: Int?,           // raw CallLog TYPE, null for imports
    val outcome: String,              // core.Outcome name
    val phoneAccountId: String?,
    val phoneAccountComponent: String?,
    val features: Int?,
    val missedReason: Long?,
    val blockReason: Int?,
    val viaNumber: String?,
    val cachedName: String?,          // name Android cached in the call log row (may be stale)
    val countryIso: String?,
    val providerLastModified: Long?,
    val importBatchId: Long?,
    val importedAt: Long,
    val confidence: Double = 1.0,
    /** Set when the row disappeared from the system call log; the archived copy is kept unless you delete it. */
    val missingFromSourceSince: Long? = null,
    val isDemo: Boolean = false,
)

/** Which person a normalised number belongs to. One number can be linked to only one person at a time; shared numbers stay unlinked. */
@Entity(tableName = "person_phones", indices = [Index("personId")])
data class PersonPhoneEntity(
    @PrimaryKey val identityKey: String,
    val personId: Long,
    val origin: String,               // CONTACT or MANUAL
    val label: String?,               // phone label from the contact (Mobile, Work...)
    val linkedAt: Long,
)

@Entity(tableName = "people", indices = [Index("contactLookupKey"), Index("organisationId")])
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long?,
    val contactLookupKey: String?,
    val displayName: String,
    val company: String?,
    val title: String?,
    val contactGroups: String?,       // "\n"-separated contact group titles
    val labels: String?,
    val organisationId: Long?,
    val manualCategory: String?,
    val category: String,             // effective primary category (manual wins)
    val categorySource: String,       // core.ClassSource
    val categoryConfidence: Double,
    val categoryReasons: String,
    val categoryRuleId: Long?,
    val vip: Boolean = false,
    val cadenceDays: Int? = null,     // your own "check in every N days" threshold
    val tags: String? = null,
    val contactDeleted: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val isDemo: Boolean = false,
)

/** History of contact details, so renames and company changes never rewrite the past. */
@Entity(tableName = "contact_snapshots", indices = [Index("personId")])
data class ContactSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personId: Long,
    val takenAt: Long,
    val displayName: String,
    val company: String?,
    val title: String?,
)

@Entity(tableName = "organisations", indices = [Index(value = ["normalizedName"], unique = true)])
data class OrganisationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val normalizedName: String,
    val origin: String,               // CONTACT_COMPANY or MANUAL
    val createdAt: Long,
)

@Entity(tableName = "classification_rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val field: String,
    val op: String,
    val value: String,
    val category: String,
    val priority: Int,
    val enabled: Boolean,
    val version: Int,
    val excludePersonIds: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

/** Audit trail for classification and rule changes; also powers undo. */
@Entity(tableName = "audit_log", indices = [Index("at")])
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val kind: String,                 // CATEGORY_SET, RULE_ADDED, RULE_CHANGED, RULE_DISABLED, MERGE, UNLINK...
    val subject: String,
    val before: String?,
    val after: String?,
    val undone: Boolean = false,
)

@Entity(tableName = "recordings", indices = [Index(value = ["sha256"], unique = true)])
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long?,
    val sha256: String,
    val audioDurationSec: Long?,
    val fileModifiedAt: Long?,
    val importedAt: Long,
    val importSource: String,         // SHARE, PICKER, FOLDER
    val localCopyPath: String?,       // private copy kept inside the app, when you chose that
    val status: String,               // AVAILABLE, MISSING, REVOKED
    val resumePositionMs: Long = 0,
    val isDemo: Boolean = false,
)

@Entity(tableName = "recording_links", indices = [Index("recordingId"), Index("callId")])
data class RecordingLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val callId: Long,
    val status: String,               // CONFIRMED, AUTO, CANDIDATE, REJECTED
    val confidence: Double,
    val reasons: String,
    val at: Long,
)

@Entity(tableName = "recording_bookmarks", indices = [Index("recordingId")])
data class RecordingBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val positionMs: Long,
    val label: String,
    val createdAt: Long,
)

@Entity(tableName = "call_notes", indices = [Index("callId"), Index("personId")])
data class CallNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val callId: Long?,
    val personId: Long?,
    val text: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Per-call user state (bookmark, tags). Kept apart from the raw event. */
@Entity(tableName = "call_flags")
data class CallFlagEntity(
    @PrimaryKey val callId: Long,
    val bookmarked: Boolean,
    val tags: String?,
)

@Entity(tableName = "follow_ups", indices = [Index("personId"), Index("status"), Index("dueAt")])
data class FollowUpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String?,
    val personId: Long?,
    val callId: Long?,
    val recordingId: Long?,
    val chainKey: String?,
    val dueAt: Long?,
    val priority: Int,                // 0 normal, 1 high
    val status: String,               // PENDING, SNOOZED, DONE, DISMISSED
    val snoozeUntil: Long?,
    val remind: Boolean,
    val origin: String,               // MANUAL, CALLBACK, AI_DRAFT (phase 3, drafts only)
    val createdAt: Long,
    val updatedAt: Long,
)

/** Your decisions on missed-call chains (resolved / dismissed), keyed by the chain's stable key. */
@Entity(tableName = "callback_decisions")
data class CallbackDecisionEntity(
    @PrimaryKey val chainKey: String,
    val status: String,
    val at: Long,
)

@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val label: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val added: Int,
    val duplicates: Int,
    val flagged: Int,
    val problems: Int,
    val note: String?,
)

/** Items waiting for your decision: possible duplicate events, ambiguous identities. */
@Entity(tableName = "review_items", indices = [Index("status")])
data class ReviewItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,                 // DUPLICATE_EVENT, SHARED_NUMBER
    val refA: String,
    val refB: String?,
    val reason: String,
    val status: String,               // OPEN, KEPT_BOTH, MERGED, DISMISSED
    val createdAt: Long,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "saved_filters")
data class SavedFilterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val json: String,
    val createdAt: Long,
)

// ---- Phase 3 (conversation intelligence) tables. Created now so enabling the feature later needs no destructive migration. ----

@Entity(tableName = "transcripts", indices = [Index("recordingId")])
data class TranscriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val language: String?,
    val engine: String,               // e.g. "on-device:<model>" or "cloud:<provider>" (explicit opt-in only)
    val createdAt: Long,
    val edited: Boolean,
    val summaryDraft: String?,
    val summaryApproved: Boolean,
)

@Entity(tableName = "transcript_segments", indices = [Index("transcriptId")])
data class TranscriptSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transcriptId: Long,
    val startMs: Long,
    val endMs: Long,
    val speaker: String,              // "Speaker 1" etc., never a guessed identity
    val text: String,
    val confidence: Double?,
)

@Entity(tableName = "action_items", indices = [Index("transcriptId")])
data class ActionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transcriptId: Long,
    val segmentId: Long?,             // evidence
    val text: String,
    val dueText: String?,
    val approved: Boolean,
    val createdAt: Long,
)
