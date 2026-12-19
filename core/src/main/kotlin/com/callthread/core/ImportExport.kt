package com.callthread.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** RFC 4180 CSV reading and writing. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val s = text.removePrefix("\uFEFF")
        val head = s.substringBefore('\n')
        val sep = listOf(',', ';', '\t').maxByOrNull { ch -> head.count { it == ch } }?.takeIf { ch -> head.count { it == ch } > 0 } ?: ','
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val cell = StringBuilder()
        var i = 0; var quoted = false
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') { if (i + 1 < s.length && s[i + 1] == '"') { cell.append('"'); i++ } else quoted = false }
                else cell.append(c)
            } else when {
                c == '"' -> quoted = true
                c == sep -> { row.add(cell.toString()); cell.clear() }
                c == '\r' -> {}
                c == '\n' -> { row.add(cell.toString()); cell.clear(); if (row.any { it.isNotBlank() }) rows.add(ArrayList(row)); row.clear() }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString()); if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    fun escape(v: String): String {
        // Neutralise spreadsheet formula injection in exported text cells.
        val safe = if (v.isNotEmpty() && v[0] in "=+-@" && v.toDoubleOrNull() == null) "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun write(header: List<String>, rows: List<List<String>>): String =
        buildString { append(header.joinToString(",") { escape(it) }).append("\r\n"); rows.forEach { append(it.joinToString(",") { c -> escape(c) }).append("\r\n") } }
}

data class ImportedCall(val rowNumber: Int, val numberRaw: String, val name: String?, val startedAt: Long, val durationSec: Long, val outcome: Outcome, val sim: String?)
data class ImportProblem(val rowNumber: Int, val message: String)
data class ImportParse(val calls: List<ImportedCall>, val problems: List<ImportProblem>, val mapping: Map<String, String>)

/**
 * Turns a user-supplied call-history export (CSV, or JSON converted to rows by the app) into calls.
 * Unknown or unparseable rows are reported with their row number, never guessed.
 */
object CallImport {
    private val numberCols = listOf("number", "phone", "phone number", "mobile", "contact number", "caller", "msisdn", "to/from", "from", "to")
    private val nameCols = listOf("name", "contact", "contact name", "display name", "cached name")
    private val dateCols = listOf("date", "datetime", "date time", "time", "timestamp", "start", "start time", "call date", "date/time", "started at")
    private val typeCols = listOf("type", "call type", "direction", "outcome", "status")
    private val durCols = listOf("duration", "duration (s)", "duration(s)", "duration sec", "duration seconds", "seconds", "length", "talk time")
    private val simCols = listOf("sim", "sim slot", "account", "phone account", "subscription")

    private val dateFormats: List<DateTimeFormatter> = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm",
        "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm", "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm",
        "dd/MM/yyyy hh:mm:ss a", "dd/MM/yyyy hh:mm a", "dd MMM yyyy HH:mm", "dd MMM yyyy hh:mm a", "dd MMM yyyy, hh:mm a",
        "MMM d, yyyy h:mm:ss a", "MMM d, yyyy h:mm a",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

    fun parseDate(v: String, zone: ZoneId): Long? {
        val t = v.trim()
        if (t.isEmpty()) return null
        t.toLongOrNull()?.let { n -> return when { n > 100_000_000_000L -> n; n > 1_000_000_000L -> n * 1000; else -> null } }
        runCatching { return Instant.parse(t).toEpochMilli() }
        runCatching { return java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        for (f in dateFormats) runCatching { return LocalDateTime.parse(t, f).atZone(zone).toInstant().toEpochMilli() }
        return null
    }

    fun parseDuration(v: String): Long? {
        val t = v.trim().lowercase()
        if (t.isEmpty()) return 0 // no duration given: stored as 0 s, which the app shows as "connection unclear"
        t.toLongOrNull()?.let { return it.coerceAtLeast(0) }
        t.toDoubleOrNull()?.let { return it.toLong().coerceAtLeast(0) }
        Regex("""^(\d+):(\d{1,2}):(\d{2})$""").find(t)?.let { m -> val (h, mi, s) = m.destructured; return h.toLong() * 3600 + mi.toLong() * 60 + s.toLong() }
        Regex("""^(\d+):(\d{2})$""").find(t)?.let { m -> val (mi, s) = m.destructured; return mi.toLong() * 60 + s.toLong() }
        val h = Regex("""(\d+)\s*h""").find(t)?.groupValues?.get(1)?.toLong() ?: 0
        val m = Regex("""(\d+)\s*m(?!s)""").find(t)?.groupValues?.get(1)?.toLong() ?: 0
        val s = Regex("""(\d+)\s*s""").find(t)?.groupValues?.get(1)?.toLong() ?: 0
        return if (h + m + s > 0 || t.contains("0s")) h * 3600 + m * 60 + s else null
    }

    fun fromRows(header: List<String>, rows: List<List<String>>, zone: ZoneId): ImportParse {
        val h = header.map { it.trim().lowercase() }
        fun col(names: List<String>) = names.firstNotNullOfOrNull { n -> h.indexOf(n).takeIf { it >= 0 } }
        val iNum = col(numberCols); val iName = col(nameCols); val iDate = col(dateCols); val iType = col(typeCols); val iDur = col(durCols); val iSim = col(simCols)
        val mapping = linkedMapOf("number" to (iNum?.let { header[it] } ?: "(missing)"), "date" to (iDate?.let { header[it] } ?: "(missing)"),
            "type" to (iType?.let { header[it] } ?: "(missing)"), "duration" to (iDur?.let { header[it] } ?: "(missing)"),
            "name" to (iName?.let { header[it] } ?: "(none)"), "sim" to (iSim?.let { header[it] } ?: "(none)"))
        if (iNum == null || iDate == null || iType == null)
            return ImportParse(emptyList(), listOf(ImportProblem(1, "Need at least number, date and type columns. Found: ${header.joinToString()}")), mapping)
        val calls = ArrayList<ImportedCall>(); val problems = ArrayList<ImportProblem>()
        rows.forEachIndexed { idx, r ->
            val rowNo = idx + 2
            fun cell(i: Int?) = i?.let { r.getOrNull(it) }?.trim().orEmpty()
            val date = parseDate(cell(iDate), zone)
            val type = Outcome.parse(cell(iType))
            val dur = if (iDur == null) 0L else parseDuration(cell(iDur))
            when {
                date == null -> problems += ImportProblem(rowNo, "Unreadable date \"${cell(iDate)}\"")
                type == null -> problems += ImportProblem(rowNo, "Missing call type")
                dur == null -> problems += ImportProblem(rowNo, "Unreadable duration \"${cell(iDur)}\"")
                else -> calls += ImportedCall(rowNo, cell(iNum), cell(iName).ifEmpty { null }, date, dur, type, cell(iSim).ifEmpty { null })
            }
        }
        return ImportParse(calls, problems, mapping)
    }

    fun fromCsv(text: String, zone: ZoneId): ImportParse {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return ImportParse(emptyList(), listOf(ImportProblem(0, "The file is empty")), emptyMap())
        return fromRows(rows.first(), rows.drop(1), zone)
    }
}

/** Ledger export. Numbers are masked and notes omitted unless the user explicitly includes them. */
object LedgerExport {
    data class Options(val maskNumbers: Boolean = true, val includeNames: Boolean = true, val includeNotes: Boolean = false)

    fun csv(facts: List<CallFact>, zone: ZoneId, opt: Options, notes: Map<Long, String> = emptyMap()): String {
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val header = buildList {
            add("Date time"); if (opt.includeNames) add("Name"); add("Number"); add("Category"); add("Organisation")
            add("Outcome"); add("Connected"); add("Duration (s)"); add("SIM"); add("Source"); add("Recording")
            if (opt.includeNotes) add("Notes")
        }
        val rows = facts.sortedBy { it.startedAt }.map { f ->
            buildList {
                add(Periods.zoned(f.startedAt, zone).format(fmt)); if (opt.includeNames) add(f.displayName)
                add(if (opt.maskNumbers) PhoneFormat.mask(f.identityKey) else PhoneFormat.pretty(f.identityKey))
                add(Taxonomy.label(f.category)); add(f.organisation ?: ""); add(f.outcome.label)
                add(when (f.connection) { Connection.CONNECTED -> "Yes"; Connection.NOT_CONNECTED -> "No"; Connection.AMBIGUOUS -> "Unclear" })
                add("${f.durationSec}"); add(f.simLabel ?: ""); add(f.source.label); add(if (f.hasRecording) "Yes" else "No")
                if (opt.includeNotes) add(notes[f.id] ?: "")
            }
        }
        return Csv.write(header, rows)
    }
}

/**
 * Encrypted backup container: "CTBK" v1 | salt(16) | iterations(4) | iv(12) | AES-256-GCM(ciphertext+tag).
 * The key is derived from your passphrase with PBKDF2-HMAC-SHA256; the header is authenticated as AAD,
 * so any tampering or a wrong passphrase fails closed. Nothing about the key is stored in the file.
 */
object BackupCodec {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'T'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte(), 1)
    const val ITERATIONS = 310_000

    class WrongPassphraseOrCorrupt : Exception("Wrong passphrase, or the backup file is damaged")

    fun encrypt(plain: ByteArray, passphrase: CharArray, iterations: Int = ITERATIONS, random: java.security.SecureRandom = java.security.SecureRandom()): ByteArray {
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val header = MAGIC + salt + intBytes(iterations) + iv
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        c.updateAAD(header)
        return header + c.doFinal(plain)
    }

    fun decrypt(blob: ByteArray, passphrase: CharArray): ByteArray {
        if (blob.size < MAGIC.size + 32 + 16 || !blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw WrongPassphraseOrCorrupt()
        var p = MAGIC.size
        val salt = blob.copyOfRange(p, p + 16); p += 16
        val iterations = ((blob[p].toInt() and 0xff) shl 24) or ((blob[p + 1].toInt() and 0xff) shl 16) or ((blob[p + 2].toInt() and 0xff) shl 8) or (blob[p + 3].toInt() and 0xff); p += 4
        if (iterations !in 10_000..5_000_000) throw WrongPassphraseOrCorrupt()
        val iv = blob.copyOfRange(p, p + 12); p += 12
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, iv))
            c.updateAAD(blob.copyOfRange(0, p))
            c.doFinal(blob, p, blob.size - p)
        } catch (e: Exception) { throw WrongPassphraseOrCorrupt() }
    }

    private fun key(pw: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(pw, salt, iterations, 256)
        return try { SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    private fun intBytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    /** Minimum passphrase rule shown in the UI. */
    fun passphraseProblem(p: CharArray): String? = when {
        p.size < 10 -> "Use at least 10 characters"
        p.toSet().size < 5 -> "Use a less repetitive passphrase"
        else -> null
    }
}

fun LocalDate.toEpochMillis(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()
