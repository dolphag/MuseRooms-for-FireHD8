# The button on top of the device (sleep button)

[日本語](ja/top-button.md)

MuseRooms uses the mic button on top of the Echo Show 5 as a button that puts the screen to sleep.

## How it works

| Action | What happens |
| --- | --- |
| Short press | The sleep screen shows, whether the mic is on or muted. Short press again or tap the screen to wake it. |
| Long press | The hardware cuts the mic, and the light on top turns red. This is what the device itself does. The app does not change it. |

On the sleep screen, the app plays the video of Muse sleeping (`sleep`), hides the clock and widgets, and dims the screen. While it sleeps, it does not listen for "Hey Muse".

Only a long press actually turns the mic on or off. If you short press while the mic is off, the light goes out but the mic stays off. The device works this way so that you can keep the mic off without the red light on. The app then switches to the sleep screen, so the device sleeps with the mic off. When the sleep screen and mute overlap, the sleep screen display wins. If the mic is still off when you wake from the sleep screen, the logo shows a quiet gray slash.

While the mic is off, the screen shows no explanation. Only the Muse logo at the top left gets a slash. The slash is red while the light is red, and gray when you have turned the light off. Right after muting, the edge of the screen flashes red for a moment. If you try to talk while the mic is off, the app points to the button and shows "Hold to turn the mic on".

The app treats the mic as muted when the device's mic state file (`/sys/devices/platform/amazon-gating/state`) says it is muted, or when the mic sends complete silence. The mic can be off even when the light is out, so the app also uses silence to decide.

## How it is built

Inside the device, this button is an input device named `gating`. Each press sends the power key (KEY_POWER), so on its own it turns the screen off and locks it.

So we put a key layout file in place that makes it send F12 instead of the power key. The app receives F12 and decides what to do from how long the button was held. A press shorter than 0.8 seconds counts as "sleep".

## Device setup

The device side is set up with [muserooms/echo](https://github.com/muserooms/echo): its `setup-kiosk.sh` (on Windows, `setup-kiosk.ps1`) maps the button to F12, turns off the standard launcher (so MuseRooms comes straight back if it stops for a moment), and removes the empty bars that show at the top and bottom edges. To do these by hand, check them or undo them, see its [manual steps](https://github.com/muserooms/echo/blob/main/docs/manual.md).
