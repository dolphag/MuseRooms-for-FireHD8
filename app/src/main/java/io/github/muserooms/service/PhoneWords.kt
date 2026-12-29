package io.github.muserooms.service

/** Words that, said to Muse in a phone call, end that call: 電話切って, 切って, hang up. */
internal object PhoneWords {
    private val japanese = Regex("(もう|この|今の)?((電話|通話)(を|は)?(切って|きって|切る|終わって|終わりにして|終わらせて|終わり|終了|終了して|やめて|止めて)|切って|きって|終話|終話して)" +
        "(ください|お願いします|お願い|おねがい|くれる|くれ|ね|よ)*")
    private val english = Regex("(please)?(hangup|endcall|end(the|this)(phone)?call|hangup(the|this)(phonecall|phone|call))(please|now)*")

    fun endCall(said: String): Boolean {
        val t = QuickMusic.stripWake(EndWords.normalise(said))
        return japanese.matches(t) || english.matches(t)
    }
}
