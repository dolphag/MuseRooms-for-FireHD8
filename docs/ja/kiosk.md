# 専用の機械にする（キオスク）

[English](../kiosk.md) · [简体中文](../zh-CN/kiosk.md) · [繁體中文](../zh-TW/kiosk.md)

Echo Showを、Muse専用の機械にできます。MuseRoomsだけが画面に出て、ほかのアプリやAndroidのホーム画面には移れなくなります。

MuseRoomsがデバイスオーナー（端末を管理するアプリ）になると、次のことをします。

- 画面をMuseRoomsに固定します（Androidの設定アプリにだけは移れます）。
- MuseRoomsをホームアプリにします。
- ステータスバー、通知、ロック画面、電源メニューを出さないようにします。
- Androidの設定から、初期化、セーフモード、ユーザーの追加と切り替え、提供元不明のアプリの許可をできないようにします。ADBは使えるままです。

Androidの設定は、MuseRoomsの設定の「Android設定」から開けます。Wi-Fiの設定などに使ってください。

## 設定する

muserooms/echoの[キオスクにする](https://github.com/muserooms/echo/blob/main/docs/ja/kiosk.md)の手順で、1つのコマンドで設定できます（Windows、Mac、Linux）。MuseRoomsを入れてデバイスオーナーにし、標準のランチャーを無効にします。システム側では、上のボタンの設定、ふちの帯と音量パネルを消す設定、ジャケット写真を受け取る設定をします。端末にGoogleなどのアカウントがないことが条件です。1つずつ手動で行うときや元に戻すときは、[手動での設定手順](https://github.com/muserooms/echo/blob/main/docs/ja/manual.md)を参照してください。MuseRoomsをシステムアプリとして入れる手順と、WebViewを新しくする手順も、そこにあります。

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

デバイスオーナーのアプリは、アンインストールできません。アンインストールする前に、デバイスオーナーを外してください。ほかのアプリも使えるふつうのAndroidに戻すときは、標準のホームアプリも有効に戻します。muserooms/echoの[ふつうのAndroidに戻す](https://github.com/muserooms/echo/blob/main/docs/ja/manual.md#ふつうのandroidに戻す)を参照してください。
