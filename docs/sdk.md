# 同梱している muse-gadget-android

`sdk/muse-gadget-android/` に、[nuitsjp/muse-gadget-android](https://github.com/nuitsjp/muse-gadget-android) の v0.2.0（commit ae3e6b4、MIT ライセンス）のソースを同梱しています。本来は JitPack から読み込むものですが、直したいところがあったので、ソースごとリポジトリに入れました。

開発用のフォルダ（tools、scripts、upstream、.agents、Gradle wrapper）は入れていません。

`settings.gradle.kts` の `includeBuild` で、JitPack の `com.github.nuitsjp.muse-gadget-android` の代わりに、同梱したソースからビルドしたものを使うようにしています。

## 手を入れたところ

手を入れたのは次の 2 か所だけです。`sdk/muse-gadget-android/docs/` などほかのファイルは元のままです。

### ユーザーの発話の字幕（必要な変更）

`media-rtc/.../RealtimeVoiceCall.kt`

v0.2.0 では、音声通話の中で届く `conversation.item.input_audio_transcription.completed`（ユーザーが話した内容の文字起こし）が、アプリに渡されなくなっていました。アプリの側から受け取る方法もないので、`VoiceCallEvent.UserTranscript` として渡すようにしました。通話の字幕にユーザーの発話を出すのに使っています。

### ペアリング情報のキャッシュ（速さのための変更）

`core/.../GadgetStateStore.kt`

暗号化して送るたびに `pairing.json` を読み直していました。通話中は 1 秒に 25 回以上です。読んだ内容をメモリに持っておき、書き換えたときや消したときだけ読み直すようにしました。

この変更は速さのためだけなので、戻しても動きます。

## 元に戻すには

本家に字幕のイベントが入れば、同梱をやめて JitPack から読み込む形に戻せます。

1. `settings.gradle.kts` の `includeBuild` の部分を消す
2. `sdk/` を消す
3. `app/build.gradle.kts` の SDK のバージョンを、字幕のイベントが入った版にする
