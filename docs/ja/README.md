# MuseRooms

[English](../../README.md)

MuseRoomsは、画面付きのスマートスピーカーをMuseのスマートディスプレイにするアプリです。「Hey Muse」と言うか画面をタップすると、手を使わずに[Muse](https://muse.ai/)と話せます。待機画面ではMuseが部屋の中にいて、会話は字幕で表示されます。

| | |
| --- | --- |
| ![アバターの部屋が流れる待機画面](images/home.jpg) | ![スマートフォンの音楽の再生カード](images/music.jpg) |
| 待機画面。アバターの部屋と時計 | スマートフォンの音楽を流している画面。アバターは音楽用の動画になります |
| ![字幕が出ている会話の画面](images/call.jpg) | ![Museの横に出る前回の会話](images/talk.jpg) |
| 会話の画面。話した内容が字幕で出ます | 前回の会話。タップすると話せます |
| ![時計の場所に出るiPhoneの通知](images/notices.jpg) | ![iPhoneへの着信](images/incoming-call.jpg) |
| iPhoneの通知。アプリのアイコン付きで出ます | iPhoneへの着信。Museの横に出ます |

画面の時刻、曲、会話の内容、通知、着信の相手は見本です。

## 対応する端末

Echo Show 5は、第1世代（`checkers`）でも第2世代（`cronos`）でも使えます。条件は、その端末をアンロックして、LineageOSなどのAndroid 11以降を入れ、USBデバッグをオンにできることです。今いちばん調整しているのは、960×480の画面です。このフォークは、LineageOS 18.1を入れた第1世代で確かめています。フォーク元は第2世代向けです。端末のアンロックの方法は、このリポジトリでは扱いません。

## インストール

[GitHub Releases](https://github.com/muserooms/android/releases)にある、署名済みのAPKで入れることをおすすめします。

1. `muse-rooms-vX.Y.Z.apk`と`SHA256SUMS`をダウンロードし、`shasum -a 256 -c SHA256SUMS`でファイルを確かめます。
2. `adb install -r -g muse-rooms-vX.Y.Z.apk`でインストールします。
3. 画面の案内に従って、SDKトークン（[gadgets.muse.ai](https://gadgets.muse.ai/settings/sdk-tokens)で作成）を登録し、スマホのMuseアプリとペアリングします。

詳しい手順、アップデート、リリースの署名の証明書は[install.md](install.md)にあります。端末をMuse専用の機械にするときは[kiosk.md](kiosk.md)を参照してください。

## できること

| 機能 | 内容 |
| --- | --- |
| [アバターの部屋](rooms.md) | 待機画面に、あなたのアバターがいる部屋を表示します。部屋はMuseと一緒に作って変えます。 |
| [ウィジェット](widgets.md)と[お知らせ](notices.md) | Museが作り、待機画面に表示する小さなパネルです。毎朝のニュースのまとめなどにも使えます。 |
| [Bluetoothで流す音楽](bluetooth-music.md) | スマートフォンの音楽を、再生カードに表示します。Museから再生、一時停止、曲送りができます。 |
| [クイックアクション](quick-actions.md) | 「Hey Muse」のあとに「次の曲」「音量下げて」のような短い言葉を言うと、会話を開かずに操作します。 |
| [設定した端末がつながっているときだけ話す](phone-gate.md) | 設定した端末がBluetoothで接続している間だけ、会話を始められるようにできます。iPhoneの着信と通知も画面に表示します。 |
| [キオスク](kiosk.md) | システムバーを消し、設定を1つの画面にまとめます。しばらく操作しないと休みます。 |

アプリをアップデートしたときや設定を変えたとき、Museが機能を知らないようなときや覚え違いをしているようなときは、まず「MuseRoomsの機能を確認して」と頼んでください。Museが端末の説明を読み直すので、今の端末に合った答えになります。

## 文書

使う人向け：

| 文書 | 内容 |
| --- | --- |
| [install.md](install.md) | APKのインストール、ペアリング、アップデート |
| [user-guide.md](user-guide.md) | 話しかけ方、部屋、ウィジェット、音楽、設定 |
| [rooms.md](rooms.md) | Museに部屋を作ってもらう流れ、例の画像、動画 |
| [kiosk.md](kiosk.md) | 端末を専用の機械にする |
| [security.md](security.md) | 送るもの、保存するもの、分かっている弱点 |
| [top-button.md](top-button.md) | 上のボタン |
| [phone-gate.md](phone-gate.md) | 設定した端末がつながっているときだけ話す |
| [bluetooth-music.md](bluetooth-music.md) | Bluetoothで流す音楽 |
| [quick-actions.md](quick-actions.md) | クイックアクション |
| [widgets.md](widgets.md)、[notices.md](notices.md) | ウィジェットとお知らせ |

開発する人向け：

| 文書 | 内容 |
| --- | --- |
| [development.md](development.md) | ビルド、フォルダ構成、デバッグ用のコマンド、リリースの出し方 |
| [CHANGELOG.md](../../CHANGELOG.md) | リリースごとの変更（英語） |
| [fork-changes.md](fork-changes.md) | フォーク元からの変更の一覧 |
| [sdk.md](sdk.md) | SDKの取り込み方と更新の手順 |
| [muse-sdk-gaps.md](muse-sdk-gaps.md) | 公式のSDKと違うところ |
| [AGENTS.md](../../AGENTS.md) | このリポジトリで作業するときの決まり（英語） |

このリポジトリは、第2世代（`cronos`）向けの[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)のフォークです。フォーク元の[echo-muse.dev](https://echo-muse.dev/)も参照してください。Museとの接続には、Metaの[Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk)のフォークである[muserooms/muse-gadget-android](https://github.com/muserooms/muse-gadget-android)を使います。

## 注意

アプリはクラッシュレポートを送りません。

## ライセンス

[MIT](../../LICENSE)です。フォーク元の[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)のコード（MIT）とGradle Wrapper（Apache-2.0）も含みます。Museとその名前、アイコン、声、アバター、音はMetaのものです。このアプリはMetaが作ったものでも、Metaが認めたものでもありません。このリポジトリに含むMuseのロゴと、接続時と切断時の音は、Meta Platforms, Inc.の著作物です。MITライセンスの対象ではありません。Metaの音やアイコンのファイルは含めていません。詳しくは[third-party-notices.md](../third-party-notices.md)を参照してください。
