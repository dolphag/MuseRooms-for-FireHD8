# 本体上部のボタン（休むボタン）

Echo Show 5の上部にあるマイクのボタンを、Muse Roomsでは画面を休ませるボタンとして使います。

## 動作

| 操作 | 動作 |
| --- | --- |
| 短く押す | マイクがオンでもミュート中でも、休む画面になります。もう一度短く押すか、画面をタップすると戻ります。 |
| 長押し | マイクがハードウェアで切れ、上部のランプが赤くなります。これは本体の動作で、アプリは変更していません。 |

休む画面では、Museが寝ている動画（`sleeping`）を流し、時計とウィジェットを隠して画面を暗くします。休んでいる間は「Hey Muse」を聞き取りません。

マイクを実際にオン・オフできるのは長押しだけです。マイクが切れている間に短く押すと、ランプは消えますが、マイクは切れたままです。赤いランプを点けずにマイクを切っておけるよう、本体がこう動作します。このときアプリは休む画面に切り替えるので、マイクを切ったまま休む状態になります。休む画面とミュートが重なったときは、休む画面の表示を優先します。休む画面から戻ってもマイクが切れたままなら、ロゴは控えめなグレーの斜線入りになります。

マイクが切れている間、画面に説明は表示しません。左上のMuseのロゴが斜線入りになるだけです。斜線の色は、ランプが赤いときは赤、ランプを消したときはグレーです。ミュートになった直後は、画面のふちが一瞬赤く光ります。マイクが切れている状態で話そうとすると、ボタンの位置を指して「長押しでマイクをオン」と表示します。

アプリがミュートと判断するのは、本体のマイクの状態ファイル（`/sys/devices/platform/amazon-gating/state`）がミュートを示しているときか、マイクから完全な無音が届いているときです。ランプが消えていてもマイクが切れていることがあるため、無音も判断に使っています。

## しくみ

このボタンは、本体の中では`gating`という入力デバイスです。押すたびに電源キー（KEY_POWER）を送るので、そのままでは画面が消えてロックされます。

そこでキーレイアウトのファイルを置き、電源キーの代わりにF12を送るようにしています。アプリはF12を受け取り、押していた長さで操作を判断します。0.8秒より短ければ「休む」として扱います。

## 端末の設定

この設定はアプリのリポジトリには含まれず、端末側で行います。端末をセットアップし直したときは、もう一度設定してください。

1. 開発者向けオプションで「ルート権限でのデバッグ」をオンにします。
2. 次のコマンドを実行して、端末を再起動します。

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

設定が反映されたかは、`adb shell dumpsys input | grep -A3 gating`で確認できます。`KeyLayoutFile: /data/system/devices/keylayout/gating.kl`と表示されれば反映されています。

元に戻すときは、このファイルを削除して再起動してください。

## 標準ランチャーを無効にする

Muse Roomsは端末のホームアプリとして登録されています。ただ、Android標準のランチャー（`com.android.launcher3`）が入っていると、Muse Roomsが一瞬止まったときにアプリ切り替えの画面が前面に出ます。たとえばアプリを再インストールしたときです。

この端末は専用機として使うので、標準のランチャーは無効にしています。無効にすると、Muse Roomsが止まってもすぐにMuse Roomsが再起動します。

```sh
adb shell pm disable-user --user 0 com.android.launcher3
```

元に戻すときは`adb shell pm enable com.android.launcher3`を実行してください。

## 上下のふちの帯を消す

全画面表示でも、上下のふちからスワイプすると、Androidのステータスバーとナビゲーションバーが空の帯として一瞬表示されます。アプリからは止められないため、システム側でバーの高さを0にしています。

| バー | 方法 |
| --- | --- |
| 上（ステータスバー） | 高さを0にするオーバーレイ（`device/nobars-overlay/`）を`/system/product/overlay/MuseRoomsNoBars/`に置きます。 |
| 下（ナビゲーションバー） | ジェスチャー方式のオーバーレイが優先されるため、上のオーバーレイだけでは消えません。LineageOSの「ナビゲーションの目印」の設定をオフにして、LineageOSに元からある、下のバーの高さを0にするオーバーレイ（nohint）を有効にします。 |

```sh
device/nobars-overlay/build.sh /tmp/nobars        # MuseRoomsNoBars.apk を作る
adb root
adb push /tmp/nobars/MuseRoomsNoBars.apk /data/local/tmp/
adb shell 'mount -o rw,remount / &&
  rm -rf /system/product/overlay/EchoMuseNoBars &&
  mkdir -p /system/product/overlay/MuseRoomsNoBars &&
  cp /data/local/tmp/MuseRoomsNoBars.apk /system/product/overlay/MuseRoomsNoBars/ &&
  chmod 755 /system/product/overlay/MuseRoomsNoBars &&
  chmod 644 /system/product/overlay/MuseRoomsNoBars/MuseRoomsNoBars.apk &&
  chcon -R u:object_r:system_file:s0 /system/product/overlay/MuseRoomsNoBars &&
  mount -o ro,remount /'
adb shell content insert --uri content://lineagesettings/system \
  --bind name:s:navigation_bar_hint --bind value:s:0
adb reboot
```

`rm -rf`の行は、0.2.2より前のバージョンで使っていた古い名前（`EchoMuseNoBars`）の同じオーバーレイを消します。

反映されたかは、`adb shell dumpsys window | grep "InsetsSource type=ITYPE_"`で確認できます。ステータスバーとナビゲーションバーのframeの高さが0になっていれば反映されています。

元に戻すときは、オーバーレイのフォルダを削除し、`navigation_bar_hint`を1に戻して再起動してください。
