# The button on top of the device (sleep button)

[日本語](ja/top-button.md)

Muse Rooms uses the mic button on top of the Echo Show 5 as a button that puts the screen to sleep.

## How it works

| Action | What happens |
| --- | --- |
| Short press | The sleep screen shows, whether the mic is on or muted. Short press again or tap the screen to wake it. |
| Long press | The hardware cuts the mic, and the light on top turns red. This is what the device itself does. The app does not change it. |

On the sleep screen, the app plays the video of Muse sleeping (`sleeping`), hides the clock and widgets, and dims the screen. While it sleeps, it does not listen for "Hey Muse".

Only a long press actually turns the mic on or off. If you short press while the mic is off, the light goes out but the mic stays off. The device works this way so that you can keep the mic off without the red light on. The app then switches to the sleep screen, so the device sleeps with the mic off. When the sleep screen and mute overlap, the sleep screen display wins. If the mic is still off when you wake from the sleep screen, the logo shows a quiet gray slash.

While the mic is off, the screen shows no explanation. Only the Muse logo at the top left gets a slash. The slash is red while the light is red, and gray when you have turned the light off. Right after muting, the edge of the screen flashes red for a moment. If you try to talk while the mic is off, the app points to the button and shows "Hold to turn the mic on".

The app treats the mic as muted when the device's mic state file (`/sys/devices/platform/amazon-gating/state`) says it is muted, or when the mic sends complete silence. The mic can be off even when the light is out, so the app also uses silence to decide.

## How it is built

Inside the device, this button is an input device named `gating`. Each press sends the power key (KEY_POWER), so on its own it turns the screen off and locks it.

So we put a key layout file in place that makes it send F12 instead of the power key. The app receives F12 and decides what to do from how long the button was held. A press shorter than 0.8 seconds counts as "sleep".

## Device setup

This setup is not part of the app's repository. You do it on the device. If you set up the device again, do it again.

1. Turn on "Rooted debugging" in Developer options.
2. Run the commands below, then restart the device.

```sh
adb root
adb shell 'mkdir -p /data/system/devices/keylayout &&
  printf "key 116   F12\n" > /data/system/devices/keylayout/gating.kl &&
  chown -R system:system /data/system/devices &&
  chmod 775 /data/system/devices /data/system/devices/keylayout &&
  chmod 644 /data/system/devices/keylayout/gating.kl &&
  restorecon -R /data/system/devices'
adb reboot
```

To check that the setting took effect, run `adb shell dumpsys input | grep -A3 gating`. If it shows `KeyLayoutFile: /data/system/devices/keylayout/gating.kl`, it took effect.

To undo it, delete this file and restart the device.

## Turn off the standard launcher

Muse Rooms is registered as the device's home app. But if the standard Android launcher (`com.android.launcher3`) is installed, the app switcher comes to the front when Muse Rooms stops for a moment. This happens when you reinstall the app, for example.

This device is used as a dedicated machine, so we turn off the standard launcher. With it turned off, Muse Rooms restarts right away even if it stops.

```sh
adb shell pm disable-user --user 0 com.android.launcher3
```

To undo this, run `adb shell pm enable com.android.launcher3`.

## Remove the bars at the top and bottom edges

Even in full screen, swiping from the top or bottom edge makes Android's status bar and navigation bar show for a moment as empty bars. The app cannot stop this, so we set the bar heights to 0 on the system side.

| Bar | How |
| --- | --- |
| Top (status bar) | Put an overlay that sets the height to 0 (`device/nobars-overlay/`) in `/system/product/overlay/MuseRoomsNoBars/`. |
| Bottom (navigation bar) | The gesture navigation overlay takes priority, so the overlay above alone does not remove it. Turn off LineageOS's "Navigation hint" setting, which turns on the overlay that LineageOS already has for setting the bottom bar height to 0 (nohint). |

```sh
device/nobars-overlay/build.sh /tmp/nobars        # builds MuseRoomsNoBars.apk
adb root
adb push /tmp/nobars/MuseRoomsNoBars.apk /data/local/tmp/
adb shell 'mount -o rw,remount / &&
  rm -rf /system/product/overlay/EchoMuseNoBars &&
  mkdir -p /system/product/overlay/MuseRoomsNoBars &&
  cp /data/local/tmp/MuseRoomsNoBars.apk /system/product/overlay/MuseRoomsNoBars/ &&
  chmod 755 /system/product/overlay/MuseRoomsNoBars &&
  chmod 644 /system/product/overlay/MuseRoomsNoBars/MuseRoomsNoBars.apk &&
  chcon -R u:object_r:system_file:s0 /system/product/overlay/MuseRoomsNoBars &&
  mount -o ro,remount /'
adb shell content insert --uri content://lineagesettings/system \
  --bind name:s:navigation_bar_hint --bind value:s:0
adb reboot
```

The `rm -rf` line removes the same overlay under its old name (`EchoMuseNoBars`), which versions before 0.2.2 used.

To check that it took effect, run `adb shell dumpsys window | grep "InsetsSource type=ITYPE_"`. If the frame height of the status bar and the navigation bar is 0, it took effect.

To undo it, delete the overlay folder, set `navigation_bar_hint` back to 1, and restart the device.
