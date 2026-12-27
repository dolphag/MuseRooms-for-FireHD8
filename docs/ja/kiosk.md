# 専用の機械にする（キオスク）

Echo ShowをMuse専用の機械にする手順です。MuseRoomsだけが画面に出て、ほかのアプリやAndroidのホーム画面には移れなくなります。どれも必須ではありません。必要なものだけ行ってください。

先に[install.md](install.md)の手順でMuseRoomsを入れておきます。

## 1. MuseRoomsをデバイスオーナーにする

キオスクの中心です。MuseRoomsをデバイスオーナー（端末を管理するアプリ）にすると、MuseRoomsは次のことをします。

- 画面をMuseRoomsに固定します（Androidの設定アプリにだけは移れます）。
- MuseRoomsをホームアプリにします。
- ステータスバー、通知、ロック画面、電源メニューを出さないようにします。
- Androidの設定から、初期化、セーフモード、ユーザーの追加と切り替え、提供元不明のアプリの許可をできないようにします。ADBは使えるままです。

デバイスオーナーにできるのは、端末にGoogleなどのアカウントが1つもないときだけです。アカウントがあると、次のコマンドは失敗します。

```sh
adb shell dpm set-device-owner io.github.muserooms/.kiosk.KioskAdminReceiver
adb shell am start -n io.github.muserooms/io.github.muserooms.ui.MainActivity
```

Androidの設定は、MuseRoomsの設定の「Androidの設定」から開けます。Wi-Fiの設定などに使ってください。

## 2. 標準のランチャーを無効にする

Android標準のランチャーが入っていると、MuseRoomsが一瞬止まったとき（再インストールのときなど）に、アプリ切り替えの画面が前に出ます。無効にすると、すぐにMuseRoomsが戻ります。

```sh
adb shell pm disable-user --user 0 com.android.launcher3
```

元に戻すときは`adb shell pm enable com.android.launcher3`を実行します。

## 3. システム側の設定

ここからは、端末のシステムの領域を書き換えます。開発者向けオプションで「ルート権限でのデバッグ」をオンにして、`adb root`が使える必要があります。オーバーレイのAPKは、リポジトリをcloneして`device/`のスクリプトで作ります（Android SDKのbuild-toolsが必要です）。端末をセットアップし直したときは、もう一度行ってください。

| すること | 内容 | 手順 |
| --- | --- | --- |
| 上下のふちの帯を消す | ふちからスワイプしても、空のステータスバーとナビゲーションバーが出ないようにします | [top-button.md](top-button.md)の「上下のふちの帯を消す」 |
| 上のボタンで画面を休ませる | 上のマイクのボタンを短く押すと、画面が休むようにします | [top-button.md](top-button.md)の「端末の設定」 |
| Androidの音量パネルを出さない | スマホから音量を変えたとき、MuseRoomsの音量の表示だけを出します | [bluetooth-music.md](bluetooth-music.md) |
| ジャケット写真を受け取る | スマホの音楽のジャケット写真を、再生カードに出せるようにします | [bluetooth-music.md](bluetooth-music.md) |
| WebViewを新しくする | ウィジェットとブラウザが使うWebViewを、検証してから入れ替えます | [security.md](security.md)のWebViewの節 |

設定の「自動でつなぐ」（設定した端末に、Echo Showから接続を求める）は、MuseRoomsをシステムアプリとして入れたときだけ使えます。入れ方は、[phone-gate.md](phone-gate.md#システムアプリとして入れる)を見てください。

## キオスクを止める、やめる

キオスクは、ADBからだけ止められます。画面の操作では止められません。

| すること | コマンドの`-a`に渡す値 |
| --- | --- |
| 一時的に止める（デバイスオーナーのまま） | `io.github.muserooms.ACTION_KIOSK_OFF` |
| もう一度始める | `io.github.muserooms.ACTION_KIOSK_ON` |
| やめる（デバイスオーナーを外す） | `io.github.muserooms.ACTION_KIOSK_REMOVE_OWNER` |

```sh
adb shell am broadcast -n io.github.muserooms/io.github.muserooms.service.AdminCommandReceiver -a io.github.muserooms.ACTION_KIOSK_OFF
```

デバイスオーナーのアプリは、アンインストールできません。アンインストールする前に、デバイスオーナーを外してください。
