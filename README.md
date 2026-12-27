# echo-muse

[日本語](docs/ja/README.md)

Echo Muse turns an Amazon Echo Show 5 into a Muse smart display. Say "Hey Muse" or tap the screen to talk to [Muse](https://muse.ai/) hands-free. The screen also shows live captions and Muse's avatar. The device connects to Muse directly, using the protocol of Meta's [Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk).

This repository is a fork of [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse). It targets the Echo Show 5 1st generation (codename `checkers`) running LineageOS 18.1 (Android 11), set up as a kiosk. The original targets the 2nd generation (`cronos`); for that device, see its README and [echo-muse.dev](https://echo-muse.dev/en/).

No prebuilt APKs are distributed. Build the app yourself and install it on your own device.

## Screenshots

| | |
| --- | --- |
| ![Standby screen with Muse's room](docs/images/home-en.jpg) | ![Now-playing card for music from a phone](docs/images/music-en.jpg) |
| Standby: Muse's room and the clock | Music from your phone, with Muse's music clip |
| ![A conversation with captions](docs/images/call-en.jpg) | ![The last conversation beside Muse](docs/images/talk-en.jpg) |
| A conversation with live captions | The last conversation; tap to talk |

The time, track and conversation in these screenshots are samples.

## What this fork adds

| Feature | What it does |
| --- | --- |
| Muse's room | The standby screen shows a room scene that Muse can change. Generated video clips are used as they are. |
| [Widgets](docs/ja/widgets.md) | Small panels that Muse makes and shows on the standby screen. |
| [Notices](docs/ja/notices.md) | Widgets that Muse rebuilds at a set time every day, such as a morning news summary. |
| [Top button](docs/ja/top-button.md) | A short press of the microphone button on top puts the screen to sleep. |
| [Talk only while your device is connected](docs/ja/phone-gate.md) | An optional switch: calls can start only while the phone or tablet you set is connected over Bluetooth. |
| [Bluetooth music](docs/ja/bluetooth-music.md) | Music from your phone over Bluetooth shows on a now-playing card, and Muse can play, pause, skip and read the play queue. |
| [Quick actions](docs/ja/quick-actions.md) | "Hey Muse" and then a short request ("next song", "volume down a little", "show the weather", or one you registered through Muse), in any wording or in English, runs on the device without opening the conversation. |
| Kiosk | No system bars, all settings on one screen, automatic sleep after idle time, and quick reconnection when Wi-Fi returns. |

Every change from the original is listed in [docs/ja/fork-changes.md](docs/ja/fork-changes.md) (Japanese).

The Muse Gadget SDK comes from [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android), a stand-alone fork that follows the official SDK's behaviour and names. The connection to Muse runs on its `GadgetService`.

## Repository layout

| Path | What it holds |
| --- | --- |
| `app/src/main/java/io/github/ttsuru/echomuse/service/` | The resident service: connection, calls, wake word, device commands |
| `app/src/main/java/io/github/ttsuru/echomuse/ui/` | The screen: standby, room, widgets, settings |
| `app/src/main/java/io/github/ttsuru/echomuse/screen/` | Sizes and positions from the device's screen size, also used in what Muse is told to make |
| `app/src/main/java/io/github/ttsuru/echomuse/audio/` | Chimes and audio helpers |
| `gradle/libs.versions.toml` | Versions of all dependencies, including the SDK (`museGadget`) |
| `scripts/install-webview.sh` | Verifies Google's Android System WebView against the certificate the device trusts, installs it and switches to it (`--revert` goes back) |
| `scripts/set-sdk-token.sh`, `scripts/set-sdk-token.ps1` | Register an SDK token and open BLE pairing over ADB (macOS/Linux, Windows) |
| `scripts/gpio-privacy-button.kl` | Key layout for the top button |
| `device/nobars-overlay/` | Overlay that removes the system bars |
| `docs/ja/` | Documents in Japanese |

The app follows the device language. English is the default; Japanese strings are in `res/values-ja/`.

## Build

You need Git, JDK 17 or later, and the Android SDK (`platforms;android-35`). Set `ANDROID_HOME`, or write `sdk.dir=<path>` in `local.properties`. The NDK is not needed, because the SDK's native libraries come prebuilt from JitPack.

```sh
git clone https://github.com/ttsuru/echo-muse.git
cd echo-muse
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

To build against a local checkout of the SDK instead of JitPack, put `museGadgetSdkDir=../muse-gadget-android` in `local.properties`. See [docs/ja/sdk.md](docs/ja/sdk.md).

## Install and pair

The device must already run LineageOS 18.1 with USB debugging enabled. How to unlock the Echo Show 5 1st generation is outside the scope of this repository.

```sh
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set jp.nuits.echomuse SYSTEM_ALERT_WINDOW allow
adb shell am start -n jp.nuits.echomuse/io.github.ttsuru.echomuse.ui.MainActivity
```

Sign later builds with the same key. An APK with a different signature can't be installed over the app, and uninstalling the app deletes the pairing.

1. Create an SDK token (`mgst_…`) at [gadgets.muse.ai/settings/sdk-tokens](https://gadgets.muse.ai/settings/sdk-tokens).
2. Register the token and open pairing, either from the device screen or over ADB with
   `scripts/set-sdk-token.sh --open-pairing` (macOS, Linux) or `scripts/set-sdk-token.ps1 -OpenPairing`
   (Windows). Both ask for the token with the input hidden, so it stays out of the shell history.
3. In the Muse phone app, turn on Settings > Devices > Developer mode > Allow community devices. Then add the `MuseGadget…` device shown on the screen.

4. Choose a passcode for the settings (or later).

The screen walks through these steps. After them, the standby screen appears. Say "Hey Muse" or tap the screen to talk. When an update adds a setup step, the device shows just that step once after the update.

## Documents

| Document | Contents |
| --- | --- |
| [docs/ja/README.md](docs/ja/README.md) | This README in Japanese |
| [docs/ja/user-guide.md](docs/ja/user-guide.md) | How to use it: talking, making the room videos, widgets, music (Japanese) |
| [docs/ja/security.md](docs/ja/security.md) | Security and privacy: what is sent, what is stored, known gaps (Japanese) |
| [docs/ja/widgets.md](docs/ja/widgets.md) | Widgets |
| [docs/ja/notices.md](docs/ja/notices.md) | Daily notices |
| [docs/ja/top-button.md](docs/ja/top-button.md) | The top button |
| [docs/ja/phone-gate.md](docs/ja/phone-gate.md) | Talking only while the device you set is connected |
| [docs/ja/bluetooth-music.md](docs/ja/bluetooth-music.md) | Music over Bluetooth: the now-playing card, Muse's commands and cover art |
| [docs/ja/quick-actions.md](docs/ja/quick-actions.md) | Quick actions: set phrases after "Hey Muse" |
| [CHANGELOG.md](CHANGELOG.md) | Changes in this fork, by release |
| [docs/ja/fork-changes.md](docs/ja/fork-changes.md) | Every change from nuitsjp/echo-muse |
| [docs/ja/sdk.md](docs/ja/sdk.md) | How the app takes in the SDK, and how to update it |
| [docs/ja/muse-sdk-gaps.md](docs/ja/muse-sdk-gaps.md) | Where the app differs from the official SDK |
| [docs/muse-protocol-scope.md](docs/muse-protocol-scope.md) | The SDK features the app uses, and the permissions behind device commands (from the original repository) |

## Notes

The app does not send crash reports.

Do not use the device's Wi-Fi tethering (SoftAP). This keeps the device within the rules for the 5 GHz band.

## License

This repository is licensed under [MIT](LICENSE). It also contains:

- Code from [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse), the project this fork comes from (MIT)
- The Gradle Wrapper (Apache-2.0)

Muse and its name, icon, voice, avatar and sounds belong to Meta. This app is not made or endorsed by Meta. Meta's sound and icon files are not included in this repository.

For details, see [docs/third-party-notices.md](docs/third-party-notices.md).
