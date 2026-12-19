package com.callthread.core

import java.security.MessageDigest

/**
 * Idempotent import rules.
 *
 * 1. A call-log row is identified by its provider row id ("calllog:<id>"). Re-syncing the same row is a no-op.
 * 2. Every event also carries an exact fingerprint: identity key + start time to the second + outcome + duration.
 *    An imported file that repeats exactly the same event (same second, same type, same duration) is a duplicate.
 * 3. Events that are merely *similar* (same number, a few seconds apart, similar duration) are NEVER merged
 *    automatically. When they come from different sources they are offered in Smart Review as a possible duplicate.
 */
object Dedup {
    fun callLogKey(rowId: Long) = "calllog:$rowId"

    fun fingerprint(identityKey: String, startedAtMs: Long, outcome: Outcome, durationSec: Long): String {
        val s = "$identityKey|${startedAtMs / 1000}|${outcome.name}|$durationSec"
        return sha256(s).take(32)
    }

    fun sha256(s: String): String = sha256(s.toByteArray(Charsets.UTF_8))
    fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    data class Candidate(val sourceKey: String, val fingerprint: String, val source: Source, val identityKey: String,
                         val startedAt: Long, val outcome: Outcome, val durationSec: Long)

    sealed class Decision {
        object Insert : Decision()
        data class Duplicate(val reason: String) : Decision()
        /** Insert, but flag for review against an existing event from another source. */
        data class InsertAndReview(val existingSourceKey: String, val reason: String) : Decision()
    }

    /**
     * Decides what to do with an incoming candidate given existing events for the same identity
     * close in time. Pure function, so the rules are unit-tested exactly.
     */
    fun decide(candidate: Candidate, existingSourceKeys: Set<String>, existingFingerprints: Set<String>,
               nearby: List<Candidate>, reviewWindowSec: Long = 90): Decision {
        if (candidate.sourceKey in existingSourceKeys) return Decision.Duplicate("Same source row already imported")
        if (candidate.fingerprint in existingFingerprints) return Decision.Duplicate("Identical event already in ledger")
        val similar = nearby.firstOrNull {
            it.source != candidate.source && it.identityKey == candidate.identityKey && it.outcome == candidate.outcome &&
                kotlin.math.abs(it.startedAt - candidate.startedAt) <= reviewWindowSec * 1000 &&
                kotlin.math.abs(it.durationSec - candidate.durationSec) <= 5
        }
        return if (similar != null) Decision.InsertAndReview(similar.sourceKey, "Similar call from ${similar.source.label} within ${reviewWindowSec}s")
        else Decision.Insert
    }
}
