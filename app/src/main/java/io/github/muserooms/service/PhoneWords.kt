package io.github.muserooms.service

/** Words that, said to Muse in a phone call, end that call: 電話切って, 切って, 挂断电话, hang up. */
internal object PhoneWords {
    private val japanese = Regex("(もう|この|今の)?((電話|通話)(を|は)?(切って|きって|切る|終わって|終わりにして|終わらせて|終わり|終了|終了して|やめて|止めて)|切って|きって|終話|終話して)" +
        "(ください|お願いします|お願い|おねがい|くれる|くれ|ね|よ)*")
    private val english = Regex("(please)?(hangup|endcall|end(the|this)(phone)?call|hangup(the|this)(phonecall|phone|call))(please|now)*")

    private val chinese = Regex("(请|請)?(帮我|幫我)?((把)?(电话|電話|通话|通話)(挂断|掛斷|挂了|掛了|挂掉|掛掉)|(挂断|掛斷|挂掉|掛掉)(电话|電話|通话|通話)?|(挂|掛)(电话|電話)|(结束|結束)(通话|通話))(吧)?")

    fun endCall(said: String): Boolean {
        val t = QuickMusic.stripWake(EndWords.normalise(said))
        return japanese.matches(t) || english.matches(t) || chinese.matches(t)
    }
}
