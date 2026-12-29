package io.github.muserooms.voice

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The wake word the owner wants: as it is shown, and its reading in kana with spaces between words. */
internal data class WakeWish(val phrase: String, val reading: String) {
    /** Why it cannot be learned, for Muse; null when it can. */
    fun problem(): String? {
        val beats = reading.count { it !in SMALL && it != ' ' }
        return when {
            phrase.isBlank() || phrase.length > 20 || phrase.any { it.isISOControl() || it in "<>|" } -> "phrase is what the owner wants to say, up to 20 characters."
            reading.isBlank() || !reading.all { it in 'ぁ'..'ゖ' || it in 'ァ'..'ヶ' || it == 'ー' || it == ' ' } ->
                "reading is the phrase in kana only, with a space between words, e.g. ねえ ミューズ."
            beats < LEAST_BEATS -> "It is too short ($beats beats): everyday talk would wake it. Suggest one of $LEAST_BEATS beats or more, e.g. with ねえ in front."
            beats > MOST_BEATS -> "It is too long ($beats beats). Suggest one of $MOST_BEATS beats or fewer."
            else -> null
        }
    }

    companion object {
        private const val SMALL = "ぁぃぅぇぉゃゅょゎァィゥェォャュョヮ"
        const val LEAST_BEATS = 4
        const val MOST_BEATS = 12

        fun of(phrase: String, reading: String) = WakeWish(phrase.trim(), reading.trim().replace('　', ' ').replace(Regex(" +"), " "))
    }
}

/** What the owner says to teach their wake word, and the ZIP that muserooms/wakeword learns from. */
internal object WakeCourse {
    /** The word alone, the word and a request in one breath, and other talk that must not wake it. The names are the trainer's. */
    const val WORD = "word"
    const val SENTENCES = "sentences"
    const val TALK = "talk"
    val KINDS = listOf(WORD, SENTENCES, TALK)
    private const val ALONE = 5

    /** All of it from nearby, then once more from across the room, so the owner walks once. [sentences] hold the word already. */
    fun lines(phrase: String, sentences: List<String>, talk: List<String>): List<VoiceEnrollment.Line> =
        VoiceEnrollment.Place.entries.flatMap { place ->
            List(ALONE) { VoiceEnrollment.Line(WORD, phrase, place) } +
                sentences.map { VoiceEnrollment.Line(SENTENCES, it, place) } +
                talk.filterIndexed { i, _ -> i % 2 == place.ordinal }.map { VoiceEnrollment.Line(TALK, it, place) }
        }

    /** [wavs]: 24 kHz recordings of each kind. They go out at the 16 kHz the wake word is heard at. */
    fun zip(wish: WakeWish, wavs: Map<String, List<ByteArray>>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() }
            put("about.json", JSONObject().put("version", 1).put("phrase", wish.phrase).put("reading", wish.reading).toString().toByteArray())
            for ((kind, list) in wavs) list.forEachIndexed { i, wav -> put("$kind/%02d.wav".format(java.util.Locale.ROOT, i + 1), at16k(wav)) }
        }
    }.toByteArray()

    private fun at16k(wav: ByteArray): ByteArray {
        val samples = ShortArray((wav.size - VoiceSamples.HEADER) / 2) { i ->
            val at = VoiceSamples.HEADER + 2 * i
            ((wav[at + 1].toInt() shl 8) or (wav[at].toInt() and 0xFF)).toShort()
        }
        val low = To16k().convert(samples)
        val pcm = ByteArray(low.size * 2)
        low.forEachIndexed { i, v ->
            val s = Math.round(v).coerceIn(-32768, 32767)
            pcm[2 * i] = s.toByte(); pcm[2 * i + 1] = (s shr 8).toByte()
        }
        return VoiceSamples.wav(pcm, 16_000)
    }
}
