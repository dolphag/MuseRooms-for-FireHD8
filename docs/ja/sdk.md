# 使っている muse-gadget-android

Muse のガジェット SDK は、[ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) を使っています（MIT ライセンス）。[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android) の fork で、単体で使える SDK として整えてあります。

SDK のことは、SDK の repo の文書を見てください。

| 文書 | 中身 |
| --- | --- |
| [README（日本語）](https://github.com/ttsuru/muse-gadget-android/blob/main/docs/ja/README.md) | 概要、導入 |
| [guide.md](https://github.com/ttsuru/muse-gadget-android/blob/main/docs/ja/guide.md) | 使い方 |
| [protocol-spec.md](https://github.com/ttsuru/muse-gadget-android/blob/main/docs/ja/protocol-spec.md) | Meta 公式の仕様のまとめ |
| [conformance.md](https://github.com/ttsuru/muse-gadget-android/blob/main/docs/ja/conformance.md) | SDK が公式とどこまで同じか |
| [fork-changes.md](https://github.com/ttsuru/muse-gadget-android/blob/main/docs/ja/fork-changes.md) | 本家からの変更、名前の変更、本家の新しいバージョンの取り込み方 |

このアプリが公式とどこが違うかは [muse-sdk-gaps.md](muse-sdk-gaps.md) にあります。

## このアプリでの使い方

- 接続は SDK の `GadgetService` に任せています。アプリの方針は `ServicePolicy` で渡しています：眠った VM を起こさない（会話を始めたときと、お知らせを送るときだけ起こす）、`vm_state: SUSPENDED` の VM にはつながない、ネットワークがない間は待つ。
- Wi-Fi が戻ったときや、ペアリングが済んだときは `retryNow()`、画面のタップや、送れていない会話の終了を送るときは `reconnect()` を使っています。
- 持ち主のデータとして、部屋の場面（`room`）、ウィジェット（`widgets`）、お知らせ（`notices.json`）を `GadgetStateStore` に渡しています。ペアリングがなくなると消えます。
- クラッシュの報告は使っていません（既定で送りません）。

## 取ってくるしくみ

SDK は [JitPack](https://jitpack.io/#ttsuru/muse-gadget-android) から取ってきます。ふつうにビルドするだけで、ほかに用意するものはありません。

- 使うバージョンは [gradle/libs.versions.toml](../../gradle/libs.versions.toml) の `museGadget` に書いてあります（例：`v0.4.0`）。
- JitPack からは `com.github.ttsuru.muse-gadget-android` のものだけを取るように、[settings.gradle.kts](../../settings.gradle.kts) で絞っています。
- 端末の「状態」画面などに出す SDK のバージョンも、同じ値から作っています。

## SDK のバージョンを上げるとき

1. SDK の repo で `main` にコミットし、`vX.Y.Z` のタグを打って push します。
2. `https://jitpack.io/api/builds/com.github.ttsuru/muse-gadget-android/vX.Y.Z` を開き、`"status" : "ok"` になるのを待ちます。初めて開いたときにビルドが始まります。
3. このアプリの `gradle/libs.versions.toml` の `museGadget` を新しいタグにして、ビルドとテストをします。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## 手元の SDK でビルドするとき

SDK を直しながらアプリで試すときは、JitPack を使わずに、手元の SDK の checkout からビルドできます。`local.properties` に SDK のフォルダを書きます。

```properties
museGadgetSdkDir=../muse-gadget-android
```

一回だけなら `./gradlew -PmuseGadgetSdkDir=../muse-gadget-android :app:assembleDebug` でも同じです。ビルドのはじめに「Using the Muse gadget SDK from …」と出れば、手元の SDK を使っています。書いた行を消せば JitPack に戻ります。

SDK の checkout には、SDK 側の `local.properties`（Android SDK の場所）も要ります。アプリ側と同じ内容で作ってください。
