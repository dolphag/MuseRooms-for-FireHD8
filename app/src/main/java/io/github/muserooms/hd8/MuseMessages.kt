package io.github.muserooms.hd8

import android.content.Context
import io.github.muserooms.BuildConfig
import io.github.muserooms.R
import io.github.muserooms.service.DeviceProfile
import io.github.muserooms.service.NoticeControls

/**
 * 端末が自分のチャットから Muse に送る文。フォーク元は英語で「Echo Show」と名乗るので、
 * この端末の名前と、アプリの表示言語に合わせた文にする。Echo Show では null を返し、元の文を使う。
 */
internal object MuseMessages {
    /** 更新のお知らせ。[before] は前のバージョン（分からなければ null）。 */
    fun update(ctx: Context, before: String?, now: String): String? {
        val me = DeviceProfile.current
        if (me.isEchoShow) return null
        val parts = mutableListOf(
            if (before == null) ctx.getString(R.string.hd8_told_update, me.name, now)
            else ctx.getString(R.string.hd8_told_update_from, me.name, now, before),
            ctx.getString(R.string.hd8_told_changes, "https://github.com/${BuildConfig.UPDATE_REPOSITORY}/blob/hd8/hd8/CHANGELOG.md"),
        )
        historySince(before, now)?.let { parts += ctx.getString(R.string.hd8_told_history, it) }
        parts += ctx.getString(R.string.hd8_told_guides)
        parts += ctx.getString(R.string.hd8_told_automatic, me.name)
        return parts.joinToString("\n")
    }

    /** muserooms.history にあるのはフォーク元の変更だけなので、フォーク元のバージョンが変わったときだけ案内する。 */
    internal fun historySince(before: String?, now: String): String? =
        before?.let(Hd8Version::base)?.takeIf { it != Hd8Version.base(now) }

    /** 決まった時刻に、ウィジェットを作るよう頼む文。 */
    fun notice(ctx: Context?, n: NoticeControls.Notice): String? {
        val me = DeviceProfile.current
        if (ctx == null || me.isEchoShow) return null
        return ctx.getString(R.string.hd8_told_notice, me.name, n.name, n.request, n.side, n.size, n.at, n.until)
    }

    /**
     * チャットの題名は、Muse が最初の文から付ける。英語の「Echo Show」で始まった前のチャットは使わず、
     * 一度だけ新しいチャットに替える。
     */
    fun startOwnChat(ctx: Context) {
        if (DeviceProfile.current.isEchoShow) return
        val prefs = ctx.getSharedPreferences("hd8_messages", Context.MODE_PRIVATE)
        if (prefs.getBoolean(OWN_CHAT, false)) return
        NoticeControls.resetChat()
        prefs.edit().putBoolean(OWN_CHAT, true).apply()
    }

    private const val OWN_CHAT = "own_chat"
}
