package jp.nuits.echomuse.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log

/**
 * "Talk only while my phone is connected": the owner picks one Bluetooth device, and calls start only
 * while that device holds a Bluetooth connection to the Echo Show. No device picked means no gate.
 */
internal class PhoneGate {
    var address: String? = null
        private set
    var connected = false
        private set

    /** True while a phone is chosen and it is not connected. */
    val blocksTalk get() = address != null && !connected

    fun choose(address: String?, connectedNow: Boolean) {
        this.address = address?.uppercase()
        connected = address != null && connectedNow
    }

    /**
     * A connection change for [device]. Returns true when the chosen phone has just gone away, so a call
     * in progress should end.
     */
    fun onConnection(device: String, isConnected: Boolean): Boolean {
        val chosen = address ?: return false
        if (!device.equals(chosen, ignoreCase = true) || connected == isConnected) return false
        connected = isConnected
        return !isConnected
    }

    /** Bluetooth itself turned off: nothing is connected. */
    fun onBluetoothOff(): Boolean {
        val wasConnected = address != null && connected
        connected = false
        return wasConnected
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

    private companion object {
        const val TAG = "EchoMusePhone"
    }
}
