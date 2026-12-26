# 使っている muse-gadget-android

Muse のガジェット SDK は、[ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) の `echo-muse` ブランチを使っています（MIT ライセンス）。[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android) の fork で、単体で使える SDK として整えてあります。

SDK のことは、SDK の repo の文書を見てください。

| 文書 | 中身 |
|---|---|
| [README.md](../sdk/muse-gadget-android/README.md)（英語） | 概要、導入、すぐ使える例 |
| [docs/guide.md](../sdk/muse-gadget-android/docs/guide.md) | 使い方 |
| [docs/protocol-spec.md](../sdk/muse-gadget-android/docs/protocol-spec.md) | Meta 公式の仕様のまとめ |
| [docs/conformance.md](../sdk/muse-gadget-android/docs/conformance.md) | SDK が公式とどこまで同じか |
| [docs/fork-changes.md](../sdk/muse-gadget-android/docs/fork-changes.md) | 本家からの変更、本家の新しい版の取り込み方 |

このアプリが公式とどこが違うかは [muse-sdk-gaps.md](muse-sdk-gaps.md) にあります。

## このアプリでの使い方

- 接続は SDK の `GadgetService` に任せています。アプリの方針は `ServicePolicy` で渡しています：眠った VM を起こさない（会話を始めたときと、お知らせを送るときだけ起こす）、`vm_state: SUSPENDED` の VM にはつながない、ネットワークがない間は待つ。
- Wi-Fi が戻ったときや、ペアリングが済んだときは `retryNow()`、画面のタップや、送れていない会話の終了を送るときは `reconnect()` を使っています。
- 持ち主のデータとして、部屋の場面（`room`）、ウィジェット（`widgets`）、お知らせ（`notices.json`）を `GadgetStateStore` に渡しています。
- クラッシュの報告は使っていません（既定で送りません）。

## 取ってくるとき

`sdk/muse-gadget-android/` に git submodule として置いています。`settings.gradle.kts` の `includeBuild` で、JitPack の `com.github.ttsuru.muse-gadget-android` の代わりに、このソースからビルドしたものを使います。

```sh
git clone --recurse-submodules https://github.com/ttsuru/echo-muse
# クローン済みなら
git submodule update --init
```

`sdk/muse-gadget-android/local.properties`（Android SDK の場所）は git に入っていないので、アプリ側の `local.properties` と同じ内容で作ってください。

## SDK を直すとき

1. `sdk/muse-gadget-android/` で `echo-muse` ブランチにコミットして、fork に push する
2. echo-muse 側で、submodule が指すコミットが変わったのをコミットする

SDK のテストは `sdk/muse-gadget-android/` で `../../gradlew -p . test --continue` で走らせます。
