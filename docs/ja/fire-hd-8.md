# Fire HD 8で使う

このフォークは、[muserooms/android](https://github.com/muserooms/android)をFire HD 8（第10世代、`onyx`）で動かすためのものです。端末にはLineageOS 18.1（Android 11）が入っている必要があります。Fire OSのままでは動きません（Fire OS 7はAndroid 9相当です）。

## 変えたところ

| 変更 | 場所 |
| --- | --- |
| ウィジェットを画面の高さに合わせて伸ばします。1280×800の画面では、カードが448×400、フルが448×480（CSSピクセル）です。960×480では元の大きさのままです | `screen/ScreenGeometry.kt` |
| 再生中カードの絵を、余った高さの中央に置きます | `ui/MainActivity.kt` |
| 左右どちらの横向きでも、画面が正しい向きに回ります。縦向きには対応していません | `AndroidManifest.xml` |
| Museに伝える端末名、型番、Androidのバージョンを、端末から取得します。表示名には「(MuseRooms)」を付けるので、同じ端末のecho-museと見分けられます。Echo Show 5では元のままです | `service/DeviceProfile.kt` |
| 本体上部のマイクボタンを指す案内を、ボタンのない機種では「マイクの音が届いていません」に変えます | `ui/MainActivity.kt` |
| ホームアプリの候補になるのは、キオスクを有効にしたときだけです。ふつうのタブレットとして使うとき、ホームボタンで選択画面が出ません | `AndroidManifest.xml`、`kiosk/Kiosk.kt` |
| 新しいバージョンの確認先を、このフォークにします | `app/build.gradle.kts` |

画面全体の拡大（1280×800で約1.33倍）は、フォーク元にある仕組みをそのまま使っています。

## ビルドしてインストールする

WindowsのPowerShellでの手順です。JDKはAndroid Studioに付属のものを使います。

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug
adb install -r -g app\build\outputs\apk\debug\app-debug.apk
```

トークンの登録とペアリングは、[install.md](install.md)の手順と同じです。

## echo-museと一緒に使う

アプリIDが違う（`io.github.muserooms`と`jp.nuits.echomuse`）ので、両方を入れておけます。設定とペアリングは別々です。どちらも常駐して「Hey Muse」を待つため、マイクを取り合うことがあります。片方だけを使うときは、もう片方の「Hey Muse」をオフにするか、アプリを強制停止してください。

## Windowsでのテスト

`SecretKeyMoveTest`の3件と`WidgetMetaTest`の2件は、Windowsでは失敗します。Windowsの`File.renameTo`が、すでにあるファイルを置き換えられないためです。フォーク元のコードでも同じように失敗します。
