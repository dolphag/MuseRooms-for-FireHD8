package io.github.muserooms.hd8

import android.content.Context
import io.github.muserooms.muse.protocol.Command
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.muse.protocol.JsonType
import io.github.muserooms.muse.protocol.Parameter
import io.github.muserooms.service.DeviceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Muse の使用率。アプリや SDK から取得する手段がないので、Muse が [SET] で送ってきた値を覚えておき、
 * [MuseUsageView] がロゴの下に出す。Echo Show には出さない。
 */
internal object MuseUsage {
    const val SET = "display.set_usage"
    private const val HOUR_MS = 3_600_000L
    /** 端末の時計が少し戻っても、届いたばかりの値を隠さないための幅。 */
    private const val CLOCK_SLACK_MS = 5 * 60_000L

    /** 時刻はどれもエポックからのミリ秒。[everyHours] は Muse が次を送ってくるまでの間隔。 */
    data class Usage(val percent: Int, val resetsAt: Long, val receivedAt: Long, val everyHours: Int) {
        /** 今も正しいと見てよいか。リセットを過ぎたときと、2 回続けて届かないときは古いとみなす。 */
        fun isFresh(now: Long): Boolean =
            now < resetsAt && now - receivedAt in -CLOCK_SLACK_MS..(2L * everyHours + 1) * HOUR_MS
    }

    private val _usage = MutableStateFlow<Usage?>(null)
    val usage: StateFlow<Usage?> = _usage

    fun commands(guard: () -> Unit, context: () -> Context?): List<Command> =
        if (DeviceProfile.current.isEchoShow) emptyList() else listOf(
            Command(
                name = SET,
                description = "Show the owner's Muse usage as a small ring with the percentage under your mark on the home screen. " +
                    "Send the real figures from the owner's plan (Settings > General > Usage); never estimate them. " +
                    "Send again regularly: the ring hides itself after the reset time, or when two updates in a row do not come.",
                required = mapOf(
                    "used_percent" to Parameter(JsonType.INTEGER, "Used so far, 0 to 100 (24 for 24% used), not what remains."),
                    "resets_at" to Parameter(JsonType.STRING, "When the limit resets: ISO 8601 (2027-01-05T09:00:00+09:00), or only the date (2027-01-05) when the time is unknown."),
                ),
                optional = mapOf(
                    "every_hours" to Parameter(JsonType.INTEGER, "How often you send this, 1 to 24 hours. Default 1."),
                ),
            ) { params ->
                guard()
                val ctx = context() ?: throw CommandFailure("unavailable", "The device is not ready yet. Try again shortly.")
                val u = read(params, System.currentTimeMillis(), ZoneId.systemDefault())
                save(ctx, u)
                _usage.value = u
                JSONObject().put("result", "shown").put("used_percent", u.percent)
                    .put("resets_at", Instant.ofEpochMilli(u.resetsAt).toString())
            },
        )

    internal fun read(params: JSONObject, now: Long, zone: ZoneId): Usage {
        fun bad(message: String): Nothing = throw CommandFailure("invalid_params", message)
        val percent = params.optInt("used_percent", -1)
        if (percent !in 0..100) bad("used_percent must be 0 to 100")
        val every = params.optInt("every_hours", 1)
        if (every !in 1..24) bad("every_hours must be 1 to 24")
        val resets = resetTime(params.optString("resets_at", "").trim(), zone)
            ?: bad("resets_at must be ISO 8601, like 2027-01-05T09:00:00+09:00 or 2027-01-05")
        if (resets <= now) bad("resets_at has already passed")
        return Usage(percent, resets, now, every)
    }

    /** 日付だけのときは時刻が分からないので、その日の終わりまで有効とする。 */
    private fun resetTime(text: String, zone: ZoneId): Long? =
        runCatching { OffsetDateTime.parse(text).toInstant() }
            .recoverCatching { LocalDateTime.parse(text).atZone(zone).toInstant() }
            .recoverCatching { LocalDate.parse(text).plusDays(1).atStartOfDay(zone).toInstant() }
            .getOrNull()?.toEpochMilli()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("hd8_usage", Context.MODE_PRIVATE)

    private fun save(ctx: Context, u: Usage) {
        prefs(ctx).edit().putInt("percent", u.percent).putLong("resetsAt", u.resetsAt)
            .putLong("receivedAt", u.receivedAt).putInt("everyHours", u.everyHours).apply()
    }

    /** アプリや端末を再起動しても、次に届くまでは前の値を出す。 */
    fun load(ctx: Context) {
        if (_usage.value != null) return
        val p = prefs(ctx)
        if (p.contains("percent")) _usage.value =
            Usage(p.getInt("percent", 0), p.getLong("resetsAt", 0L), p.getLong("receivedAt", 0L), p.getInt("everyHours", 1))
    }

    /** 持ち主が変わったら、前の人の値を消す。 */
    fun forget(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        _usage.value = null
    }

    /** adb から表示だけを確かめる（hd8-usage-24 など）。reset で、保存してある値に戻す。 */
    fun preview(mode: String, ctx: Context?) {
        if (mode == "reset") { _usage.value = null; ctx?.let(::load); return }
        val percent = mode.removePrefix("hd8-usage-").takeIf { it != mode }?.toIntOrNull() ?: return
        val now = System.currentTimeMillis()
        _usage.value = Usage(percent.coerceIn(0, 100), now + HOUR_MS, now, 1)
    }
}
