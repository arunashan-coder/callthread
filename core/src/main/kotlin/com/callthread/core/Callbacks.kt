package com.callthread.core

/**
 * Missed-call follow-up logic. A missed call is not automatically an urgent task: it becomes a
 * callback item, and we show *how* each item was resolved (inferred from a later call, marked by
 * you, or dismissed) so the inference can always be checked.
 */
data class CallbackRules(
    /** A later call counts as the callback only if it happens within this window after the last missed attempt. */
    val windowHours: Long = 24,
    /** If true, answering a later incoming call from the same person also resolves the missed call. */
    val incomingAnswerResolves: Boolean = true,
    /** Missed calls older than this are not shown as pending (they are still counted in reports). */
    val lookbackDays: Long = 30,
)

enum class CallbackStatus(val label: String) {
    PENDING("Awaiting callback"),
    ATTEMPTED("Called back, not connected"),
    RESOLVED_INFERRED("Resolved by a later call (inferred)"),
    RESOLVED_MANUAL("Marked resolved by you"),
    DISMISSED("Dismissed"),
    NO_CALLBACK_IN_WINDOW("No callback within window"),
    NOT_CALLABLE("Private number, cannot call back"),
}

/** One chain of consecutive missed attempts from the same person/number with no connected call in between. */
data class MissedChain(
    val chainKey: String,          // stable key: "<identity>@<first missed call id>"
    val identity: String,
    val displayName: String,
    val personId: Long?,
    val attempts: List<CallFact>,
    val status: CallbackStatus,
    val resolvingCallId: Long?,
) {
    val first get() = attempts.first()
    val last get() = attempts.last()
    val count get() = attempts.size
    val isOpen get() = status == CallbackStatus.PENDING || status == CallbackStatus.ATTEMPTED || status == CallbackStatus.NO_CALLBACK_IN_WINDOW
}

object Callbacks {
    /** Identity used for matching: the person when known (so a callback on their other number counts), else the number. */
    fun identityOf(f: CallFact) = f.personId?.let { "p:$it" } ?: f.identityKey

    private fun isMissedAttempt(f: CallFact) = f.outcome == Outcome.MISSED || f.outcome == Outcome.REJECTED || f.outcome == Outcome.VOICEMAIL

    /**
     * Builds missed-call chains from all facts (any order). [manual] maps chainKey → user decision
     * (RESOLVED_MANUAL or DISMISSED), which always wins over inference.
     */
    fun chains(facts: List<CallFact>, now: Long, rules: CallbackRules = CallbackRules(),
               manual: Map<String, CallbackStatus> = emptyMap()): List<MissedChain> {
        val byIdentity = facts.sortedWith(compareBy({ it.startedAt }, { it.id })).groupBy { identityOf(it) }
        val out = ArrayList<MissedChain>()
        val windowMs = rules.windowHours * 3_600_000L
        for ((identity, list) in byIdentity) {
            var i = 0
            while (i < list.size) {
                val f = list[i]
                if (!isMissedAttempt(f)) { i++; continue }
                val chain = ArrayList<CallFact>()
                var j = i
                // Collect consecutive missed attempts; any connected call or my outgoing attempt ends the chain.
                // Attempts further apart than the callback window start a new chain.
                while (j < list.size && isMissedAttempt(list[j]) &&
                    (chain.isEmpty() || list[j].startedAt - chain.last().startedAt <= windowMs)) { chain.add(list[j]); j++ }
                val lastMissed = chain.last()
                var status = CallbackStatus.PENDING
                var resolving: Long? = null
                var k = j
                while (k < list.size) {
                    val g = list[k]
                    val inWindow = g.startedAt - lastMissed.startedAt <= windowMs
                    val qualifies = (g.outcome == Outcome.OUTGOING && g.isConnected) ||
                        (rules.incomingAnswerResolves && g.outcome == Outcome.INCOMING && g.isConnected)
                    if (qualifies) {
                        if (inWindow) { status = CallbackStatus.RESOLVED_INFERRED; resolving = g.id }
                        else if (status != CallbackStatus.ATTEMPTED) status = CallbackStatus.NO_CALLBACK_IN_WINDOW
                        break
                    }
                    if (g.outcome == Outcome.OUTGOING && !g.isConnected && inWindow) { status = CallbackStatus.ATTEMPTED; resolving = g.id }
                    if (isMissedAttempt(g)) break // a new chain starts; this one stays as decided so far
                    k++
                }
                if (status == CallbackStatus.PENDING && now - lastMissed.startedAt > windowMs) status = CallbackStatus.NO_CALLBACK_IN_WINDOW
                if (identity.startsWith("private") || identity.startsWith("unknown")) status = CallbackStatus.NOT_CALLABLE
                val key = "$identity@${chain.first().id}"
                manual[key]?.let { status = it }
                out.add(MissedChain(key, identity, chain.first().displayName, chain.first().personId, chain, status, resolving))
                i = j
            }
        }
        return out.sortedByDescending { it.last.startedAt }
    }

    /** Open items for the Follow-ups inbox, limited to the lookback window. */
    fun open(chains: List<MissedChain>, now: Long, rules: CallbackRules = CallbackRules()) =
        chains.filter { it.isOpen && now - it.last.startedAt <= rules.lookbackDays * 86_400_000L }
}
