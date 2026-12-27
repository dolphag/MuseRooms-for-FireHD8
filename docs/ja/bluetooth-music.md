# Bluetoothで流す音楽

Echo Showは、スマートフォンやタブレットのBluetoothスピーカーになります。端末からEcho Showに音楽を流している間は、待機画面に再生中のカードが表示され、Museからも再生を操作できます。

## 待機画面のカード

端末が接続していて曲名が分かり、再生している間は、左のウィジェットの束の一番前に再生中のカードが表示されます。再生が始まると、ほかのウィジェットを表示していてもこのカードに切り替わります。カードには、ジャケット写真（届いたとき）、曲名、アーティスト、端末の名前、再生位置が表示されます。前の曲、再生と一時停止、次の曲のボタンで操作できます。

カードの右上のボタンを押すと、曲の情報の代わりにプレイリストが表示されます。もう一度押すと元に戻ります。プレイリストはスクロールせず、カードに収まる件数（Echo Show 5では4曲）だけを表示します。今の曲は強調され、上から2行目に来るように並びます。曲を押すと、その曲を再生します。プレイリストを送らない端末では、その旨が表示されます。1分間操作しないときや、再生が始まったときは、曲の情報の表示に戻ります。

一時停止してから2分たつとカードは消えます。端末の接続が切れたときは、すぐに消えます。通話中の画面には表示されません。

## Museからの操作

Museは、次のコマンドで端末の再生を扱えます。端末が接続していないときは、Echo Showの中で再生しているアプリを操作します。

| コマンド | 内容 |
| --- | --- |
| `media.now_playing` | 曲名、アーティスト、アルバム、再生状態、再生位置と長さ、ジャケットの有無 |
| `media.play`、`media.pause` | 再生、一時停止 |
| `media.next`、`media.previous` | 次の曲、前の曲 |
| `media.queue` | 再生キュー（プレイリスト）。最大50曲で、今の曲の少し前から並べます |
| `media.play_item` | 再生キューの番号（1から）を指定して、その曲を再生します |

再生キューを送るかどうかは端末によって違います。送らない端末では、`media.queue`は今の曲だけが分かることを返します。Museから端末のアプリを起動したり、曲を探して選んだりはできません。

アプリは、Bluetoothのアプリが公開しているメディアのサービス（`com.android.bluetooth/.avrcpcontroller.BluetoothMediaBrowserService`）に接続して、曲の情報を読み、操作を送ります。通知へのアクセスの許可は要りません。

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
