package io.github.ttsuru.echomuse.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log

/**
 * "Talk only while the device I set is connected": the owner sets one Bluetooth device and turns the
 * gate on; calls then start only while that device holds a Bluetooth connection to the Echo Show.
 * The gate is off when it is turned off or no device is set. The set device is kept while it is off.
 */
internal class PhoneGate {
    var address: String? = null
        private set
    var connected = false
        private set
    /** The owner's switch. Off keeps [address] so turning it on again needs no new choice. */
    var enabled = true

    /** True while the gate is on, a device is set and it is not connected. */
    val blocksTalk get() = enabled && address != null && !connected

    fun choose(address: String?, connectedNow: Boolean) {
        this.address = address?.uppercase()
        connected = address != null && connectedNow
    }

    /**
     * A connection change for [device]. Returns true when the set device has just gone away while the
     * gate is on, so a call in progress should end.
     */
    fun onConnection(device: String, isConnected: Boolean): Boolean {
        val chosen = address ?: return false
        if (!device.equals(chosen, ignoreCase = true) || connected == isConnected) return false
        connected = isConnected
        return enabled && !isConnected
    }

    /** Bluetooth itself turned off: nothing is connected. */
    fun onBluetoothOff(): Boolean {
        val wasConnected = address != null && connected
        connected = false
        return enabled && wasConnected
    }
}

/** A device the owner can pick: bonded to the Echo Show. */
data class BondedPhone(val address: String, val name: String)

/** Watches Bluetooth connections for [PhoneGate] and lists bonded devices. */
internal class PhoneWatcher(private val context: Context, private val onEvent: (address: String?, connected: Boolean) -> Unit) {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    onEvent(device.address, intent.action == BluetoothDevice.ACTION_ACL_CONNECTED)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF) onEvent(null, false)
            }
        }
    }

    fun start() {
        if (registered) return
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        })
        registered = true
        ensureSink()
    }

    @SuppressLint("MissingPermission")
    fun bonded(): List<BondedPhone> = try {
        BluetoothAdapter.getDefaultAdapter()?.bondedDevices.orEmpty()
            .map { BondedPhone(it.address, it.name?.takeIf(String::isNotBlank) ?: it.address) }
            .sortedBy { it.name.lowercase() }
    } catch (e: SecurityException) {
        Log.w(TAG, "cannot list bonded devices: ${e.javaClass.simpleName}")
        emptyList()
    }

    /** Whether [address] holds a Bluetooth connection now. Broadcasts keep it current after this. */
    @SuppressLint("MissingPermission")
    fun isConnected(address: String): Boolean = try {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        val device = adapter?.takeIf { it.isEnabled }?.getRemoteDevice(address.uppercase())
        // BluetoothDevice.isConnected() is not in the public SDK on Android 11, but apps may call it.
        device != null && BluetoothDevice::class.java.getMethod("isConnected").invoke(device) == true
    } catch (e: Exception) {
        Log.w(TAG, "cannot read the phone's connection: ${e.javaClass.simpleName}")
        false
    }

    @Volatile private var sink: android.bluetooth.BluetoothProfile? = null
    @Volatile private var lastFailure: String? = null
    /** Android refused the call itself (hidden API or permission); it will not change until a restart. */
    @Volatile private var refused = false

    /** Ask for the A2DP sink profile once; [connect] uses it when it is ready. */
    private fun ensureSink() {
        if (sink != null) return
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return
        adapter.getProfileProxy(context, object : android.bluetooth.BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: android.bluetooth.BluetoothProfile) { sink = proxy }
            override fun onServiceDisconnected(profile: Int) { sink = null }
        }, A2DP_SINK)
    }

    /**
     * Reach out to the phone: an iPhone does not always come back to the Echo Show on its own. Uses the
     * A2DP sink profile's connect(), which Android 11 keeps out of the public SDK. Returns whether the
     * request was taken; the connection itself shows up later as ACL_CONNECTED.
     */
    @SuppressLint("MissingPermission")
    fun connect(address: String): Boolean {
        if (refused) return false
        ensureSink()
        val proxy = sink ?: return false
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter()?.takeIf { it.isEnabled } ?: return false
            val device = adapter.getRemoteDevice(address.uppercase())
            (proxy.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, device) == true)
                .also { lastFailure = null }
        } catch (e: Exception) {
            val cause = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e
            val why = "${cause.javaClass.simpleName}: ${cause.message}"
            // Every 30 s while the phone is away: say it once, not every time.
            if (why != lastFailure) Log.w(TAG, "cannot reach out to the phone: $why")
            lastFailure = why
            if (cause is NoSuchMethodException || cause is SecurityException) {
                refused = true
                Log.i(TAG, "reaching out needs a privileged install; the phone has to connect by itself")
            }
            false
        }
    }

    private companion object {
        const val TAG = "EchoMusePhone"
        /** BluetoothProfile.A2DP_SINK, hidden in the public SDK. */
        const val A2DP_SINK = 11
    }
}
