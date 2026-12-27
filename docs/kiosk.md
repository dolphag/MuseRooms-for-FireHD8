# Make it a dedicated machine (kiosk)

[日本語](ja/kiosk.md)

Steps to make the Echo Show a machine only for Muse. Only MuseRooms shows on the screen, and you cannot move to other apps or the Android home screen. None of these steps are required. Do only the ones you need.

First install MuseRooms with the steps in [install.md](install.md).

## 1. Make MuseRooms the device owner

This is the core of the kiosk. When MuseRooms is the device owner (the app that manages the device), MuseRooms does the following:

- Locks the screen to MuseRooms (you can still move to the Android Settings app).
- Makes MuseRooms the home app.
- Hides the status bar, notifications, the lock screen and the power menu.
- Blocks factory reset, safe mode, adding and switching users, and allowing apps from unknown sources in the Android settings. ADB still works.

You can make an app the device owner only when the device has no accounts (Google or others). If there is an account, the command below fails.

```sh
adb shell dpm set-device-owner io.github.muserooms/.kiosk.KioskAdminReceiver
adb shell am start -n io.github.muserooms/io.github.muserooms.ui.MainActivity
```

You can open the Android settings from "Android settings" in MuseRooms's settings. Use it for things like Wi-Fi settings.

## 2. Turn off the standard launcher

If the standard Android launcher is installed, the app switcher comes to the front when MuseRooms stops for a moment (when you reinstall it, for example). If you turn the launcher off, MuseRooms comes back right away.

```sh
adb shell pm disable-user --user 0 com.android.launcher3
```

To undo this, run `adb shell pm enable com.android.launcher3`.

## 3. System settings

The steps from here change the device's system area. You need to turn on "Rooted debugging" in Developer options so that `adb root` works. You build the overlay APKs by cloning the repository and running the scripts in `device/` (you need the Android SDK build-tools). If you set up the device again, do these steps again.

| What to do | What it does | Steps |
| --- | --- | --- |
| Remove the bars at the top and bottom edges | Stops the empty status bar and navigation bar from showing when you swipe from an edge | "Remove the bars at the top and bottom edges" in [top-button.md](top-button.md) |
| Sleep the screen with the top button | A short press on the top mic button puts the screen to sleep | "Device setup" in [top-button.md](top-button.md) |
| Hide the Android volume panel | When you change the volume from your phone, only MuseRooms's volume display shows | [bluetooth-music.md](bluetooth-music.md) |
| Receive album art | Lets the now-playing card show album art for music from your phone | [bluetooth-music.md](bluetooth-music.md) |
| Update WebView | Checks and then replaces the WebView that widgets and the browser use | The WebView section in [security.md](security.md) |

The "Connect automatically" setting (the Echo Show asks the device you set to connect) works only when MuseRooms is installed as a system app. For how to install it that way, see [phone-gate.md](phone-gate.md#install-as-a-system-app).

## Pause or stop the kiosk

You can stop the kiosk only over ADB. You cannot stop it from the screen.

| What to do | Value to pass to `-a` in the command |
| --- | --- |
| Pause it (stays device owner) | `io.github.muserooms.ACTION_KIOSK_OFF` |
| Start it again | `io.github.muserooms.ACTION_KIOSK_ON` |
| Stop it for good (removes the device owner) | `io.github.muserooms.ACTION_KIOSK_REMOVE_OWNER` |

```sh
adb shell am broadcast -n io.github.muserooms/io.github.muserooms.service.AdminCommandReceiver -a io.github.muserooms.ACTION_KIOSK_OFF
```

You cannot uninstall a device owner app. Remove the device owner before you uninstall it.
