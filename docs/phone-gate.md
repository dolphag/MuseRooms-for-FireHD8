# Talk only while the device you set is connected

[日本語](ja/phone-gate.md)

This setting lets you start a conversation only while a device you set, such as a phone or tablet, is connected to the Echo Show over Bluetooth. If you take the device with you when you go out, nobody can talk to the Echo Show left at home.

It is off by default. When it is off, you can talk at any time, as before.

## How to set it up

1. In the settings, turn on "Talk only while the device you set is connected". If you have not set a device yet, a screen to choose one opens.
2. If your device is not in the list, press "Bluetooth settings". On the screen that opens, press "Pair new device". The Echo Show is visible to your device only while this screen is open.
3. In your device's Bluetooth settings, choose the Echo Show ("Echo Show 5-…") and pair. Check that both screens show the same number, then press "Pair" on both.
4. Go back to MuseRooms's settings, tap the "Device" row, and choose the device you paired.

The "Device" row shows the name of the device you set and whether it is connected now. If you turn the switch off, the device you set stays. Turn it on again and you can use it without choosing again.

## How it behaves

While the switch is on and the device is not connected, a conversation does not start, whether you say "Hey Muse" or tap the screen. The standby screen shows "The device you set is not connected". If you try to start a conversation, the edge of the screen flashes red once and fades after about a second and a half. If the Echo Show's Bluetooth is off, the app treats the device as not connected.

If the device goes away during a conversation, the conversation ends. The log records `call phone_away`. When the device connects again, you can talk right away.

## Notes

Here, "connected" means that the device's audio (A2DP), media control (AVRCP) or phone call (HFP) profile is connected. None of them can connect without the pairing key. HFP counts only on an Echo Show where it is turned on; LineageOS 18.1 has it off. A plain Bluetooth link (ACL) alone does not count as connected. An ACL link is made before authentication, so another machine copying the device's address could make one. The Echo Show can act as a speaker on the A2DP receiving side, so the device connects to it as an audio device.

So while connected, the sound of music or video on your device may come out of the Echo Show. On Android, you can choose the audio output in the settings for that device. On iPhone and iPad, choose the output again in Control Center. You can also control music playing on the Echo Show through Muse ([bluetooth-music.md](bluetooth-music.md)).

## Connect automatically

If you turn on "Connect automatically" in the settings, the Echo Show tries to connect to the device you set every 30 seconds while it is not connected. This is because an iPhone sometimes does not connect to the Echo Show on its own when you turn Bluetooth back on or come back home. It is off by default.

The Echo Show asks for music (A2DP), and for phone calls (HFP) where they are turned on. It does not ask for the phone's Bluetooth tethering (PAN): that connection would take over from Wi-Fi and use the phone's mobile data.

Android lets only apps built into the system ask other machines to connect. So this feature works only when MuseRooms is installed as a system app. If it is not and you try to turn it on, the app tells you so.

### Install as a system app

`scripts/install-system-app.sh` installs MuseRooms as a system app. It needs a userdebug build that allows `adb root`, such as the LineageOS 18.1 build for this device. The APK must be signed with the same certificate as the MuseRooms already installed; the script checks this, so your settings and pairing stay.

```sh
scripts/install-system-app.sh muse-rooms-v0.2.2.apk
```

The script adds three files to `/system` and restarts the Echo Show:

- `/system/priv-app/MuseRooms/MuseRooms.apk`: the app.
- `/system/etc/permissions/privapp-permissions-muserooms.xml`: grants `BLUETOOTH_PRIVILEGED`, the permission for asking other machines to connect.
- `/system/etc/sysconfig/muserooms-hiddenapi.xml`: lets MuseRooms, and only MuseRooms, use the Bluetooth methods that Android 11 keeps out of the public SDK.

This build of LineageOS does not start if a system app asks for a privileged permission that is not listed. The script stops before changing anything if the APK asks for any privileged permission other than `BLUETOOTH_PRIVILEGED`. It also stops while a call is in progress.

After the restart, if `adb shell dumpsys package io.github.muserooms | grep "BLUETOOTH_PRIVILEGED: granted=true"` prints a line, it worked. Updates from the app's own update check install as before.

To make it an ordinary app again, run `scripts/install-system-app.sh --revert`. It installs the same APK as an ordinary app first, so your settings stay, then removes the three files and restarts.

Within Bluetooth range (about the size of a house), the connection does not drop even if the device is in another room.

The name and address of the device you set are stored as Echo Show app settings. They are not removed when you unpair from Muse.
