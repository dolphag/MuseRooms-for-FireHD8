# 使っている muse-gadget-android

Muse のガジェット SDK は、[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android) を fork した [ttsuru/muse-gadget-android](https://github.com/ttsuru/muse-gadget-android) の `echo-muse` ブランチを使っています（MIT ライセンス）。このブランチは v0.2.0（commit ae3e6b4）から作り、直したところをその上にコミットしています。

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

`echo-muse` ブランチで、v0.2.0 に次の 3 つのコミットを足しています。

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
