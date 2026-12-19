package com.callthread.core

/**
 * Contact classification from explicit evidence only: the saved name, company, job title, contact
 * groups, phone labels and notes you entered yourself. It never infers religion, politics, caste,
 * health, sexuality or character, never guesses from how a name sounds, and uses no external service.
 *
 * Precedence: your manual choice > your rules (priority, then specificity) > saved-fact heuristics > unsaved / unclassified.
 */
data class ContactEvidence(
    val name: String?,
    val company: String? = null,
    val title: String? = null,
    val groups: List<String> = emptyList(),
    val labels: List<String> = emptyList(),
    val notes: String? = null,
    val numberKeys: List<String> = emptyList(),
    val isSaved: Boolean = name != null,
)

enum class RuleField(val label: String) { COMPANY("Company"), GROUP("Contact group"), TITLE("Job title"), NAME("Saved name"), LABEL("Phone label"), NOTE("Contact note"), NUMBER_PREFIX("Number starts with") }
enum class RuleOp(val label: String, val specificity: Int) { EQUALS("is", 3), STARTS_WITH("starts with", 2), CONTAINS("contains", 1) }

data class ClassificationRule(
    val id: Long, val field: RuleField, val op: RuleOp, val value: String, val category: String,
    val priority: Int = 0, val enabled: Boolean = true, val version: Int = 1,
    /** Category keys or person ids this rule must never touch. */
    val excludePersonIds: Set<Long> = emptySet(),
) {
    fun describe() = "${field.label} ${op.label} \"$value\" → ${Taxonomy.label(category)}"

    fun matches(e: ContactEvidence): Boolean {
        val v = value.trim().lowercase()
        if (v.isEmpty()) return false
        val targets: List<String> = when (field) {
            RuleField.COMPANY -> listOfNotNull(e.company)
            RuleField.GROUP -> e.groups
            RuleField.TITLE -> listOfNotNull(e.title)
            RuleField.NAME -> listOfNotNull(e.name)
            RuleField.LABEL -> e.labels
            RuleField.NOTE -> listOfNotNull(e.notes)
            RuleField.NUMBER_PREFIX -> e.numberKeys
        }
        return targets.any { t ->
            val x = t.trim().lowercase()
            when (op) { RuleOp.EQUALS -> x == v; RuleOp.STARTS_WITH -> x.startsWith(v); RuleOp.CONTAINS -> x.contains(v) }
        }
    }
}

enum class ClassSource(val label: String) { MANUAL("Set by you"), RULE("Your rule"), SAVED_FACT("From saved contact details"), DEFAULT("Default"), NONE("No evidence") }

data class Suggestion(val category: String, val confidence: Double, val source: ClassSource, val reasons: List<String>, val ruleId: Long? = null) {
    val needsReview get() = source != ClassSource.MANUAL && confidence < 0.7
}

data class ClassifierSettings(
    /** Your own organisation name(s), e.g. "Softlink". Matching company → Internal. */
    val myOrganisations: List<String> = emptyList(),
    val foundationNames: List<String> = listOf("karuna vriksha", "kvf"),
)

object Classifier {
    private val groupMap: List<Pair<Regex, String>> = listOf(
        Regex("""\b(family|home)\b""") to "personal.family",
        Regex("""\b(relatives?|extended family|cousins?)\b""") to "personal.extended",
        Regex("""\bfriends?\b""") to "personal.friend",
        Regex("""\b(neighbou?rs?|society|building|residents?|community)\b""") to "personal.community",
        Regex("""\b(karuna|kvf)\b""") to "social.kvf",
        Regex("""\b(ngo|nonprofit|non-profit|charity)\b""") to "social.ngo",
        Regex("""\bvolunteers?\b""") to "social.volunteer",
        Regex("""\b(office|colleagues?|team|staff|coworkers?|co-workers?)\b""") to "internal.employee",
        Regex("""\b(customers?|clients?)\b""") to "business.customer",
        Regex("""\b(prospects?|leads?)\b""") to "business.prospect",
        Regex("""\bpartners?\b""") to "business.partner",
        Regex("""\b(vendors?|suppliers?)\b""") to "business.vendor",
        Regex("""\b(govt|government|ministry|bureaucra\w*)\b""") to "business.government",
        Regex("""\b(banks?|banking|finance)\b""") to "business.banking",
        Regex("""\b(associations?|chambers?)\b""") to "business.association",
        Regex("""\b(investors?)\b""") to "business.investor",
        Regex("""\b(consultants?)\b""") to "business.consultant",
        Regex("""\b(college|university|school|academy|skilling|institute)\b""") to "business.education",
        Regex("""\b(service|plumber|electrician|driver|maid|delivery)\b""") to "other.service",
    )
    private val govCompany = Regex("""\b(ministry|government|govt|department of|directorate|municipal|corporation of|collectorate|commissioner(ate)?|police|customs|nic|niti aayog|secretariat)\b""")
    private val bankCompany = Regex("""\b(bank|nbfc|finance ltd|financial services)\b""")
    private val eduCompany = Regex("""\b(iit|iim|university|college|institute|academy|school)\b""")
    private val associationCompany = Regex("""\b(association|chamber of|federation|council)\b""")
    private val representativeTitle = Regex("""\b(mla|mp|mlc|corporator|minister|sarpanch|member of parliament)\b""")
    private val managementTitle = Regex("""\b(director|ceo|cfo|coo|cto|md|founder|president|vice president|vp|head|chief)\b""")

    fun classify(e: ContactEvidence, rules: List<ClassificationRule>, manual: String?, settings: ClassifierSettings = ClassifierSettings(), personId: Long? = null): Suggestion {
        if (manual != null) return Suggestion(manual, 1.0, ClassSource.MANUAL, listOf("You set this category"))

        val hit = rules.filter { it.enabled && (personId == null || personId !in it.excludePersonIds) && it.matches(e) }
            .sortedWith(compareByDescending<ClassificationRule> { it.priority }.thenByDescending { it.op.specificity }.thenBy { it.id })
        if (hit.isNotEmpty()) {
            val r = hit.first()
            val conflicting = hit.drop(1).filter { it.category != r.category }
            val reasons = mutableListOf("Rule: ${r.describe()}")
            if (conflicting.isNotEmpty()) reasons += "Also matched ${conflicting.size} other rule(s) with a different category; highest priority wins"
            return Suggestion(r.category, if (conflicting.isEmpty()) 0.95 else 0.8, ClassSource.RULE, reasons, r.id)
        }

        if (!e.isSaved) return Suggestion("other.unsaved", 1.0, ClassSource.DEFAULT, listOf("Number is not saved in your contacts"))

        val company = e.company?.lowercase()?.trim().orEmpty()
        val title = e.title?.lowercase()?.trim().orEmpty()

        if (company.isNotEmpty() && settings.foundationNames.any { company.contains(it) })
            return Suggestion("social.kvf", 0.9, ClassSource.SAVED_FACT, listOf("Company \"${e.company}\" matches your foundation"))
        if (company.isNotEmpty() && settings.myOrganisations.any { it.isNotBlank() && company.contains(it.lowercase().trim()) }) {
            return if (managementTitle.containsMatchIn(title))
                Suggestion("internal.management", 0.75, ClassSource.SAVED_FACT, listOf("Company \"${e.company}\" is your organisation", "Title \"${e.title}\""))
            else Suggestion("internal.employee", 0.75, ClassSource.SAVED_FACT, listOf("Company \"${e.company}\" is your organisation"))
        }
        for (g in e.groups) {
            val gl = g.lowercase()
            groupMap.firstOrNull { it.first.containsMatchIn(gl) }?.let { (_, cat) ->
                return Suggestion(cat, 0.8, ClassSource.SAVED_FACT, listOf("Contact group \"$g\""))
            }
        }
        if (representativeTitle.containsMatchIn(title)) return Suggestion("business.representative", 0.65, ClassSource.SAVED_FACT, listOf("Title \"${e.title}\""))
        if (govCompany.containsMatchIn(company)) return Suggestion("business.government", 0.65, ClassSource.SAVED_FACT, listOf("Organisation \"${e.company}\" looks governmental"))
        if (bankCompany.containsMatchIn(company)) return Suggestion("business.banking", 0.6, ClassSource.SAVED_FACT, listOf("Company \"${e.company}\" looks like a bank / finance firm"))
        if (associationCompany.containsMatchIn(company)) return Suggestion("business.association", 0.6, ClassSource.SAVED_FACT, listOf("Organisation \"${e.company}\""))
        if (eduCompany.containsMatchIn(company)) return Suggestion("business.education", 0.6, ClassSource.SAVED_FACT, listOf("Organisation \"${e.company}\""))
        if (company.isNotEmpty()) return Suggestion("business.customer", 0.35, ClassSource.SAVED_FACT, listOf("Has a company (\"${e.company}\") but no rule says what kind; please confirm"))
        return Suggestion(Taxonomy.UNCLASSIFIED, 0.0, ClassSource.NONE, listOf("Saved contact without company, group or rule"))
    }

    data class Change(val personId: Long, val name: String, val from: String, val to: String)

    /** Conflict preview: who would change if [rule] were added, without applying anything. Manual overrides are untouched. */
    fun preview(rule: ClassificationRule, people: List<Triple<Long, ContactEvidence, Suggestion>>, rules: List<ClassificationRule>, settings: ClassifierSettings): List<Change> =
        people.mapNotNull { (id, ev, current) ->
            if (current.source == ClassSource.MANUAL) return@mapNotNull null
            val next = classify(ev, rules + rule, null, settings, id)
            if (next.category != current.category) Change(id, ev.name ?: "Unsaved", current.category, next.category) else null
        }
}
