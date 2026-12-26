# Third-party notices

This lists what this repository itself contains from others. Libraries that Gradle
resolves, including the Muse Gadget SDK from
[ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android), are not
listed; each carries its own license and notices.

## nuitsjp/echo-muse

This repository is a fork of [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse),
copyright (c) 2026 Atsushi Nakamura, under the [MIT License](../LICENSE). The fork's
changes are listed in [ja/fork-changes.md](ja/fork-changes.md) (Japanese).

## Gradle Wrapper

`gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` come from
[Gradle](https://github.com/gradle/gradle), Apache License 2.0.

## Muse and Meta's materials

Muse, its name, its icon, its voice, its avatar, the sounds it plays and the scenes and
pictures it makes belong to Meta Platforms, Inc. This app connects to Meta's Muse service;
it is not made or endorsed by Meta.

- The mark this repository draws is a plain five-bar wave made for this app
  (`app/src/main/res/drawable/ic_wave.xml`), not Muse's icon.
- Muse's voice, avatar, scenes and pictures reach the device from Muse while it runs.
  None of them is stored in this repository.
- Meta's files are kept out of this repository: the connect and disconnect sounds
  (`app/src/main/res/raw/earcon_*.wav`) and Muse's official icon (`app/src/debug/`).
  A build that adds them uses them on the builder's own device. The app builds without them.
