# スマートフォンのBluetoothスピーカーにする

Fire HD 8（第10世代、LineageOS 18.1）で、スマートフォンの音楽を鳴らせるようにする手順です。もとのLineageOSでは、Bluetoothの音楽を受ける機能がオフになっていて、スマートフォンの出力先に出ません。

使わない人は、この手順を行う必要はありません。端末のシステム領域を書き換えるので、内容を読んでから行ってください。

## できることと、できないこと

| 項目 | 状態 |
| --- | --- |
| スマートフォンの音楽を鳴らす | できる |
| 曲名、再生中カード、一時停止や曲送り | できない |
| ジャケット写真 | できない |
| 2台のスマートフォンを同時につなぐ | できない（1台ずつ） |
| Fire HD 8の音をBluetoothのヘッドホンへ流す | できなくなる |
| Bluetoothのヘッドセットで通話する | できなくなる |

曲名などが使えないのは、このLineageOSのBluetoothが、受ける側としてスマートフォンの機能を調べる処理を組み込まずに作られているためです（`BTA_AV_SINK_INCLUDED`が無効）。設定では変えられず、LineageOSの作り直しが必要です。送る側の機能（`profile_supported_a2dp`）もオンにする方法を試しましたが、スマートフォンと逆向きにつながり、音楽を受けられなくなりました。

## 入れる

パソコンにAndroid Studio（Android SDKを含む）を入れ、端末のUSBデバッグをオンにしておきます。

1. 端末の「設定」→「システム」→「開発者向けオプション」で、「ルート状態でのデバッグ」をオンにします。
2. Museとの会話を終えてから、パソコンで次を実行します。端末は再起動します。

   ```powershell
   pwsh hd8/bt-speaker/bt-speaker.ps1
   ```

3. 「ルート状態でのデバッグ」をオフに戻します。入れた設定は残ります。

LineageOSを更新すると、入れたファイルが消えることがあります。そのときは、もう一度行います。

## スマートフォンをつなぐ

1. 前にペアリングしたことがあるときは、両方の登録を解除します。
2. 端末の「接続済みのデバイス」で「新しいデバイスとペア設定する」を開き、スマートフォンから端末を選びます。
3. 端末の一覧で、スマートフォンの歯車を押します。「メディアの音声」を一度オフにし、5秒ほど待ってオンにします。
4. スマートフォンで音楽を流し、出力先に端末を選びます。

端末の一覧でスマートフォンの名前や「接続」を押すと、テザリング（インターネットアクセス）にもつながり、スマートフォンの回線を使うことがあります。3の操作では、音楽だけがつながります。

## 鳴らないとき

| 症状 | 対処 |
| --- | --- |
| 出力先に出ない | ほかのスマートフォンがつながっていれば、先に切ります。そのあと「メディアの音声」を入れ直します |
| 出力先に出るが、音が出ない | 「メディアの音声」を入れ直し、もう一度再生します |
| 音が小さい | スマートフォンと端末の両方の音量を上げます。端末を再起動したあとに、端末側の音量が下がっていたことがあります |

音が出ないのは、再生の操作の接続が音楽より先につながったときです。端末がどのスマートフォンの音を鳴らすかを決められず、届いた音を捨てます。

## 元に戻す

「ルート状態でのデバッグ」をオンにして、次を実行します。端末は再起動します。この操作は、まだ端末で試していません。

```powershell
pwsh hd8/bt-speaker/bt-speaker.ps1 -Remove
```

## 変える設定

| 設定 | 値 | 理由 |
| --- | --- | --- |
| `profile_supported_a2dp_sink`、`profile_supported_avrcp_controller` | `true` | 音楽を受ける機能 |
| `profile_supported_a2dp` | `false` | オンにすると、逆向きにつながる |
| `profile_supported_avrcp_target` | `true` | `enablenewavrcp`が有効なままオフにすると、音楽がつながった直後にBluetoothが落ちる |
| `profile_supported_hs_hfp` | `false` | Echo Show 5用のLineageOSに合わせる |
| `a2dp_sink_automatically_request_audio_focus` | `true` | 端末を操作しなくても音を出す |
| `avrcp_controller_enable_cover_art` | `true` | ジャケット写真を受ける設定。今のLineageOSでは効果がない |
| `bluetooth_class_of_device`（Settings.Global） | `0x200414` | もとの値ではスマートフォンと名乗る。Echo Show 5用のLineageOSと同じ、スピーカーの値にする |
| `persist.bluetooth.enablenewavrcp` | `false` | 新しい方式は送る側専用なので、Echo Show 5用のLineageOSと同じ方式にする |

`true`と`false`の設定（`persist.bluetooth.enablenewavrcp`を除く）は、[オーバーレイ](bt-speaker/res/values/bools.xml)で変えます。オーバーレイは`/system/product/overlay/Hd8BtSpeaker/`に置きます。
