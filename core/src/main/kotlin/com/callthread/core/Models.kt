package com.callthread.core

/**
 * Core vocabulary shared by the app, the analytics engine and Ask CallThread.
 *
 * A *call event* is one row of history. A *phone identity* is one normalised number. A *person* is
 * a human (or a contact card) that may own several numbers. An *organisation* groups people. These
 * four things are kept distinct everywhere: a person with two numbers has one unified history, and
 * one shared office number is never assumed to belong to a single person.
 */

/** Where a call event came from. Every figure in the app can be traced back to one of these. */
enum class Source(val label: String) {
    CALL_LOG("Android call log"),
    MANUAL_IMPORT("Imported file (CSV/JSON)"),
    MANUAL_ENTRY("Added by you"),
    DEMO("Fictional demo data"),
}

/** Direction as Android reports it. VoIP and other apps are not inferred. */
enum class Direction { INCOMING, OUTGOING, UNKNOWN }

/**
 * Outcome follows the platform's CallLog.Calls.TYPE semantics exactly; nothing is upgraded.
 * ANSWERED_EXTERNALLY means the call was answered on another device linked to the account.
 */
enum class Outcome(val label: String, val direction: Direction) {
    INCOMING("Incoming", Direction.INCOMING),
    OUTGOING("Outgoing", Direction.OUTGOING),
    MISSED("Missed", Direction.INCOMING),
    REJECTED("Rejected", Direction.INCOMING),
    BLOCKED("Blocked", Direction.INCOMING),
    VOICEMAIL("Voicemail", Direction.INCOMING),
    ANSWERED_EXTERNALLY("Answered elsewhere", Direction.INCOMING),
    OTHER("Other / unknown", Direction.UNKNOWN);

    companion object {
        /** Values from CallLog.Calls.TYPE (API 1, 21, 24, 25). Unknown future values map to OTHER, never guessed. */
        fun fromProviderType(type: Int): Outcome = when (type) {
            1 -> INCOMING
            2 -> OUTGOING
            3 -> MISSED
            4 -> VOICEMAIL
            5 -> REJECTED
            6 -> BLOCKED
            7 -> ANSWERED_EXTERNALLY
            else -> OTHER
        }

        fun parse(text: String?): Outcome? {
            val t = text?.trim()?.lowercase() ?: return null
            return when {
                t.isEmpty() -> null
                t.toIntOrNull() != null -> fromProviderType(t.toInt())
                t.startsWith("in") || t == "received" || t == "answered" -> INCOMING
                t.startsWith("out") || t == "dialled" || t == "dialed" -> OUTGOING
                t.startsWith("miss") -> MISSED
                t.startsWith("rej") || t == "declined" -> REJECTED
                t.startsWith("block") -> BLOCKED
                t.startsWith("voice") -> VOICEMAIL
                else -> OTHER
            }
        }
    }
}

/**
 * How confidently we can say a call connected. Android reports a duration, not a "connected" flag:
 * an outgoing call with 0 seconds may have been unanswered, cancelled or cut immediately. We expose
 * that ambiguity instead of hiding it.
 */
enum class Connection { CONNECTED, NOT_CONNECTED, AMBIGUOUS }

fun connectionOf(outcome: Outcome, durationSec: Long): Connection = when (outcome) {
    Outcome.INCOMING -> if (durationSec > 0) Connection.CONNECTED else Connection.AMBIGUOUS
    Outcome.OUTGOING -> if (durationSec > 0) Connection.CONNECTED else Connection.AMBIGUOUS
    Outcome.MISSED, Outcome.REJECTED, Outcome.BLOCKED -> Connection.NOT_CONNECTED
    Outcome.VOICEMAIL -> Connection.NOT_CONNECTED
    Outcome.ANSWERED_EXTERNALLY -> Connection.AMBIGUOUS
    Outcome.OTHER -> Connection.AMBIGUOUS
}

/** Number presentation from CallLog.Calls.NUMBER_PRESENTATION. */
enum class Presentation { ALLOWED, RESTRICTED, UNKNOWN, PAYPHONE, UNAVAILABLE;
    companion object {
        fun fromProvider(v: Int?): Presentation = when (v) {
            null, 1 -> ALLOWED
            2 -> RESTRICTED
            4 -> PAYPHONE
            5 -> UNAVAILABLE
            else -> UNKNOWN
        }
    }
}

/**
 * Category taxonomy. Hierarchical: [parent] is the top-level group. One primary category per person
 * is used for non-overlapping aggregate reports; people may carry extra labels as tags.
 */
data class CategoryDef(val key: String, val label: String, val parent: String?)

object Taxonomy {
    const val BUSINESS = "business"
    const val INTERNAL = "internal"
    const val PERSONAL = "personal"
    const val SOCIAL = "social"
    const val OTHER = "other"
    const val UNCLASSIFIED = "other.unclassified"

    val all: List<CategoryDef> = listOf(
        CategoryDef(BUSINESS, "Business", null),
        CategoryDef("business.customer", "Existing customer", BUSINESS),
        CategoryDef("business.prospect", "Prospect", BUSINESS),
        CategoryDef("business.partner", "Partner", BUSINESS),
        CategoryDef("business.vendor", "Vendor", BUSINESS),
        CategoryDef("business.consultant", "Consultant", BUSINESS),
        CategoryDef("business.investor", "Investor", BUSINESS),
        CategoryDef("business.association", "Trade association", BUSINESS),
        CategoryDef("business.competitor", "Competitor", BUSINESS),
        CategoryDef("business.banking", "Banking / finance", BUSINESS),
        CategoryDef("business.government", "Government / bureaucracy", BUSINESS),
        CategoryDef("business.representative", "Public representative", BUSINESS),
        CategoryDef("business.education", "Education / skilling", BUSINESS),
        CategoryDef(INTERNAL, "Internal", null),
        CategoryDef("internal.management", "Management", INTERNAL),
        CategoryDef("internal.employee", "Employee", INTERNAL),
        CategoryDef("internal.sales", "Sales", INTERNAL),
        CategoryDef("internal.product", "Product / tech", INTERNAL),
        CategoryDef("internal.operations", "Operations", INTERNAL),
        CategoryDef("internal.support", "Support", INTERNAL),
        CategoryDef("internal.finance", "Finance", INTERNAL),
        CategoryDef(PERSONAL, "Personal", null),
        CategoryDef("personal.family", "Immediate family", PERSONAL),
        CategoryDef("personal.extended", "Extended family", PERSONAL),
        CategoryDef("personal.friend", "Friend", PERSONAL),
        CategoryDef("personal.acquaintance", "Acquaintance", PERSONAL),
        CategoryDef("personal.community", "Residential / community", PERSONAL),
        CategoryDef(SOCIAL, "Social impact", null),
        CategoryDef("social.kvf", "Karuna Vriksha Foundation", SOCIAL),
        CategoryDef("social.ngo", "NGO", SOCIAL),
        CategoryDef("social.volunteer", "Volunteer", SOCIAL),
        CategoryDef("social.beneficiary", "Beneficiary organisation", SOCIAL),
        CategoryDef(OTHER, "Other", null),
        CategoryDef("other.service", "Service provider", OTHER),
        CategoryDef("other.spam", "Unsolicited / spam (confirmed)", OTHER),
        CategoryDef("other.unsaved", "Unsaved number", OTHER),
        CategoryDef(UNCLASSIFIED, "Uncertain / unclassified", OTHER),
    )

    private val byKey = all.associateBy { it.key }
    fun get(key: String?): CategoryDef = byKey[key] ?: byKey.getValue(UNCLASSIFIED)
    fun topOf(key: String?): String = get(key).let { it.parent ?: it.key }
    fun label(key: String?): String = get(key).label
    fun leaves(): List<CategoryDef> = all.filter { it.parent != null }
    fun tops(): List<CategoryDef> = all.filter { it.parent == null }
}

/**
 * The flattened fact that every analytic, chart, drill-down and Ask answer is computed from.
 * Built from the ledger by one query, so all figures reconcile to the same rows.
 */
data class CallFact(
    val id: Long,
    val startedAt: Long,           // epoch millis (source timestamp)
    val durationSec: Long,
    val outcome: Outcome,
    val identityKey: String,       // normalised-number key, or "private:<id>" for withheld numbers
    val personId: Long?,           // resolved person, if any
    val displayName: String,       // name to show (contact name, or formatted number)
    val category: String,          // primary category key for aggregate reports
    val organisationId: Long? = null,
    val organisation: String? = null,
    val simLabel: String? = null,
    val source: Source = Source.CALL_LOG,
    val hasRecording: Boolean = false,
    val isVip: Boolean = false,
    val video: Boolean = false,
) {
    val direction: Direction get() = outcome.direction
    val connection: Connection get() = connectionOf(outcome, durationSec)
    val isConnected: Boolean get() = connection == Connection.CONNECTED
    /** Talk time counts only connected calls; missed/rejected rows with a stray duration are excluded. */
    val talkSec: Long get() = if (isConnected) durationSec else 0
    val isKnown: Boolean get() = personId != null
}
