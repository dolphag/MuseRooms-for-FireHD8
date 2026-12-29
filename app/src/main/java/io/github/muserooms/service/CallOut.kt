package io.github.muserooms.service

import android.content.Context
import android.util.Log
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.phone.Callee
import io.github.muserooms.phone.ContactList
import io.github.muserooms.phone.ContactSearch
import io.github.muserooms.phone.Dialing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Calls Muse makes for the owner. The owner says yes on the Echo Show to every single one: a call
 * costs money and reaches someone, so there is no "always". Muse does not learn whom the name matched.
 */
internal object CallOut {
    /** A question that waits for the owner: whether to call, and whom when there are several [choices]. */
    class Question internal constructor(val choices: List<Callee>) {
        internal val answer = CompletableDeferred<Callee?>()
    }

    private const val TAG = "MuseRoomsCall"
    private const val WAIT_MS = 40_000L
    private const val MAX_CHOICES = 8

    private val _question = MutableStateFlow<Question?>(null)
    val question: StateFlow<Question?> = _question

    /** The owner's answer to the question that shows: whom to call, or null for nobody. */
    fun answer(callee: Callee?) { _question.value?.answer?.complete(callee) }

    /** Asks the owner about calling [to], a name or a number, and calls. */
    suspend fun call(context: Context?, to: String): JSONObject {
        val ctx = context ?: throw CommandFailure("unavailable", "The device is not ready yet. Try again shortly.")
        MuseRoomsRuntime.callOutProblem()?.let { throw CommandFailure("unavailable", it) }
        val callee = ask(withContext(Dispatchers.IO) { choices(ctx, to.trim().take(40)) })
        val digits = Dialing.digits(callee.number) ?: throw CommandFailure("invalid_params", "This number cannot be called.")
        // Something may have rung while the question was up.
        MuseRoomsRuntime.callOutProblem()?.let { throw CommandFailure("unavailable", it) }
        MuseRoomsRuntime.placeCall(digits)
        return JSONObject().put("result", "calling").put("note", "The owner said yes; the conversation ends now and the call begins. Say nothing more.")
    }

    /** Shows the question with made-up people, to check the screen; calls nobody. */
    suspend fun sample(people: Int, japanese: Boolean) {
        val kinds = listOf("mobile", "home", "work")
        val names = CallSamples.names(japanese)
        runCatching { ask((1..people).map { Callee(names[(it - 1) % names.size], CallSamples.number(it), kinds[(it - 1) % 3]) }) }
    }

    private fun choices(ctx: Context, to: String): List<Callee> {
        val list = ContactList(ctx)
        if (to.none(Char::isLetter)) {
            val digits = Dialing.digits(to) ?: throw CommandFailure("invalid_params", "to is a name or a phone number")
            if (Dialing.isEmergency(digits)) throw CommandFailure("unsupported", "Emergency numbers are not called from here. Tell the owner to call from the iPhone at once.")
            return listOf(Callee(list.names()[ContactSearch.digits(to)].orEmpty(), io.github.muserooms.phone.CallerNumber.of(to).ifEmpty { to }))
        }
        if (!list.allowed) throw CommandFailure("unavailable", "This device does not have the iPhone's contacts. Ask the owner for the number.")
        val found = Dialing.choices(list.find(to), to)
        if (found.isEmpty()) throw CommandFailure("not_found", "Nobody with that name is in the contacts. Try the reading in kana once, then ask the owner. (If the iPhone connected only a minute or two ago, its contacts may still be on their way.)")
        if (found.size > MAX_CHOICES) throw CommandFailure("ambiguous", "Too many people match. Ask the owner for the full name.")
        return found
    }

    /** On the screen or by voice. */
    private suspend fun ask(choices: List<Callee>): Callee {
        val q = Question(choices)
        if (!_question.compareAndSet(null, q)) throw CommandFailure("busy", "The owner is already being asked. Wait for that answer.")
        try {
            var answered = false
            val callee = withTimeoutOrNull(WAIT_MS) { q.answer.await().also { answered = true } }
            Log.i(TAG, "call out: " + if (callee != null) "yes" else if (answered) "no" else "no answer")
            return callee ?: throw if (answered) CommandFailure("declined", "The owner said no to the call. Do not ask again unless they ask you to.")
                else CommandFailure("no_answer", "The owner did not answer the question on the Echo Show, so nobody was called.")
        } finally {
            _question.compareAndSet(q, null)
        }
    }
}
