# echo-muse（checkers のキオスク）

[English](../../README.md)

Echo Muse は、Amazon Echo Show 5 を Muse のスマートディスプレイにするアプリです。「Hey Muse」と言うか画面をタップすると、手を使わずに [Muse](https://muse.ai/) と話せます。字幕と Muse のアバターも出ます。Meta の [Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk) のプロトコルで、端末から直接 Muse につなぎます。

この repo は [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse) の fork です。**Echo Show 5 の第1世代**（コード名 `checkers`）に LineageOS 18.1（Android 11）を入れ、キオスクとして使うためのものです。本家は第2世代（`cronos`）向けです。第2世代のことは、本家の README と [echo-muse.dev](https://echo-muse.dev/) を見てください。

できあがった APK は配っていません。自分でビルドして、自分の端末に入れてください。

## この fork で足したもの

- **Muse の部屋**：待機画面に、Muse が変えられる部屋の場面を出します。生成した動画は、そのまま使います。
- **ウィジェット**：Muse が作って待機画面に出す、小さなパネルです（[widgets.md](widgets.md)）。
- **お知らせ**：毎朝のニュースのまとめのように、決まった時刻に Muse が作り直すウィジェットです（[notices.md](notices.md)）。
- **上のボタン**：本体の上のマイクのボタンを短く押すと、画面が休みます（[top-button.md](top-button.md)）。
- **スマホがあるときだけ話す**：決めたスマホが Bluetooth でつながっている間だけ、会話を始められるようにできます（[phone-gate.md](phone-gate.md)）。
- **キオスク**：システムのバーを消し、設定を1つの画面にまとめました。しばらく使わないと休み、Wi-Fi が戻るとすぐつなぎ直します。
- **一覧**：本家からの変更の全部は [fork-changes.md](fork-changes.md) にあります。
- **SDK**：Muse Gadget SDK は [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) を使います。公式の SDK の動きと名前に合わせた、単体の fork です。接続はその `GadgetService` に任せています。

## フォルダ

| 場所 | 中身 |
| --- | --- |
| `app/src/main/java/jp/nuits/echomuse/service/` | 常駐のサービス：接続、通話、ウェイクワード、端末のコマンド |
| `app/src/main/java/jp/nuits/echomuse/ui/` | 960×480 の画面：待機、部屋、ウィジェット、設定 |
| `app/src/main/java/jp/nuits/echomuse/audio/` | 合図の音と、音声の部品 |
| `gradle/libs.versions.toml` | 使うライブラリのバージョン。SDK は `museGadget` |
| `scripts/set-sdk-token.ps1` | ADB で SDK トークンを入れ、BLE のペアリングを始める |
| `scripts/gpio-privacy-button.kl` | 上のボタンのキーの割り当て |
| `device/nobars-overlay/` | システムのバーを消す overlay |
| `docs/ja/` | 文書（日本語） |

アプリの言葉は端末の言語に合わせます。英語が基本で、日本語は `res/values-ja/` にあります。

## ビルド

Git、JDK 17 以降、Android SDK（`platforms;android-35`）が要ります。`ANDROID_HOME` を設定するか、`local.properties` に `sdk.dir=<場所>` と書きます。SDK のネイティブのライブラリは JitPack からビルド済みのものが来るので、NDK は要りません。

```sh
git clone https://github.com/ttsuru/echo-muse.git
cd echo-muse
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

JitPack ではなく手元の SDK でビルドするときは、`local.properties` に `museGadgetSdkDir=../muse-gadget-android` と書きます。くわしくは [sdk.md](sdk.md) にあります。

## 入れ方とペアリング

端末に LineageOS 18.1 が入っていて、USB デバッグが有効になっている前提です。Echo Show 5 第1世代のアンロックは、この repo では扱いません。

```sh
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set jp.nuits.echomuse SYSTEM_ALERT_WINDOW allow
adb shell am start -n jp.nuits.echomuse/.ui.MainActivity
```

次からも同じ署名の鍵でビルドしてください。署名が違う APK は上書きで入れられず、アンインストールするとペアリングも消えます。

1. [gadgets.muse.ai/settings/sdk-tokens](https://gadgets.muse.ai/settings/sdk-tokens) で SDK トークン（`mgst_…`）を作ります。
2. 端末の画面か、`scripts/set-sdk-token.ps1 <トークン> -OpenPairing` でトークンを入れ、ペアリングを始めます。
3. スマホの Muse アプリで **設定 > デバイス > 開発者モード > コミュニティのデバイスを許可** をオンにし、画面に出ている `MuseGadget…` を追加します。

ペアリングが済むと待機画面になります。「Hey Muse」と言うか、画面をタップして話します。

## 文書

| 文書 | 中身 |
| --- | --- |
| [widgets.md](widgets.md) | ウィジェット |
| [notices.md](notices.md) | 毎日のお知らせ |
| [top-button.md](top-button.md) | 上のボタン |
| [phone-gate.md](phone-gate.md) | スマホがつながっている間だけ話す |
| [CHANGELOG.md](../../CHANGELOG.md) | この fork の変更の履歴（英語） |
| [fork-changes.md](fork-changes.md) | 本家からの変更の一覧 |
| [sdk.md](sdk.md) | SDK の取り込み方と、バージョンの上げ方 |
| [muse-sdk-gaps.md](muse-sdk-gaps.md) | このアプリが公式の SDK と違うところ |
| [muse-protocol-scope.md](../muse-protocol-scope.md) | アプリが使う SDK の機能と、端末のコマンドに要る権限（本家の文書、英語） |

## 気をつけること

- クラッシュの報告は送りません。
- 5 GHz 帯の決まりを守るため、端末の Wi-Fi のテザリング（SoftAP）は使わないでください。

## ライセンス

[MIT](../../LICENSE)。この repo には、ほかに次のものが入っています。

- fork 元の [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse) のコード（MIT）
- Gradle Wrapper（Apache-2.0）

Muse と、その名前、アイコン、声、アバター、音は Meta のものです。このアプリは Meta が作ったものではなく、Meta が認めたものでもありません。Meta の音とアイコンのファイルは、この repo に入れていません。

くわしくは [docs/third-party-notices.md](../third-party-notices.md)（英語）にあります。
