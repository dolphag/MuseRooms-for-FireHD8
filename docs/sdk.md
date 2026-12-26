# 使っている muse-gadget-android

Muse のガジェット SDK は、[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android) を fork した [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) の `echo-muse` ブランチを使っています（MIT ライセンス）。このブランチは、本家の v0.3.0 候補（[PR #2](https://github.com/nuitsjp/muse-gadget-android/pull/2)、ブランチ `sdk-release/v0.3.0`、commit 6f72bfc）から作り、直したところをその上にコミットしています。PR #2 は本家ではまだマージされていません。

v0.2.0 の上に直しを載せていた前の版は、fork のタグ `echo-muse-v0.2.0` に残しています。

`sdk/muse-gadget-android/` に git submodule として置いています。`settings.gradle.kts` の `includeBuild` で、JitPack の `com.github.nuitsjp.muse-gadget-android` の代わりに、このソースからビルドしたものを使うようにしています。

## 取ってくるとき

クローンするときは submodule も一緒に取ってきます。

```sh
git clone --recurse-submodules https://github.com/ttsuru/echo-muse
# クローン済みなら
git submodule update --init
```

`sdk/muse-gadget-android/local.properties`（Android SDK の場所）は git に入っていないので、アプリ側の `local.properties` と同じ内容で作ってください。

## 手を入れたところ

`echo-muse` ブランチで、v0.3.0 候補に次のコミットを足しています。

### ユーザーの発話の字幕（必要な変更）

`media-rtc/.../RealtimeVoiceCall.kt`

v0.2.0 では、音声通話の中で届く `conversation.item.input_audio_transcription.completed`（ユーザーが話した内容の文字起こし）が、アプリに渡されなくなっていました。アプリの側から受け取る方法もないので、`VoiceCallEvent.UserTranscript` として渡すようにしました。通話の字幕にユーザーの発話を出すのに使っています。

### ペアリング情報のキャッシュ（速さのための変更）

`core/.../GadgetStateStore.kt`

暗号化して送るたびに `pairing.json` を読み直していました。通話中は 1 秒に 25 回以上です。読んだ内容をメモリに持っておき、書き換えたときや消したときだけ読み直すようにしました。

この変更は速さのためだけなので、戻しても動きます。

### 無音で終わるまでの時間（設定のための変更）

`media-rtc/.../CallSilenceTimer.kt`

会話中に無音が続いて切れるまでの時間（最初の言葉まで、話したあと、Muse が質問したあと）を、外から渡せるようにしました。設定画面の「無音で終了するまで」で使っています。何も渡さなければ、元と同じ 7 秒・15 秒・30 秒です。

### 映像通話の DNS の問い合わせ（v0.3.0 候補のレビューで見つけた直し）

`media-rtc/.../RtcVideoCall.kt`

v0.3.0 候補は、映像通話の接続で DNS の問い合わせを取り消すとき、問い合わせているスレッドに中断の印を付けます。そのスレッドがほかの処理と共有のスレッドだったので、印が残って次の処理（ファイルの書き込みなど）を失敗させるおそれがありました。問い合わせを使い捨てのスレッドで走らせるようにしました。

### ペアリング情報のキャッシュの扱い

v0.3.0 候補では、ペアリング情報を読むたびに `rejected.json`（Muse に解除されたペアリングの印）も確かめるようになりました。キャッシュは、確かめた結果が「有効」のときだけ持ち、どちらかのファイルが書き換わったら（大きさか更新時刻が変わったら）読み直します。

### Meta 公式の仕様に合わせた直し

[muse-sdk-gaps.md](muse-sdk-gaps.md) で見つけた違いのうち、SDK で直せるものを直しました。

- **コマンド**（`core/.../Commands.kt`）
  - 知らないコマンドには、`unsupported` ではなく公式の `unknown_skill` を返す。
  - コマンドが自分で取り消したときは、決まりにない `cancelled` ではなく `failed` を返す。
  - 公式の結果コードを `CommandCodes` にまとめた。アプリの `CommandFailure` のコードは、短い小文字の語（32 文字まで）でなければ作れない。
  - `device.skills` に、登録したコマンドの一覧（`{"v":1,"skills":[…]}`）で答える。`device.guide` と同じく、同時 4 件の枠の外ですぐ返す。
  - `Command.followsSkillRules` で、名前 48 バイト・説明 300 バイトの決まりに合うかがわかる。合わなくても登録はする（公式の Linux 版も止めない）。
- **リンク**（`core/.../LinkSession.kt`）
  - 暗号の準備ができたあとのテキストのフレームは、接続を閉じずに無視する。準備の間に来たら失敗にする。
  - 128 KiB を超えるメッセージが来たら閉じる。
  - 登録の返事より前に届いたコマンドも実行する。
- **クラッシュ報告**（`core/.../CrashReports.kt`）。どれも、使うと決めたアプリだけが使う。
  - `fault.cause` を、公式どおり表示できる ASCII の 47 文字に、`version` を 31 文字に収める。
  - 一つの処理にまとめられないサービス向けに、`startRun()` / `Run.close()` / `Run.fail()` と、捕まえられなかった例外を記録する `installUncaughtHandler()` を足した。
- **持ち主のデータ**（`core/.../GadgetStateStore.kt`）
  - `GadgetStateStore(dir, ownerData, onOwnerGone)` で、持ち主のものとして消すファイルやフォルダを渡せる。
  - 解除、Muse からの拒否、トークンの失効、新しいペアリングで消える。公式の Linux 版が、前の持ち主のファイルを残さないのに合わせた。
- **音の遅れ**（`media-rtc/.../AndroidAudioEngine.kt`）
  - `AndroidPcm24kTrack` と `AndroidMic24kCapture` が、Android の音声の時刻情報（`AudioTimestamp`）から遅れを測って報告する。
  - 測れないあいだは 0 を使う。決まった値を使いたいときは、`fixedOutputLatencyMs` / `fixedInputLatencyMs` で渡す。

## テスト

SDK のテストは、`sdk/muse-gadget-android/` で `../../gradlew -p . test --continue` で走らせます（155 件）。macOS では 127.0.0.2 に届かないので、`ApiReachabilityTest` はその組み合わせだけ飛ばします。

## SDK を直すとき

1. `sdk/muse-gadget-android/` で `echo-muse` ブランチにコミットして、fork に push する
2. echo-muse 側で、submodule が指すコミットが変わったのをコミットする

## 本家の新しい版を取り込むとき

`sdk/muse-gadget-android/` で本家を remote に足し、新しいタグの上に `echo-muse` ブランチを rebase します。

```sh
cd sdk/muse-gadget-android
git remote add upstream https://github.com/nuitsjp/muse-gadget-android
git fetch upstream --tags
git rebase <新しいタグ> echo-muse
```

本家に同じ直しが入ったコミットは、rebase のときに落とします。全部が本家に入れば、submodule をやめて JitPack から読み込む形に戻せます（`settings.gradle.kts` の `includeBuild` と `sdk/` を消し、`app/build.gradle.kts` の SDK のバージョンを上げる）。
