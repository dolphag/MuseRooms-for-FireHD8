# AGENTS.md

Rules for anyone (people or coding agents) changing this repository.

## What this is

The Echo Muse Android app, for an Echo Show 5 1st generation (`checkers`) on LineageOS 18.1, used as a
kiosk. A fork of nuitsjp/echo-muse.

- `main` is the working branch. `upstream` mirrors nuitsjp's `main`; never commit to it.
- The Muse Gadget SDK is ttsuru/muse-gadget-android, taken from JitPack at the version `museGadget` in
  `gradle/libs.versions.toml`. Change the SDK in its own repository, tag it, then bump that version
  here (see `docs/ja/sdk.md`). Do not vendor or submodule it.

## Public repository

This repository is public.

- Never commit tokens (`mgst_…`, access or refresh tokens), Wi-Fi names or passwords, device serial
  numbers, local IP addresses, or e-mail addresses. Check the diff for these before every commit.
- Meta's assets stay on your machine and are never committed: the earcon sounds
  (`res/raw/earcon_*.wav`), the official icon, and `app/src/debug/`. They are listed in
  `.git/info/exclude`.

## Behaviour rules

- Follow the official Muse Gadget SDK where the app has no reason to differ. Record each difference
  and its reason in `docs/ja/muse-sdk-gaps.md`.
- Crash reports are not sent by default.
- Muse's room videos: use the generated video as it is. Do not cut the character out and composite it
  onto a background.

## The device

The owner uses the Echo Show while you work. Before `adb install`, a restart, or anything that
touches the screen, check the last `EchoMuseChat: call` line in logcat and go ahead only if it is an
end event (`user_hangup`, `idle_timeout`, `end_word`, `remote_stop`, `remote_end`, `overall_timeout`,
`failed`, `timeout`). An empty log is not a pass: take a screenshot first.

- Never flash TEE1, LK or the Preloader.
- The owner enters Wi-Fi passwords, creates SDK tokens and pairs with the Muse phone app.
- If a step on the device fails, report the state and stop. Do not keep retrying.

## Documents

- `README.md` is English. Other documents are Japanese and live in `docs/ja/`, with
  `docs/ja/README.md` as the Japanese README. (`docs/muse-protocol-scope.md` is an English document
  from the original repository.)
- Write Japanese plainly, for people: short sentences, who does what. Say "バージョン", not "版", and
  "アドバタイズ" for BLE advertising, not "広告".

## Code and commits

- Code, comments and commit messages are in English. On-screen text has English and Japanese
  (`res/values-ja/`).
- Add or update unit tests with each change. Run before committing:

  ```sh
  ./gradlew :app:testDebugUnitTest :app:assembleDebug
  ```

- Push with the GitHub CLI's credentials (a plain `git push` waits for a password):

  ```sh
  git -c credential.helper= -c 'credential.helper=!gh auth git-credential' push ttsuru main
  ```
