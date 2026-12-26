# 本体上部のボタン（休むボタン）

Echo Show 5 の上にあるマイクのボタンを、Echo Muse の「休む」ボタンとして使います。

## 動き

- 短く押す（マイクがオンのとき）: 休む画面になります。Muse の寝ている動画（`sleeping`）を流し、時計やウィジェットを隠して、画面を暗くします。休んでいる間は「Hey Muse」を聞きません。もう一度短く押すか、画面をタップすると戻ります。
- 長押し: マイクがハードで切れます（上のランプが赤くなります）。これは本体の動きで、アプリは変えていません。
- マイクが切れている間に押すと、本体がマイクをオンに戻します。このときは休む画面にしません。

マイクが切れている間、画面に説明は出しません。左上の Muse のロゴが赤い斜線入りになるだけです。話そうとしたときにマイクが切れていたら、ボタンの位置を指して「押してマイクON」と出します。

## しくみ

このボタンは、本体の中では `gating` という入力装置で、押すたびに電源キー（KEY_POWER）を送ります。そのままだと画面が消えてロックされます。

キー割り当てのファイルを置いて、電源キーの代わりに F12 を送るようにしています。アプリは F12 を受けて、押していた長さで判断します（0.8 秒より短ければ「休む」）。

## 端末への設定

アプリのリポジトリには入っていない、端末側の設定です。端末を作り直したときは、もう一度行います。

1. 開発者向けオプションで「ルート権限でのデバッグ」をオンにする
2. 次を実行して、端末を再起動する

```sh
adb root
adb shell 'mkdir -p /data/system/devices/keylayout &&
  printf "key 116   F12\n" > /data/system/devices/keylayout/gating.kl &&
  chown -R system:system /data/system/devices &&
  chmod 775 /data/system/devices /data/system/devices/keylayout &&
  chmod 644 /data/system/devices/keylayout/gating.kl &&
  restorecon -R /data/system/devices'
adb reboot
```

効いているかは `adb shell dumpsys input | grep -A3 gating` で、`KeyLayoutFile: /data/system/devices/keylayout/gating.kl` と出るかで確かめます。

元に戻すときは、このファイルを消して再起動します。
