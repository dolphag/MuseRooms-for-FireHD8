package io.github.muserooms.hd8

/**
 * 「再生して」と頼んだ直後に、端末の音楽アプリが外から止められたかどうか。
 *
 * 同じ言葉を Muse も聞いていて、Spotify との連携から遅れて操作することがある。すると、端末が始めた
 * 再生が 1 秒ほどで止まってしまう。頼まれたのは再生なので、1 回だけ再生し直す。
 * Android に触れないので、テストで確かめられる。
 */
internal class PlayGuard {
    private var until = 0L
    private var orders = 0
    private var played = false

    /** 再生を頼まれた。[orders] は、MuseRooms から音楽を操作した回数。 */
    @Synchronized fun asked(orders: Int, now: Long) {
        this.orders = orders; until = now + WINDOW_MS; played = false
    }

    /** 再生状態が変わるたびに呼ぶ。再生し直すときだけ true。そのあとに止められたら、もう再生しない。 */
    @Synchronized fun see(playing: Boolean, paused: Boolean, orders: Int, now: Long): Boolean {
        // 時間が過ぎたか、頼んだ人がそのあとに一時停止などをした。
        if (now >= until || orders != this.orders) { until = 0L; return false }
        if (playing) played = true
        if (!played || !paused) return false
        until = 0L
        return true
    }

    companion object {
        const val WINDOW_MS = 8_000L
    }
}
