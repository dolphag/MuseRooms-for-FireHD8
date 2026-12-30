package io.github.muserooms.service

import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * Muse に伝える端末情報。Echo Show 5 では原版の文面をそのまま使い、それ以外の機種では
 * OS から取得した値を SDK の制約に合わせて整える。
 */
internal data class DeviceProfile(
    val displayName: String,
    val modelId: String,
    val modelName: String,
    /** 端末ガイドの見出し。 */
    val title: String,
    val os: String,
    val hardware: String,
    val isEchoShow: Boolean,
) {
    /** アプリ名を付けない、この端末の名前。 */
    val name: String get() = displayName.removeSuffix(SUFFIX)

    /** コマンドの説明や各ガイドは「Echo Show」と書いているので、この端末のことだと Muse に伝える。 */
    val guideNote: String get() = if (isEchoShow) "" else " (aka \"Echo Show\")"

    /**
     * フォーク元のガイドの文面を、この端末の情報に差し替える。元の文面が変わって見つからない語は、そのまま残る。
     * 上限の 4096 バイトを超えるとアプリが起動時に止まるので、そのときは元の文面を使う。
     */
    fun adaptGuide(guide: String): String {
        if (isEchoShow) return guide
        val adapted = guide
            .replaceFirst("# Amazon Echo Show 5 (1st Gen)", "# $title")
            .replaceFirst("on LineageOS 18.1 with", "on $os with")
            .replaceFirst("two mics, a speaker", hardware)
            .replaceFirst("- This device is your room", "- This device$guideNote is your room")
            .replaceFirst("Without a phone, the commands act on the active Android media player.",
                "Without a phone, they act on the tablet's music app.")
            .replaceFirst("cannot launch a player or pick music on the phone.", "cannot launch a player or pick music by name.")
        return if (adapted.toByteArray().size <= MAX_GUIDE_BYTES) adapted else guide
    }

    companion object {
        const val MAX_GUIDE_BYTES = 4096
        private const val MAX_NAME = 64
        private const val MAX_TITLE_BYTES = 28
        private const val SUFFIX = " (MuseRooms)"
        private val ECHO_SHOW_DEVICES = setOf("checkers", "cronos")

        val ECHO_SHOW_5 = DeviceProfile(
            displayName = "Echo Show 5",
            modelId = "echo-show-5-cronos",
            modelName = "Amazon Echo Show 5 1st Gen",
            title = "Amazon Echo Show 5 (1st Gen)",
            os = "LineageOS 18.1",
            hardware = "two mics, a speaker",
            isEchoShow = true,
        )

        /** この端末の情報。[load] で読み取るまでは Echo Show 5 とみなす（画面サイズの扱いと同じ）。 */
        @Volatile var current: DeviceProfile = ECHO_SHOW_5
            private set

        fun load(context: Context) {
            current = of(
                device = Build.DEVICE,
                // 「設定」のデバイス名。
                deviceName = runCatching {
                    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
                }.getOrNull(),
                brand = Build.BRAND,
                model = Build.MODEL,
                androidVersion = Build.VERSION.RELEASE,
            )
        }

        fun of(device: String?, deviceName: String?, brand: String?, model: String?, androidVersion: String?): DeviceProfile {
            if (device in ECHO_SHOW_DEVICES) return ECHO_SHOW_5
            val brandText = clean(brand)
            val modelText = clean(model)
            // 型番がメーカー名で始まる機種では、メーカー名を重ねない。
            val full = if (modelText.startsWith(brandText, ignoreCase = true)) modelText else "$brandText $modelText".trim()
            // SDK の制約: modelName は引用符と \ を除く ASCII、modelId は英小文字・数字・ハイフンのみ。
            val modelName = full.filter { it in ' '..'~' && it != '"' && it != '\\' }.trim().take(MAX_NAME).ifEmpty { "Android" }
            val modelId = modelName.lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "android" }
            val name = clean(deviceName).ifEmpty { modelName }
            return DeviceProfile(
                // 同じ端末の echo-muse などと Muse 側で見分けられるように、アプリ名を付ける。
                displayName = cut(name, MAX_NAME - SUFFIX.length) + SUFFIX,
                modelId = modelId,
                modelName = modelName,
                // 端末ガイドは 4096 バイトまでで余裕がないので、長い名前なら型番にする。
                title = if (name.toByteArray().size <= MAX_TITLE_BYTES) name else modelName.take(MAX_TITLE_BYTES),
                os = "Android ${cut(clean(androidVersion), 4)}".trim(),
                hardware = "mic, speaker",
                isEchoShow = false,
            )
        }

        /** 改行などの制御文字を空白にし、長さを抑える。 */
        private fun clean(value: String?): String =
            cut(value.orEmpty().replace(Regex("[\\p{Cntrl}\\s]+"), " ").trim(), MAX_NAME)

        /** サロゲートペアの途中では切らない。 */
        private fun cut(text: String, max: Int): String =
            if (text.length <= max) text
            else text.take(if (text[max - 1].isHighSurrogate()) max - 1 else max).trim()
    }
}
