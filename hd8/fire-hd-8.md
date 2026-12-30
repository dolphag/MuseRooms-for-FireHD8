# Fire HD 8で使う

このフォークは、[muserooms/android](https://github.com/muserooms/android)をFire HD 8（第10世代、`onyx`）で動かすためのものです。端末にはLineageOS 18.1（Android 11）が入っている必要があります。Fire OSのままでは動きません（Fire OS 7はAndroid 9相当です）。

## 変えたところ

| 変更 | 場所 |
| --- | --- |
| ウィジェットを画面の高さに合わせて伸ばします。1280×800の画面では、カードが448×400、フルが448×480（CSSピクセル）です。960×480では元の大きさのままです | `screen/ScreenGeometry.kt` |
| 再生中カードの絵を、余った高さの中央に置きます | `hd8/Hd8Layout.kt` |
| 左右どちらの横向きでも、画面が正しい向きに回ります。縦向きには対応していません。LineageOSを入れた直後は「画面の自動回転」がオフなので、Androidの設定でオンにします | `AndroidManifest.xml` |
| Museに伝える端末名、型番、Androidのバージョンを、端末から取得します。表示名には「(MuseRooms)」を付けるので、同じ端末のecho-museと見分けられます。Echo Show 5では元のままです | `service/DeviceProfile.kt` |
| 本体上部のマイクボタンを指す案内を、ボタンのない機種では「マイクの音が届いていません」に変えます | `ui/MainActivity.kt` |
| ホームアプリの候補になるのは、キオスクを有効にしたときだけです。ふつうのタブレットとして使うとき、ホームボタンで選択画面が出ません | `AndroidManifest.xml`、`kiosk/Kiosk.kt` |
| 会話が失敗したときや返事がないときに、理由を画面に出します。利用上限に達したと分かるときは、そう知らせます | `hd8/CallTrouble.kt`、`hd8/CallTroubleView.kt` |
| 保存できるアクション（動画）を16本から32本に増やします | `hd8/Hd8Limits.kt` |
| 端末に入れた音楽アプリの曲を、再生中カードに出し、カードとMuseから操作します | `hd8/TabletMusic.kt` |
| 待機画面のロゴの下に、Museの使用量を円グラフで出します | `hd8/MuseUsage.kt`、`hd8/MuseUsageView.kt` |
| 更新のお知らせなど、端末からMuseに送る文に、端末の名前を入れます。文は日本語か英語です。チャットの題名は、Museが最初の文から付けます | `hd8/MuseMessages.kt` |
| 新しいバージョンの確認先を、このフォークにします | `app/build.gradle.kts` |

画面全体の拡大（1280×800で約1.33倍）は、フォーク元にある仕組みをそのまま使っています。

## 利用上限などの知らせ

フォーク元のアプリは、会話を始められなくても画面に何も出しません。このフォークでは、次の知らせを20秒間表示します。タップすると消えます。

| 起きたこと | 知らせ |
| --- | --- |
| Museの応答に、利用上限だと書いてある（HTTP 429、402など） | 利用上限に達したようです |
| Museが会話を断った。理由は分からない | 利用上限に達している可能性があります |
| 話しかけたのに、返事がないまま会話が終わった | 返事がありませんでした。利用上限に達している可能性があります |
| 話しかけてから45秒間、返事がない | 返事がまだありません |
| つながらない、または途中で切れた | つながりませんでした／接続が切れました |

Muse Gadget SDKは、Museが返したエラーの中身をほとんどアプリに渡しません。そのため、利用上限だと言い切れない場合は「可能性があります」と書いています。

失敗の記録は次のコマンドで見られます。`call failure`の行に、HTTPの番号とエラーの識別子だけが残ります。会話の内容は残りません。

```powershell
adb shell dumpsys activity service io.github.muserooms/.service.MuseRoomsService
```

表示だけを試すときは、`hd8-limit`、`hd8-refused`、`hd8-no-reply`、`hd8-waiting`、`hd8-not-connected`、`hd8-lost`のどれかを指定します。

```powershell
adb shell am broadcast -n io.github.muserooms/io.github.muserooms.service.AdminCommandReceiver -a io.github.muserooms.ACTION_PREVIEW_UI --es mode hd8-limit
```

## Museの使用量

待機画面のロゴの下に、使用量を小さな円グラフで出します。80%で黄、95%で赤に変わります。会話中と設定画面では出ません。

使用量をアプリから取得する公式の手段はありません。そのため、Museが`display.set_usage`で送った値を表示します。次の文をMuseに渡すと、定期的に送るように頼めます。

```text
Fire HD 8のMuseRoomsに、使用量専用の命令 display.set_usage ができました。
1時間ごとに、私のプランの実際の使用率とリセット日時を、この命令で送ってください。
- used_percent：使用済みの割合。0〜100の整数（24%使用済みなら24。残りの割合ではありません）
- resets_at：リセット日時。2027-01-05T09:00:00+09:00 の形。時刻が分からなければ 2027-01-05 のように日付だけ
- every_hours：送る間隔（時間）。1〜24。省略すると1
値を確かめられないときは、推測せずに送らないでください。
使用量のウィジェットは不要です。
まず今の値を1回送り、結果を教えてください。
```

- 送るたびに、Museの使用量を少し使います。気になるときは間隔を延ばし、`every_hours`も同じ値にするように頼んでください。
- 古い値は出しません。リセット日時を過ぎたときと、2回続けて届かないとき（1時間ごとなら3時間後）は隠します。
- 値は端末に保存するので、再起動しても残ります。ペアリングを解除すると消えます。

表示だけを確かめるときは、次のコマンドを使います。`24`の部分は0〜100に変えられます。`hd8-usage-24`を`reset`にすると、元に戻ります。

```powershell
adb shell am broadcast -n io.github.muserooms/.service.AdminCommandReceiver -a io.github.muserooms.ACTION_PREVIEW_UI --es mode hd8-usage-24
```

## 端末の音楽アプリを操作する

端末に入れた音楽アプリの曲情報を、再生中カードに出します。Spotify（9.2.10）で、曲名、アーティスト、ジャケットの表示と、カードのボタンでの再生、一時停止、次の曲を確かめました。

1. 端末に音楽アプリを入れ、ログインして1曲再生します。確認した端末では、Google PlayストアからSpotifyを入れました。LineageOSだけではストアが入らないので、[Googleアプリのパッケージ](../.github/README.md#動作を確認した環境)も入れておきます。
2. 端末の「設定」で「通知へのアクセス」を開き、MuseRoomsを許可します。パソコンからは次のコマンドで許可できます。

   ```powershell
   adb shell cmd notification allow_listener io.github.muserooms/io.github.muserooms.service.MediaAccessService
   ```

Androidでは、ほかのアプリの再生を操作するためにこの許可が必要です。許可すると、MuseRoomsは端末に届く通知も読める立場になりますが、通知の中身を読む処理はありません。

- 端末を再起動したあとなど、音楽アプリが動いていないときは操作できません。先に音楽アプリを開いてください。
- スマートフォンがBluetoothでつながっているときは、端末の音楽アプリが鳴っている間だけ、そのアプリを操作します。
- 「Spotifyで〇〇を再生して」と頼むと、MuseがSpotifyと連携して再生します。曲が始まると、Museが話し終わってから会話を閉じ、再生中カードを出します。続けて話しかけたときは、会話をそのままにします（`hd8/MusicInCall.kt`）。
- 「Spotifyを開いて」と頼むと、端末が言葉を読み取って、Spotifyの画面を開きます。読み取れない言い方のときは、Museが判断します。「Hey Muse」と呼ぶと、MuseRoomsの画面に戻ります（`hd8/MusicApp.kt`）。
- 「再生して」と頼んだ直後の8秒以内に、MuseRoomsの外から曲が止められたときは、1回だけ再生し直します（`hd8/PlayGuard.kt`）。同じ言葉を聞いたMuseが、Spotifyとの連携から遅れて操作するためと見ています。
- 「次の曲」などを頼むと、Museが返事を話し終わってから会話を閉じます。フォーク元は、操作と同時に閉じます。
- MuseRooms自身は、曲名を指定して再生できません。Spotifyが、ほかのアプリからの検索再生（`playFromSearch`）に応じないためです。
- Spotifyでは、カードの一覧から曲を選んで再生することはできません。

## アクションの上限

32本にしても、増えるのは保存容量だけです。動画は1本ずつ再生し、一覧はファイル名しか読まないので、メモリの使用量や動作の速さは変わりません。1本は最大24MiBなので、32本で最大768MiBです。実際の動画は1本1〜4MiBほどでした。空き容量が足りないときは、保存を断ります（フォーク元と同じ）。

フォーク元のアプリに戻しても、保存した動画はそのまま再生できます。16本を超えている間は、新しい名前の動画を追加できません。

## ビルドしてインストールする

WindowsのPowerShellでの手順です。JDKはAndroid Studioに付属のものを使います。

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug
adb install -r -g app\build\outputs\apk\debug\app-debug.apk
```

トークンの登録とペアリングは、[install.md](../docs/ja/install.md)の手順と同じです。

## echo-museと一緒に使う

アプリIDが違う（`io.github.muserooms`と`jp.nuits.echomuse`）ので、両方を入れておけます。設定とペアリングは別々です。どちらも常駐して「Hey Muse」を待つため、マイクを取り合うことがあります。片方だけを使うときは、もう片方の「Hey Muse」をオフにするか、アプリを強制停止してください。

## Windowsでのテスト

`SecretKeyMoveTest`の3件、`WidgetMetaTest`の2件、`SpeechModelFileTest`の1件は、Windowsでは失敗します。Windowsの`File.renameTo`が、すでにあるファイルを置き換えられないためです。フォーク元のコードでも同じように失敗します。

## キオスク

[キオスク](../docs/ja/kiosk.md)は、Fire HD 8ではまだ試していません。設定する前に、次の点を確かめてください。

- 端末にGoogleなどのアカウントがあると設定できません。先にアカウントを端末から外します。
- 画面がMuseRoomsとAndroidの設定に固定されるので、Spotifyなど、ほかのアプリの画面は開けません。
- 止めるにはADBが必要です。画面の操作では止められません。

ふつうのタブレットとしても使うときは、キオスクにしないことを勧めます。
