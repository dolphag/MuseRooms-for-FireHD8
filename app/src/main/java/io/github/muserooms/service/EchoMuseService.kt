package io.github.muserooms.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import io.github.muserooms.screen.ScreenGeometry
import io.github.muserooms.screen.readScreenGeometry
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.github.muserooms.R
import io.github.muserooms.audio.EarconPlayer
import io.github.muserooms.ui.MainActivity
import io.github.muserooms.muse.audio.AndroidPcm24kTrack
import io.github.muserooms.muse.audio.AndroidSoundPlayer
import io.github.muserooms.muse.audio.SoundPlayer
import io.github.muserooms.muse.audio.soundPlayCommand
import io.github.muserooms.muse.ble.AndroidBlePairingServer
import io.github.muserooms.muse.protocol.sendChat
import io.github.muserooms.muse.protocol.AvatarAssets
import io.github.muserooms.muse.protocol.AvatarSync
import io.github.muserooms.muse.protocol.CallSilenceTimer
import io.github.muserooms.muse.protocol.Command
import io.github.muserooms.muse.protocol.CommandFailure
import io.github.muserooms.muse.protocol.DeviceDescription
import io.github.muserooms.muse.protocol.GadgetIdentity
import io.github.muserooms.muse.protocol.GadgetService
import io.github.muserooms.muse.protocol.GadgetStateStore
import io.github.muserooms.muse.protocol.AndroidKeystoreSealer
import io.github.muserooms.muse.protocol.JsonType
import io.github.muserooms.muse.protocol.LinkOutcome
import io.github.muserooms.muse.protocol.LinkSession
import io.github.muserooms.muse.protocol.MuseApi
import io.github.muserooms.muse.protocol.MuseVmEntry
import io.github.muserooms.muse.protocol.EndCallResult
import io.github.muserooms.muse.protocol.RealtimeCall
import io.github.muserooms.muse.protocol.Parameter
import io.github.muserooms.muse.protocol.VoiceCall
import io.github.muserooms.muse.protocol.SavedPairing
import io.github.muserooms.muse.protocol.ServerHosts
import io.github.muserooms.muse.protocol.ServiceEvent
import io.github.muserooms.muse.protocol.ServicePolicy
import io.github.muserooms.muse.protocol.WaitReason
import io.github.muserooms.muse.protocol.sendEndCall
import io.github.muserooms.muse.rtc.VideoCall
import io.github.muserooms.muse.video.AndroidH264SurfaceDecoder
import io.github.muserooms.muse.wakeword.PreRollFrameBuffer
import io.github.muserooms.muse.wakeword.WakeSensitivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@SuppressLint("StaticFieldLeak")
object EchoMuseRuntime {
    private const val TAG = "EchoMuse"
    private val runtimeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled background coroutine exception", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + runtimeExceptionHandler)
    private val _state = MutableStateFlow(EchoMuseUiState())
    /** Pinged by the mic loop after each frame; a call's input waits on it. */
    private val frameReady = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
    val state: StateFlow<EchoMuseUiState> = _state.asStateFlow()
    internal val commandPermissions = CommandPermissions()

    private var appContext: Context? = null

    private fun s(resId: Int, fallback: String): String = AppStrings.get(appContext, resId, fallback)

    private fun sf(resId: Int, fallback: String, vararg args: Any): String =
        AppStrings.format(appContext, resId, fallback, *args)

    private fun mainChatNames(): Set<String> =
        setOfNotNull(appContext?.getString(R.string.chat_main), appContext?.getString(R.string.chat_main_full))

    private var store: GadgetStateStore? = null
    private var storeDir: File? = null
    private val soundPlayerLock = Any()
    private val soundInterruptions = AtomicLong()
    private var soundPlayer: SoundPlayer? = null
    internal var soundPlayerFactory: () -> SoundPlayer = ::AndroidSoundPlayer
    private var bleServer: AndroidBlePairingServer? = null
    private var pairingCountdownJob: Job? = null
    private val nextControlSessionSeq = AtomicLong(0L)
    private data class OwnedControlSession(
        val ownerKey: String,
        val session: LinkSession,
        val seq: Long,
    )

    private fun GadgetStateStore.matchesPairing(pairingId: String): Boolean =
        loadPairing()?.pairingId == pairingId

    private fun obtainSoundPlayer(): SoundPlayer = synchronized(soundPlayerLock) {
        val current = soundPlayer
        if (current != null && current.state != SoundPlayer.State.CLOSED) {
            current
        } else {
            soundPlayerFactory().also { soundPlayer = it }
        }
    }

    internal val runtimeSoundPlayer: SoundPlayer = object : SoundPlayer {
        override val interruptions get() = soundInterruptions.get()
        override val state: SoundPlayer.State
            get() {
                if (isCallActive) return SoundPlayer.State.BUSY
                if (isMediaMuted()) return SoundPlayer.State.MUTED
                return synchronized(soundPlayerLock) {
                    soundPlayer?.state?.takeIf { it != SoundPlayer.State.CLOSED } ?: SoundPlayer.State.IDLE
                }
            }

        override suspend fun play(mp3: ByteArray, limitMs: Int, beforeStart: () -> Unit): Int =
            obtainSoundPlayer().play(mp3, limitMs) {
                if (isCallActive) throw CommandFailure("interrupted", "Call started")
                if (isMediaMuted()) throw CommandFailure("muted", "Sound is muted")
                beforeStart()
            }
    }

    private fun isMediaMuted(): Boolean {
        val audio = appContext?.getSystemService(AudioManager::class.java) ?: return false
        return audio.isStreamMute(AudioManager.STREAM_MUSIC) || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    }

    internal fun closeSoundPlayer() {
        val current = synchronized(soundPlayerLock) {
            soundInterruptions.incrementAndGet()
            soundPlayer.also { soundPlayer = null }
        }
        try {
            (current as? Closeable)?.close()
        } catch (_: Exception) {
        }
    }

    /**
     * The SDK's connection service (refresh, VM lookup, control link, reconnects), with this app's
     * policy: let a sleeping VM rest, honour vm_state SUSPENDED, and wait while offline.
     */
    @Volatile private var gadgetService: GadgetService? = null
    private var gadgetServiceJob: Job? = null
    private val activeControlLink = AtomicReference<OwnedControlSession?>(null)
    @Volatile
    private var avatarSyncOwnerKey: String = ""

    private val callLock = Any()
    private var nextCallGen: Long = 0L
    @Volatile
    private var activeCallGen: Long = 0L

    /**
     * The call whose first words were a short request the device could not read (0: none), and
     * until when: if Muse runs one quick-capable command for it, the device closes the call.
     */
    @Volatile private var quickCandidateGen = 0L
    @Volatile private var quickCandidateUntil = 0L
    /** The call whose first words hold the talk card back ([EchoMuseUiState.quickPending]). */
    @Volatile private var quickPendingGen = 0L
    /** What Muse may run for such a request; the call closes once it has. */
    private val museQuickCommands = setOf(
        "media.play", "media.pause", "media.next", "media.previous", "media.restart", "media.play_item",
        "media.show_queue", "audio.set_volume", "display.set_brightness", "widget.show", "widget.hide",
    )
    @Volatile
    private var activeCallOwnerKey: String = ""
    private var activeCallJob: Job? = null
    @Volatile
    private var closingCallJob: Job? = null
    @Volatile private var closingSinceMs = 0L

    /**
     * Whether the last call is still closing in a way that should hold the next one back. A call
     * normally closes in a second or two; one stuck in a network wait (a name lookup cannot be
     * interrupted) stops holding back after [CLOSING_HOLD_MS], so the wake word and taps work again.
     */
    internal fun closingHolds(job: Job?, sinceMs: Long, nowMs: Long): Boolean =
        job?.isCompleted == false && nowMs - sinceMs < CLOSING_HOLD_MS

    private fun closingHolds(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val holds = closingHolds(closingCallJob, closingSinceMs, now)
        if (!holds && closingCallJob?.isCompleted == false && closingSinceMs != 0L) {
            Log.w(TAG, "The last call is still closing after ${now - closingSinceMs} ms; not waiting for it")
            CallDiagnostics.note("call close abandoned")
            closingSinceMs = 0L
        }
        return holds
    }

    private val pendingEndCalls = PendingEndCalls(
        currentOwner = { store?.let { it.loadPairing()?.pairingId.orEmpty() } },
    )
    // Text as shown, so the warning is still recognized after a device locale change.
    @Volatile
    private var endWarningText: String = ""
    private val endCallFlushMutex = Mutex()

    private val links = LinkCoordinator(
        scope, { store }, { _state.value.linkConnected }, { isCallActive },
        ::isNetworkOnline, ::buildDeviceDescription,
    )
    private const val POST_HANGUP_GUARD_MS = 1_000L
    private const val CLOSING_HOLD_MS = 8_000L
    private const val WAKE_CHIME_MUTE_MS = 340L
    private const val READY_CHIME_MUTE_MS = 190L
    /** As the screen's wait before the conversation card opens after the wake word. */
    private const val ENGAGE_CHIME_DELAY_MS = 800L
    /** How long the card stays closed for a request Muse may run; then the conversation shows. */
    private const val QUICK_HOLD_MS = 3_500L
    /** How long after the words a command from Muse still counts as their quick action. */
    private const val QUICK_MUSE_WINDOW_MS = 10_000L
    private const val PENDING_END_CALL_TTL_MS = 10 * 60_000L
    // Each check is a request to the VM; the avatar also syncs after every call.
    private const val AVATAR_SYNC_INTERVAL_MS = 5 * 60_000L
    private const val CALL_AVATAR_SYNC_INTERVAL_MS = 30_000L

    @Volatile
    private var currentCall: RealtimeCall? = null
    private var avatarSyncJob: Job? = null
    private var avatarSyncLoopJob: Job? = null
    private val h264Decoder = AndroidH264SurfaceDecoder(
        onFirstFrameRendered = { w, h ->
            Log.i(TAG, "First live H.264 character frame rendered (${w}x${h})")
            _state.update { s ->
                if (isCallActive && s.callPhase != CallPhase.IDLE) {
                    s.copy(liveVideoActive = true, liveVideoWidth = w, liveVideoHeight = h)
                } else s
            }
        },
        onVideoSizeChanged = { w, h ->
            _state.update { s ->
                if (isCallActive && s.callPhase != CallPhase.IDLE) {
                    s.copy(liveVideoWidth = w, liveVideoHeight = h)
                } else s
            }
        },
    )
    private val preRollBuffer = PreRollFrameBuffer()
    private val wakeCalls = WakeCallGuard()

    private val capture = AudioCaptureLoop(
        scope, _state, preRollBuffer, wakeCalls, { isCallActive },
        {
            when {
                closingHolds() -> "call_closing"
                pendingEndCalls.paused -> "end_unconfirmed"
                else -> null
            }
        },
        { generation ->
            if (!startVoiceCall(wakeGeneration = generation)) {
                Log.i(TAG, "Wake word heard, no call started")
                CallDiagnostics.note("wake heard, no call")
            }
        },
        { frameReady.trySend(Unit) },
    ) {
        hangupCall("input_overflow")
        _state.update {
            it.copy(
                errorSeverity = ErrorSeverity.NETWORK_WARNING,
                errorMessage = s(R.string.error_input_overflow, "Recording buffer limit exceeded while waiting for call connection"),
            )
        }
    }

    private fun updateBusy(): Boolean = isCallActive || _state.value.callPhase != CallPhase.IDLE

    /** Installs a newer release now (Update in the settings); it waits for a call to end. */
    suspend fun updateApp(): String = AppUpdater.update { updateBusy() }

    fun updateAppAsync() { scope.launch { runCatching { updateApp() } } }

    private val isCallActive: Boolean
        get() = activeCallGen != 0L

    private fun isCallGenActive(gen: Long): Boolean =
        gen != 0L && activeCallGen == gen

    private fun deviceGuide(firstMsg: String): String = """# Amazon Echo Show 5 (1st Gen)

A smart display running Muse Rooms on LineageOS 18.1 with a ${ScreenGeometry.current.widthPx}x${ScreenGeometry.current.heightPx} touchscreen, two mics, a speaker and local Hey Muse wake-word detection.

- This device is your room in Muse Rooms (called ルーム, 部屋 or Muse Rooms).
- Supports hands-free realtime voice conversations and live captions on screen.
- Muse Rooms can start realtime voice and video calls in side chats. The first text message creates the chat. Muse Rooms then targets it by thread ID when starting a call. Users do not need to supply IDs. Never speak IDs.
- When asked to use a side chat for calls, check `chat.list` for local names. For an existing name use `chat.switch`. To return to main, switch to Main. Use `chat.current` to distinguish the active call from the next one.
- For a new side chat, ask for any missing local name and whether to use it for future calls. Explain that creation sends "$firstMsg" to the new chat and ask permission. If declined, stop. Only after explicit consent call `chat.create` with confirmed=true and select=true for a requested switch (select=false for creation only).
- E.g. "Use a side chat called Living Room from next time": select Living Room for future calls; if missing, create it as above. Report success only from the result. Never retry a failed creation automatically.
- Changing the destination keeps the live call in its original chat. Tell the user to end the call and say "Hey Muse" or tap to start the next one. The selection persists. History is not copied.
- Supports `muserooms.health` to inspect `sdk_version`, uptime, memory, and wake-word status.
- Supports `display.card` to pin or clear a short reminder or status note on the clock screen.
- Supports `sound.play` to play an MP3 file stored on this VM (up to 512 KiB and 30 seconds).
- Use `audio.set_volume` for media volume and `display.set_brightness` for system brightness. Both take an integer percent (0-100).
- The Echo Show is also a Bluetooth speaker for the owner's phone. While the phone is connected, `media.play`, `media.pause`, `media.next`, `media.previous`, `media.restart` (this track from the start) and `media.now_playing` act on the music it plays (source "bluetooth"), and a now-playing card with these buttons shows on the home screen. `media.queue` lists its play queue; `media.play_item` plays one item. Some phones share no queue. Without a phone, the commands act on the active Android media player. Use pause for stop requests. These commands cannot launch a player or pick music on the phone. For a music request, run the command first and say nothing before it; then answer in one short line: 了解, then the artist and title the result gives, like 了解、浜崎あゆみの「Dearest」だよ. No "I'll try to switch" or other narration of the step.
- Quick actions: "Hey Muse" and then only a set phrase runs on the device and closes the call without you: music controls, showing a widget by its words (天気予報を表示して; give widget.save `words`, or widget.words for a widget without them), and phrases registered with `quick.add` (e.g. おやすみ → media.pause + display.set_brightness). When the owner asks for the same simple thing a second time, register it yourself and say so in one line.
- On permission_required, explain the requested access and ask the user to allow it and return to Muse Rooms. On permission_pending, wait for the user. Do not repeat the command or claim success. The device retries once on return and displays the result locally.

## More features
When you enter Muse Rooms, read each guide with `muserooms.guide` to learn what this room can do.
- scene: your home on the standby screen, a video scene with clips (`display.set_scene`, `scene.*`).
- widgets: small panels beside you on the screen (`widget.*`).
- notices: a widget made fresh at the same time each day, like morning news (`notice.*`).
- browser: web pages and muse.ai full screen on request, which you can read and use (`display.open_browser`, `browser.*`)."""

    /** The detailed guides behind the index in [deviceGuide], read with muserooms.guide. */
    private val FEATURE_GUIDES: Map<String, () -> String> = mapOf(
        "scene" to { RoomControls.GUIDE },
        "widgets" to { WidgetControls.guide() },
        "notices" to { NoticeControls.GUIDE },
        "browser" to { SpaceControls.GUIDE + BrowserControls.GUIDE },
    )

    /** Reloads the owner's things after the store wiped them, and drops the pinned notes. */
    private fun forgetOwnerData(ctx: Context) {
        pinnedPrefs()?.edit()?.clear()?.apply()
        RoomControls.load(ctx)
        WidgetControls.load(ctx)
        WidgetControls.hideShown()
        NoticeControls.load(ctx)
        QuickActions.forget()
        _state.update { it.copy(pinnedNotice = "") }
        // The muse.ai panel's sign-in belongs to the owner too. CookieManager wants the main thread.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching {
                android.webkit.CookieManager.getInstance().removeAllCookies(null)
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
        }
    }

    /** The note display.card pinned, kept per owner so a restart or reboot does not drop it. */
    private fun pinnedPrefs() = appContext?.getSharedPreferences("pinned_notice", Context.MODE_PRIVATE)

    private fun savedPinned(ownerKey: String?): String =
        ownerKey?.takeIf { it.isNotEmpty() }?.let { pinnedPrefs()?.getString(it, null) } ?: ""

    private fun savePinned(ownerKey: String, text: String) {
        if (ownerKey.isEmpty()) return
        pinnedPrefs()?.edit()?.apply { if (text.isEmpty()) remove(ownerKey) else putString(ownerKey, text) }?.apply()
    }

    fun initialize(context: Context) {
        val ctx = context.applicationContext
        synchronized(this) {
            if (appContext == null) {
                // A debug build may show another language for screenshots (ACTION_PREVIEW_LOCALE).
                PreviewLocale.wrap(ctx)
                appContext = ctx
                // Before anything tells Muse about the screen: the briefs and guides use its size.
                readScreenGeometry(ctx)
                EarconPlayer.loadClips(ctx)
                RoomControls.load(ctx)
                WidgetControls.load(ctx)
                WidgetControls.inCall = { _state.value.callPhase != CallPhase.IDLE }
                NoticeControls.load(ctx)
                QuickActions.load(ctx)
                AppUpdater.load(ctx)
                AppUpdater.start(scope) { updateBusy() }
                CallVolume.recover(ctx)
                CallVolume.syncVoice(ctx)
                watchNetwork(ctx)
                // A call that starts while Muse rests (wake word, or Muse calling) wakes it.
                scope.launch {
                    var wasInCall = false
                    _state.collect {
                        if (it.resting && it.callPhase != CallPhase.IDLE) setResting(false)
                        // The phone's music plays on, quieter, while Muse talks.
                        val inCall = it.callPhase != CallPhase.IDLE
                        if (inCall != wasInCall) {
                            wasInCall = inCall
                            val music = BluetoothMusic.state.value.let { m -> m.active && m.playback == "playing" }
                            if (!inCall) CallVolume.restore(ctx) else if (music) CallVolume.duck(ctx) else CallVolume.syncVoice(ctx)
                        }
                        // A Wi-Fi kick held back by a call runs once the call is over.
                        if (networkKickPending && it.callPhase == CallPhase.IDLE) tryNetworkKick()
                    }
                }
                // Music started during the call (Muse played it, or the phone did) goes down too.
                scope.launch {
                    BluetoothMusic.state.collect { m ->
                        val inCall = _state.value.callPhase != CallPhase.IDLE
                        if (inCall && m.active && m.playback == "playing" && !CallVolume.ducked) CallVolume.duck(ctx)
                    }
                }
                val dir = File(ctx.filesDir, "musegadget")
                storeDir = dir
                // What Muse made for this owner goes when the pairing does, so the next owner never sees it.
                // Device settings (display, calls, kiosk) stay with the device.
                store = GadgetStateStore(
                    dir,
                    ownerData = listOf(
                        File(ctx.filesDir, "room"), File(ctx.filesDir, "widgets"), File(ctx.filesDir, "notices.json"),
                    ),
                    // The SDK token and the device's tokens stay encrypted on disk, with a key kept in Android Keystore.
                    sealer = AndroidKeystoreSealer("echomuse-secrets"),
                    onOwnerGone = { scope.launch { forgetOwnerData(ctx) } },
                )
            }
        }
        refreshStateFromDisk()
        callPrefs()?.getInt("silence_length", 1)?.let { v -> _state.update { it.copy(silenceLength = v) } }
        SceneSize.load(ctx)
        val sensitivity = savedSensitivity(callPrefs()?.getString("wake_sensitivity", null))
        _state.update { it.copy(wakeSensitivity = sensitivity) }
        if (phoneWatcher == null) {
            phoneWatcher = PhoneWatcher(ctx, ::onPhoneConnection).also { it.start() }
            val prefs = callPrefs()
            val address = prefs?.getString("phone_address", null)
            // Before the switch existed, setting a device turned the gate on.
            applyPhoneRequired(prefs?.getBoolean("phone_required", address != null) ?: false)
            applyPhone(address, prefs?.getString("phone_name", null))
            applyPhoneAutoConnect(prefs?.getBoolean("phone_auto_connect", false) ?: false)
        }
        BluetoothMusic.start(ctx)
        ensureBackgroundLoops()
    }

    private var lastNetworkKick = 0L
    private var networkValidated = false
    /** Wi-Fi came up but the kick had to wait (a call, the debounce); try again when that clears. */
    @Volatile private var networkKickPending = false
    private val networkKickLock = Any()
    private var micLogAt = 0L

    /**
     * When Wi-Fi comes (back), connect at once instead of waiting out the link loop's
     * backoff, which can be a minute or more; nobody should have to press reconnect.
     */
    private fun watchNetwork(ctx: Context) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: android.net.Network) {
                    networkValidated = false
                    networkKickPending = false
                }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: NetworkCapabilities) {
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    // Capabilities change often (signal strength); only the step into "validated" counts.
                    val cameUp = validated && !networkValidated
                    networkValidated = validated
                    if (!validated) networkKickPending = false
                    if (!cameUp) return
                    networkKickPending = true
                    tryNetworkKick()
                }
            })
        }.onFailure { Log.w(TAG, "No network callback", it) }
    }

    /** Runs a pending Wi-Fi kick if nothing stands in the way; a call or the debounce keeps it pending. */
    private fun tryNetworkKick(): Unit = synchronized(networkKickLock) {
        if (!networkKickPending) return
        val st = _state.value
        if (st.callPhase != CallPhase.IDLE) return
        if (!st.isPaired || st.linkConnected || st.errorSeverity == ErrorSeverity.AUTH_REQUIRED || st.suspendedVmId != null) {
            networkKickPending = false
            return
        }
        // Mid-handshake the service is already trying; only a wait is cut short.
        val service = gadgetService
        if (service == null || !service.isWaiting) {
            networkKickPending = false
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastNetworkKick < 10_000L) return
        lastNetworkKick = now
        networkKickPending = false
        Log.i(TAG, "Network is up; reconnecting now")
        clearWifiWarning()
        service.retryNow()
    }

    /** Clears only the Wi-Fi warning: a pending call end must keep saying why the wake word is paused. */
    private fun clearWifiWarning() {
        val wifi = s(R.string.error_wifi_disconnected, "Wi-Fi is disconnected")
        _state.update { if (it.errorMessage == wifi) it.copy(errorSeverity = ErrorSeverity.NONE, errorMessage = "") else it }
    }

    internal fun onConfigurationChanged() = refreshStateFromDisk()

    fun refreshPermissions() {
        val ctx = appContext ?: return
        val hasMic = ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        _state.update { it.copy(hasMicPermission = hasMic) }
        if (hasMic) {
            capture.ensureAudioLoop()
        }
    }

    fun attachVideoSurface(surface: Surface?) {
        h264Decoder.attachSurface(surface)
        if (surface != null) {
            (currentCall as? VideoCall)?.requestKeyframe()
        }
    }

    fun toggleVideoCallMode() {
        _state.update { it.copy(videoCallEnabled = !it.videoCallEnabled) }
    }

    internal fun attachStoreForTest(
        testStore: GadgetStateStore?,
        testStoreDir: File? = null,
        initialState: EchoMuseUiState? = null,
    ) {
        closeSoundPlayer()
        stopGadgetService()
        avatarSyncJob?.cancel()
        avatarSyncJob = null
        links.clearPrewarmedVoiceLink(clearVmCache = true)
        pendingEndCalls.clear()
        activeControlLink.set(null)
        avatarSyncOwnerKey = ""
        activeCallOwnerKey = ""
        store = testStore
        storeDir = testStoreDir
        if (initialState != null) {
            _state.value = initialState
        }
    }

    fun refreshStateFromDisk() = refreshStateFromDiskInternal(null)

    internal fun refreshStateFromDiskInternal(
        onDuringDiskLoadForTest: (() -> Unit)? = null,
        onBeforeAvatarReconcileForTest: (() -> Unit)? = null,
    ) {
        val st = store ?: return
        val baseDir = storeDir
        val ident = st.loadOrCreateIdentity()
        val token = try { st.loadSdkToken() } catch (_: Exception) { null }
        val initialPairing = st.loadPairing()
        onBeforeAvatarReconcileForTest?.invoke()
        val (reconciledOwner, cachedAvatar) = if (baseDir != null) {
            AvatarSync.reconcileAndLoadCache(baseDir) {
                st.loadPairing()?.pairingId ?: ""
            }
        } else {
            (st.loadPairing()?.pairingId ?: "") to AvatarAssets()
        }
        val pairing = if ((initialPairing?.pairingId ?: "") == reconciledOwner) {
            initialPairing
        } else {
            st.loadPairing()
        }
        val ownerKey = pairing?.pairingId ?: ""
        val effectiveCachedAvatar = if (cachedAvatar.ownerKey == ownerKey) cachedAvatar else AvatarAssets()
        val hasMic = appContext?.let {
            it.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        } ?: _state.value.hasMicPermission
        val masked = if (!token.isNullOrBlank() && token.length >= 16) {
            "mgst_••••${token.takeLast(4)}"
        } else {
            ""
        }
        onDuringDiskLoadForTest?.invoke()

        _state.update { prev ->
            if ((st.loadPairing()?.pairingId ?: "") != ownerKey) {
                return@update prev
            }
            val sameOwner = ownerKey.isNotEmpty() && prev.pairedOwnerKey == ownerKey
            val hasLiveSession = ownerKey.isNotEmpty() && hasLiveControlSession(ownerKey)
            val effectiveConnected = sameOwner && hasLiveSession && prev.linkConnected
            val effectiveName = if (sameOwner) prev.museName else "Muse"
            prev.copy(
                initialized = true,
                hasMicPermission = hasMic,
                bleName = ident.bleName,
                nodeId = ident.nodeId,
                hasSdkToken = !token.isNullOrBlank(),
                sdkTokenFingerprint = if (token.isNullOrBlank()) {
                    s(R.string.token_not_set, "Not set")
                } else {
                    GadgetStateStore.sdkTokenFingerprint(token)
                },
                sdkTokenMasked = masked,
                isPaired = pairing != null,
                needsPairingRepair = pairing == null && st.hasUnreadablePairing(),
                pairedOwnerKey = ownerKey,
                chats = if (sameOwner) prev.chats else ChatTargets.load(baseDir, ownerKey, mainChatNames()),
                pairedUsername = pairing?.username ?: "",
                museName = effectiveName,
                linkConnected = effectiveConnected,
                suspendedVmId = if (sameOwner) prev.suspendedVmId else null,
                avatarAssets = if (!sameOwner) {
                    effectiveCachedAvatar
                } else if (prev.avatarAssets.ownerKey == ownerKey && prev.avatarAssets.hasAnyMedia) {
                    prev.avatarAssets
                } else if (effectiveCachedAvatar.hasAnyMedia) {
                    effectiveCachedAvatar
                } else {
                    prev.avatarAssets
                },
                pinnedNotice = if (sameOwner) prev.pinnedNotice else savedPinned(ownerKey),
                transcriptText = if (sameOwner) prev.transcriptText else "",
                linkStatusText = if (pairing == null) {
                    s(R.string.status_unpaired, "Unpaired")
                } else if (effectiveConnected) {
                    sf(R.string.status_connected, "%1\$s connected", effectiveName)
                } else {
                    sf(R.string.status_waiting_connection, "%1\$s waiting to connect", effectiveName)
                },
                errorSeverity = if (pairing != null && prev.errorSeverity == ErrorSeverity.AUTH_REQUIRED) ErrorSeverity.NONE else prev.errorSeverity,
                errorMessage = if (pairing != null && prev.errorSeverity == ErrorSeverity.AUTH_REQUIRED) "" else prev.errorMessage,
            )
        }
    }

    /** True when a new token is not the one the pairing was made with (the hint is unknown for old pairings). */
    internal fun tokenChangesOwner(pairedHint: String, newToken: String): Boolean =
        pairedHint != "none" && pairedHint.isNotEmpty() && pairedHint != GadgetStateStore.sdkTokenHint(newToken.trim())

    fun setSdkToken(rawToken: String): Result<Unit> {
        val st = store ?: return Result.failure(IllegalStateException("Not initialized"))
        return try {
            val before = st.loadPairing()
            st.saveSdkToken(rawToken)
            // A token for another Muse account: the old pairing, its room, widgets, notices and
            // phrases belong to the old owner. Unpair now (that wipes them) and pair again.
            if (before != null && tokenChangesOwner(before.sdkTokenHint, rawToken)) {
                st.unpair()
                handleAuthUnpaired("sdk_token_changed", s(R.string.status_token_changed, "The SDK token changed. Pair again."))
            }
            refreshStateFromDisk()
            _state.update {
                it.copy(
                    setupOverrideStep = if (!it.isPaired) 2 else it.setupOverrideStep,
                    errorSeverity = ErrorSeverity.NONE,
                    errorMessage = "",
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openSetupStep(step: Int?) {
        _state.update { it.copy(setupOverrideStep = step) }
        if (step == null && _state.value.pairingWindowOpen) {
            stopBlePairing()
        }
    }

    private const val PHONE_REACH_FIRST_MS = 5_000L
    private const val PHONE_REACH_EVERY_MS = 30_000L

    /** Silence waits per length choice: before the first words, after talk, after a question. */
    /**
     * The longest a call runs (the official SDK uses 5 minutes). The silence timeout ends a quiet
     * call long before this; the limit only stops one that never goes quiet.
     */
    internal const val CALL_LIMIT_SEC = 1800.0
    /** Wake locks of a call outlast its longest length; the call releases them when it ends. */
    private const val CALL_WAKE_LOCK_MS = (CALL_LIMIT_SEC * 1000).toLong() + 60_000L

    private val SILENCE_WAITS = listOf(
        // The first wait stays above the 5 s countdown, or the countdown would show the moment a call opens.
        Triple(7_000L, 10_000L, 20_000L),
        Triple(7_000L, 15_000L, 30_000L),
        Triple(14_000L, 30_000L, 60_000L),
    )

    /** The saved wake word sensitivity; an unknown or missing value is the default. */
    internal fun savedSensitivity(name: String?): WakeSensitivity =
        WakeSensitivity.entries.firstOrNull { it.name == name } ?: WakeSensitivity.DEFAULT

    private fun callPrefs() = appContext?.getSharedPreferences("call", Context.MODE_PRIVATE)

    fun setSilenceLength(length: Int) {
        val v = length.coerceIn(0, 2)
        callPrefs()?.edit()?.putInt("silence_length", v)?.apply()
        _state.update { it.copy(silenceLength = v) }
    }

    private val phoneGate = PhoneGate()

    /** A call was refused because the device the owner set is not connected; the screen flashes red. */
    private val _talkRefused = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val talkRefused: kotlinx.coroutines.flow.SharedFlow<Unit> = _talkRefused
    private var phoneWatcher: PhoneWatcher? = null

    fun phoneAddress(): String? = synchronized(phoneGate) { phoneGate.address }

    /** Devices bonded to the Echo Show, for the "talk only while this phone is connected" choice. */
    fun bondedPhones(): List<BondedPhone> = phoneWatcher?.bonded().orEmpty()

    /** The switch: talk only while the set device is connected. */
    fun setPhoneRequired(on: Boolean) {
        callPrefs()?.edit()?.putBoolean("phone_required", on)?.apply()
        applyPhoneRequired(on)
    }

    private fun applyPhoneRequired(on: Boolean) {
        synchronized(phoneGate) { phoneGate.enabled = on }
        _state.update { it.copy(phoneRequired = on) }
    }

    /** Reach out to the set device while it is away. Works only for a system (privileged) install. */
    fun setPhoneAutoConnect(on: Boolean) {
        callPrefs()?.edit()?.putBoolean("phone_auto_connect", on)?.apply()
        applyPhoneAutoConnect(on)
    }

    private fun applyPhoneAutoConnect(on: Boolean) {
        synchronized(phoneGate) { phoneGate.autoConnect = on }
        _state.update { it.copy(phoneAutoConnect = on, phoneCanReach = canReachPhone()) }
    }

    /** Android lets only a privileged app ask a device to connect. */
    fun canReachPhone(): Boolean = appContext?.checkSelfPermission("android.permission.BLUETOOTH_PRIVILEGED") ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The device the switch waits for; null clears it. */
    fun setPhone(phone: BondedPhone?) {
        callPrefs()?.edit()?.apply {
            if (phone == null) remove("phone_address").remove("phone_name")
            else putString("phone_address", phone.address).putString("phone_name", phone.name)
        }?.apply()
        applyPhone(phone?.address, phone?.name)
    }

    private fun applyPhone(address: String?, name: String?) {
        val connected = address != null && phoneWatcher?.isConnected(address) == true
        synchronized(phoneGate) { phoneGate.choose(address, connected) }
        _state.update { it.copy(phoneName = if (address == null) "" else name ?: address, phoneConnected = connected) }
    }

    internal fun onPhoneConnection(address: String?, connected: Boolean) {
        val away = synchronized(phoneGate) {
            if (address == null) phoneGate.onBluetoothOff() else phoneGate.onConnection(address, connected)
        }
        _state.update { it.copy(phoneConnected = synchronized(phoneGate) { phoneGate.connected }) }
        if (away) {
            Log.i(TAG, "phone disconnected; talk is off until it connects again")
            hangupCall("phone_away")
        }
    }

    fun setResting(on: Boolean, listens: Boolean = false) {
        val cur = _state.value
        if (cur.resting == on && (!on || cur.restListens == listens)) return
        _state.update { it.copy(resting = on, restListens = on && listens) }
        wakeCalls.reset()
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        if (enabled) pendingEndCalls.resumeListening()
        val stop = synchronized(callLock) {
            _state.update { it.copy(wakeWordEnabled = enabled).clearEndWarning() }
            if (enabled) {
                wakeCalls.reset()
                null
            } else wakeCalls.disable(activeCallGen)
        }
        if (stop != null) hangupCall(expectedCall = stop)
    }

    fun setWakeSensitivity(next: WakeSensitivity) {
        if (_state.value.wakeSensitivity == next) return
        callPrefs()?.edit()?.putString("wake_sensitivity", next.name)?.apply()
        _state.update { it.copy(wakeSensitivity = next) }
        capture.restartAudioLoop()
    }

    fun toggleNightDim() {
        _state.update { it.copy(nightDimEnabled = !it.nightDimEnabled) }
    }

    fun startBlePairing(timeoutSec: Int = 600, force: Boolean = false) {
        val ctx = appContext ?: return
        val st = store ?: return
        stopBlePairing()

        val server = AndroidBlePairingServer(
            context = ctx,
            store = st,
            onStatusUpdate = { msg ->
                _state.update { it.copy(pairingStatusText = msg) }
            },
            onProvisionCommitted = {
                handleProvisionCommitted()
            },
            onPairedSuccess = { saved ->
                handlePairingCompleted(expectedOwnerKey = saved.pairingId)
            },
            onClosed = ::handleBleServerClosed,
        )
        try {
            val ident: GadgetIdentity = server.start(timeoutSec, force = force)
            bleServer = server
            _state.update {
                it.copy(
                    bleName = ident.bleName,
                    pairingWindowOpen = true,
                    pairingRemainingSec = timeoutSec,
                    pairingStatusText = s(R.string.ble_starting, "Starting BLE advertising…"),
                )
            }
            pairingCountdownJob?.cancel()
            pairingCountdownJob = scope.launch {
                var rem = timeoutSec
                while (rem > 0 && isActive && _state.value.pairingWindowOpen) {
                    delay(1000L)
                    rem -= 1
                    _state.update { s -> if (s.pairingWindowOpen) s.copy(pairingRemainingSec = rem) else s }
                }
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    pairingWindowOpen = false,
                    pairingStatusText = sf(R.string.ble_start_error, "BLE start error: %1\$s", e.message ?: e.javaClass.simpleName),
                )
            }
        }
    }

    internal fun handleBleServerClosed(reason: String) {
        pairingCountdownJob?.cancel()
        _state.update {
            it.copy(
                pairingWindowOpen = false,
                pairingRemainingSec = 0,
                pairingStatusText = if (reason.isNotEmpty()) reason else it.pairingStatusText,
            )
        }
    }

    fun stopBlePairing() {
        pairingCountdownJob?.cancel()
        bleServer?.stop()
        bleServer = null
        _state.update { it.copy(pairingWindowOpen = false, pairingRemainingSec = 0) }
    }

    internal fun pendingEndCallsFor(ownerKey: String, vmId: String) = pendingEndCalls.snapshot(ownerKey, vmId)

    private fun evictStaleOwnerResources(newOwnerKey: String) {
        pendingEndCalls.retainOwner(newOwnerKey)
        val linkOwner = activeControlLink.get()?.ownerKey.orEmpty()
        if (newOwnerKey.isEmpty() || (linkOwner.isNotEmpty() && linkOwner != newOwnerKey)) {
            closeSoundPlayer()
        }
        if (newOwnerKey.isEmpty() || (avatarSyncOwnerKey.isNotEmpty() && avatarSyncOwnerKey != newOwnerKey)) {
            avatarSyncJob?.cancel()
            avatarSyncJob = null
            avatarSyncOwnerKey = ""
        }
        if (isCallActive && activeCallOwnerKey != newOwnerKey) {
            hangupCall("owner_switched")
        }
        val liveOwner = store?.loadPairing()?.pairingId ?: newOwnerKey
        val cachedOwner = links.cachedVmTarget?.ownerKey
        val prewarmOwner = links.owner
        if (liveOwner.isEmpty() ||
            (cachedOwner != null && cachedOwner != liveOwner) ||
            (prewarmOwner != null && prewarmOwner != liveOwner)
        ) {
            links.clearPrewarmedVoiceLink(clearVmCache = true)
        }
    }

    private fun hasLiveControlSession(ownerKey: String? = null): Boolean {
        val cur = activeControlLink.get() ?: return false
        if (!cur.session.isReadyAndOpen) {
            activeControlLink.compareAndSet(cur, null)
            return false
        }
        return ownerKey == null || cur.ownerKey == ownerKey
    }

    internal fun handleProvisionCommitted() {
        val ownerKey = store?.loadPairing()?.pairingId ?: return
        evictStaleOwnerResources(ownerKey)
        activeControlLink.updateAndGet { cur ->
            val liveOwner = store?.loadPairing()?.pairingId ?: ""
            if (liveOwner.isNotEmpty() && cur?.ownerKey == liveOwner && cur.session.isReadyAndOpen) cur else null
        }
        refreshStateFromDisk()
        if (store?.matchesPairing(ownerKey) != true) return
        if (!hasLiveControlSession(ownerKey)) connectNewOwner(ownerKey)
    }

    internal fun handlePairingCompleted(
        expectedOwnerKey: String? = null,
        onDuringDiskLoadForTest: (() -> Unit)? = null,
    ) {
        val st = store
        val current = st?.loadPairing() ?: return
        val ownerKey = current.pairingId
        if (ownerKey.isEmpty() || (expectedOwnerKey != null && expectedOwnerKey != ownerKey)) return
        evictStaleOwnerResources(ownerKey)
        activeControlLink.updateAndGet { cur ->
            val liveOwner = st.loadPairing()?.pairingId ?: ""
            if (liveOwner.isNotEmpty() && cur?.ownerKey == liveOwner && cur.session.isReadyAndOpen) cur else null
        }
        refreshStateFromDiskInternal(onDuringDiskLoadForTest)
        if (!st.matchesPairing(ownerKey)) return
        _state.update { prev ->
            if (!prev.isPaired || prev.pairedOwnerKey != ownerKey || !st.matchesPairing(ownerKey)) {
                prev
            } else {
                prev.copy(
                    pairingWindowOpen = false,
                    pairingRemainingSec = 0,
                    setupOverrideStep = 3,
                    errorSeverity = ErrorSeverity.NONE,
                    errorMessage = "",
                )
            }
        }
        if (!st.matchesPairing(ownerKey)) return
        if (!hasLiveControlSession(ownerKey)) connectNewOwner(ownerKey)
    }

    /** A new pairing: the service sees it within a second; cut any wait so it connects now. */
    private fun connectNewOwner(ownerKey: String) {
        links.clearPrewarmedVoiceLink(clearVmCache = links.cachedVmTarget?.ownerKey != ownerKey)
        ensureGadgetService()
        gadgetService?.retryNow()
    }

    fun reconnectNow() {
        // A call end still waiting for its acknowledgement keeps its warning: it says why the
        // wake word is paused, and reconnecting does not settle it.
        _state.update {
            if (pendingEndCalls.paused && it.errorMessage == endWarningText) it
            else it.copy(errorSeverity = ErrorSeverity.NONE, errorMessage = "")
        }
        reconnectLink()
    }

    /** Drops the control link (if any) and connects again without waiting. */
    private fun reconnectLink() {
        links.clearPrewarmedVoiceLink(clearVmCache = false)
        activeControlLink.set(null)
        _state.update { s ->
            if (s.isPaired && s.linkConnected) s.copy(
                linkConnected = false,
                linkStatusText = sf(R.string.status_reconnecting, "%1\$s reconnecting…", s.museName),
            ) else s
        }
        ensureGadgetService()
        gadgetService?.reconnect()
    }

    private var previewStream: Job? = null

    private fun previewJapanese() = appContext?.resources?.configuration?.locales?.get(0)?.language == "ja"

    fun applyUiPreview(mode: String) {
        previewStream?.cancel()
        BluetoothMusic.previewForUi(mode == "now_playing")
        when (mode) {
            "streaming" -> {
                // Words arrive a few characters at a time, as in a real reply, to check the captions move.
                val user = "${USER_LINE}今日の予定を教えて\n\n"
                val reply = "おはようございます。今日の東京は晴れで、最高気温は14度です。10時から設計レビュー、" +
                    "午後は資料の見直しがあります。夕方から少し冷えるので、上着があると安心です。" +
                    "ほかに確かめたいことはありますか？"
                _state.update { it.copy(callPhase = CallPhase.SPEAKING, transcriptText = user) }
                previewStream = scope.launch {
                    var i = 0
                    while (i < reply.length) {
                        i = (i + 3).coerceAtMost(reply.length)
                        val text = user + reply.substring(0, i)
                        _state.update { it.copy(transcriptText = text) }
                        delay(90L)
                    }
                }
            }
            "standby" -> {
                hangupCall("ui_preview")
                _state.update {
                    it.copy(
                        hasSdkToken = true,
                        isPaired = true,
                        linkConnected = true,
                        linkStatusText = sf(R.string.status_connected, "%1\$s connected", "Muse"),
                        wakeWordEnabled = true,
                        callPhase = CallPhase.IDLE,
                        hangupSeconds = 0,
                        setupOverrideStep = null,
                        errorSeverity = ErrorSeverity.NONE,
                    )
                }
            }
            "speaking" -> _state.update {
                it.copy(
                    callPhase = CallPhase.SPEAKING,
                    transcriptText = s(R.string.preview_transcript, "Good morning. It's sunny today with a high of 14°C. You have a design review scheduled at 10:00 AM. Are there any notes or items you'd like to prepare?"),
                )
            }
            // One setup screen as it looks (1 token, 2 pairing, 3 passcode, 4 done); "reset" or its
            // close button leaves it. Nothing is started: pairing waits for its button.
            "setup1", "setup2", "setup3", "setup4" -> _state.update { it.copy(setupOverrideStep = mode.last().digitToInt()) }
            "suspended" -> _state.update { it.copy(suspendedVmId = "preview") }
            // For a look at the offline mark; the next link event or a restart puts the real state back.
            "offline" -> _state.update { it.copy(linkConnected = false) }
            "warning" -> _state.update { it.copy(errorSeverity = ErrorSeverity.NETWORK_WARNING, errorMessage = "preview") }
            // The card shows only with no standby notice, as it does while a phone plays music; the
            // gate itself is untouched, and "reset" shows the real connection again.
            "now_playing" -> _state.update { it.copy(phoneConnected = true) }
            "unsuspended" -> _state.update { if (it.suspendedVmId == "preview") it.copy(suspendedVmId = null) else it }
            "conversation" -> _state.update {
                it.copy(
                    callPhase = CallPhase.LISTENING,
                    transcriptText = if (previewJapanese()) {
                        "${USER_LINE}今日の天気は？\n\n" +
                            "東京は晴れで、最高気温は14度です。夕方から少し冷えます。\n\n" +
                            "${USER_LINE}じゃあ傘はいらないね"
                    } else {
                        "${USER_LINE}What's the weather today?\n\n" +
                            "Sunny in Tokyo, with a high of 14°C. It gets a little cold in the evening.\n\n" +
                            "${USER_LINE}So no umbrella, then"
                    },
                )
            }
            // A fixed time for screenshots; "reset" shows the real time again.
            "clock" -> _state.update { it.copy(previewTime = java.time.LocalDateTime.of(2026, 12, 12, 10, 8)) }
            "speaking-long" -> _state.update {
                it.copy(
                    callPhase = CallPhase.SPEAKING,
                    transcriptText = "${USER_LINE}今日の予定を教えて\n\n" +
                        "おはようございます。今日の東京は晴れで、最高気温は14度です。\n\n" +
                        "${USER_LINE}設計レビューの資料はどれが最新？\n\n" +
                        "10時からの設計レビューの資料は、昨日の夜に共有されたものが最新です。気になる点を3つまとめておきました。\n\n" +
                        "1つ目は画面遷移の数、2つ目はエラー時の表示、3つ目はリリース日程です。順番に説明しましょうか？",
                )
            }
            "thinking" -> _state.update { it.copy(callPhase = CallPhase.THINKING, transcriptText = "") }
            "connecting" -> _state.update { it.copy(callPhase = CallPhase.CONNECTING, transcriptText = "") }
            "listening" -> _state.update {
                it.copy(
                    callPhase = CallPhase.LISTENING,
                    transcriptText = "",
                    micRms = 1100,
                )
            }
            "pinned" -> _state.update { it.copy(pinnedNotice = "📰 朝のニュース 12/27(日) 晴れ 7℃/-3℃。朝は冷え込みます。年末の交通情報と、今日の主な出来事をまとめました。") }
            "unpin" -> _state.update { it.copy(pinnedNotice = savedPinned(it.pairedOwnerKey)) }
            "countdown" -> _state.update {
                it.copy(callPhase = CallPhase.LISTENING, transcriptText = "", micRms = 0, hangupSeconds = 5)
            }
            "reset" -> {
                hangupCall("ui_preview")
                _state.update {
                    it.copy(
                        previewTime = null,
                        callPhase = CallPhase.IDLE,
                        hangupSeconds = 0,
                        transcriptText = "",
                        setupOverrideStep = null,
                        errorSeverity = ErrorSeverity.NONE,
                        errorMessage = "",
                        phoneConnected = synchronized(phoneGate) { phoneGate.connected },
                    )
                }
                refreshStateFromDisk()
            }
        }
    }

    fun startVoiceCall(threadId: String? = null, wakeGeneration: Long? = null): Boolean {
        if (threadId != null && threadId.isBlank()) return false
        if (_state.value.suspendedVmId != null) return false
        // The owner's phone is away: nobody may start a conversation until it connects again.
        if (synchronized(phoneGate) { phoneGate.blocksTalk }) {
            Log.i(TAG, "Call refused: the set phone is not connected")
            _talkRefused.tryEmit(Unit)
            return false
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed < _state.value.postHangupGuardUntilElapsedMs) {
            return false
        }
        val st = store ?: return false
        val pairing = st.loadPairing()
        if (pairing == null) {
            _state.update { it.copy(setupOverrideStep = if (it.hasSdkToken) 2 else 1) }
            return false
        }
        if (!_state.value.hasMicPermission) {
            _state.update {
                it.copy(
                    errorSeverity = ErrorSeverity.NETWORK_WARNING,
                    errorMessage = s(R.string.error_mic_permission, "Microphone permission is not granted"),
                )
            }
            return false
        }

        // Capture once, before any connection work. Changes while dialing apply to the next call.
        val state = _state.value
        if (state.pairedOwnerKey != pairing.pairingId) return false
        val chats = state.chats
        if (threadId == null && chats == null) {
            _state.update { it.copy(errorMessage = s(R.string.error_cannot_load_chats, "Cannot start call because chat destinations could not be loaded")) }
            return false
        }
        val destination = threadId ?: chats?.threadId
        val callGen: Long
        synchronized(callLock) {
            if (activeCallGen != 0L || closingHolds()) {
                return false
            }
            if (SystemClock.elapsedRealtime() < _state.value.postHangupGuardUntilElapsedMs) {
                return false
            }
            callGen = ++nextCallGen
            if (!wakeCalls.register(callGen, wakeGeneration, _state.value.wakeWordEnabled)) return false
            // Arm capture before exposing the call so a concurrent disable cannot be undone.
            // A hang-up racing the previous start can leave capture on with no call; clear it first.
            preRollBuffer.reset()
            preRollBuffer.startCapture(
                includePreRoll = false,
                // After the wake word only a short tick plays, so "Hey Muse, next song" said in one
                // breath keeps its words; a tap plays the full connect sound.
                muteUntilElapsedMs = SystemClock.elapsedRealtime() +
                    if (wakeGeneration != null) EarconPlayer.WAKE_TICK_MS + 60L
                    else maxOf(WAKE_CHIME_MUTE_MS, EarconPlayer.wakeChimeDurationMs() + 70L),
            )
            wakeCalls.reset()
            activeCallGen = callGen
            activeCallOwnerKey = pairing.pairingId
        }

        closeSoundPlayer()

        if (!isCallGenActive(callGen)) return false
        CallDiagnostics.record("call", if (wakeGeneration != null) "wake" else "manual")
        val byWake = wakeGeneration != null
        val callStartedAt = SystemClock.elapsedRealtime()
        wakeDisplayAndBringToFront()
        if (byWake) EarconPlayer.playWakeTick() else EarconPlayer.playWakeChime()

        _state.update { s ->
            if (isCallGenActive(callGen)) {
                s.copy(
                    callPhase = CallPhase.CONNECTING,
                    activeChatName = if (threadId != null) s(R.string.chat_temporary, "Temporary") else requireNotNull(chats).selected,
                    hangupSeconds = 0,
                    transcriptText = "",
                    liveVideoActive = false,
                    videoTransport = "",
                    errorSeverity = ErrorSeverity.NONE,
                    errorMessage = "",
                )
            } else s
        }

        val launchedJob = scope.launch {
            val pm = appContext?.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "echomuse:voicecall")?.apply {
                acquire(CALL_WAKE_LOCK_MS)
            }
            @Suppress("DEPRECATION")
            val screenWl = pm?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "echomuse:callscreen",
            )?.apply {
                acquire(CALL_WAKE_LOCK_MS)
            }
            var track: AndroidPcm24kTrack? = null
            var voiceLinkStop: CompletableDeferred<Unit>? = null
            val callStartMs = SystemClock.elapsedRealtime()
            try {
                val ownerKey = pairing.pairingId
                val apiRoot = ServerHosts.apiRoot(pairing.apiUrlV2)
                flushPendingEndCalls(ownerKey)

                fun connectedVmId() = activeControlLink.get()?.takeIf { it.ownerKey == ownerKey }?.session?.vmId

                suspend fun openFreshVoiceSession(allowCache: Boolean): Pair<LinkSession, CompletableDeferred<Unit>>? {
                    if (!isCallGenActive(callGen)) return null
                    val connectedVm = connectedVmId()
                    val cached = if (allowCache) links.cachedTarget(ownerKey, connectedVm) else null
                    var target = cached ?: run {
                        var (vms, status) = MuseApi.fetchVmsWithStatus(pairing.accessToken, apiRoot)
                        if (!isCallGenActive(callGen)) return null
                        if (status == 401) {
                            val (updated, _) = rotateDeviceTokenWithStatus(pairing)
                            if (!isCallGenActive(callGen) || !st.matchesPairing(ownerKey)) return null
                            if (!updated) {
                                _state.update { s ->
                                    if (isCallGenActive(callGen)) s.copy(
                                        errorSeverity = ErrorSeverity.NETWORK_WARNING,
                                        errorMessage = s(R.string.error_token_refresh_failed, "Could not refresh token. Please try again shortly."),
                                    ) else s
                                }
                                return null
                            }
                            val refreshed = st.loadPairing()?.takeIf { it.pairingId == ownerKey } ?: return null
                            val retry = MuseApi.fetchVmsWithStatus(refreshed.accessToken, apiRoot)
                            vms = retry.first
                            status = retry.second
                        }
                        if (!isCallGenActive(callGen)) return null
                        if (vms.isEmpty()) {
                            _state.update { s ->
                                if (isCallGenActive(callGen)) {
                                    s.copy(
                                        errorSeverity = ErrorSeverity.NETWORK_WARNING,
                                        errorMessage = if (isNetworkOnline()) {
                                            sf(
                                                R.string.error_fetch_vms_failed,
                                                "Could not fetch Muse VMs (HTTP %1\$s)",
                                                status ?: s(R.string.error_connection_failed_short, "connection failed"),
                                            )
                                        } else {
                                            s(R.string.error_wifi_disconnected, "Wi-Fi is disconnected")
                                        },
                                    )
                                } else s
                            }
                            return null
                        }
                        val targetVm: MuseVmEntry = if (connectedVm != null) MuseApi.requireVm(vms, connectedVm)
                            else requireNotNull(MuseApi.selectVm(vms, pairing.preferredVmId))
                        val targetVmId = MuseApi.vmSessionId(targetVm)
                        if (targetVmId.isEmpty()) {
                            _state.update { s ->
                                if (isCallGenActive(callGen)) {
                                    s.copy(
                                        errorSeverity = ErrorSeverity.NETWORK_WARNING,
                                        errorMessage = s(R.string.error_vm_id_unresolved, "Could not resolve target Muse VM ID"),
                                    )
                                } else s
                            }
                            return null
                        }
                        links.cacheVmTarget(ownerKey, targetVmId, targetVm.vmAuthToken, ServerHosts.noiseHost(pairing.noiseHost))
                    }

                    val targetVmId = target.vmId
                    for (attempt in 1..2) {
                        if (!isCallGenActive(callGen)) return null
                        val stopDef = CompletableDeferred<Unit>()
                        val candidate = links.callSession(target, pairing.nodeId, st)
                        val sessJob = launch {
                            val outcome = candidate.run(stopDef)
                            if (outcome == LinkOutcome.UNREACHABLE && attempt == 1 && isCallGenActive(callGen)) {
                                _state.update { s ->
                                    if (isCallGenActive(callGen) && s.callPhase != CallPhase.IDLE) {
                                        s.copy(callPhase = CallPhase.WAKING_VM)
                                    } else s
                                }
                                st.wake(pairing, targetVmId)
                            }
                        }
                        try {
                            candidate.waitTransportReady(20_000L)
                            if (!isCallGenActive(callGen)) {
                                stopDef.complete(Unit)
                                sessJob.cancel()
                                return null
                            }
                            return candidate to stopDef
                        } catch (e: CancellationException) {
                            stopDef.complete(Unit)
                            sessJob.cancel()
                            throw e
                        } catch (_: Exception) {
                            stopDef.complete(Unit)
                            sessJob.join()
                            if (!isCallGenActive(callGen)) return null
                            if (attempt == 1) {
                                _state.update { s ->
                                    if (isCallGenActive(callGen) && s.callPhase != CallPhase.IDLE) {
                                        s.copy(callPhase = CallPhase.WAKING_VM)
                                    } else s
                                }
                                delay(4000L)
                                if (!isCallGenActive(callGen)) return null
                                val latestAccess = st.loadPairing()?.takeIf { it.pairingId == ownerKey }?.accessToken ?: return null
                                val refreshedVms = MuseApi.fetchVmsWithStatus(latestAccess, apiRoot).first
                                val updated = MuseApi.requireVm(refreshedVms, targetVmId)
                                target = links.cacheVmTarget(ownerKey, targetVmId, updated.vmAuthToken, target.noiseHost)
                            }
                        }
                    }
                    _state.update { s ->
                        if (isCallGenActive(callGen)) {
                            s.copy(
                                errorSeverity = ErrorSeverity.NETWORK_WARNING,
                                errorMessage = s(R.string.error_vm_connect_timeout, "Timed out connecting to Muse VM. Please try again shortly."),
                            )
                        } else s
                    }
                    return null
                }

                if (!isCallGenActive(callGen)) return@launch
                // Muse's voice on its own stream, so the music can go down while it talks.
                val createdTrack = AndroidPcm24kTrack(usage = CallVolume.VOICE_USAGE)
                synchronized(callLock) {
                    if (!isCallGenActive(callGen)) {
                        createdTrack.close()
                        return@launch
                    }
                    track = createdTrack
                }

                val pcmSource = CallInput(preRollBuffer, frameReady) { isCallGenActive(callGen) }

                val (firstMs, talkMs, questionMs) = SILENCE_WAITS[_state.value.silenceLength.coerceIn(0, 2)]
                val silenceTimer = CallSilenceTimer(firstMs, talkMs, questionMs) { seconds ->
                    if (isCallGenActive(callGen)) {
                        _state.update { if (isCallGenActive(callGen)) it.copy(hangupSeconds = seconds) else it }
                        Log.i(TAG, "Silence countdown: $seconds")
                    }
                }
                val events = CallCoordinator(
                    _state, { isCallGenActive(callGen) }, silenceTimer,
                    onEndWord = { scope.launch { hangupCall("end_word") } },
                    onQuickAction = { said -> byWake && quickAction(said, callStartedAt, callGen, ownerKey) },
                    onThinking = { if (byWake) playEngageChime(callGen) },
                    onTalk = { endQuickCandidate(callGen) },
                ) {
                    // After the wake word the user may still be speaking: no sound, nothing cut.
                    if (!byWake) {
                        preRollBuffer.muteUntil(SystemClock.elapsedRealtime() + READY_CHIME_MUTE_MS)
                        EarconPlayer.playReadyChime()
                    }
                }
                fun cleanupFailure(session: LinkSession): (String, ByteArray) -> Unit = { id, body ->
                    enqueuePendingEndCall(ownerKey, session.vmId, id, body)
                }
                var admissionSent = false

                val useVideoCall = _state.value.videoCallEnabled
                h264Decoder.resetSession()

                suspend fun runOnSession(session: LinkSession) {
                    if (!isCallGenActive(callGen)) return
                    val control = activeControlLink.get()
                    check(control == null || control.ownerKey == ownerKey && control.session.vmId == session.vmId) {
                        "Call aborted because connection target changed"
                    }
                    if (threadId == null && destination != null) {
                        check(chats?.vmId == session.vmId) { "Call aborted because chat destination Muse changed" }
                    }
                    val call: RealtimeCall = if (useVideoCall) {
                        VideoCall(
                            session = session,
                            deviceId = pairing.nodeId,
                            videoSink = h264Decoder,
                            threadId = destination,
                            halfDuplex = true,
                            silenceTimer = silenceTimer,
                            overallTimeoutSec = CALL_LIMIT_SEC,
                            onRemoteCleanupFailed = cleanupFailure(session),
                            onEvent = events::onVideo,
                        )
                    } else {
                        VoiceCall(
                            session = session,
                            deviceId = pairing.nodeId,
                            threadId = destination,
                            screen = true,
                            halfDuplex = true,
                            silenceTimer = silenceTimer,
                            overallTimeoutSec = CALL_LIMIT_SEC,
                            onRemoteCleanupFailed = cleanupFailure(session),
                            onEvent = events::onVoice,
                        )
                    }
                    synchronized(callLock) {
                        if (!isCallGenActive(callGen)) return
                        currentCall = call
                    }
                    val reason = try {
                        call.run(pcmSource, VoiceLevel.Tap(createdTrack))
                    } finally {
                        admissionSent = call.admissionSent
                    }
                    CallDiagnostics.record("call", reason)
                }

                val prewarmed = links.takePrewarmedVoiceLink(ownerKey, connectedVmId())
                if (prewarmed != null) {
                    voiceLinkStop = prewarmed.stopSignal
                    Log.i(TAG, "startVoiceCall: fast-path prewarmed Noise session (${SystemClock.elapsedRealtime() - callStartMs}ms, video=$useVideoCall)")
                    try {
                        runOnSession(prewarmed.session)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (admissionSent || !isCallGenActive(callGen)) throw e
                        Log.w(TAG, "Prewarmed transport failed before admission, reopening")
                        synchronized(callLock) {
                            if (isCallGenActive(callGen)) {
                                currentCall = null
                            }
                        }
                        voiceLinkStop?.complete(Unit)
                        voiceLinkStop = null
                        links.cachedVmTarget = null
                        val fresh = openFreshVoiceSession(allowCache = false) ?: run {
                        CallDiagnostics.note("call not connected")
                        Log.i(TAG, "Call ended before Muse answered: ${_state.value.errorMessage.ifEmpty { "no reason shown" }}")
                        return@launch
                    }
                        voiceLinkStop = fresh.second
                        runOnSession(fresh.first)
                    }
                } else {
                    val fresh = openFreshVoiceSession(allowCache = true) ?: run {
                        CallDiagnostics.note("call not connected")
                        Log.i(TAG, "Call ended before Muse answered: ${_state.value.errorMessage.ifEmpty { "no reason shown" }}")
                        return@launch
                    }
                    voiceLinkStop = fresh.second
                    Log.i(TAG, "startVoiceCall: fresh Noise transport ready in ${SystemClock.elapsedRealtime() - callStartMs}ms (video=$useVideoCall)")
                    runOnSession(fresh.first)
                }
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                CallDiagnostics.record("call", "timeout")
                if (isCallGenActive(callGen)) _state.update {
                    if (it.showsEndWarning()) it else it.copy(
                        errorSeverity = ErrorSeverity.NETWORK_WARNING,
                        errorMessage = s(R.string.error_call_timeout, "Call processing timed out"),
                    )
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                CallDiagnostics.record("call", "failed")
                Log.w(TAG, "Call failed: ${e.javaClass.simpleName}: ${e.message}")
                if (isCallGenActive(callGen)) {
                    _state.update {
                        if (it.showsEndWarning()) it else it.copy(
                            errorSeverity = ErrorSeverity.NETWORK_WARNING,
                            errorMessage = sf(R.string.error_call_failed, "Call error: %1\$s", e.message ?: s(R.string.error_disconnected_short, "disconnected")),
                        )
                    }
                }
            } finally {
                var endedAsActiveCall = false
                synchronized(callLock) {
                    if (activeCallGen == callGen) {
                        endedAsActiveCall = true
                        activeCallGen = 0L
                        activeCallOwnerKey = ""
                        closingCallJob = activeCallJob
                        closingSinceMs = SystemClock.elapsedRealtime()
                        activeCallJob = null
                        currentCall = null
                    }
                }
                voiceLinkStop?.complete(Unit)
                try {
                    track?.close()
                } catch (_: Exception) {
                }
                if (endedAsActiveCall) {
                    resetCallState(SystemClock.elapsedRealtime() + POST_HANGUP_GUARD_MS)
                    EarconPlayer.playEndChime()
                    resumeAfterCall(500L)
                }
                try {
                    if (screenWl?.isHeld == true) screenWl.release()
                } catch (_: Exception) {
                }
                try {
                    if (wl?.isHeld == true) wl.release()
                } catch (_: Exception) {
                }
            }
        }
        synchronized(callLock) {
            if (activeCallGen == callGen) {
                activeCallJob = launchedJob
            } else {
                launchedJob.cancel()
            }
        }
        return true
    }

    private fun wakeDisplayAndBringToFront() {
        val ctx = appContext ?: return
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            @Suppress("DEPRECATION")
            val pulse = pm?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "echomuse:wakeword_wakeup",
            )
            pulse?.acquire(10_000L)
        } catch (_: Exception) {
        }
        try {
            val launch = Intent(ctx, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            ctx.startActivity(launch)
        } catch (_: Exception) {
        }
    }

    fun bargeInCall() {
        val call = currentCall ?: return
        scope.launch {
            try {
                call.bargeIn()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /**
     * The connect sound for a call started by the wake word, once Muse is working on what was
     * said and the conversation card opens; not when Muse is already speaking or the call closed
     * (a quick music control).
     */
    private fun playEngageChime(callGen: Long) {
        scope.launch {
            delay(ENGAGE_CHIME_DELAY_MS)
            // While a request may still close the call, no connect sound.
            while (isCallGenActive(callGen) && _state.value.quickPending) delay(100L)
            if (!isCallGenActive(callGen) || _state.value.callPhase != CallPhase.THINKING) return@launch
            preRollBuffer.muteUntil(SystemClock.elapsedRealtime() + EarconPlayer.wakeChimeDurationMs() + 70L)
            EarconPlayer.playWakeChime()
        }
    }

    /**
     * "Hey Muse" and then only a quick action ("次の曲", "天気予報を表示して", a phrase the owner
     * registered): closes the call and runs it. False when [said] is something else, so the
     * conversation goes on.
     */
    private fun quickAction(said: String, callStartedAt: Long, callGen: Long, ownerKey: String): Boolean {
        val widgets = WidgetControls.widgets.value.sortedBy { it.stamp }.map { QuickActions.WidgetRef(it.name, it.words) }
        val match = QuickActions.match(said, BluetoothMusic.state.value.active, widgets) as? QuickActions.Match.Steps
        // Debug builds only: how the first words arrived, to see why one did not match. Never in a release.
        if (io.github.muserooms.BuildConfig.DEBUG) Log.d(TAG, "Quick check: \"${EndWords.normalise(said).take(40)}\" -> ${match?.steps?.joinToString { it.command } ?: "none"}")
        if (match == null) {
            // Not read here, but short like a request: Muse may run it; then the call closes too.
            if (QuickActions.enabled.value && QuickIntent.mayBeRequest(said)) startQuickCandidate(callGen)
            return false
        }
        Log.i(TAG, "Quick action: ${match.steps.joinToString { it.command }}")
        // Muse hears the same words and may send the music command too: only one of them runs it.
        val runs = match.steps.map { step -> !step.command.startsWith("media.") || QuickMusic.deviceMayRun(step.command, callStartedAt) }
        scope.launch {
            hangupCall("quick_action", expectedCall = callGen)
            withContext(Dispatchers.IO) {
                match.steps.forEachIndexed { i, step ->
                    if (!runs[i]) return@forEachIndexed
                    runCatching { runQuickStep(step, ownerKey) }.onFailure { Log.w(TAG, "Quick step ${step.command} failed: ${it.message}") }
                }
            }
        }
        return true
    }

    private fun startQuickCandidate(callGen: Long) {
        quickCandidateGen = callGen
        quickCandidateUntil = SystemClock.elapsedRealtime() + QUICK_MUSE_WINDOW_MS
        quickPendingGen = callGen
        _state.update { if (isCallGenActive(callGen)) it.copy(quickPending = true) else it }
        scope.launch {
            delay(QUICK_HOLD_MS)
            endQuickCandidate(callGen)
        }
    }

    /**
     * The screen may open the card again. Muse may still close the call with a quick command until
     * [quickCandidateUntil]. Only the call that held the card back lets it go.
     */
    private fun endQuickCandidate(callGen: Long) {
        if (quickPendingGen != callGen) return
        quickPendingGen = 0L
        if (_state.value.quickPending) _state.update { it.copy(quickPending = false) }
    }

    /** Muse ran [name] for the call's first words: when it is a quick command, close the call. */
    private fun museRanQuick(name: String) {
        val gen = quickCandidateGen
        if (gen == 0L || name !in museQuickCommands) return
        if (gen != activeCallGen || SystemClock.elapsedRealtime() > quickCandidateUntil) { quickCandidateGen = 0L; return }
        quickCandidateGen = 0L
        Log.i(TAG, "Quick action by Muse: $name")
        CallDiagnostics.record("call", "quick_action")
        scope.launch { hangupCall("quick_action", expectedCall = gen) }
    }

    private fun runQuickStep(step: QuickActions.Step, ownerKey: String) {
        when (step.command) {
            "widget.show" -> {
                val seconds = step.params.optInt("seconds", QuickActions.WIDGET_SECONDS).coerceIn(5, 12 * 60 * 60)
                WidgetControls.showFor(step.params.optString("name"), seconds)
            }
            "widget.hide" -> WidgetControls.hideShown()
            "audio.volume_up", "audio.volume_down" -> {
                val audio = appContext?.getSystemService(android.media.AudioManager::class.java) ?: return
                val stream = android.media.AudioManager.STREAM_MUSIC
                val max = audio.getStreamMaxVolume(stream)
                // About a fifth of the range, a tenth for "a little"; at least one step.
                val by = maxOf(1, max / if (step.params.optBoolean("small")) 10 else 5)
                val now = CallVolume.musicIndex(audio)
                val next = (if (step.command == "audio.volume_up") now + by else now - by).coerceIn(0, max)
                deviceCommands.executeDeviceCommand("audio.set_volume", JSONObject().put("percent", (next * 100 + max / 2) / max), ownerKey, quick = true)
            }
            "display.brightness_up", "display.brightness_down" -> {
                val ctx = appContext ?: return
                val level = android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
                val percent = level * 100 / 255
                val delta = if (step.params.optBoolean("small")) 10 else 25
                val next = (if (step.command == "display.brightness_up") percent + delta else percent - delta).coerceIn(1, 100)
                deviceCommands.executeDeviceCommand("display.set_brightness", JSONObject().put("percent", next), ownerKey, quick = true)
            }
            else -> deviceCommands.executeDeviceCommand(step.command, step.params, ownerKey, quick = true)
        }
    }

    fun hangupCall(reason: String = "user_hangup", expectedCall: Long? = null) {
        var jobToCancel: Job? = null
        var callToStop: RealtimeCall? = null
        var wasActive = false
        val guardUntil = SystemClock.elapsedRealtime() + POST_HANGUP_GUARD_MS

        synchronized(callLock) {
            if (expectedCall != null && activeCallGen != expectedCall) return
            if (activeCallGen != 0L || _state.value.callPhase != CallPhase.IDLE) {
                wasActive = true
                activeCallGen = 0L
                activeCallOwnerKey = ""
                jobToCancel = activeCallJob
                activeCallJob = null
                callToStop = currentCall
                currentCall = null
                closingCallJob = jobToCancel
                closingSinceMs = SystemClock.elapsedRealtime()
            }
        }

        resetCallState(guardUntil)
        if (wasActive) EarconPlayer.playEndChime()

        // Leave the transport and playback owner alive until end-call completes.
        callToStop?.requestHangup(reason) ?: jobToCancel?.cancel()
        if (wasActive) resumeAfterCall(700L)
    }

    private fun resetCallState(guardUntil: Long) {
        quickPendingGen = 0L
        preRollBuffer.reset()
        wakeCalls.reset()
        h264Decoder.resetSession()
        _state.update {
            it.copy(
                callPhase = CallPhase.IDLE,
                quickPending = false,
                hangupSeconds = 0,
                micRms = 0,
                liveVideoActive = false,
                videoTransport = "",
                postHangupGuardUntilElapsedMs = guardUntil,
            )
        }
    }

    private fun resumeAfterCall(delayMs: Long) {
        if (_state.value.isPaired && _state.value.linkConnected) {
            links.ensurePrewarmedVoiceLink(delayMs = delayMs)
            triggerAvatarSync(delayMs = 1_500L)
        }
    }

    private fun EchoMuseUiState.showsEndWarning() =
        errorMessage.isNotEmpty() && errorMessage == endWarningText

    private fun EchoMuseUiState.clearEndWarning() =
        if (showsEndWarning()) copy(errorSeverity = ErrorSeverity.NONE, errorMessage = "") else this

    internal fun enqueuePendingEndCall(
        ownerKey: String,
        vmId: String,
        callId: String,
        bodyBytes: ByteArray,
        autoFlush: Boolean = true,
    ) {
        if (!pendingEndCalls.enqueue(ownerKey, vmId, callId, bodyBytes)) return
        Log.w(TAG, "Waiting for end-call acknowledgement")
        val warning = s(R.string.error_end_call_pending, "Could not confirm call end; wake-word listening is paused")
        endWarningText = warning
        _state.update { s ->
            if (s.pairedOwnerKey != ownerKey) s else s.copy(
                wakeListeningActive = false, errorSeverity = ErrorSeverity.NETWORK_WARNING,
                errorMessage = warning,
            )
        }
        if (autoFlush) {
            scope.launch {
                flushPendingEndCalls(ownerKey)
                // Keep trying on its own: the failed call often took the control link down with
                // it, and the end is only sent over a ready link. Reconnect once if it stays down.
                var restarted = false
                var waitMs = 4_000L
                val until = SystemClock.elapsedRealtime() + PENDING_END_CALL_TTL_MS
                while (SystemClock.elapsedRealtime() < until) {
                    val pending = pendingEndCalls.hasPending(ownerKey)
                    if (!pending) break
                    delay(waitMs)
                    val link = activeControlLink.get()
                    if (!restarted && (link == null || link.ownerKey != ownerKey || !link.session.isReadyAndOpen)) {
                        restarted = true
                        Log.i(TAG, "Reconnecting to send the pending call end")
                        reconnectLink()
                    } else {
                        flushPendingEndCalls(ownerKey)
                    }
                    waitMs = (waitMs * 2).coerceAtMost(30_000L)
                }
            }
        }
    }

    private suspend fun flushPendingEndCalls(ownerKey: String) = endCallFlushMutex.withLock {
        if (ownerKey.isEmpty()) return@withLock
        val link = activeControlLink.get() ?: return@withLock
        if (link.ownerKey != ownerKey) return@withLock
        val session = link.session
        for (item in pendingEndCalls.snapshot(ownerKey, session.vmId)) {
            if (store?.matchesPairing(ownerKey) == false) break
            if (activeControlLink.get() !== link || !session.isReadyAndOpen) break
            val result = try {
                session.sendEndCall(item.bodyBytes, timeoutMs = 5_000L)
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "End-call retry timed out")
                EndCallResult.UNCONFIRMED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Log.w(TAG, "End-call retry failed")
                EndCallResult.UNCONFIRMED
            }
            if (pendingEndCalls.complete(item, result)) {
                wakeCalls.reset()
                _state.update {
                    if (it.pairedOwnerKey == ownerKey && !pendingEndCalls.paused) it.clearEndWarning() else it
                }
            }
        }
    }

    private fun ensureBackgroundLoops() {
        ensureGadgetService()
        ensureAvatarSyncLoop()
        ensureNoticeLoop()
        ensurePhoneReachLoop()
        if (_state.value.hasMicPermission) {
            capture.ensureAudioLoop()
        }
    }

    private var noticeLoopJob: Job? = null
    private var phoneReachJob: Job? = null

    /**
     * With the owner's "connect automatically" on, the Echo Show asks the set device to connect every
     * so often while it is away. An iPhone that turns Bluetooth back on or comes home does not always
     * connect to the Echo Show by itself. Android allows this only for a privileged (system) install.
     */
    private fun ensurePhoneReachLoop() {
        if (phoneReachJob?.isActive == true) return
        phoneReachJob = scope.launch {
            var lastTaken: Boolean? = null
            delay(PHONE_REACH_FIRST_MS)
            while (isActive) {
                val target = synchronized(phoneGate) { phoneGate.address?.takeIf { phoneGate.autoConnect && !phoneGate.connected } }
                if (target != null) {
                    val taken = phoneWatcher?.connect(target) == true
                    if (taken != lastTaken) Log.i(TAG, "reaching out to the phone: ${if (taken) "asked" else "not possible"}")
                    lastTaken = taken
                } else {
                    lastTaken = null
                }
                delay(PHONE_REACH_EVERY_MS)
            }
        }
    }

    fun sendNoticeNow(n: NoticeControls.Notice) { scope.launch { sendNotice(n) } }

    /** Checks twice a minute for scheduled notices that are due and sends them to Muse. */
    private fun ensureNoticeLoop() {
        if (noticeLoopJob?.isActive == true) return
        noticeLoopJob = scope.launch {
            while (isActive) {
                if (state.value.isPaired) {
                    for (n in NoticeControls.takeDue(java.time.LocalDateTime.now())) launch { sendNotice(n) }
                }
                delay(30_000L)
            }
        }
    }

    /**
     * Sends a due notice to Muse in the device's own chat. A sleeping VM is woken for it (the one
     * exception to never waking it), and the control link is given a few minutes to come up.
     */
    private suspend fun sendNotice(n: NoticeControls.Notice) {
        val st = store ?: return
        val pairing = st.loadPairing() ?: return
        fun readyLink() = activeControlLink.get()?.takeIf { it.ownerKey == pairing.pairingId && it.session.isReadyAndOpen }
        if (readyLink() == null) {
            val sleeping = state.value.suspendedVmId
            if (sleeping != null) {
                Log.i(TAG, "Waking the VM for notice ${n.name}")
                runCatching { st.wake(pairing, sleeping) }
                gadgetService?.retryNow()
            }
        }
        val until = SystemClock.elapsedRealtime() + 4 * 60_000L
        var link = readyLink()
        while (link == null && SystemClock.elapsedRealtime() < until) {
            delay(3_000L)
            link = readyLink()
        }
        if (link == null) {
            Log.w(TAG, "Notice ${n.name} not sent: no link to Muse")
            return
        }
        val chat = NoticeControls.chat()
        try {
            link.session.sendChat(NoticeControls.message(n), sessionId = chat)
            Log.i(TAG, "Notice ${n.name} sent")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A chat id the server no longer knows (or never made) is dropped; the next send makes a new one.
            Log.w(TAG, "Notice ${n.name} not sent: ${e.javaClass.simpleName}: ${e.message}")
            NoticeControls.resetChat()
        }
    }

    private fun ensureAvatarSyncLoop() {
        if (avatarSyncLoopJob?.isActive == true) return
        avatarSyncLoopJob = scope.launch {
            // Interrupt the standby delay on call entry, not on every mic level or phase change.
            state.map { it.callPhase != CallPhase.IDLE }.distinctUntilChanged().collectLatest { inCall ->
                val interval = if (inCall) CALL_AVATAR_SYNC_INTERVAL_MS else AVATAR_SYNC_INTERVAL_MS
                while (isActive) {
                    delay(interval)
                    val current = state.value
                    if (current.isPaired && current.linkConnected) triggerAvatarSync()
                }
            }
        }
    }

    @Synchronized
    private fun triggerAvatarSync(delayMs: Long = 0L) {
        val st = store ?: return
        val baseDir = storeDir ?: return
        if (appContext == null) return
        if (avatarSyncJob?.isActive == true) return
        avatarSyncJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            val pairing = st.loadPairing() ?: return@launch
            val link = activeControlLink.get() ?: return@launch
            val ownerKey = pairing.pairingId
            val session = link.session
            if (link.ownerKey != ownerKey || !session.isReadyAndOpen) return@launch
            avatarSyncOwnerKey = ownerKey
            // Only the first fetch shows on screen; later checks keep the avatar already there.
            if (!_state.value.avatarAssets.hasAnyMedia) _state.update { it.copy(avatarLoading = true) }
            val started = android.os.SystemClock.elapsedRealtime()
            // The standby portrait and the call avatar both use a white background.
            val synced = try {
                AvatarSync.sync(session, baseDir, ownerKey, preferLight = true) { updated ->
                    if (st.matchesPairing(ownerKey)) {
                        _state.update { s ->
                            if (s.pairedOwnerKey == ownerKey || s.pairedOwnerKey.isEmpty()) s.copy(avatarAssets = updated) else s
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Avatar sync failed: ${e.javaClass.simpleName}: ${e.message}")
                null
            } finally {
                _state.update { it.copy(avatarLoading = false) }
            }
            Log.i(TAG, "Avatar sync: media=${synced?.hasAnyMedia} in ${android.os.SystemClock.elapsedRealtime() - started}ms")
            if (synced == null) return@launch
            if (st.matchesPairing(ownerKey) && _state.value.avatarAssets != synced) {
                _state.update { s ->
                    if (s.pairedOwnerKey == ownerKey || s.pairedOwnerKey.isEmpty()) s.copy(avatarAssets = synced) else s
                }
            }
        }
    }

    internal fun handleControlRegistered(
        ownerKey: String,
        pairingUsername: String,
        vmId: String,
        vmAuthToken: String,
        noiseHost: String,
        session: LinkSession,
        resolvedMuseName: String?,
        sessionSeq: Long = nextControlSessionSeq.incrementAndGet(),
    ) {
        val st = store
        if (ownerKey.isEmpty() || !session.isReadyAndOpen) return
        if (st != null && !st.matchesPairing(ownerKey)) return
        val link = activeControlLink.updateAndGet { cur ->
            when {
                cur == null -> OwnedControlSession(ownerKey, session, sessionSeq)
                cur.ownerKey == ownerKey && cur.session === session -> cur
                cur.ownerKey == ownerKey && cur.session.isReadyAndOpen && cur.seq > sessionSeq -> cur
                else -> OwnedControlSession(ownerKey, session, sessionSeq)
            }
        }
        if (link == null || link.session !== session || !session.isReadyAndOpen) {
            if (link?.session === session && !session.isReadyAndOpen) {
                activeControlLink.compareAndSet(link, null)
            }
            return
        }
        if (st != null && !st.matchesPairing(ownerKey)) {
            activeControlLink.compareAndSet(link, null)
            return
        }
        links.cacheVmTarget(ownerKey, vmId, vmAuthToken, noiseHost)
        val baseDir = storeDir
        val diskAvatar = if (st != null && baseDir != null) {
            val (liveOwner, loaded) = AvatarSync.reconcileAndLoadCache(baseDir) {
                st.loadPairing()?.pairingId ?: ""
            }
            if (liveOwner == ownerKey) loaded else return
        } else {
            AvatarAssets()
        }
        val name = resolvedMuseName?.takeIf { it.isNotBlank() } ?: "Muse"
        _state.update { prev ->
            if (activeControlLink.get() !== link || !session.isReadyAndOpen || (st != null && !st.matchesPairing(ownerKey))) {
                prev
            } else {
                val sameOwner = prev.pairedOwnerKey == ownerKey
                prev.copy(
                    isPaired = true,
                    pairedOwnerKey = ownerKey,
                    chats = if (sameOwner) prev.chats else ChatTargets.load(baseDir, ownerKey, mainChatNames()),
                    pairedUsername = pairingUsername,
                    museName = name,
                    linkConnected = true,
                    linkStatusText = sf(R.string.status_connected, "%1\$s connected", name),
                    suspendedVmId = null,
                    avatarAssets = if (!sameOwner) {
                        diskAvatar
                    } else if (prev.avatarAssets.ownerKey == ownerKey && prev.avatarAssets.hasAnyMedia) {
                        prev.avatarAssets
                    } else {
                        diskAvatar
                    },
                    pinnedNotice = if (sameOwner) prev.pinnedNotice else savedPinned(ownerKey),
                    transcriptText = if (sameOwner) prev.transcriptText else "",
                    errorSeverity = ErrorSeverity.NONE,
                    errorMessage = "",
                )
            }
        }
        if (pendingEndCalls.hasPending(ownerKey)) {
            scope.launch {
                flushPendingEndCalls(ownerKey)
            }
        }
        if (!isCallActive) links.ensurePrewarmedVoiceLink()
        triggerAvatarSync()
    }

    private fun ensureGadgetService() {
        if (appContext == null) return
        val st = store ?: return
        synchronized(this) {
            if (gadgetServiceJob?.isActive == true) return
            val service = GadgetService(
                st,
                // The service fills in each pairing's node id.
                buildDeviceDescription(nodeId = ""),
                commands = { owner -> buildDeviceCommands(this, owner.pairingId, runtimeSoundPlayer) },
                onEvent = ::onServiceEvent,
                policy = ServicePolicy(
                    // The VM is left to sleep; a call or a due notice wakes it on purpose.
                    wakeUnreachableVm = false,
                    skipSuspendedVm = true,
                    isNetworkAvailable = ::isNetworkOnline,
                ),
                onCommandEvent = CallDiagnostics::record,
                // Crash reports stay off: none are recorded or sent unless the owner opts in.
            )
            gadgetService = service
            gadgetServiceJob = scope.launch { service.run() }
        }
    }

    private fun stopGadgetService() = synchronized(this) {
        gadgetService?.stop()
        gadgetServiceJob?.cancel()
        gadgetService = null
        gadgetServiceJob = null
    }

    /** Turns the service's events into screen state. Runs on the service's thread. */
    internal fun onServiceEvent(event: ServiceEvent) {
        val st = store ?: return
        val owner = st.loadPairing()?.pairingId.orEmpty()
        when (event) {
            is ServiceEvent.Waiting -> onServiceWaiting(event.reason)
            is ServiceEvent.VmChosen -> {
                clearWifiWarning()
                _state.update { s ->
                    val seen = s.observeVm(owner, event.vmId, event.suspended)
                    if (event.suspended && st.matchesPairing(owner)) seen.copy(linkConnected = false) else seen
                }
            }
            is ServiceEvent.Registered -> {
                val connection = event.connection ?: return
                CallDiagnostics.record("control", "registered")
                handleControlRegistered(
                    ownerKey = connection.pairing.pairingId,
                    pairingUsername = connection.pairing.username,
                    vmId = connection.vmId,
                    vmAuthToken = connection.vm.vmAuthToken,
                    noiseHost = connection.noiseHost,
                    session = connection.session,
                    resolvedMuseName = event.museName,
                )
            }
            is ServiceEvent.Disconnected -> onControlLinkClosed(owner, event.outcome)
            is ServiceEvent.TokenRefused ->
                handleAuthUnpaired("refresh_rejected", s(R.string.error_device_token_rejected, "Device token rejected. Please pair again."))
            ServiceEvent.Unpaired -> if (_state.value.isPaired && st.loadPairing() == null) {
                handleAuthUnpaired("remote_unpair", s(R.string.error_remote_unpaired, "Unpaired from Muse"))
            }
            is ServiceEvent.CommandsOmitted -> Log.w(TAG, "Commands left out of the registration: ${event.names}")
            ServiceEvent.SdkTokenChanged -> Log.w(TAG, "The SDK token changed since pairing; pair again if Muse refuses")
            is ServiceEvent.Connecting -> Unit
        }
    }

    private fun onServiceWaiting(reason: WaitReason) {
        when (reason) {
            WaitReason.OFFLINE -> _state.update {
                if (!it.isPaired) it else it.copy(
                    linkConnected = false,
                    linkStatusText = s(R.string.status_wifi_disconnected, "Wi-Fi disconnected"),
                    errorSeverity = ErrorSeverity.NETWORK_WARNING,
                    errorMessage = s(R.string.error_wifi_disconnected, "Wi-Fi is disconnected"),
                )
            }
            WaitReason.TOKEN -> _state.update {
                if (!it.isPaired) it else it.copy(
                    linkConnected = false,
                    linkStatusText = s(R.string.status_waiting_auth_refresh, "Waiting to refresh auth"),
                    errorSeverity = ErrorSeverity.NETWORK_WARNING,
                    errorMessage = s(R.string.error_token_refresh_temp, "Temporary token refresh failure. Retrying."),
                )
            }
            WaitReason.NO_VM -> _state.update {
                if (!it.isPaired) it else it.copy(linkConnected = false, linkStatusText = s(R.string.status_waiting_vm, "Waiting for VM"))
            }
            WaitReason.UNPAIRED -> _state.update {
                if (it.isPaired) it else it.copy(linkConnected = false, linkStatusText = s(R.string.status_unpaired, "Unpaired"))
            }
            WaitReason.RETRY, WaitReason.VM_RESTING -> Unit
        }
    }

    /** The control link ended: drop what belonged to it and say the device is reconnecting. */
    private fun onControlLinkClosed(ownerKey: String, outcome: LinkOutcome) {
        closeSoundPlayer()
        activeControlLink.updateAndGet { cur -> if (cur != null && !cur.session.isReadyAndOpen) null else cur }
        if (outcome == LinkOutcome.UNPAIRED) {
            // The service already marked and removed the pairing.
            handleAuthUnpaired("remote_unpair", s(R.string.error_remote_unpaired, "Unpaired from Muse"))
            return
        }
        if (outcome == LinkOutcome.STOPPED || store?.matchesPairing(ownerKey) != true) return
        _state.update { s ->
            if (hasLiveControlSession(ownerKey)) s
            else s.copy(
                linkConnected = false,
                linkStatusText = if (s.isPaired) {
                    sf(R.string.status_reconnecting, "%1\$s reconnecting…", s.museName)
                } else {
                    s(R.string.status_unpaired, "Unpaired")
                },
            )
        }
    }

    internal fun handleAuthUnpaired(hangupReason: String, message: String) {
        val st = store
        val stillPaired = st?.loadPairing() != null
        if (!stillPaired) {
            stopBlePairing()
            closeSoundPlayer()
            activeControlLink.set(null)
            val baseDir = storeDir ?: appContext?.let { File(it.filesDir, "musegadget") }
            if (st != null) {
                pendingEndCalls.retainOwner("")
                if (baseDir != null) {
                    AvatarSync.reconcileAndLoadCache(baseDir) { st.loadPairing()?.pairingId ?: "" }
                }
            } else {
                pendingEndCalls.clear()
                if (baseDir != null) AvatarSync.clearCache(baseDir)
            }
            links.clearPrewarmedVoiceLink(clearVmCache = true)
            avatarSyncJob?.cancel()
            avatarSyncJob = null
            avatarSyncOwnerKey = ""
            hangupCall(hangupReason)
        }
        refreshStateFromDisk()
        _state.update { s ->
            if (s.isPaired || st?.loadPairing() != null) s else s.copy(
                pairedOwnerKey = "",
                chats = ChatTargets(),
                activeChatName = "",
                pairedUsername = "",
                linkConnected = false,
                linkStatusText = s(R.string.status_unpaired, "Unpaired"),
                avatarAssets = AvatarAssets(),
                museName = "Muse",
                pinnedNotice = "",
                transcriptText = "",
                setupOverrideStep = if (s.hasSdkToken) 2 else 1,
                errorSeverity = ErrorSeverity.AUTH_REQUIRED,
                pairingStatusText = message,
                errorMessage = message,
            )
        }
    }

    private suspend fun rotateDeviceTokenWithStatus(pairing: SavedPairing): Pair<Boolean, Int?> {
        val st = store ?: return false to null
        val result = st.refresh(pairing)
        if (result.first || result.second == 401) links.clearPrewarmedVoiceLink(clearVmCache = true)
        if (result.second == 401 && st.loadPairing() == null) {
            handleAuthUnpaired("refresh_rejected", s(R.string.error_device_token_rejected, "Device token rejected. Please pair again."))
        }
        return result
    }

    internal fun levelForPercent(percent: Int, max: Int): Int = (percent * max / 100.0).roundToInt()

    internal fun buildDeviceDescription(nodeId: String): DeviceDescription =
        DeviceDescription(
            nodeId = nodeId,
            displayName = "Echo Show 5",
            version = MuseApi.APP_VERSION,
            modelId = "echo-show-5-cronos",
            modelName = "Amazon Echo Show 5 1st Gen",
            guide = deviceGuide(s(R.string.chat_first_message, ChatTargets.FIRST_MESSAGE)),
        )

    private val chat = ChatController(
        _state, { store?.matchesPairing(it) == true }, { activeControlLink.get()?.session },
        { storeDir }, ::mainChatNames, ::s,
    )

    internal suspend fun changeChat(
        owner: String,
        name: String,
        action: ChatAction,
        session: LinkSession? = activeControlLink.get()?.session,
    ): ChatTargets = chat.changeChat(owner, name, action, session)

    private fun chatCommands(session: LinkSession, owner: String): List<Command> {
        val firstMsg = s(R.string.chat_first_message, ChatTargets.FIRST_MESSAGE)
        val name = Parameter(JsonType.STRING, "Exact local chat name, up to 32 characters.")
        fun status(chats: ChatTargets): JSONObject {
            val state = _state.value
            return JSONObject().put("next", chats.selected)
                .put("active", if (state.callPhase == CallPhase.IDLE) JSONObject.NULL else state.activeChatName)
        }
        return listOf(
            Command(
                "chat.current",
                "Get the active and next voice and video call destinations on Muse Rooms, including side chats.",
            ) {
                status(chat.chatsFor(owner, session))
            },
            Command(
                "chat.list",
                "List main and side chats available for voice and video calls on this Muse Rooms. Check before creating or switching.",
            ) {
                val chats = chat.chatsFor(owner, session)
                status(chats).put("names", JSONArray(listOf(ChatTargets.MAIN) + chats.threads.keys))
            },
            Command(
                "chat.switch",
                "Select a listed side chat or Main for future voice and video calls on Muse Rooms. The current call stays in place.",
                required = mapOf("name" to name),
            ) {
                status(changeChat(owner, it.getString("name"), ChatAction.SELECT, session))
            },
            Command(
                "chat.create",
                "Create a side chat for voice and video calls on Muse Rooms. " +
                    "Set select=true to use it from the next call. " +
                    "Ask permission before sending \"$firstMsg\" to a new chat. Never retry automatically.",
                required = mapOf(
                    "name" to name,
                    "select" to Parameter(JsonType.BOOLEAN, "Use for future calls if true."),
                    "confirmed" to Parameter(JsonType.BOOLEAN, "User confirmed sending the initial message."),
                ),
            ) {
                if (!it.getBoolean("confirmed")) throw CommandFailure("confirmation_required", s(R.string.chat_error_confirmation_required, "Confirmation is required before creating a chat."))
                val action = if (it.getBoolean("select")) ChatAction.CREATE_AND_SELECT else ChatAction.CREATE
                status(changeChat(owner, it.getString("name"), action, session))
            },
        )
    }

    internal fun buildDeviceCommands(
        session: LinkSession,
        ownerKey: String,
        player: SoundPlayer,
    ): List<Command> {
        suspend fun invokeGuarded(cmdName: String, params: JSONObject): JSONObject {
            if (store?.matchesPairing(ownerKey) != true) {
                throw CommandFailure("unpaired", "unpaired")
            }
            return dispatchDeviceCommand(cmdName, params, ownerKey)
        }
        val percentParam = mapOf(
            "percent" to Parameter(JsonType.INTEGER, "Absolute percentage from 0 to 100 inclusive."),
        )
        return listOf(
            session.soundPlayCommand(player),
            Command(
                name = "muserooms.guide",
                description = "Read the detailed guide for one Echo Show feature: scene, widgets, notices or browser.",
                required = mapOf("topic" to Parameter(JsonType.STRING, "scene, widgets, notices or browser.")),
            ) { params ->
                val topic = params.optString("topic", "").trim().lowercase()
                val text = FEATURE_GUIDES[topic]?.invoke() ?: throw CommandFailure("invalid_params", "topic is one of ${FEATURE_GUIDES.keys.joinToString()}")
                JSONObject().put("topic", topic).put("guide", text.trim())
            },
            Command(
                name = "muserooms.health",
                description = "Report muse-gadget-android sdk_version, uptime, JVM memory usage, and Hey Muse wake-word status on Echo Show 5.",
            ) { params -> invokeGuarded("muserooms.health", params) },
            Command(
                name = "muserooms.update",
                description = "The Muse Rooms app version, whether a newer one is out on GitHub, and the automatic update time. With install=true, updates now: it installs after this call ends, then the app restarts. Install only when the owner asks.",
                optional = mapOf("install" to Parameter(JsonType.BOOLEAN, "true to update now (the owner asked).")),
                timeoutMs = 60_000L,
            ) { params ->
                val found = AppUpdater.check()
                val result = JSONObject()
                    .put("current", io.github.muserooms.BuildConfig.VERSION_NAME).put("current_date", io.github.muserooms.BuildConfig.BUILD_DATE)
                    .put("available", found?.version ?: JSONObject.NULL).put("available_date", found?.date ?: JSONObject.NULL)
                    .put("automatic", if (AppUpdater.autoOn.value) "daily at %d:00".format(AppUpdater.autoHour.value) else "off")
                if (params.optBoolean("install", false)) {
                    if (found == null) return@Command result.put("installing", false).put("note", "already the latest version")
                    if (!AppUpdater.canUpdate()) throw CommandFailure("unavailable", "This build cannot update itself (only the release APK installed as the device owner can)")
                    updateAppAsync()
                    result.put("installing", true).put("note", "installs when this call ends; the app then restarts")
                }
                result
            },
            Command(
                name = "display.card",
                description = "Pin or clear a short text note on the Echo Show 5 home screen. It shows as a memo card at the front of the left widget stack until cleared. For richer or daily content (news, weather), make a widget and a notice instead (muserooms.guide topics widgets, notices).",
                required = mapOf(
                    "text" to Parameter(JsonType.STRING, "Note text to pin on screen, or empty string to clear."),
                ),
            ) { params -> invokeGuarded("display.card", params) },
            Command(
                name = "audio.set_volume",
                description = "Set media volume to the nearest supported step. Zero mutes playback.",
                required = percentParam,
            ) { params -> invokeGuarded("audio.set_volume", params) },
            Command(
                name = "display.set_brightness",
                description = "Set manual system brightness. Zero means minimum, not screen off. Night dim still overrides brightness outside calls.",
                required = percentParam,
            ) { params -> invokeGuarded("display.set_brightness", params) },
        ) + chatCommands(session, ownerKey) + RoomControls.commands(session) {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + WidgetControls.commands(session, ran = ::museRanQuick) {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + NoticeControls.commands {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + SpaceControls.commands {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + BrowserControls.commands {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + QuickActions.commands {
            if (store?.matchesPairing(ownerKey) != true) throw CommandFailure("unpaired", "unpaired")
        } + MediaControls.descriptions.map { (name, description) ->
            Command(name = name, description = description, required = MediaControls.required[name].orEmpty()) { params ->
                invokeGuarded(name, params)
            }
        }
    }

    internal suspend fun dispatchDeviceCommand(name: String, params: JSONObject, ownerKey: String): JSONObject {
        MuseBusy.mark()
        if (commandPermissions.isPending(name, ownerKey, SystemClock.elapsedRealtime())) {
            throw CommandPermissions.pendingError()
        }
        return try {
            executeDeviceCommand(name, params, ownerKey).also { museRanQuick(name) }
        } catch (e: CommandFailure) {
            if (e.code != CommandPermissions.REQUIRED) throw e
            val requested = withContext(Dispatchers.Main.immediate) {
                if (store?.matchesPairing(ownerKey) != true) {
                    CommandFailure("unpaired", "unpaired")
                } else {
                    commandPermissions.request(name, params, ownerKey, SystemClock.elapsedRealtime())
                }
            }
            throw requested
        }
    }

    private val deviceCommands = DeviceCommandHandler(_state, { store }, { appContext }, ::closeSoundPlayer, ::savePinned)

    internal fun executeDeviceCommand(
        name: String,
        params: JSONObject,
        ownerKey: String? = null,
        onBeforeStateUpdateForTest: (() -> Unit)? = null,
    ): JSONObject = deviceCommands.executeDeviceCommand(name, params, ownerKey, onBeforeStateUpdateForTest)

    private fun isNetworkOnline(): Boolean {
        val ctx = appContext ?: return false
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/** The Echo's mic mute switch (amazon-gating), read straight from sysfs where the device has it. */
internal object MicGate {
    private val file = File("/sys/devices/platform/amazon-gating/state")
    private var checkedAt = 0L
    private var last: Boolean? = null

    /** True when muted, false when not, null when this device has no readable switch. */
    fun muted(now: Long): Boolean? {
        if (now - checkedAt < 300L) return last
        checkedAt = now
        val next = runCatching { file.readText().trim() == "1" }.getOrNull()
        if (next != last && last != null) android.util.Log.i("EchoMuse", "Mic switch state now ${if (next == true) "muted" else "on"}")
        last = next
        return last
    }
}

class EchoMuseService : Service() {
    override fun dump(fd: java.io.FileDescriptor, writer: java.io.PrintWriter, args: Array<out String>) {
        CallDiagnostics.snapshot().forEach { writer.println(it) }
    }

    companion object {
        const val CHANNEL_ID = "echomuse_resident"
        const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, EchoMuseService::class.java)
            context.startForegroundService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        EchoMuseRuntime.initialize(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        EchoMuseRuntime.initialize(this)
        EchoMuseRuntime.refreshPermissions()
        return START_STICKY
    }

    override fun onDestroy() {
        EchoMuseRuntime.closeSoundPlayer()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        createNotificationChannel()
        if (android.os.Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        }
        EchoMuseRuntime.onConfigurationChanged()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_content_text))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }
}

class AdminCommandReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SET_TOKEN = "io.github.muserooms.ACTION_SET_TOKEN"
        const val ACTION_START_PAIRING = "io.github.muserooms.ACTION_START_PAIRING"
        const val ACTION_STOP_PAIRING = "io.github.muserooms.ACTION_STOP_PAIRING"
        const val ACTION_START_CALL = "io.github.muserooms.ACTION_START_CALL"
        const val ACTION_HANGUP = "io.github.muserooms.ACTION_HANGUP"
        const val ACTION_TOGGLE_WAKEWORD = "io.github.muserooms.ACTION_TOGGLE_WAKEWORD"

        internal fun startCall(intent: Intent, start: (String?) -> Boolean): Boolean {
            if (!intent.hasExtra("thread_id")) return start(null)
            val threadId = intent.getStringExtra("thread_id")?.takeIf { it.isNotBlank() } ?: return false
            return start(threadId)
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        EchoMuseRuntime.initialize(context)
        when (act) {
            ACTION_SET_TOKEN -> {
                val tok = intent.getStringExtra("token") ?: ""
                val res = EchoMuseRuntime.setSdkToken(tok)
                resultCode = if (res.isSuccess) 0 else 1
                resultData = if (res.isSuccess) {
                    "OK: ${EchoMuseRuntime.state.value.sdkTokenFingerprint}"
                } else {
                    "ERROR: ${res.exceptionOrNull()?.message}"
                }
            }
            ACTION_START_PAIRING -> {
                EchoMuseRuntime.openSetupStep(2)
                EchoMuseRuntime.startBlePairing(force = intent.getBooleanExtra("force", false))
                val state = EchoMuseRuntime.state.value
                resultCode = if (state.pairingWindowOpen) 0 else 1
                resultData = if (state.pairingWindowOpen) "OK: BLE advertising as ${state.bleName}" else state.pairingStatusText
            }
            ACTION_STOP_PAIRING -> {
                EchoMuseRuntime.stopBlePairing()
                resultCode = 0
                resultData = "OK: stopped"
            }
            ACTION_START_CALL -> {
                val started = startCall(intent) { EchoMuseRuntime.startVoiceCall(threadId = it) }
                resultCode = if (started) 0 else 1
                resultData = if (started) "OK: starting call" else "ERROR: invalid thread_id or call unavailable"
            }
            ACTION_HANGUP -> {
                EchoMuseRuntime.hangupCall()
                resultCode = 0
                resultData = "OK: hangup"
            }
            "io.github.muserooms.ACTION_KIOSK_ON" -> {
                resultData = io.github.muserooms.kiosk.Kiosk.turnOn(context)
                resultCode = if (resultData.startsWith("OK")) 0 else 1
            }
            "io.github.muserooms.ACTION_KIOSK_OFF" -> {
                resultData = io.github.muserooms.kiosk.Kiosk.turnOff(context)
                resultCode = if (resultData.startsWith("OK")) 0 else 1
            }
            "io.github.muserooms.ACTION_KIOSK_REMOVE_OWNER" -> {
                resultData = io.github.muserooms.kiosk.Kiosk.removeOwner(context)
                resultCode = if (resultData.startsWith("OK")) 0 else 1
            }
            ACTION_TOGGLE_WAKEWORD -> {
                val next = !EchoMuseRuntime.state.value.wakeWordEnabled
                EchoMuseRuntime.setWakeWordEnabled(next)
                resultCode = 0
                resultData = "OK: wakeWordEnabled=$next"
            }
            "io.github.muserooms.ACTION_SCENE_ACTION" -> {
                val name = intent.getStringExtra("name") ?: ""
                resultData = RoomControls.playLocally(name)
                resultCode = if (resultData.startsWith("OK")) 0 else 1
            }
            "io.github.muserooms.ACTION_SHOW_WIDGET" -> {
                // adb check without Muse: --es name <widget> [--ei minutes N]; 0 minutes hides it.
                resultData = WidgetControls.showLocally(intent.getStringExtra("name") ?: "", intent.getIntExtra("minutes", 10))
                resultCode = if (resultData.startsWith("OK")) 0 else 1
            }
            "io.github.muserooms.ACTION_SEND_NOTICE" -> {
                // adb check without waiting for the time: --es name <notice>.
                val n = NoticeControls.forTest(intent.getStringExtra("name") ?: "")
                if (n == null) { resultData = "ERROR: no such notice"; resultCode = 1 }
                else { EchoMuseRuntime.sendNoticeNow(n); resultData = "OK: sending ${n.name}"; resultCode = 0 }
            }
            "io.github.muserooms.ACTION_WAKE_TEST" -> {
                // Debug builds only: feeds cache/<file> (24 kHz mono 16-bit WAV) to a fresh detector.
                if (!io.github.muserooms.BuildConfig.DEBUG) { resultCode = 1; resultData = "ERROR: debug builds only"; return }
                val f = java.io.File(context.cacheDir, intent.getStringExtra("file") ?: "mic.wav")
                val sens = runCatching { io.github.muserooms.muse.wakeword.WakeSensitivity.valueOf(intent.getStringExtra("sensitivity") ?: "DEFAULT") }
                    .getOrDefault(io.github.muserooms.muse.wakeword.WakeSensitivity.DEFAULT)
                resultData = runCatching {
                    val b = f.readBytes()
                    val pcm = java.nio.ByteBuffer.wrap(b, 44, b.size - 44).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    val all = ShortArray(pcm.remaining()).also { pcm.get(it) }
                    val det = io.github.muserooms.muse.wakeword.WakeWordDetector(sens)
                    var hits = 0; var peak = 0f
                    try {
                        var i = 0
                        while (i < all.size) {
                            val n = minOf(480, all.size - i)
                            if (det.feed(all.copyOfRange(i, i + n), n)) { hits++; det.reset() }
                            peak = maxOf(peak, det.takePeakScore())
                            i += n
                        }
                    } finally { det.close() }
                    "OK: hits=$hits peak=${"%.2f".format(peak)} samples=${all.size} ($sens)"
                }.getOrElse { "ERROR: ${it.message}" }
                resultCode = 0
            }
            "io.github.muserooms.ACTION_MIC_TAP" -> {
                // Debug builds only: writes the last 8 s the wake word detector heard to cache/mic.wav.
                if (!io.github.muserooms.BuildConfig.DEBUG) { resultCode = 1; resultData = "ERROR: debug builds only"; return }
                val bytes = MicTap.writeWav(java.io.File(context.cacheDir, "mic.wav"))
                MicTap.clear()
                resultData = "OK: $bytes bytes"
                resultCode = 0
            }
            "io.github.muserooms.ACTION_BROWSER" -> {
                // Debug builds only: Muse's browser actions from adb, to check them without Muse.
                // --es op read|click|type|scroll|back, --ei id N, --es text T, --ez submit true, --es direction down
                if (!io.github.muserooms.BuildConfig.DEBUG) { resultCode = 1; resultData = "ERROR: debug builds only"; return }
                val params = JSONObject()
                intent.extras?.keySet()?.filter { it != "op" }?.forEach { k -> params.put(k, intent.extras?.get(k)) }
                val pending = goAsync()
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
                    try {
                        val r = BrowserControls.perform(intent.getStringExtra("op") ?: "read", params)
                        pending.resultCode = 0
                        pending.resultData = r.toString().take(6000)
                    } catch (e: Exception) {
                        pending.resultCode = 1
                        pending.resultData = "ERROR: ${e.message}"
                    } finally { pending.finish() }
                }
            }
            "io.github.muserooms.ACTION_OPEN_MUSE" -> {
                // adb check without Muse: --es url <address, muse.ai path or words>, or --ez close true.
                if (intent.getBooleanExtra("close", false)) {
                    SpaceControls.close()
                    resultData = "OK: closed"
                } else {
                    val url = runCatching { SpaceControls.resolve(intent.getStringExtra("url") ?: "") }.getOrNull()
                    if (url == null) { resultCode = 1; resultData = "ERROR: http(s) pages only"; return }
                    SpaceControls.show(url)
                    resultData = "OK: $url"
                }
                resultCode = 0
            }
            "io.github.muserooms.ACTION_CHECK_UPDATE" -> {
                // Checks GitHub Releases now; --ez install true also installs a valid newer version.
                val install = intent.getBooleanExtra("install", false)
                val pending = goAsync()
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    try {
                        pending.resultData = "OK: " + if (install) EchoMuseRuntime.updateApp()
                            else AppUpdater.check()?.let { "found ${it.version}" } ?: "up to date"
                        pending.resultCode = 0
                    } catch (e: Exception) {
                        pending.resultCode = 1
                        pending.resultData = "ERROR: ${e.message}"
                    } finally { pending.finish() }
                }
            }
            "io.github.muserooms.ACTION_RESET_PIN" -> {
                // For an owner who forgot the settings PIN: needs ADB, like every action here.
                OwnerPin.of(context).clear()
                resultCode = 0
                resultData = "OK: settings PIN removed"
            }
            "io.github.muserooms.ACTION_PREVIEW_LOCALE" -> {
                // Debug builds only: --es locale en|ja (empty: the device's). The app restarts to apply it.
                if (!io.github.muserooms.BuildConfig.DEBUG) { resultCode = 1; resultData = "ERROR: debug builds only"; return }
                val tag = intent.getStringExtra("locale").orEmpty()
                PreviewLocale.set(context, tag)
                resultCode = 0
                resultData = "OK: locale=${tag.ifEmpty { "device" }}; the app restarts"
                // The language is read when the app starts: end the process; the home screen brings it back.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 500)
            }
            "io.github.muserooms.ACTION_PREVIEW_UI" -> {
                val mode = intent.getStringExtra("mode") ?: "reset"
                EchoMuseRuntime.applyUiPreview(mode)
                resultCode = 0
                resultData = "OK: preview=$mode"
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // After a boot, and after an update replaced the app (the old process is gone).
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED || intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            EchoMuseService.start(context)
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }
}
