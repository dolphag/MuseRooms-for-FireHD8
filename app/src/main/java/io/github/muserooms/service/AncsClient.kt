package io.github.muserooms.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID

/**
 * Apple Notification Center Service: what an iPhone tells a paired accessory about its notifications.
 * MuseRooms shows ringing calls and, if the owner allows, other notifications. Pure parsing;
 * [AncsClient] does the Bluetooth.
 */
internal object Ancs {
    const val EVENT_ADDED = 0
    const val EVENT_REMOVED = 2
    const val FLAG_SILENT = 0x01
    const val FLAG_PRE_EXISTING = 0x04
    const val CATEGORY_INCOMING_CALL = 1
    const val CATEGORY_MISSED_CALL = 2
    /** Not in Apple's list, but recent iOS sends some calls (a withheld number, for one) this way. */
    const val CATEGORY_CALL_OTHER = 12
    const val PHONE_APP = "com.apple.mobilephone"
    private const val CMD_NOTIFICATION = 0
    private const val CMD_APP = 1
    private const val ATTR_APP = 0
    private const val ATTR_TITLE = 1
    private const val ATTR_SUBTITLE = 2
    private const val ATTR_MESSAGE = 3
    private const val ATTR_DATE = 5
    private const val APP_NAME = 0
    const val TITLE_MAX = 64
    const val SUBTITLE_MAX = 64
    /** As much of the message as the phone will send, for Muse to read later. */
    const val MESSAGE_MAX = 500

    data class Event(val id: Int, val flags: Int, val category: Int, val uid: Int)

    fun event(v: ByteArray): Event? {
        if (v.size < 8) return null
        return Event(v[0].toInt() and 0xff, v[1].toInt() and 0xff, v[2].toInt() and 0xff, uid(v, 4))
    }

    private fun uid(v: ByteArray, at: Int) = (v[at].toInt() and 0xff) or ((v[at + 1].toInt() and 0xff) shl 8) or
        ((v[at + 2].toInt() and 0xff) shl 16) or ((v[at + 3].toInt() and 0xff) shl 24)

    /** Whether an added notification may be a call, worth asking about. */
    fun mayBeCall(category: Int) = category == CATEGORY_INCOMING_CALL || category == CATEGORY_CALL_OTHER

    /** Whether a notification of [category] from [app] is a ringing call. */
    fun isCall(category: Int, app: String) =
        category == CATEGORY_INCOMING_CALL || (category == CATEGORY_CALL_OTHER && app == PHONE_APP)

    /** A new notification to show: not a call, not one the phone had already, not a silent one. */
    fun isNews(e: Event) = !mayBeCall(e.category) && e.category != CATEGORY_MISSED_CALL &&
        e.flags and (FLAG_PRE_EXISTING or FLAG_SILENT) == 0

    /**
     * GetNotificationAttributes for [uid]: everything the phone tells about it. The app, the title (the
     * caller, the sender), the subtitle, the message and the phone's own time for it.
     */
    fun askAttributes(uid: Int): ByteArray = byteArrayOf(
        CMD_NOTIFICATION.toByte(), uid.toByte(), (uid shr 8).toByte(), (uid shr 16).toByte(), (uid shr 24).toByte(),
        ATTR_APP.toByte(),
        ATTR_TITLE.toByte(), TITLE_MAX.toByte(), 0,
        ATTR_SUBTITLE.toByte(), SUBTITLE_MAX.toByte(), 0,
        ATTR_MESSAGE.toByte(), (MESSAGE_MAX and 0xff).toByte(), (MESSAGE_MAX shr 8).toByte(),
        ATTR_DATE.toByte(),
    )

    /** The first line of a message, without the spaces around it. */
    fun firstLine(message: String): String = message.trim().lineSequence().firstOrNull()?.trim().orEmpty()

    /** GetAppAttributes for [app]: its display name. */
    fun askAppName(app: String): ByteArray =
        byteArrayOf(CMD_APP.toByte()) + app.toByteArray(Charsets.UTF_8) + byteArrayOf(0, APP_NAME.toByte())

    sealed interface Reply
    data class Attributes(
        val uid: Int, val app: String, val title: String, val message: String,
        val subtitle: String = "",
        /** The phone's time for it, as it sends it: yyyyMMdd'T'HHmmSS in the phone's own zone. */
        val date: String = "",
    ) : Reply
    data class AppName(val app: String, val name: String) : Reply

    /**
     * Gathers an answer on the data source, which arrives split over several notifications when it
     * is longer than the link's packets. Returns it once every attribute asked for is in.
     */
    class Answer {
        private var buf = ByteArray(0)

        fun reset() { buf = ByteArray(0) }

        fun add(part: ByteArray): Reply? {
            buf += part
            val reply = when (buf.firstOrNull()?.toInt()) {
                null -> return null
                CMD_NOTIFICATION -> notification()
                CMD_APP -> app()
                else -> { reset(); return null }
            }
            if (reply != null) reset()
            return reply
        }

        private fun notification(): Attributes? {
            if (buf.size < 5) return null
            val values = attributes(5, 5) ?: return null
            return Attributes(uid(buf, 1), values[ATTR_APP].orEmpty(), values[ATTR_TITLE].orEmpty(), values[ATTR_MESSAGE].orEmpty(),
                values[ATTR_SUBTITLE].orEmpty(), values[ATTR_DATE].orEmpty())
        }

        private fun app(): AppName? {
            val nul = (1 until buf.size).firstOrNull { buf[it].toInt() == 0 } ?: return null
            val values = attributes(nul + 1, 1) ?: return null
            return AppName(String(buf, 1, nul - 1, Charsets.UTF_8), values[APP_NAME].orEmpty())
        }

        /** [count] attributes from [from] on: id, two-byte length, value. Null until all are in. */
        private fun attributes(from: Int, count: Int): Map<Int, String>? {
            val values = HashMap<Int, String>()
            var i = from
            while (values.size < count) {
                if (i + 3 > buf.size) return null
                val id = buf[i].toInt() and 0xff
                val len = (buf[i + 1].toInt() and 0xff) or ((buf[i + 2].toInt() and 0xff) shl 8)
                if (i + 3 + len > buf.size) return null
                values[id] = String(buf, i + 3, len, Charsets.UTF_8)
                i += 3 + len
            }
            return values
        }
    }
}

/** A notification on the set iPhone, held in memory only. */
internal data class PhoneNotice(
    val uid: Int, val app: String, val appName: String, val title: String,
    /** The first line, for the screen. */
    val message: String,
    /** The whole message as the phone gave it (up to [Ancs.MESSAGE_MAX] bytes), for Muse. */
    val body: String = "",
    val subtitle: String = "",
    /** The phone's time for it, as it sends it (yyyyMMdd'T'HHmmSS). */
    val date: String = "",
    /** Apple's category: 4 social, 5 schedule, 6 email, 7 news … ; 1 an incoming call. */
    val category: Int = 0,
)

/**
 * Keeps a BLE link to the set phone while it is connected, and reports what an iPhone says: a ringing
 * call ([onCall] with the caller, or null when it stops), and, while [wantsNews], each new notification
 * ([onNews]) and its removal ([onGone]). A phone without ANCS (an Android phone) is left alone until it
 * connects again. Names and messages never go to the log.
 */
@SuppressLint("MissingPermission")
internal class AncsClient(
    private val context: Context,
    private val onCall: (caller: String?, detail: String) -> Unit,
    private val onNews: (PhoneNotice) -> Unit = {},
    private val onGone: (Int) -> Unit = {},
    /** Everything the phone said about a ringing call, to keep. */
    private val onCallSeen: (PhoneNotice) -> Unit = {},
    private val wantsNews: () -> Boolean = { false },
) {
    private val main = Handler(Looper.getMainLooper())
    private var address: String? = null
    private var gatt: BluetoothGatt? = null
    private var unsupported = false
    private var retryMs = FIRST_RETRY_MS
    private val cccds = ArrayDeque<BluetoothGattDescriptor>()
    /** Commands for the control point, one written at a time. */
    private val asks = ArrayDeque<ByteArray>()
    private var asking = false
    private val answer = Ancs.Answer()
    /** Notifications asked about, by uid, with their category; a removal before the answer drops it. */
    private val pending = HashMap<Int, Int>()
    /** The category of each notice waiting for its app's name. */
    private val categories = HashMap<Int, Int>()
    /** App names the phone gave, by bundle id. */
    private val appNames = HashMap<String, String>()
    /** Notifications waiting for their app's name, by bundle id. */
    private val waiting = HashMap<String, MutableList<Ancs.Attributes>>()
    private var ringing: Int? = null

    /** The last few things that happened, for dumpsys: the log drops lines when the app logs a lot. */
    private val events = ArrayDeque<String>()
    @Volatile var status = "idle"
        private set

    private fun note(what: String) {
        Log.i(TAG, what)
        val line = java.time.LocalTime.now().withNano(0).toString() + " " + what
        synchronized(events) { events.addLast(line); while (events.size > 12) events.removeFirst() }
    }

    /** Lines for the service's dumpsys. */
    fun dump(): List<String> = listOf("ancs $status") + synchronized(events) { events.map { "  ancs $it" } }

    /** The set phone and whether it is connected now; from any thread. */
    fun follow(phone: String?, connected: Boolean) { main.post { apply(phone, connected) } }

    private fun apply(phone: String?, connected: Boolean) {
        val target = phone?.uppercase()?.takeIf { connected }
        if (target == address && gatt != null) return
        if (target != address) unsupported = false
        close()
        address = target
        retryMs = FIRST_RETRY_MS
        if (target == null) status = "idle"
        else if (!unsupported) open()
        // Still no notice service on this phone: keep asking now and then.
        else main.postDelayed(retryUnsupported, UNSUPPORTED_RETRY_MS)
    }

    fun stop() = follow(null, false)

    private fun open() {
        val addr = address ?: return
        val device = try { BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(addr) } catch (_: Exception) { null } ?: return
        note("connecting"); status = "connecting"
        // A direct call first, which is quick. It can hang with no answer at all on this Bluetooth
        // stack when the iPhone is not listening on LE; then wait for the phone to show itself instead.
        gatt = device.connectGatt(context.applicationContext, waitForPhone, callback, BluetoothDevice.TRANSPORT_LE)
        main.removeCallbacks(stuck)
        main.postDelayed(stuck, if (waitForPhone) CONNECT_WAIT_MS else DIRECT_WAIT_MS)
    }

    private fun close() {
        main.removeCallbacks(setupStuck)
        discovering = false
        subscribeTries = 0
        main.removeCallbacks(reopen)
        main.removeCallbacks(stuck)
        main.removeCallbacks(retryUnsupported)
        refreshed = false
        gatt?.let { it.disconnect(); it.close() }
        gatt = null
        cccds.clear(); asks.clear(); asking = false; answer.reset(); pending.clear(); waiting.clear(); categories.clear()
        endRinging()
    }

    private val reopen = Runnable { if (address != null && gatt == null && !unsupported) open() }
    /** Still not connected after a long while: start over. */
    private val stuck = Runnable {
        if (gatt != null && status == "connecting") {
            note(if (waitForPhone) "no answer; trying again" else "no answer; waiting for the phone")
            close()
            waitForPhone = true
            open()
        }
    }
    private var discovering = false

    private fun discover(g: BluetoothGatt, why: String) {
        discovering = true
        note("reading services ($why)")
        if (!g.discoverServices()) { note("could not read services"); dropped() }
    }

    /** Connected, but the notices never started: start over. */
    private val setupStuck = Runnable {
        if (gatt != null && status != "reading") { note("setup stalled at $status; starting over"); dropped() }
    }

    /** Connect by waiting for the phone to appear, after a direct call went unanswered. */
    private var waitForPhone = false
    /** Whether this link already read its services afresh. */
    private var refreshed = false
    private val retryUnsupported = Runnable {
        if (address != null && gatt == null && unsupported) { unsupported = false; refreshed = false; open() }
    }

    /** BluetoothGatt.refresh, hidden in the SDK: drops the cached services so the next read is live. */
    private fun refresh(g: BluetoothGatt): Boolean =
        runCatching { g.javaClass.getMethod("refresh").invoke(g) as Boolean }.getOrDefault(false)

    private fun dropped() {
        close()
        status = "waiting to retry"
        if (address == null || unsupported) return
        main.postDelayed(reopen, retryMs)
        retryMs = (retryMs * 2).coerceAtMost(MAX_RETRY_MS)
    }

    private fun endRinging() {
        if (ringing != null) { ringing = null; onCall(null, "") }
    }

    private fun subscribeNext(g: BluetoothGatt) {
        val d = cccds.removeFirstOrNull() ?: run { note("reading notices"); status = "reading"; retryMs = FIRST_RETRY_MS; PhoneNotices.markShared(); return }
        subscribe(g, d)
    }

    private var subscribeTries = 0

    private fun subscribe(g: BluetoothGatt, d: BluetoothGattDescriptor) {
        g.setCharacteristicNotification(d.characteristic, true)
        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (!g.writeDescriptor(d)) dropped()
    }

    private fun askNext(g: BluetoothGatt) {
        if (asking) return
        val ask = asks.removeFirstOrNull() ?: return
        val cp = g.getService(SERVICE)?.getCharacteristic(CONTROL_POINT) ?: return
        cp.value = ask
        asking = g.writeCharacteristic(cp)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (g != gatt) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    main.removeCallbacks(stuck)
                    note("connected"); this@AncsClient.status = "connected"; waitForPhone = false
                    // Bigger packets first; the answer does not always come, so read the services anyway soon.
                    if (!g.requestMtu(MTU)) discover(g, "no mtu")
                    else main.postDelayed({ if (g == gatt && !discovering) discover(g, "mtu unanswered") }, MTU_WAIT_MS)
                    main.postDelayed(setupStuck, SETUP_WAIT_MS)
                } else {
                    note("link closed ($status)")
                    dropped()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            main.post {
                if (g == gatt && !discovering) discover(g, "mtu $mtu")
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (g != gatt) return@post
                val service = g.getService(SERVICE)
                if (service == null) {
                    // The services may be an old copy: read them afresh once before deciding.
                    if (!refreshed && refresh(g)) {
                        refreshed = true
                        note("no notice service; reading services again")
                        main.postDelayed({ if (g == gatt) g.discoverServices() }, 600L)
                        return@post
                    }
                    // Not an iPhone, or it shares no notifications yet: try again now and then.
                    note("the phone offers no notices")
                    unsupported = true
                    this@AncsClient.status = "no notice service"
                    close()
                    main.postDelayed(retryUnsupported, UNSUPPORTED_RETRY_MS)
                    return@post
                }
                listOf(DATA_SOURCE, NOTIFICATION_SOURCE).forEach { uuid ->
                    service.getCharacteristic(uuid)?.getDescriptor(CCCD)?.let { cccds.addLast(it) }
                }
                note("subscribing"); this@AncsClient.status = "subscribing"
                subscribeNext(g)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post {
                if (g != gatt) return@post
                if (status == GATT_INVALID_HANDLE && !refreshed && refresh(g)) {
                    // The stack kept an old table of the phone's services: drop it and read them again.
                    refreshed = true
                    cccds.clear()
                    subscribeTries = 0
                    note("old service table; reading services again")
                    main.postDelayed({ if (g == gatt) discover(g, "fresh table") }, 600L)
                } else if (status != BluetoothGatt.GATT_SUCCESS) {
                    // Right after connecting, iOS can refuse while the link is still being encrypted:
                    // try the same subscription again a little later before giving up.
                    if (subscribeTries < SUBSCRIBE_TRIES) {
                        subscribeTries++
                        note("subscription refused ($status); trying again")
                        main.postDelayed({ if (g == gatt) subscribe(g, d) }, SUBSCRIBE_WAIT_MS)
                    } else {
                        // iOS keeps refusing until "Share System Notifications" is on for this device.
                        note("the phone does not share notifications ($status)")
                        dropped()
                    }
                } else { subscribeTries = 0; subscribeNext(g) }
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            main.post {
                if (g != gatt) return@post
                asking = false
                askNext(g)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value?.copyOf() ?: return
            main.post {
                    if (g != gatt) return@post
                    when (c.uuid) {
                        NOTIFICATION_SOURCE -> onNotice(g, v)
                        DATA_SOURCE -> when (val r = answer.add(v)) {
                            is Ancs.Attributes -> onAttributes(g, r)
                            is Ancs.AppName -> onAppName(r)
                            null -> {}
                        }
                    }
            }
        }
    }

    private fun onNotice(g: BluetoothGatt, v: ByteArray) {
        val e = Ancs.event(v) ?: return
        when (e.id) {
            Ancs.EVENT_ADDED -> if (Ancs.mayBeCall(e.category) || (Ancs.isNews(e) && wantsNews())) {
                pending[e.uid] = e.category
                asks.addLast(Ancs.askAttributes(e.uid))
                askNext(g)
            }
            Ancs.EVENT_REMOVED -> {
                pending.remove(e.uid)
                waiting.values.forEach { list -> list.removeAll { it.uid == e.uid } }
                if (ringing == e.uid) endRinging()
                onGone(e.uid)
            }
        }
    }

    private fun onAttributes(g: BluetoothGatt, a: Ancs.Attributes) {
        val category = pending.remove(a.uid) ?: return
        if (Ancs.isCall(category, a.app)) {
            note("incoming call (category $category)")
            ringing = a.uid
            onCall(a.title.trim(), a.subtitle.trim())
            onCallSeen(PhoneNotice(a.uid, a.app, "", a.title.trim(), Ancs.firstLine(a.message), a.message.trim(),
                a.subtitle.trim(), a.date, category))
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
            asks.addLast(Ancs.askAppName(a.app)); askNext(g)
            // No name in time: show it without one rather than not at all.
            main.postDelayed({ if (g == gatt) waiting.remove(a.app)?.forEach { news(it, "") } }, NAME_WAIT_MS)
        }
    }

    private fun onAppName(r: Ancs.AppName) {
        appNames[r.app] = r.name
        waiting.remove(r.app)?.forEach { news(it, r.name) }
    }

    private fun news(a: Ancs.Attributes, appName: String) {
        onNews(PhoneNotice(a.uid, a.app, appName.trim(), a.title.trim(), Ancs.firstLine(a.message), a.message.trim(),
            a.subtitle.trim(), a.date, categories.remove(a.uid) ?: 0))
    }

    companion object {
        private const val TAG = "MuseRoomsAncs"
        private val SERVICE = UUID.fromString("7905F431-B5CE-4E99-A40F-4B1E122D00D0")
        private val NOTIFICATION_SOURCE = UUID.fromString("9FBF120D-6301-42D9-8C58-25E699A21DBD")
        private val CONTROL_POINT = UUID.fromString("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9")
        private val DATA_SOURCE = UUID.fromString("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val MTU = 185
        private const val NAME_WAIT_MS = 3_000L
        /** A phone that showed no notice service is asked again this often. */
        private const val UNSUPPORTED_RETRY_MS = 600_000L
        private const val CONNECT_WAIT_MS = 300_000L
        private const val DIRECT_WAIT_MS = 30_000L
        private const val MTU_WAIT_MS = 3_000L
        private const val SUBSCRIBE_TRIES = 3
        /** ATT "invalid handle": the characteristic is not where the cached table says. */
        private const val GATT_INVALID_HANDLE = 1
        private const val SUBSCRIBE_WAIT_MS = 2_000L
        private const val SETUP_WAIT_MS = 30_000L
        private const val FIRST_RETRY_MS = 10_000L
        private const val MAX_RETRY_MS = 300_000L
    }
}
