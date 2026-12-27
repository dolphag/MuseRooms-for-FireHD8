# echo-muse

[English](../../README.md)

Echo Museは、Amazon Echo Show 5をMuseのスマートディスプレイにするアプリです。「Hey Muse」と言うか画面をタップすると、手を使わずに[Muse](https://muse.ai/)と話せます。画面には字幕とMuseのアバターも表示されます。Museとの接続には、Metaの[Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk)のプロトコルを使います。接続は端末から直接行います。

このリポジトリは[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)のフォークです。対象は、LineageOS 18.1（Android 11）を入れてキオスクとして使うEcho Show 5の第1世代（コード名`checkers`）です。フォーク元は第2世代（`cronos`）向けです。第2世代で使う場合は、フォーク元のREADMEと[echo-muse.dev](https://echo-muse.dev/)を参照してください。

ビルド済みのAPKは配布していません。各自でビルドし、自分の端末にインストールしてください。

## スクリーンショット

| | |
| --- | --- |
| ![Museの部屋が流れる待機画面](../images/home-ja.jpg) | ![スマートフォンの音楽の再生カード](../images/music-ja.jpg) |
| 待機画面。Museの部屋と時計 | スマートフォンの音楽を流している画面。Museは音楽用の動画になります |
| ![字幕が出ている会話の画面](../images/call-ja.jpg) | ![Museの横に出る前回の会話](../images/talk-ja.jpg) |
| 会話の画面。話した内容が字幕で出ます | 前回の会話。タップすると話せます |

画面の時刻、曲、会話の内容は見本です。

## このフォークで追加した機能

| 機能 | 内容 |
| --- | --- |
| Museの部屋 | 待機画面に部屋の場面を表示します。場面はMuseが変更できます。生成した動画はそのまま使います。 |
| [ウィジェット](widgets.md) | Museが作成し、待機画面に表示する小さなパネルです。 |
| [お知らせ](notices.md) | 毎朝のニュースのまとめなど、決まった時刻にMuseが作り直すウィジェットです。 |
| [上のボタン](top-button.md) | 本体上部のマイクのボタンを短く押すと、画面が休みます。 |
| [設定した端末がつながっているときだけ話す](phone-gate.md) | 設定したスマートフォンやタブレットがBluetoothで接続している間だけ、会話を始められるようにできます。スイッチで切り替えます。 |
| [Bluetoothで流す音楽](bluetooth-music.md) | 端末からBluetoothで流す音楽を、待機画面のカードに表示します。Museから再生、一時停止、曲送り、再生キューの確認ができます。 |
| [クイックアクション](quick-actions.md) | 「Hey Muse」のあとに決まった言葉だけを言うと、会話を開かずに操作します。音楽、音量、明るさの操作、ウィジェットの表示、Museに頼んで登録した言葉が使えます。言い方は自由で、英語でも使えます。 |
| キオスク | システムバーを消し、設定を1つの画面にまとめました。しばらく操作しないと休み、Wi-Fiが戻るとすぐに再接続します。 |

フォーク元からの変更の一覧は[fork-changes.md](fork-changes.md)にあります。

Muse Gadget SDKには[ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android)を使っています。公式のSDKの動作と名前に合わせた、単体で使えるフォークです。Museとの接続は、このSDKの`GadgetService`が担当します。

## フォルダ構成

| 場所 | 中身 |
| --- | --- |
| `app/src/main/java/io/github/ttsuru/echomuse/service/` | 常駐サービス。接続、通話、ウェイクワード、端末のコマンド |
| `app/src/main/java/io/github/ttsuru/echomuse/ui/` | 画面。待機、部屋、ウィジェット、設定 |
| `app/src/main/java/io/github/ttsuru/echomuse/screen/` | 端末の画面サイズから計算するサイズと位置。Museに作らせるもののサイズにも使います |
| `app/src/main/java/io/github/ttsuru/echomuse/audio/` | 合図の音と、音声処理の部品 |
| `gradle/libs.versions.toml` | 依存関係のバージョン。SDKは`museGadget` |
| `scripts/install-webview.sh` | Google製のAndroid System WebViewを、端末が信頼する証明書と比べて検証し、入れて切り替える（`--revert`で戻す） |
| `scripts/set-sdk-token.sh`、`scripts/set-sdk-token.ps1` | ADBでSDKトークンを登録し、BLEのペアリングを始める（macOS・Linux用、Windows用） |
| `scripts/gpio-privacy-button.kl` | 上のボタンのキーレイアウト |
| `device/nobars-overlay/` | システムバーを消すオーバーレイ |
| `docs/ja/` | 日本語の文書 |

アプリの表示言語は端末の言語に従います。標準は英語で、日本語の文字列は`res/values-ja/`にあります。

## ビルド

Git、JDK 17以降、Android SDK（`platforms;android-35`）が必要です。`ANDROID_HOME`を設定するか、`local.properties`に`sdk.dir=<場所>`と書いてください。SDKのネイティブライブラリはビルド済みのものをJitPackから取得するので、NDKは不要です。

```sh
git clone https://github.com/ttsuru/echo-muse.git
cd echo-muse
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

JitPackではなく手元のSDKでビルドする場合は、`local.properties`に`museGadgetSdkDir=../muse-gadget-android`と書いてください。詳しくは[sdk.md](sdk.md)を参照してください。

## インストールとペアリング

端末にLineageOS 18.1が入っていて、USBデバッグが有効になっていることが前提です。Echo Show 5第1世代のアンロック方法は、このリポジトリでは扱いません。

```sh
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set jp.nuits.echomuse SYSTEM_ALERT_WINDOW allow
adb shell am start -n jp.nuits.echomuse/io.github.ttsuru.echomuse.ui.MainActivity
```

2回目以降も同じ署名鍵でビルドしてください。署名の異なるAPKは上書きインストールできません。アンインストールするとペアリングも消えます。

1. [gadgets.muse.ai/settings/sdk-tokens](https://gadgets.muse.ai/settings/sdk-tokens)でSDKトークン（`mgst_…`）を作成します。
2. 端末の画面か、ADBのスクリプトでトークンを登録し、ペアリングを始めます。macOSとLinuxでは`scripts/set-sdk-token.sh --open-pairing`、Windowsでは`scripts/set-sdk-token.ps1 -OpenPairing`を実行します。どちらも、トークンは入力を伏せて聞くので、シェルの履歴に残りません。
3. スマホのMuseアプリで「設定 > デバイス > 開発者モード > コミュニティのデバイスを許可」をオンにします。続けて、端末の画面に表示された`MuseGadget…`を追加します。

4. 設定を開くときのパスコードを決めます（あとでも決められます）。

画面がこの順に案内します。終わると待機画面になります。「Hey Muse」と言うか画面をタップすると、会話を始められます。アップデートでセットアップの項目が増えたときは、アップデートのあとに、増えた項目だけを一度表示します。

## 文書

| 文書 | 内容 |
| --- | --- |
| [user-guide.md](user-guide.md) | 使い方。話しかけ方、部屋の動画の作り方、ウィジェット、音楽 |
| [security.md](security.md) | セキュリティとプライバシー。送るもの、保存するもの、守れていないところ |
| [widgets.md](widgets.md) | ウィジェット |
| [notices.md](notices.md) | 毎日のお知らせ |
| [top-button.md](top-button.md) | 上のボタン |
| [phone-gate.md](phone-gate.md) | 設定した端末がつながっているときだけ話す |
| [bluetooth-music.md](bluetooth-music.md) | Bluetoothで流す音楽。再生中のカード、Museのコマンド、ジャケット写真 |
| [quick-actions.md](quick-actions.md) | クイックアクション。「Hey Muse」のあとの決まった言葉 |
| [CHANGELOG.md](../../CHANGELOG.md) | このフォークのリリースごとの変更履歴（英語） |
| [fork-changes.md](fork-changes.md) | フォーク元からの変更の一覧 |
| [sdk.md](sdk.md) | SDKの取り込み方と、バージョンの上げ方 |
| [muse-sdk-gaps.md](muse-sdk-gaps.md) | このアプリが公式のSDKと異なる点 |
| [muse-protocol-scope.md](../muse-protocol-scope.md) | アプリが使うSDKの機能と、端末のコマンドに必要な権限（フォーク元の文書、英語） |

## 注意

クラッシュレポートは送信しません。

5GHz帯の規則を守るため、端末のWi-Fiテザリング（SoftAP）は使わないでください。

## ライセンス

このリポジトリは[MIT](../../LICENSE)ライセンスです。ほかに次のものを含みます。

- フォーク元の[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)のコード（MIT）
- Gradle Wrapper（Apache-2.0）

Muse、その名前、アイコン、声、アバター、音はMetaのものです。このアプリはMetaが作ったものではなく、Metaの承認も受けていません。Metaの音とアイコンのファイルは、このリポジトリに含めていません。

詳しくは[docs/third-party-notices.md](../third-party-notices.md)（英語）を参照してください。
