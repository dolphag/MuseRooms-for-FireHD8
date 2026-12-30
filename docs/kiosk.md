# Make it a dedicated machine (kiosk)

[日本語](ja/kiosk.md) · [简体中文](zh-CN/kiosk.md) · [繁體中文](zh-TW/kiosk.md)

The Echo Show can be a machine only for Muse: only MuseRooms shows on the screen, and you cannot move to other apps or the Android home screen.

When MuseRooms is the device owner (the app that manages the device), it does the following:

- Locks the screen to MuseRooms (you can still move to the Android Settings app).
- Makes MuseRooms the home app.
- Hides the status bar, notifications, the lock screen and the power menu.
- Blocks factory reset, safe mode, adding and switching users, and allowing apps from unknown sources in the Android settings. ADB still works.

You can open the Android settings from "Android settings" in MuseRooms's settings. Use it for things like Wi-Fi settings.

## Set it up

Follow [Make it a kiosk](https://github.com/muserooms/echo/blob/main/docs/kiosk.md) in muserooms/echo. It sets the device up in one command, from Windows, Mac or Linux: it installs MuseRooms, makes it the device owner, turns off the stock launcher, and on the system side sets up the top button, removes the edge bars and the Android volume panel, and turns on cover art. The device must have no accounts (Google or others). To do a step by hand or undo it, see its [manual steps](https://github.com/muserooms/echo/blob/main/docs/manual.md), which also cover installing MuseRooms as a system app and a newer WebView.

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

You cannot uninstall a device owner app. Remove the device owner before you uninstall it. To go back to ordinary Android with other apps, the standard home app has to be turned on again too: see [Go back to ordinary Android](https://github.com/muserooms/echo/blob/main/docs/manual.md#go-back-to-ordinary-android) in muserooms/echo.
