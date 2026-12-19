package com.callthread.core

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Matching imported recordings to calls. Weak matches are never linked automatically: they become
 * candidates that you confirm, relink or reject in Smart Review.
 */
data class RecordingInfo(
    val fileName: String,
    /** Audio length measured from the file itself, when the decoder could read it. */
    val audioDurationSec: Long?,
    /** File modified time from the provider; used only when the name has no timestamp. */
    val modifiedAt: Long?,
)

data class ParsedName(val timestamp: Long?, val digits: String?, val nameText: String?, val timeFromName: Boolean)

data class MatchTolerance(val startToleranceSec: Long = 120, val durationTolerancePct: Int = 15, val durationToleranceMinSec: Long = 10, val autoLinkAt: Double = 0.85)

data class MatchCandidate(val callId: Long, val confidence: Double, val reasons: List<String>)

data class MatchResult(val autoLink: MatchCandidate?, val candidates: List<MatchCandidate>, val parsed: ParsedName)

object RecordingMatcher {
    private val audioExt = setOf("m4a", "mp3", "wav", "amr", "aac", "3gp", "ogg", "opus", "awb", "mp4")
    fun isSupportedAudio(name: String) = name.substringAfterLast('.', "").lowercase() in audioExt

    /** Extracts a timestamp, a phone number and a name from common recorder file names. */
    fun parseName(fileName: String, zone: ZoneId): ParsedName {
        val base = fileName.substringBeforeLast('.')
        var ts: LocalDateTime? = null
        var rest = base
        val forms = listOf(
            Regex("""(20\d{2})(\d{2})(\d{2})[_\- ]?(\d{2})(\d{2})(\d{2})"""),
            Regex("""(20\d{2})-(\d{2})-(\d{2})[ _T](\d{2})[-:.](\d{2})[-:.](\d{2})"""),
            Regex("""(20\d{2})[._](\d{2})[._](\d{2})[ _](\d{2})[._](\d{2})[._](\d{2})"""),
        )
        outer@ for (re in forms) {
            var from = 0
            while (from < base.length) {
                val m = re.find(base, from) ?: break
                val g = m.groupValues.drop(1).map { it.toInt() }
                ts = runCatching { LocalDateTime.of(g[0], g[1], g[2], g[3], g[4], g[5]) }.getOrNull()
                if (ts != null) { rest = base.removeRange(m.range); break@outer }
                from = m.range.first + 1 // overlapping retry: digits of a phone number can precede the real timestamp
            }
        }
        val digitRun = Regex("""\+?\d[\d \-]{8,16}\d""").findAll(rest).map { it.value.filter(Char::isDigit) }.filter { it.length in 10..13 }.firstOrNull()
        val nameText = rest.replace(Regex("""\+?\d[\d \-]{5,}"""), " ").replace(Regex("""[_\-]+"""), " ")
            .replace(Regex("""(?i)\b(call|recording|record|rec|voice|with|on|at|incoming|outgoing|in|out)\b"""), " ")
            .replace(Regex("""\s+"""), " ").trim().ifEmpty { null }
        return ParsedName(ts?.atZone(zone)?.toInstant()?.toEpochMilli(), digitRun, nameText, ts != null)
    }

    fun match(rec: RecordingInfo, calls: List<CallFact>, zone: ZoneId, tol: MatchTolerance = MatchTolerance()): MatchResult {
        val parsed = parseName(rec.fileName, zone)
        val anchor = parsed.timestamp ?: rec.modifiedAt
        if (anchor == null) return MatchResult(null, emptyList(), parsed)
        val tolMs = tol.startToleranceSec * 1000
        val out = mutableListOf<MatchCandidate>()
        for (c in calls) {
            if (!c.isConnected) continue
            val endAt = c.startedAt + c.durationSec * 1000
            // Recorders name files by start time; a file's modified time is usually near the call's end.
            val diffStart = kotlin.math.abs(anchor - c.startedAt)
            val diffEnd = kotlin.math.abs(anchor - endAt)
            val diff = if (parsed.timeFromName) diffStart else minOf(diffStart, diffEnd)
            if (diff > tolMs) continue
            val reasons = mutableListOf<String>()
            var score = 0.45 * (1.0 - diff.toDouble() / tolMs)
            reasons += if (parsed.timeFromName) "File-name time is ${diff / 1000}s from call start" else "File time is ${diff / 1000}s from the call (no time in file name)"
            var identityHit = false
            if (parsed.digits != null) {
                if (c.identityKey.filter(Char::isDigit).takeLast(10) == parsed.digits.takeLast(10)) { score += 0.35; identityHit = true; reasons += "Number in file name matches" }
                else { score -= 0.4; reasons += "Number in file name is different" }
            }
            if (parsed.nameText != null && parsed.nameText.length >= 3) {
                val tokens = parsed.nameText.lowercase().split(' ').filter { it.length >= 3 }
                if (tokens.isNotEmpty() && tokens.any { c.displayName.lowercase().contains(it) }) { score += 0.25; identityHit = true; reasons += "Name in file name matches contact" }
            }
            rec.audioDurationSec?.let { d ->
                val allowed = maxOf(tol.durationToleranceMinSec, c.durationSec * tol.durationTolerancePct / 100)
                if (kotlin.math.abs(d - c.durationSec) <= allowed) { score += 0.2; reasons += "Audio length ${Fmt.duration(d)} ≈ call ${Fmt.duration(c.durationSec)}" }
                else { score -= 0.15; reasons += "Audio length ${Fmt.duration(d)} differs from call ${Fmt.duration(c.durationSec)}" }
            }
            if (!identityHit) reasons += "No number or name to confirm the person"
            out += MatchCandidate(c.id, score.coerceIn(0.0, 1.0), reasons)
        }
        val sorted = out.filter { it.confidence > 0.1 }.sortedByDescending { it.confidence }
        val best = sorted.firstOrNull()
        val second = sorted.getOrNull(1)
        val unique = second == null || best!!.confidence - second.confidence >= 0.2
        val confirmed = best != null && best.reasons.any { it.contains("matches") }
        val auto = if (best != null && best.confidence >= tol.autoLinkAt && unique && confirmed && parsed.timeFromName) best else null
        return MatchResult(auto, sorted.take(5), parsed)
    }
}
