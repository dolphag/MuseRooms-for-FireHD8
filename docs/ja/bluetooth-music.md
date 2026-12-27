# Bluetoothで流す音楽

Echo Showは、スマートフォンやタブレットのBluetoothスピーカーになります。端末からEcho Showに音楽を流している間は、待機画面に再生中のカードが表示され、Museからも再生を操作できます。

## 待機画面のカード

端末が接続していて曲名が分かり、再生している間は、左のウィジェットの束の一番前に再生中のカードが表示されます。再生が始まると、ほかのウィジェットを表示していてもこのカードに切り替わります。カードには、ジャケット写真（届いたとき）、曲名、アーティスト、端末の名前、再生位置が表示されます。再生位置はバーで示し、左に経過時間、右に曲の長さを出します。曲名などが1行に収まらないときは、3秒止まってから最後まで流れ、フェードで最初に戻ります。前の曲、再生と一時停止、次の曲のボタンで操作できます。

「Hey Muse」などで会話が始まっても、音楽は止まりません。会話の間は音量が下がり、終わると元の音量に戻ります。会話の途中でMuseに「次の曲にして」などと頼むと、その場で切り替えます。Museが音楽を流したり曲を替えたりしたときは、会話の画面にも再生中のカードが左から出て、8秒で左へ引っ込みます。

操作ボタンの列の右端にあるボタンを押すと、曲の情報の代わりに、このあと流れる曲がフェードで表示されます。もう一度押すと元に戻ります。今の曲の次から、カードに収まる件数（Echo Show 5では4曲）だけを並べます。次の曲に移ると、一覧が1行上に動きます。曲を押すと、その曲を再生します。端末からプレイリストが届かないときや、今の曲がプレイリストに入っていないときは、このボタンを表示しません。iPhoneは、流している曲とは別のプレイリストを送ってくることがあるためです。1分間操作しないときや、再生が始まったときは、曲の情報の表示に戻ります。

Museが音楽を流したり曲を替えたりしたときは、前に画面を中央や会話カードの側へ動かしていても、このカードを表示して、部屋の絵を右へずらします。Museや「Hey Muse、止めて」で一時停止したときは、カードをすぐにしまって、部屋の絵を中央に戻します。カードのボタンで一時停止したときは、カードはそのまま残ります。

一時停止してから2分たつと、カードは前から下がります。端末が接続している間は、左の束に残っているので、左側をタップするか、左へドラッグすると表示できます。曲名が分からないときは「再生していません」と表示します。端末の接続が切れたときは、すぐに消えます。通話中の画面には表示されません。

## Museからの操作

Museは、次のコマンドで端末の再生を扱えます。端末が接続していないときは、Echo Showの中で再生しているアプリを操作します。

| コマンド | 内容 |
| --- | --- |
| `media.now_playing` | 曲名、アーティスト、アルバム、再生状態、再生位置と長さ、ジャケットの有無 |
| `media.play`、`media.pause` | 再生、一時停止 |
| `media.next`、`media.previous` | 次の曲、前の曲 |
| `media.restart` | 今の曲を最初から |
| `media.queue` | 再生キュー（プレイリスト）。最大50曲で、今の曲の少し前から並べます |
| `media.play_item` | 再生キューの番号（1から）を指定して、その曲を再生します |

再生キューを送るかどうかは端末によって違います。送らない端末では、`media.queue`は今の曲だけが分かることを返します。Museから端末のアプリを起動したり、曲を探して選んだりはできません。

アプリは、Bluetoothのアプリが公開しているメディアのサービス（`com.android.bluetooth/.avrcpcontroller.BluetoothMediaBrowserService`）に接続して、曲の情報を読み、操作を送ります。通知へのアクセスの許可は要りません。

iPhoneは、曲の始めから数秒たっていると、「前の曲」を「今の曲を最初から」として扱います。`media.previous`は、iPhoneが今の曲の始めに戻したと分かったら、もう一度「前の曲」を送って、前の曲に移ります。今の曲を最初から聞くときは`media.restart`を使います。曲の始めから3秒たっていないときは、何もせずに「もう始めにいる」と返します。待機画面のカードの前の曲のボタンは、ほかのプレーヤーと同じで、iPhoneの扱いのままです。

曲を変えたあと、Museは「了解」と言ってから、新しい曲のアーティスト名と曲名を1行で言います（例：了解、浜崎あゆみの「Dearest」だよ）。

## 声だけで操作する

端末が接続して曲を扱えるとき、待ち受け中に「Hey Muse」のあと音楽の操作だけを言うと、アプリがその操作をして、すぐに会話を切ります。会話の画面は開きません。

| 言い方の例 | 操作 |
| --- | --- |
| 次の曲、次、スキップ | 次の曲 |
| 前の曲、前、ひとつ前 | 前の曲 |
| 音楽再生、再生、音楽かけて | 再生 |
| 止めて、一時停止、ストップ | 一時停止 |
| 最初から、頭から、今の曲を最初から | 今の曲を最初から |

「にして」「ください」「お願い」を付けても同じです。「次の曲は何？」のように、ほかの言葉が付くと、いつもの会話になります。起動語のあとの最初の言葉だけが対象で、画面をタップして始めた会話では使えません。

「Hey Muse次の曲」と続けて言っても聞き取れます。聞き取りはMuseの文字起こしを使うので、Museにつないで聞き取るまでの数秒がかかります。Museも同じ言葉を聞いて同じ操作を送ることがあります。アプリが操作してから6秒の間、Museからの音楽の操作は、実行せずに「端末で実行済み」と返します。Museが先に操作していたときは、アプリは操作せずに会話だけを切ります。

## ジャケット写真

LineageOS 18.1のBluetoothは、初期設定ではジャケット写真（AVRCPのカバーアート）を受け取りません。受け取るには、Bluetoothのアプリの設定`avrcp_controller_enable_cover_art`をtrueにするオーバーレイ（`device/bt-coverart-overlay/`）を入れます。ジャケット写真が実際に届くかは、端末がカバーアートを送るかどうかにもよります。

```sh
device/bt-coverart-overlay/build.sh /tmp/btcoverart    # EchoMuseBtCoverArt.apk を作る
adb root
adb push /tmp/btcoverart/EchoMuseBtCoverArt.apk /data/local/tmp/
adb shell 'mount -o rw,remount / &&
  mkdir -p /system/product/overlay/EchoMuseBtCoverArt &&
  cp /data/local/tmp/EchoMuseBtCoverArt.apk /system/product/overlay/EchoMuseBtCoverArt/ &&
  chmod 755 /system/product/overlay/EchoMuseBtCoverArt &&
  chmod 644 /system/product/overlay/EchoMuseBtCoverArt/EchoMuseBtCoverArt.apk &&
  chcon -R u:object_r:system_file:s0 /system/product/overlay/EchoMuseBtCoverArt &&
  mount -o ro,remount /'
adb reboot
```

再起動のあと、`adb shell dumpsys bluetooth_manager | grep "Cover Artwork"`が`True`を返せば有効になっています。

それでもジャケット写真が出ず、ログに`Failed to find provider info for com.android.bluetooth.avrcpcontroller.AvrcpCoverArtProvider`と出るときは、写真を渡す部品が無効のままです。次のコマンドで有効にします。この設定は再起動しても残ります。実行するとBluetoothのアプリが起動し直すので、接続している端末は一度切れます。

```sh
adb root
adb shell pm enable com.android.bluetooth/.avrcpcontroller.AvrcpCoverArtProvider
adb unroot
```
