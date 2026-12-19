package com.callthread.core

/**
 * Number normalisation. The app wires a libphonenumber-backed implementation; [IndiaFallbackNormalizer]
 * is a dependency-free implementation used by the core engine, its tests and as a safety net.
 *
 * Principles: the original text is always kept; extensions are separated, never discarded;
 * withheld/private numbers never become a real identity; a bare local landline without an STD code
 * is ambiguous and is NOT silently attached to a city unless the user set a default area code.
 */
enum class NumberKind { E164, LOCAL_AMBIGUOUS, SHORT_CODE, PRIVATE, UNKNOWN }

data class NormalizedNumber(
    val original: String,
    /** Identity key used to group calls by number. E.164 when known ("+919820012345"). */
    val key: String,
    val kind: NumberKind,
    val extension: String? = null,
    /** True when India-specific assumptions (trunk 0, missing +91, default area code) were applied. */
    val assumedIndia: Boolean = false,
    val note: String? = null,
) {
    val isPrivate get() = kind == NumberKind.PRIVATE
    val isCallable get() = kind == NumberKind.E164 || kind == NumberKind.SHORT_CODE || kind == NumberKind.LOCAL_AMBIGUOUS
}

interface PhoneNormalizer {
    fun normalize(raw: String?, presentation: Presentation = Presentation.ALLOWED): NormalizedNumber
    /** Human-friendly rendering of an identity key, e.g. "+91 98200 12345". */
    fun format(key: String): String = PhoneFormat.pretty(key)
}

object PhoneFormat {
    fun pretty(key: String): String {
        if (key.startsWith("+91") && key.length == 13) return "+91 ${key.substring(3, 8)} ${key.substring(8)}"
        if (key.startsWith("local:")) return key.removePrefix("local:")
        if (key.startsWith("short:")) return key.removePrefix("short:")
        if (key.startsWith("private")) return "Private number"
        if (key.startsWith("unknown")) return "Unknown number"
        return key
    }

    /** Masks all but the last four digits, for shared reports: "+91 ••••• •2345". */
    fun mask(key: String): String {
        if (key.startsWith("private") || key.startsWith("unknown")) return pretty(key)
        val digits = key.filter { it.isDigit() }
        if (digits.length <= 4) return "••••"
        return "•".repeat(minOf(6, digits.length - 4)) + digits.takeLast(4)
    }
}

class IndiaFallbackNormalizer(
    /** Optional user-chosen STD code without the trunk 0, e.g. "22" for Mumbai/Thane. */
    private val defaultAreaCode: String? = null,
) : PhoneNormalizer {

    private val extensionRegex = Regex("""(?i)\s*(?:;ext=|ext\.?|extn\.?|x|#|,|;)\s*(\d{1,6})\s*$""")

    override fun normalize(raw: String?, presentation: Presentation): NormalizedNumber {
        val original = raw ?: ""
        if (presentation == Presentation.RESTRICTED || presentation == Presentation.PAYPHONE)
            return NormalizedNumber(original, "private:${presentation.name.lowercase()}", NumberKind.PRIVATE, note = "Number withheld by caller")
        if (presentation == Presentation.UNKNOWN || presentation == Presentation.UNAVAILABLE)
            return NormalizedNumber(original, "unknown:${presentation.name.lowercase()}", NumberKind.PRIVATE, note = "Number not provided by network")

        var text = original.trim()
        if (text.isEmpty() || text == "-1" || text == "-2" || text == "-3" || text.equals("private", true) ||
            text.equals("unknown", true) || text.equals("withheld", true)
        ) return NormalizedNumber(original, "private:withheld", NumberKind.PRIVATE, note = "No number provided")

        var ext: String? = null
        extensionRegex.find(text)?.let { m ->
            // Only treat as an extension when a real number precedes it.
            val head = text.substring(0, m.range.first)
            if (head.count { it.isDigit() } >= 6) { ext = m.groupValues[1]; text = head }
        }

        val plus = text.startsWith("+")
        var digits = text.filter { it.isDigit() }
        if (digits.isEmpty()) return NormalizedNumber(original, "unknown:${original.lowercase()}", NumberKind.UNKNOWN, ext, note = "No digits")

        // International call prefix 00 → +
        var international = plus
        if (!plus && digits.startsWith("00") && digits.length > 8) { international = true; digits = digits.removePrefix("00") }

        if (international) {
            if (digits.startsWith("91")) {
                val national = digits.removePrefix("91").removePrefix("0")
                if (national.length == 10) return NormalizedNumber(original, "+91$national", NumberKind.E164, ext)
            }
            return if (digits.length in 7..15) NormalizedNumber(original, "+$digits", NumberKind.E164, ext)
            else NormalizedNumber(original, "unknown:+$digits", NumberKind.UNKNOWN, ext, note = "Unusual international length")
        }

        // Short codes and service numbers (e.g. 100, 112, 121, 1909, 56767).
        if (digits.length <= 5) return NormalizedNumber(original, "short:$digits", NumberKind.SHORT_CODE, ext, note = "Short code / service number")

        // Toll-free and premium (1800/1860/1900...) numbers have no +91 trunk ambiguity worth guessing.
        if ((digits.startsWith("1800") || digits.startsWith("1860") || digits.startsWith("1900")) && digits.length in 10..13)
            return NormalizedNumber(original, "+91$digits", NumberKind.E164, ext, assumedIndia = true, note = "Indian toll-free / special number")

        return when {
            digits.length == 12 && digits.startsWith("91") -> NormalizedNumber(original, "+$digits", NumberKind.E164, ext, assumedIndia = true)
            digits.length == 13 && digits.startsWith("910") -> NormalizedNumber(original, "+91${digits.substring(3)}", NumberKind.E164, ext, assumedIndia = true)
            digits.length == 11 && digits.startsWith("0") -> NormalizedNumber(original, "+91${digits.substring(1)}", NumberKind.E164, ext, assumedIndia = true)
            digits.length == 10 && digits[0] in '6'..'9' -> NormalizedNumber(original, "+91$digits", NumberKind.E164, ext, assumedIndia = true)
            digits.length == 10 && digits[0] in '1'..'5' ->
                // STD code + subscriber number written without trunk 0, e.g. 2225801234.
                NormalizedNumber(original, "+91$digits", NumberKind.E164, ext, assumedIndia = true, note = "Landline with STD code")
            digits.length in 6..8 -> {
                val area = defaultAreaCode
                if (area != null && area.length + digits.length == 10)
                    NormalizedNumber(original, "+91$area$digits", NumberKind.E164, ext, assumedIndia = true, note = "Default area code $area applied")
                else NormalizedNumber(original, "local:$digits", NumberKind.LOCAL_AMBIGUOUS, ext, note = "Local number without area code")
            }
            else -> NormalizedNumber(original, "unknown:$digits", NumberKind.UNKNOWN, ext, note = "Unrecognised number format")
        }
    }
}
