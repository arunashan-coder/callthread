package com.callthread.app.data

import com.callthread.core.ClassSource
import com.callthread.core.Dedup
import com.callthread.core.Outcome
import com.callthread.core.PhoneNormalizer
import com.callthread.core.Source
import kotlin.random.Random

/**
 * Fictional demo ledger. Every row is flagged isDemo, every name ends in "(demo)", and numbers use the
 * impossible +91 00000 range, so demo data can never be mistaken for, or mixed with, real history.
 * Demo mode shows ONLY demo rows; switching it off shows ONLY real rows.
 */
object DemoData {
    private data class P(val name: String, val company: String?, val title: String?, val group: String?, val cat: String, val weight: Int, val vip: Boolean = false)

    private val people = listOf(
        P("Anaya Rao (demo)", "Northwind Freight (demo)", "Logistics Head", "Customers", "business.customer", 9, vip = true),
        P("Kabir Shah (demo)", "Bluewater Lines (demo)", "Director", "Prospects", "business.prospect", 5),
        P("Meera Iyer (demo)", "Your Company (demo)", "Sales Manager", "Office", "internal.sales", 10),
        P("Rohan Das (demo)", "Your Company (demo)", "Engineer", "Office", "internal.product", 6),
        P("Leela Nair (demo)", "Dept. of Trade (demo)", "Joint Secretary", null, "business.government", 3, vip = true),
        P("Vikram Joshi (demo)", "Harbour Association (demo)", "Secretary", null, "business.association", 2),
        P("Asha (demo)", null, null, "Family", "personal.family", 8, vip = true),
        P("Neel (demo)", null, null, "Friends", "personal.friend", 4),
        P("Tara Menon (demo)", "Sapling Trust (demo)", "Coordinator", "NGO", "social.ngo", 3),
        P("Dev Kapoor (demo)", "Cedar Bank (demo)", "Relationship Manager", null, "business.banking", 2),
        P("Ira Sen (demo)", "Pinewood Institute (demo)", "Dean", null, "business.education", 2),
        P("Arjun Pillai (demo)", "Bluewater Lines (demo)", "Operations", "Prospects", "business.prospect", 1),
    )

    suspend fun load(db: AppDatabase, norm: PhoneNormalizer) {
        val r = Random(20261219)
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val ids = mutableListOf<Pair<Long, String>>()
        people.forEachIndexed { i, p ->
            val orgId = p.company?.let { c ->
                val n = c.lowercase()
                db.people().orgByName(n)?.id ?: db.people().insertOrg(OrganisationEntity(name = c, normalizedName = n, origin = "CONTACT_COMPANY", createdAt = now))
            }
            val id = db.people().insert(PersonEntity(contactId = null, contactLookupKey = null, displayName = p.name, company = p.company, title = p.title, contactGroups = p.group,
                labels = "Mobile", organisationId = orgId, manualCategory = p.cat, category = p.cat, categorySource = ClassSource.MANUAL.name, categoryConfidence = 1.0,
                categoryReasons = "Demo data", categoryRuleId = null, vip = p.vip, createdAt = now, updatedAt = now, isDemo = true))
            val key = norm.normalize("+9100000%05d".format(100 + i)).key
            db.people().upsertPhone(PersonPhoneEntity(key, id, "MANUAL", "Mobile", now))
            ids += id to key
        }
        val unsaved = (0 until 6).map { norm.normalize("+9100000%05d".format(900 + it)).key }
        val events = ArrayList<CallEventEntity>()
        var seq = 0L
        for (d in 0 until 120) {
            val dayStart = now - d * day - (now % day)
            val n = r.nextInt(3, 12)
            repeat(n) {
                val pick = r.nextInt(100)
                val (key, weight) = if (pick < 12) unsaved[r.nextInt(unsaved.size)] to 1 else {
                    val idx = weightedIndex(r); ids[idx].second to people[idx].weight
                }
                val hour = if (r.nextInt(10) < 8) r.nextInt(9, 19) else listOf(7, 8, 20, 21, 22, 23).random(r)
                val t = dayStart + hour * 3_600_000L + r.nextInt(0, 3_600_000)
                val roll = r.nextInt(100)
                val outcome = when { roll < 40 -> Outcome.OUTGOING; roll < 72 -> Outcome.INCOMING; roll < 88 -> Outcome.MISSED; roll < 94 -> Outcome.REJECTED; roll < 96 -> Outcome.BLOCKED; else -> Outcome.OUTGOING }
                val dur = when (outcome) {
                    Outcome.OUTGOING -> if (r.nextInt(10) == 0) 0L else (30 + r.nextInt(60 * (2 + weight))).toLong()
                    Outcome.INCOMING -> (20 + r.nextInt(60 * (2 + weight))).toLong()
                    else -> 0L
                }
                val fp = Dedup.fingerprint(key, t, outcome, dur)
                events += CallEventEntity(sourceKey = "demo:${seq++}", fingerprint = fp, source = Source.DEMO.name, nativeRowId = null, numberRaw = key, identityKey = key,
                    numberKind = "E164", extension = null, presentation = "ALLOWED", startedAt = t, durationSec = dur, providerType = null, outcome = outcome.name,
                    phoneAccountId = if (r.nextInt(5) == 0) "demo-sim-2" else "demo-sim-1", phoneAccountComponent = null, features = 0, missedReason = null,
                    blockReason = null, viaNumber = null, cachedName = null, countryIso = "in", providerLastModified = null, importBatchId = null, importedAt = now, isDemo = true)
            }
        }
        db.calls().insertAll(events)
    }

    private fun weightedIndex(r: Random): Int {
        val total = people.sumOf { it.weight }
        var x = r.nextInt(total)
        people.forEachIndexed { i, p -> if (x < p.weight) return i; x -= p.weight }
        return 0
    }
}
