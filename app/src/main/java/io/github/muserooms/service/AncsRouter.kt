package io.github.muserooms.service

/**
 * What the iPhone's notification events and answers mean, without the Bluetooth: which to ask about,
 * when a call rings and stops, and which notices to hand on (with their app's name once the phone
 * gave it). [ask] queues a command for the control point; [later] runs a step after a delay (a
 * Handler on the device, a clock in tests). Not thread-safe: call it from one thread.
 */
internal class AncsRouter(
    private val ask: (ByteArray) -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
    private val onCall: (caller: String?, detail: String) -> Unit,
    private val onNews: (PhoneNotice) -> Unit = {},
    private val onGone: (Int) -> Unit = {},
    /** Everything the phone said about a ringing call, to keep. */
    private val onCallSeen: (PhoneNotice) -> Unit = {},
    private val wantsNews: () -> Boolean = { false },
) {
    /** Notifications asked about, by uid, with their category; a removal before the answer drops it. */
    private val pending = HashMap<Int, Int>()
    /** The category of each notice waiting for its app's name. */
    private val categories = HashMap<Int, Int>()
    /** App names the phone gave, by bundle id. */
    private val appNames = HashMap<String, String>()
    /** Notifications waiting for their app's name, by bundle id. */
    private val waiting = HashMap<String, MutableList<Ancs.Attributes>>()
    /** Calls ringing now, oldest first, with the caller and what the phone shows under the name. */
    private val ringing = LinkedHashMap<Int, Pair<String, String>>()
    /** Raised by [reset], so steps scheduled before it do nothing. */
    private var generation = 0

    val isRinging: Boolean get() = ringing.isNotEmpty()

    /** Whether [uid] is still waiting for its attributes. */
    fun isPending(uid: Int) = uid in pending

    fun onEvent(e: Ancs.Event) {
        when (e.id) {
            Ancs.EVENT_ADDED -> if (Ancs.mayBeCall(e.category) || (Ancs.isNews(e) && wantsNews())) {
                pending[e.uid] = e.category
                ask(Ancs.askAttributes(e.uid))
            }
            Ancs.EVENT_REMOVED -> {
                pending.remove(e.uid)
                categories.remove(e.uid)
                waiting.values.forEach { list -> list.removeAll { it.uid == e.uid } }
                stopRinging(e.uid)
                onGone(e.uid)
            }
        }
    }

    fun onReply(r: Ancs.Reply) {
        when (r) {
            is Ancs.Attributes -> onAttributes(r)
            is Ancs.AppName -> {
                appNames[r.app] = r.name
                waiting.remove(r.app)?.forEach { news(it, r.name) }
            }
        }
    }

    /** The link is gone: forget what was asked, and a call no longer rings here. */
    fun reset() {
        generation++
        pending.clear(); categories.clear(); waiting.clear()
        if (ringing.isNotEmpty()) { ringing.clear(); onCall(null, "") }
    }

    private fun onAttributes(a: Ancs.Attributes) {
        val category = pending.remove(a.uid) ?: return
        if (Ancs.isCall(category, a.app)) {
            ring(a, category)
            return
        }
        // A category 12 notice from another app is ordinary news.
        if (Ancs.mayBeCall(category) && !wantsNews()) return
        if (a.app.isEmpty() || (a.title.isBlank() && a.message.isBlank())) return
        categories[a.uid] = category
        val name = appNames[a.app]
        if (name != null) { news(a, name); return }
        val list = waiting.getOrPut(a.app) { mutableListOf() }
        list += a
        if (list.size == 1) {
            ask(Ancs.askAppName(a.app))
            // No name in time: show it without one rather than not at all.
            val gen = generation
            later(NAME_WAIT_MS) { if (gen == generation) waiting.remove(a.app)?.forEach { news(it, "") } }
        }
    }

    private fun ring(a: Ancs.Attributes, category: Int) {
        val caller = a.title.trim()
        val detail = a.subtitle.trim()
        ringing.remove(a.uid)
        ringing[a.uid] = caller to detail
        onCall(caller, detail)
        onCallSeen(PhoneNotice(a.uid, a.app, "", caller, Ancs.firstLine(a.message), a.message.trim(), detail, a.date, category))
        // The phone always says when a call stops ringing; if that is lost, stop on our own.
        val gen = generation
        later(RING_MAX_MS) { if (gen == generation) stopRinging(a.uid) }
    }

    /** [uid] no longer rings: the next call still ringing shows, or the ring ends. */
    private fun stopRinging(uid: Int) {
        if (ringing.remove(uid) == null) return
        val next = ringing.values.lastOrNull()
        if (next == null) onCall(null, "") else onCall(next.first, next.second)
    }

    private fun news(a: Ancs.Attributes, appName: String) {
        onNews(PhoneNotice(a.uid, a.app, appName.trim(), a.title.trim(), Ancs.firstLine(a.message), a.message.trim(),
            a.subtitle.trim(), a.date, categories.remove(a.uid) ?: 0))
    }

    companion object {
        const val NAME_WAIT_MS = 3_000L
        /** Longer than any phone rings before it goes to voicemail. */
        const val RING_MAX_MS = 180_000L
    }
}
