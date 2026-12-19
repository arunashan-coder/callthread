package com.callthread.app.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.callthread.core.IndiaFallbackNormalizer
import com.callthread.core.NormalizedNumber
import com.callthread.core.NumberKind
import com.callthread.core.PhoneNormalizer
import com.callthread.core.Presentation
import com.google.i18n.phonenumbers.PhoneNumberUtil

fun Context.granted(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * libphonenumber-backed normaliser (region IN). Anything libphonenumber cannot validate falls back to the
 * conservative core rules, so a bare local landline stays "ambiguous" rather than being guessed into a city.
 */
class LibPhoneNormalizer(private val areaCode: String?) : PhoneNormalizer {
    private val util = PhoneNumberUtil.getInstance()
    private val fallback = IndiaFallbackNormalizer(areaCode?.takeIf { it.isNotBlank() })

    override fun normalize(raw: String?, presentation: Presentation): NormalizedNumber {
        val base = fallback.normalize(raw, presentation)
        if (base.kind == NumberKind.PRIVATE || base.kind == NumberKind.SHORT_CODE || base.kind == NumberKind.LOCAL_AMBIGUOUS) return base
        return try {
            val n = util.parse(raw ?: "", "IN")
            if (util.isValidNumber(n)) {
                base.copy(key = util.format(n, PhoneNumberUtil.PhoneNumberFormat.E164), kind = NumberKind.E164,
                    extension = n.extension?.takeIf { it.isNotEmpty() } ?: base.extension)
            } else base
        } catch (e: Exception) { base }
    }

    override fun format(key: String): String = try {
        if (key.startsWith("+")) util.format(util.parse(key, "IN"), PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL) else super.format(key)
    } catch (e: Exception) { super.format(key) }
}

/** One row from CallLog.Calls with every optional column read only if the provider actually exposes it. */
data class ProviderCall(
    val id: Long, val number: String?, val date: Long, val duration: Long, val type: Int, val presentation: Int?,
    val accountId: String?, val accountComponent: String?, val features: Int?, val missedReason: Long?, val blockReason: Int?,
    val viaNumber: String?, val cachedName: String?, val countryIso: String?, val lastModified: Long?,
)

data class CallLogProbe(
    val permission: Boolean, val columns: List<String>, val rows: Int, val oldest: Long?, val newest: Long?, val error: String?,
)

class CallLogReader(private val context: Context) {
    fun hasPermission() = context.granted(Manifest.permission.READ_CALL_LOG)

    private fun Cursor.str(c: String) = getColumnIndex(c).takeIf { it >= 0 }?.let { if (isNull(it)) null else getString(it) }
    private fun Cursor.lng(c: String) = getColumnIndex(c).takeIf { it >= 0 }?.let { if (isNull(it)) null else getLong(it) }
    private fun Cursor.int(c: String) = getColumnIndex(c).takeIf { it >= 0 }?.let { if (isNull(it)) null else getInt(it) }

    /** Reads rows with _ID > [afterId] and date ≥ [fromDate], oldest id first. Throws SecurityException if access was revoked. */
    fun read(afterId: Long, fromDate: Long, onRow: (ProviderCall) -> Unit): Int {
        var n = 0
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI, null,
            "${CallLog.Calls._ID} > ? AND ${CallLog.Calls.DATE} >= ?", arrayOf(afterId.toString(), fromDate.toString()),
            "${CallLog.Calls._ID} ASC",
        )?.use { c -> while (c.moveToNext()) { onRow(row(c)); n++ } }
        return n
    }

    /** Rows modified since [since] (LAST_MODIFIED, API 24+). Used to pick up late duration/type corrections. */
    fun modifiedSince(since: Long, onRow: (ProviderCall) -> Unit) {
        if (since <= 0) return
        try {
            context.contentResolver.query(CallLog.Calls.CONTENT_URI, null, "${CallLog.Calls.LAST_MODIFIED} > ?", arrayOf(since.toString()), null)
                ?.use { c -> while (c.moveToNext()) onRow(row(c)) }
        } catch (e: IllegalArgumentException) { /* column not supported by this provider */ }
    }

    fun allIds(): Set<Long> {
        val out = HashSet<Long>()
        context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID), null, null, null)
            ?.use { c -> while (c.moveToNext()) out.add(c.getLong(0)) }
        return out
    }

    private fun row(c: Cursor) = ProviderCall(
        id = c.lng(CallLog.Calls._ID) ?: 0, number = c.str(CallLog.Calls.NUMBER), date = c.lng(CallLog.Calls.DATE) ?: 0,
        duration = c.lng(CallLog.Calls.DURATION) ?: 0, type = c.int(CallLog.Calls.TYPE) ?: 0, presentation = c.int(CallLog.Calls.NUMBER_PRESENTATION),
        accountId = c.str(CallLog.Calls.PHONE_ACCOUNT_ID), accountComponent = c.str(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME),
        features = c.int(CallLog.Calls.FEATURES), missedReason = c.lng("missed_reason"), blockReason = c.int("block_reason"),
        viaNumber = c.str("via_number"), cachedName = c.str(CallLog.Calls.CACHED_NAME), countryIso = c.str(CallLog.Calls.COUNTRY_ISO),
        lastModified = c.lng("last_modified"),
    )

    /** Diagnostics: which columns this phone's provider exposes, how many rows, and the oldest/newest dates. Reads no numbers. */
    fun probe(): CallLogProbe {
        if (!hasPermission()) return CallLogProbe(false, emptyList(), 0, null, null, null)
        return try {
            var cols = emptyList<String>()
            var rows = 0
            // No LIMIT in sortOrder: strict providers (Android 11+) reject it. Column names come from the cursor without reading rows.
            context.contentResolver.query(CallLog.Calls.CONTENT_URI, null, null, null, null)?.use { c -> cols = c.columnNames.toList().sorted() }
            var oldest: Long? = null; var newest: Long? = null
            context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.DATE), null, null, null)?.use { c ->
                rows = c.count
                while (c.moveToNext()) { val d = c.getLong(0); if (oldest == null || d < oldest!!) oldest = d; if (newest == null || d > newest!!) newest = d }
            }
            CallLogProbe(true, cols, rows, oldest, newest, null)
        } catch (e: Exception) {
            CallLogProbe(true, emptyList(), 0, null, null, e.javaClass.simpleName + ": " + (e.message ?: ""))
        }
    }
}

/** Saved-contact facts used as classification evidence. Contact notes are deliberately not read. */
data class ContactRef(
    val contactId: Long, val lookupKey: String?, val name: String, val label: String?, val starred: Boolean,
    var company: String? = null, var title: String? = null, val groups: MutableList<String> = mutableListOf(),
)

class ContactsReader(private val context: Context) {
    fun hasPermission() = context.granted(Manifest.permission.READ_CONTACTS)

    /**
     * Builds normalised-number → contact. A number saved on two different contacts maps to both, so the
     * caller can refuse to guess and offer it for review instead.
     */
    fun index(normalizer: PhoneNormalizer): Map<String, List<ContactRef>> {
        val byContact = HashMap<Long, ContactRef>()
        val byKey = HashMap<String, MutableList<ContactRef>>()
        val cr = context.contentResolver
        cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY, ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.LABEL, ContactsContract.CommonDataKinds.Phone.STARRED),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val cid = c.getLong(0)
                val name = c.getString(2) ?: continue
                val number = c.getString(3) ?: continue
                val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, c.getInt(4), c.getString(5)).toString()
                val ref = byContact.getOrPut(cid) { ContactRef(cid, c.getString(1), name, label, c.getInt(6) == 1) }
                val key = normalizer.normalize(number).key
                val list = byKey.getOrPut(key) { mutableListOf() }
                if (list.none { it.contactId == cid }) list.add(ref)
            }
        }
        cr.query(ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.CommonDataKinds.Organization.COMPANY, ContactsContract.CommonDataKinds.Organization.TITLE),
            "${ContactsContract.Data.MIMETYPE} = ?", arrayOf(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE), null,
        )?.use { c ->
            while (c.moveToNext()) byContact[c.getLong(0)]?.let { r ->
                if (r.company.isNullOrBlank()) r.company = c.getString(1)?.trim()?.ifEmpty { null }
                if (r.title.isNullOrBlank()) r.title = c.getString(2)?.trim()?.ifEmpty { null }
            }
        }
        val groupTitles = HashMap<Long, String>()
        cr.query(ContactsContract.Groups.CONTENT_URI, arrayOf(ContactsContract.Groups._ID, ContactsContract.Groups.TITLE), null, null, null)?.use { c ->
            while (c.moveToNext()) { val t = c.getString(1) ?: continue; if (t != "My Contacts" && t != "Starred in Android") groupTitles[c.getLong(0)] = t }
        }
        cr.query(ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID),
            "${ContactsContract.Data.MIMETYPE} = ?", arrayOf(ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE), null,
        )?.use { c ->
            while (c.moveToNext()) { val t = groupTitles[c.getLong(1)] ?: continue; byContact[c.getLong(0)]?.groups?.let { if (t !in it) it.add(t) } }
        }
        return byKey
    }
}
