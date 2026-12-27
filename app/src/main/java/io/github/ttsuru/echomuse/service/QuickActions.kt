package io.github.ttsuru.echomuse.service

import android.content.Context
import io.github.ttsuru.muse.protocol.Command
import io.github.ttsuru.muse.protocol.CommandFailure
import io.github.ttsuru.muse.protocol.JsonType
import io.github.ttsuru.muse.protocol.Parameter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Quick actions: "Hey Muse" and then only a set phrase runs something on the device and
 * closes the call, so no conversation card opens. Three kinds, tried in this order:
 * phrases the owner registered through Muse (quick.add), the music controls ([QuickMusic]),
 * and showing or closing a widget by what it is about ("天気予報を表示して", "ウィジェット閉じて").
 */
object QuickActions {
    /** One step of a registered action: a device command and its parameters. */
    data class Step(val command: String, val params: JSONObject)
    data class Action(val phrase: String, val steps: List<Step>)

    /** What a phrase asks for, ready to run. */
    sealed class Match {
        data class Steps(val label: String, val steps: List<Step>) : Match()
    }

    /** Commands a registered action may use: quick, local, and safe to repeat. */
    val allowed = setOf(
        "media.play", "media.pause", "media.next", "media.previous", "media.restart",
        "audio.set_volume", "display.set_brightness", "widget.show", "widget.hide",
    )
    private const val MAX_ACTIONS = 30
    private const val MAX_STEPS = 5
    private const val MAX_PHRASE = 24
    /** How long a widget asked for this way stays, unless the action says otherwise. */
    const val WIDGET_SECONDS = 60

    private val _actions = MutableStateFlow<List<Action>>(emptyList())
    val actions: StateFlow<List<Action>> = _actions
    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled
    private var file: File? = null
    private var prefs: android.content.SharedPreferences? = null

    fun load(ctx: Context) {
        prefs = ctx.getSharedPreferences("quick_actions", Context.MODE_PRIVATE).also {
            _enabled.value = it.getBoolean("enabled", true)
        }
        val f = File(ctx.filesDir, "quick-actions.json").also { file = it }
        _actions.value = runCatching { parse(JSONArray(f.readText())) }.getOrDefault(emptyList())
    }

    /** The owner's registered phrases go with the owner (a new pairing starts empty). */
    fun forget() {
        file?.delete()
        _actions.value = emptyList()
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        prefs?.edit()?.putBoolean("enabled", on)?.apply()
    }

    fun remove(phrase: String): Boolean {
        val key = key(phrase)
        val before = _actions.value
        val after = before.filterNot { key(it.phrase) == key }
        if (after.size == before.size) return false
        save(after)
        return true
    }

    private fun save(list: List<Action>) {
        _actions.value = list
        val json = JSONArray()
        list.forEach { a ->
            json.put(JSONObject().put("phrase", a.phrase).put("steps", JSONArray().apply {
                a.steps.forEach { put(JSONObject().put("command", it.command).put("params", it.params)) }
            }))
        }
        file?.let { f -> runCatching { f.writeText(json.toString()) } }
    }

    internal fun parse(json: JSONArray): List<Action> = (0 until json.length()).mapNotNull { i ->
        val o = json.optJSONObject(i) ?: return@mapNotNull null
        val phrase = o.optString("phrase").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val steps = o.optJSONArray("steps")?.let { arr ->
            (0 until arr.length()).mapNotNull { j ->
                val s = arr.optJSONObject(j) ?: return@mapNotNull null
                val command = s.optString("command").trim()
                if (command !in allowed) return@mapNotNull null
                Step(command, s.optJSONObject("params") ?: JSONObject())
            }
        }.orEmpty()
        if (steps.isEmpty()) null else Action(phrase, steps)
    }

    // ---- Matching ----

    private val tails = listOf("お願いします", "お願い", "ください", "ちょうだい", "して", "です", "ね", "よ")
    private val showVerbs = listOf("を表示して", "表示して", "を表示", "表示", "を見せて", "見せて", "みせて", "を出して", "出して", "だして", "を開いて", "開いて", "ひらいて", "show")
    private val hideVerbs = listOf("を閉じて", "閉じて", "とじて", "を消して", "消して", "けして", "を隠して", "隠して", "しまって", "を非表示", "非表示", "閉じる", "hide", "close")
    private val genericWidget = setOf("ウィジェット", "widget", "")
    // Verbs and words go through EndWords.normalise too; none of them holds a ー.

    /** Japanese words for what a widget is about, and parts of a widget name they stand for. */
    private val topics = mapOf(
        "天気" to listOf("weather", "tenki"), "天気予報" to listOf("weather", "tenki"), "週間天気" to listOf("weather"),
        "予報" to listOf("weather", "forecast"), "気温" to listOf("weather", "temp"), "雨" to listOf("rain", "weather"),
        "ニュース" to listOf("news"), "予定" to listOf("calendar", "schedule", "agenda"),
        "カレンダー" to listOf("calendar"), "スケジュール" to listOf("schedule", "calendar"),
        "時計" to listOf("clock"), "株" to listOf("stock"), "株価" to listOf("stock"), "為替" to listOf("fx", "currency", "rate"),
        "電車" to listOf("train", "transit"), "運行" to listOf("train", "transit"), "ゴミ" to listOf("garbage", "trash"),
        "ごみ" to listOf("garbage", "trash"), "献立" to listOf("menu", "recipe"), "レシピ" to listOf("recipe"),
        "メモ" to listOf("memo", "note"), "やること" to listOf("todo", "task"), "タスク" to listOf("task", "todo"),
    )

    /** [topics] as the spoken words arrive: normalised like them (ニュース reads ニュス). */
    private val normalTopics by lazy { topics.mapKeys { EndWords.normalise(it.key) } }

    /** The phrase as compared: letters and digits only, no polite tail. */
    internal fun key(text: String): String {
        var t = EndWords.normalise(text).removePrefix("muse").removePrefix("ミューズ")
        for (tail in tails) if (t.length > tail.length && t.endsWith(tail)) { t = t.removeSuffix(tail); break }
        return t
    }

    /**
     * What [said] asks for, when it is only a quick action. [musicActive]: the phone's music
     * can be controlled. [widgets]: the saved widget names, newest last.
     */
    fun match(said: String, musicActive: Boolean, widgets: List<String>): Match? {
        if (!_enabled.value) return null
        val k = key(said)
        if (k.isEmpty()) return null
        _actions.value.firstOrNull { key(it.phrase) == k }?.let { return Match.Steps(it.phrase, it.steps) }
        if (musicActive) QuickMusic.match(said)?.let { return Match.Steps(it, listOf(Step(it, JSONObject()))) }
        return widgetMatch(EndWords.normalise(said), widgets)
    }

    internal fun widgetMatch(t0: String, widgets: List<String>): Match? {
        var t = t0
        for (tail in listOf("お願いします", "お願い", "ください", "ちょうだい")) if (t.endsWith(tail)) { t = t.removeSuffix(tail); break }
        hideVerbs.firstOrNull { t.endsWith(it) }?.let { verb ->
            val target = t.removeSuffix(verb).removeSuffix("の")
            if (target in genericWidget || widgetFor(target, widgets) != null) return Match.Steps("widget.hide", listOf(Step("widget.hide", JSONObject())))
            return null
        }
        val verb = showVerbs.firstOrNull { t.endsWith(it) && t.length > it.length } ?: return null
        val target = t.removeSuffix(verb).removeSuffix("の")
        val name = if (target in genericWidget) widgets.lastOrNull() else widgetFor(target, widgets)
        name ?: return null
        return Match.Steps("widget.show", listOf(Step("widget.show", JSONObject().put("name", name))))
    }

    /** The saved widget [target] names: its own name, or a topic word its name holds. */
    internal fun widgetFor(target: String, widgets: List<String>): String? {
        if (target.isEmpty()) return null
        val plain = target.lowercase()
        widgets.firstOrNull { it == plain || it.replace("-", "").replace("_", "") == plain }?.let { return it }
        val keys = normalTopics[target] ?: normalTopics.entries.firstOrNull { target.contains(it.key) }?.value ?: return null
        return widgets.lastOrNull { w -> keys.any { w.contains(it) } }
    }

    // ---- Muse's commands ----

    fun commands(guard: () -> Unit): List<Command> = listOf(
        Command(
            name = "quick.add",
            description = "Register a quick action: when the owner says \"Hey Muse\" and then only this phrase, the device runs the steps and closes the call at once, without the conversation. " +
                "Steps run in order; commands allowed: ${allowed.joinToString()}. The same phrase replaces the old one. " +
                "Music controls (次の曲, 止めて) and showing a widget by its topic (天気予報を表示して) work without registering.",
            required = mapOf(
                "phrase" to Parameter(JsonType.STRING, "What the owner says after Hey Muse, e.g. おやすみ (up to $MAX_PHRASE characters)."),
                "steps" to Parameter(JsonType.ARRAY, "Up to $MAX_STEPS objects {\"command\": name, \"params\": {...}}, e.g. [{\"command\":\"media.pause\"},{\"command\":\"display.set_brightness\",\"params\":{\"percent\":10}}]. widget.show takes name and seconds (default $WIDGET_SECONDS)."),
            ),
        ) { params ->
            guard()
            val phrase = params.optString("phrase").trim()
            if (key(phrase).isEmpty() || phrase.length > MAX_PHRASE) throw CommandFailure("invalid_params", "phrase must be 1 to $MAX_PHRASE characters")
            val raw = params.optJSONArray("steps") ?: throw CommandFailure("invalid_params", "steps must be an array")
            if (raw.length() !in 1..MAX_STEPS) throw CommandFailure("invalid_params", "give 1 to $MAX_STEPS steps")
            val steps = (0 until raw.length()).map { i ->
                val s = raw.optJSONObject(i) ?: throw CommandFailure("invalid_params", "each step is an object")
                val command = s.optString("command").trim()
                if (command !in allowed) throw CommandFailure("invalid_params", "$command is not allowed; use one of ${allowed.joinToString()}")
                val p = s.optJSONObject("params") ?: JSONObject()
                if (command == "widget.show" && WidgetControls.widgets.value.none { it.name == p.optString("name") }) {
                    throw CommandFailure("not_found", "No widget named ${p.optString("name")}")
                }
                if ((command == "audio.set_volume" || command == "display.set_brightness") && p.optInt("percent", -1) !in 0..100) {
                    throw CommandFailure("invalid_params", "$command needs percent from 0 to 100")
                }
                Step(command, p)
            }
            val k = key(phrase)
            val rest = _actions.value.filterNot { key(it.phrase) == k }
            if (rest.size >= MAX_ACTIONS) throw CommandFailure("invalid_params", "up to $MAX_ACTIONS quick actions; remove one first")
            save(rest + Action(phrase, steps))
            JSONObject().put("saved", phrase).put("steps", steps.size).put("enabled", _enabled.value)
        },
        Command(
            name = "quick.list",
            description = "List the registered quick actions and whether quick actions are on (the owner switches them in the settings).",
        ) {
            guard()
            JSONObject().put("enabled", _enabled.value).put("actions", JSONArray().apply {
                _actions.value.forEach { a ->
                    put(JSONObject().put("phrase", a.phrase).put("steps", JSONArray().apply {
                        a.steps.forEach { put(JSONObject().put("command", it.command).put("params", it.params)) }
                    }))
                }
            })
        },
        Command(
            name = "quick.remove",
            description = "Remove a registered quick action by its phrase.",
            required = mapOf("phrase" to Parameter(JsonType.STRING, "The phrase as registered.")),
        ) { params ->
            guard()
            val phrase = params.optString("phrase").trim()
            if (!remove(phrase)) throw CommandFailure("not_found", "No quick action for $phrase")
            JSONObject().put("removed", phrase)
        },
    )
}
