package io.github.muserooms.kiosk

import android.app.admin.DeviceAdminReceiver

/**
 * Device-admin entry point. Made device owner once with `dpm set-device-owner`.
 *
 * This class keeps its original package on purpose: Android stores the device owner by this
 * class name, and an update that moves it would drop the device owner on installed devices.
 */
class KioskAdminReceiver : DeviceAdminReceiver()
