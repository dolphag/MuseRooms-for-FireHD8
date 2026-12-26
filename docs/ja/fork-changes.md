# 本家からの変更

この repo（[ttsuru/echo-muse](https://github.com/ttsuru/echo-muse)）は、[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse) の fork です。

- 作業するブランチは `main` です。本家の `main` は、ブランチ `upstream` にそのまま置いています。
- 本家の `main` は、PR #43 までマージしてあります（commit `a64acb5`）。
- 本家でまだマージされていない PR #39（v0.3.0 候補のアプリ側）も取り込んでいます。
- 違いの全部は `git diff upstream main` で見られます。

本家にない変更は次のとおりです。ファイルの場所は `app/src/main/java/jp/nuits/echomuse/` からの相対パスです。

## 対象の端末

| 内容 | 場所 |
|---|---|
| Echo Show 5 の第1世代（`checkers`）に LineageOS 18.1 を入れた端末で使う。本家は第2世代（`cronos`）向け | README |
| キオスク：アプリをデバイスオーナーにすると、画面をこのアプリに固定する | `kiosk/Kiosk.kt`、`res/xml/kiosk_device_admin.xml` |
| システムバーを消すオーバーレイ（高さを 0 にする） | `device/nobars-overlay/` |
| 本体の上のマイクのボタンのキーの割り当て | `scripts/gpio-privacy-button.kl` |
| 見出しのアプリ名を、ビルドで隠せる | `res/values/bools.xml` |

## 待機画面と Muse の部屋

| 内容 | 場所 |
|---|---|
| 待機画面に、Muse が作った部屋の映像を出す。昼と夜の映像、1440×480 の横にゆっくり動くパノラマ、通話の状態ごとの短い映像を使う | `ui/RoomView.kt`、`service/RoomControls.kt` |
| 生成した映像はそのまま使う。キャラクターを切り抜いて背景に貼る合成はしない（Muse に渡す説明にも書いてある） | `service/RoomControls.kt` |
| 本家の待機中の動き（`StandbyMotion.kt`）は外した | — |
| 左上の Muse のマークで、つながっている・切れている・休止中を表す。Muse が端末のコマンドを使っている間や聞いている間は、マークの中の色が動く | `ui/MainActivity.kt`、`service/MuseBusy.kt` |
| Muse の VM が休止中は、Muse の寝ている映像と、控えめな案内を出す。つなぎ直しのループから VM を起こさない | `ui/MainActivity.kt`、`service/EchoMuseService.kt` |
| 夜は自動で暗くする | `ui/MainActivity.kt` |

## ウィジェット、お知らせ、スペース

| 内容 | 場所 |
|---|---|
| Muse が作った小さなパネル（ウィジェット）を待機画面の左右に出す。重ねられる。zip で自分のファイルごと送れ、データだけの更新もできる（[widgets.md](widgets.md)） | `service/WidgetControls.kt` |
| `display.card` のメモを、ウィジェットの束の中にカードとして出す | `service/WidgetControls.kt` |
| お知らせ：決まった時刻に Muse がウィジェットを作り直す（[notices.md](notices.md)） | `service/NoticeControls.kt` |
| 持ち主に頼まれたら、muse.ai を全画面で開いてスペースを見せる | `service/SpaceControls.kt`、`ui/MuseWebPanel.kt` |

## 通話

| 内容 | 場所 |
|---|---|
| Muse をタップすると話せる。通話中のタップで割り込める。左右をタップすると、そちらのウィジェットを開く | `ui/MainActivity.kt` |
| 会話は、すりガラスのカードに字幕で出す。Muse の最新の返事を明るくし、新しい行は下から上がってくる | `ui/MainActivity.kt` |
| 画面のふちの光が、話している・聞いている声の大きさに合わせて広がる | `ui/MainActivity.kt`、`service/VoiceLevel.kt` |
| 通話中は画面を左右に分け、Muse が出したウィジェットを片側に出す | `ui/MainActivity.kt` |
| 切るボタンを右下に出す。終わる前の数秒は色で知らせる | `ui/MainActivity.kt` |
| 「さようなら」などの終わりのことばだけを言うと、通話を切る | `service/EndWords.kt` |
| 送れなかった通話の終わりの知らせを、あとで送り直す（本家の PR #39 から） | `service/PendingEndCalls.kt` |
| つなぐ前にペアリングを読み込んでおき、通話を早く始める | `service/EchoMuseService.kt` |
| 決めたスマホが Bluetooth でつながっている間だけ話せるようにできる（[phone-gate.md](phone-gate.md)） | `service/PhoneGate.kt` |
| つながる・切れるときの音を `res/raw` から鳴らす（音のファイルは repo に入れていない） | `audio/AndroidAudioEngine.kt` |

## 上のボタンと休むこと

[top-button.md](top-button.md) にくわしく書いています。

| 内容 | 場所 |
|---|---|
| 上のボタンを短く押すと、画面が休む。長く押すと、マイクが切れる | `ui/MainActivity.kt`、`service/AudioCaptureLoop.kt` |
| マイクのスイッチの状態を sysfs から読む。切れた瞬間に、ふちを赤く光らせる | `service/AudioCaptureLoop.kt` |
| 何もしない時間が続くと、ボタンを押したときと同じように休む。休んでいても「Hey Muse」は聞こえる | `ui/MainActivity.kt` |

## つながり

| 内容 | 場所 |
|---|---|
| 制御用の接続は、SDK の `GadgetService` に任せる（本家はアプリの中のループ） | `service/EchoMuseService.kt`、`service/LinkCoordinator.kt` |
| Wi-Fi が戻ったら、すぐにつなぎ直す。つなぎ直しのボタンはなく、2 分たっても切れたままのときだけ文字で知らせる | `service/EchoMuseService.kt` |
| ペアリングがなくなったら、前の持ち主のデータを消す | `service/EchoMuseService.kt` |
| クラッシュレポートは、初めは送らない | `service/EchoMuseService.kt` |

## 設定画面

| 内容 | 場所 |
|---|---|
| Muse のマークから設定を開く。ホーム画面のボタンはなくした | `ui/MainActivity.kt` |
| 項目をまとめて並べた。自動で休むまでの時間（オフも選べる）、無音で終えるまでの時間、「Hey Muse」で会話を始めるかどうか、話せるスマホを選べる | `ui/MainActivity.kt`、`res/values*/strings.xml` |

## SDK と依存関係

[sdk.md](sdk.md) にくわしく書いています。

| 内容 | 場所 |
|---|---|
| SDK は fork の [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) を JitPack から使う。本家は nuitsjp/muse-gadget-android | `gradle/libs.versions.toml` |
| 依存関係のバージョンは、Gradle のバージョンカタログにまとめた | `gradle/libs.versions.toml` |
| `museGadgetSdkDir` を指定すると、手元の SDK でビルドできる | `settings.gradle.kts` |
| 公式の SDK と違うところを書いた（[muse-sdk-gaps.md](muse-sdk-gaps.md)） | `docs/ja/` |

## 開発

| 内容 | 場所 |
|---|---|
| GitHub Actions でビルド、試験、lint をする。アクションはメジャーバージョンで書き、コミットを lockfile で固定する。Dependabot で依存関係を更新する | `.github/` |
| 試験を足した（スマホのゲート、終わりのことば、送り直し、ウィジェットの zip、お知らせの予定など） | `app/src/test/` |
| README は英語、ほかの文書は日本語で `docs/ja/` に置く。作業の決まりは AGENTS.md に書いた | `README.md`、`docs/ja/`、`AGENTS.md` |
| 本家にあった Web サイトと Cloudflare への配備は、本家で別の repo に移ったので、ここにはない | — |

## repo に入れていないもの

Meta の素材（つながる・切れるときの音、公式のアイコン、`app/src/debug/`）は、手元にだけ置いています。ビルドはこれがなくても通ります。
