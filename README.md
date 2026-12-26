# echo-muse (checkers kiosk)

[日本語](docs/ja/README.md)

Echo Muse turns an Amazon Echo Show 5 into a Muse smart display: say "Hey Muse" or tap the screen and talk to [Muse](https://muse.ai/) hands-free, with live captions and Muse's own avatar. It speaks Meta's [Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk) protocol natively on the device.

This repository is a fork of [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse) for the **Echo Show 5 1st generation** (codename `checkers`) running LineageOS 18.1 (Android 11), set up as a kiosk. The original targets the 2nd generation (`cronos`); see its README and [echo-muse.dev](https://echo-muse.dev/en/) for that device.

No prebuilt APKs are distributed. Build it yourself and install it on your own device.

## What this fork adds

- **Muse's room**: the standby screen shows a room scene that Muse can change, with generated video clips used as they are.
- **Widgets**: small panels Muse makes and shows on the standby screen ([docs/ja/widgets.md](docs/ja/widgets.md)).
- **Notices**: widgets Muse rebuilds at a set time every day, such as a morning news summary ([docs/ja/notices.md](docs/ja/notices.md)).
- **Top button**: the microphone button on top rests the screen with a short press ([docs/ja/top-button.md](docs/ja/top-button.md)).
- **Talk only with your phone**: an optional setting lets calls start only while a chosen phone is connected over Bluetooth ([docs/ja/phone-gate.md](docs/ja/phone-gate.md)).
- **Kiosk**: no system bars, settings grouped on one screen, automatic rest after idle time, and quick reconnection when Wi-Fi returns.
- **Full list**: every change from the original is in [docs/ja/fork-changes.md](docs/ja/fork-changes.md) (Japanese).
- **SDK**: the Muse Gadget SDK comes from [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android), a stand-alone fork that follows the official SDK's behaviour and names. The connection runs on its `GadgetService`.

## Repository layout

| Path | What it holds |
| --- | --- |
| `app/src/main/java/jp/nuits/echomuse/service/` | The resident service: connection, calls, wake word, device commands |
| `app/src/main/java/jp/nuits/echomuse/ui/` | The 960×480 screen: standby, room, widgets, settings |
| `app/src/main/java/jp/nuits/echomuse/audio/` | Chimes and audio helpers |
| `gradle/libs.versions.toml` | Versions of all dependencies, including the SDK (`museGadget`) |
| `scripts/set-sdk-token.ps1` | Registers an SDK token and opens BLE pairing over ADB |
| `scripts/gpio-privacy-button.kl` | Key layout for the top button |
| `device/nobars-overlay/` | Overlay that removes the system bars |
| `docs/ja/` | Documents (Japanese) |

The app follows the device language: English by default, Japanese in `res/values-ja/`.

## Build

You need Git, JDK 17 or later, and the Android SDK (`platforms;android-35`). Set `ANDROID_HOME`, or write `sdk.dir=<path>` in `local.properties`. The NDK is not needed: the SDK's native libraries come prebuilt from JitPack.

```sh
git clone https://github.com/ttsuru/echo-muse.git
cd echo-muse
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

To build against a local checkout of the SDK instead of JitPack, put `museGadgetSdkDir=../muse-gadget-android` in `local.properties`. See [docs/ja/sdk.md](docs/ja/sdk.md).

## Install and pair

The device must already run LineageOS 18.1 with USB debugging on. Unlocking the Echo Show 5 1st generation is outside this repository.

```sh
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set jp.nuits.echomuse SYSTEM_ALERT_WINDOW allow
adb shell am start -n jp.nuits.echomuse/.ui.MainActivity
```

Keep the same signing key for later builds: an APK with a different signature can't be installed over the app, and uninstalling it deletes the pairing.

1. Create an SDK token (`mgst_…`) at [gadgets.muse.ai/settings/sdk-tokens](https://gadgets.muse.ai/settings/sdk-tokens).
2. Register it and open pairing, from the device screen or with `scripts/set-sdk-token.ps1 <token> -OpenPairing`.
3. In the Muse phone app, turn on **Settings > Devices > Developer mode > Allow community devices**, then add the `MuseGadget…` device shown on the screen.

After pairing, the standby screen appears. Say "Hey Muse" or tap the screen to talk.

## Documents

| Document | Contents |
| --- | --- |
| [docs/ja/README.md](docs/ja/README.md) | This README in Japanese |
| [docs/ja/widgets.md](docs/ja/widgets.md) | Widgets |
| [docs/ja/notices.md](docs/ja/notices.md) | Daily notices |
| [docs/ja/top-button.md](docs/ja/top-button.md) | The top button |
| [docs/ja/phone-gate.md](docs/ja/phone-gate.md) | Talking only while your phone is connected |
| [CHANGELOG.md](CHANGELOG.md) | Changes in this fork, by release |
| [docs/ja/fork-changes.md](docs/ja/fork-changes.md) | Every change from nuitsjp/echo-muse |
| [docs/ja/sdk.md](docs/ja/sdk.md) | How the app takes in the SDK, and how to update it |
| [docs/ja/muse-sdk-gaps.md](docs/ja/muse-sdk-gaps.md) | Where the app differs from the official SDK |
| [docs/muse-protocol-scope.md](docs/muse-protocol-scope.md) | The SDK features the app uses, and the permissions behind device commands (from the original repository) |

## Notes

- Crash reports are not sent.
- Do not use the device's Wi-Fi tethering (SoftAP), to stay within the rules for the 5 GHz band.

## License

[MIT](LICENSE). This repository also contains:

- Code from [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse), the project this fork comes from (MIT).
- The Gradle Wrapper (Apache-2.0).

Muse, its name, icon, voice, avatar and sounds belong to Meta. This app is not made or endorsed by Meta. Meta's sound and icon files are not in this repository.

Details: [docs/third-party-notices.md](docs/third-party-notices.md).
