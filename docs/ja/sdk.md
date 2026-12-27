# 使っているmuse-gadget-android

MuseのガジェットSDKには、[muserooms/muse-gadget-android](https://github.com/muserooms/muse-gadget-android)（MITライセンス）を使っています。[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android)のフォークで、単体で使えるSDKとして整備したものです。

SDK自体の説明は、SDKのリポジトリの文書を参照してください。

| 文書 | 内容 |
| --- | --- |
| [README（日本語）](https://github.com/muserooms/muse-gadget-android/blob/main/docs/ja/README.md) | 概要、導入 |
| [guide.md](https://github.com/muserooms/muse-gadget-android/blob/main/docs/ja/guide.md) | 使い方 |
| [protocol-spec.md](https://github.com/muserooms/muse-gadget-android/blob/main/docs/ja/protocol-spec.md) | Meta公式の仕様のまとめ |
| [conformance.md](https://github.com/muserooms/muse-gadget-android/blob/main/docs/ja/conformance.md) | SDKが公式とどこまで一致しているか |
| [fork-changes.md](https://github.com/muserooms/muse-gadget-android/blob/main/docs/ja/fork-changes.md) | フォーク元からの変更、名前の変更、フォーク元の新しいバージョンの取り込み方 |

このアプリが公式と異なる点は、[muse-sdk-gaps.md](muse-sdk-gaps.md)にまとめています。

## このアプリでのSDKの使い方

Museとの接続は、SDKの`GadgetService`が担当します。アプリの方針は`ServicePolicy`で渡しています。渡している方針は次の3つです。

- 眠っているVMは起こさない。起こすのは、会話を始めるときと、お知らせを送るときだけ
- `vm_state: SUSPENDED`のVMには接続しない
- ネットワークがない間は待つ

Wi-Fiが戻ったときと、ペアリングが完了したときは`retryNow()`を呼びます。画面をタップしたときと、送れていない会話の終了を送るときは`reconnect()`を呼びます。

持ち主のデータとして、部屋の場面（`room`）、ウィジェット（`widgets`）、お知らせ（`notices.json`）を`GadgetStateStore`に渡しています。これらはペアリングがなくなると消えます。

クラッシュレポートの機能は使っていません。初期設定では送信しません。

## SDKの取得

SDKは[JitPack](https://jitpack.io/#muserooms/muse-gadget-android)から取得します。通常のビルドだけで取得されるので、ほかに準備は要りません。

使うバージョンは、[gradle/libs.versions.toml](../../gradle/libs.versions.toml)の`museGadget`に書いてあります（例: `v0.8.0`）。JitPackから取得するのは`com.github.muserooms.muse-gadget-android`だけになるよう、[settings.gradle.kts](../../settings.gradle.kts)で制限しています。端末の「状態」画面などに表示するSDKのバージョンも、この値から作っています。

## SDKのバージョンを上げる手順

1. SDKのリポジトリで`main`にコミットし、`vX.Y.Z`のタグを付けてpushします。
2. `https://jitpack.io/api/builds/com.github.muserooms/muse-gadget-android/vX.Y.Z`を開き、`"status" : "ok"`になるまで待ちます。ビルドは、このURLを初めて開いたときに始まります。
3. このアプリの`gradle/libs.versions.toml`で`museGadget`を新しいタグに変えます。
4. SDKのファイルのSHA-256を[gradle/verification-metadata.xml](../../gradle/verification-metadata.xml)に書き込み、ビルドとテストを実行します。古いバージョンの`<component>`は消してください。

```sh
./gradlew --write-verification-metadata sha256 :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

書き込まなかった場合、ビルドは「Dependency verification failed」で止まります。DependabotはSDKのバージョンを上げません（`.github/dependabot.yml`で除外しています）。

## 手元のSDKでビルドする

SDKを修正しながらアプリで試すときは、JitPackを使わず、手元にcheckoutしたSDKからビルドできます。`local.properties`にSDKのフォルダを指定してください。

```properties
museGadgetSdkDir=../muse-gadget-android
```

1回だけなら、`./gradlew -PmuseGadgetSdkDir=../muse-gadget-android :app:assembleDebug`でも同じ結果になります。ビルドの最初に「Using the Muse gadget SDK from …」と表示されれば、手元のSDKが使われています。追加した行を消すと、JitPackからの取得に戻ります。

SDKのcheckoutにも、SDK側の`local.properties`（Android SDKの場所）が必要です。アプリ側と同じ内容で作成してください。
