# 本体上部のボタン（休むボタン）

Echo Show 5 の上にあるマイクのボタンを、Echo Muse の「休む」ボタンとして使います。

## 動き

- 短く押す（マイクがオンのとき）: 休む画面になります。Muse の寝ている動画（`sleeping`）を流し、時計やウィジェットを隠して、画面を暗くします。休んでいる間は「Hey Muse」を聞きません。もう一度短く押すか、画面をタップすると戻ります。
- 長押し: マイクがハードで切れます（上のランプが赤くなります）。これは本体の動きで、アプリは変えていません。
- マイクを実際に入り切りするのは長押しだけです。マイクが切れている間に短く押すと、ランプは消えますが、マイクは切れたままです。赤いランプを点けっぱなしにせずにマイクを切っておくための、本体の動きです。このときアプリは休む画面にせず、ロゴを控えめなグレーの斜線にします。

マイクが切れている間、画面に説明は出しません。左上の Muse のロゴが斜線入りになるだけです（ランプが赤いときは赤、ランプを消したときはグレー）。ミュートになった瞬間は、画面のふちが赤く光ってすぐ消えます。話そうとしたときにマイクが切れていたら、ボタンの位置を指して「長押しでマイクON」と出します。

アプリは、本体のマイクの状態ファイル（`/sys/devices/platform/amazon-gating/state`）が「ミュート」のとき、またはマイクから完全な無音が届いているときに、ミュートとみなします。ランプが消えていてもマイクが切れていることがあるので、無音も見ています。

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

## 標準ランチャーを止める

Echo Muse は端末のホームとして登録されています。それでも Android 標準のランチャー（`com.android.launcher3`）が入っていると、Echo Muse が一瞬止まったとき（アプリの入れ直しなど）に、アプリ切り替えの画面が前に出ます。

専用の端末として使うので、標準のランチャーは無効にしています。こうすると、Echo Muse が止まっても、すぐに Echo Muse が立ち上がり直します。

```sh
adb shell pm disable-user --user 0 com.android.launcher3
```

元に戻すときは `adb shell pm enable com.android.launcher3` です。
