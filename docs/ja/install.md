# インストール

Echo Museを使う人に向けた、インストールとペアリングの手順です。自分でビルドする場合は[development.md](development.md)を参照してください。

## 用意するもの

- Echo Show 5の第1世代か第2世代。アンロックして、Android 11以降（このフォークはLineageOS 18.1で確かめています）を入れ、開発者向けオプションでUSBデバッグをオンにしておきます。アンロックの方法は、このリポジトリでは扱いません。
- `adb`が使えるパソコン（Android SDK Platform-Tools）。
- Museのアカウントと、スマホのMuseアプリ。

## APKで入れる（おすすめ）

[GitHub Releases](https://github.com/ttsuru/echo-muse/releases)にある、署名済みのAPKで入れることをおすすめします。リリースのAPKは、GitHub Actionsでビルドして署名しています。

1. 使うバージョンの`echo-muse-vX.Y.Z.apk`と`SHA256SUMS`を、同じフォルダにダウンロードします。
2. ファイルが壊れていないか確かめます。`OK`と出れば問題ありません。

   ```sh
   shasum -a 256 -c SHA256SUMS
   ```

3. Echo ShowをUSBでつなぎ、インストールして起動します。

   ```sh
   adb install -r -g echo-muse-vX.Y.Z.apk
   adb shell appops set jp.nuits.echomuse SYSTEM_ALERT_WINDOW allow
   adb shell am start -n jp.nuits.echomuse/io.github.ttsuru.echomuse.ui.MainActivity
   ```

リリースのAPKは、次の証明書で署名しています。確かめるときは、Android SDKの`apksigner verify --print-certs echo-muse-vX.Y.Z.apk`で表示されるSHA-256と比べてください。

```text
e901ffb4561804868e9d433bbaf5b4e73bc75b933afba733fa42d6f426b0cd18
```

## セットアップとペアリング

起動すると、画面がセットアップを案内します。

1. [gadgets.muse.ai](https://gadgets.muse.ai/settings/sdk-tokens)でSDKトークン（`mgst_…`）を作ります。
2. トークンを登録します。画面で入力するか、リポジトリの`scripts/set-sdk-token.sh --open-pairing`（macOS、Linux）か`scripts/set-sdk-token.ps1 -OpenPairing`（Windows）でADBから送ります。スクリプトは、トークンを伏せて入力させるので、シェルの履歴に残りません。
3. スマホのMuseアプリで、設定 > デバイス > 開発者モード > コミュニティデバイスを許可をオンにします。画面に出ている`MuseGadget…`のデバイスを追加します。
4. 設定を開くときのパスコード（4〜8桁の数字）を決めます。「あとで」を選んでも、設定から決められます。

終わると待機画面になります。「Hey Muse」と言うか、画面をタップすると話せます。使い方は[user-guide.md](user-guide.md)を参照してください。

## アップデート

リリース版のAPKを入れ、キオスクにしてアプリがデバイスオーナーになっていれば、アプリが自分でアップデートします。起動して3分後と、そのあと6時間ごとに、GitHub Releasesに新しいバージョンがあるかを確かめます。新しいバージョンがあれば、APKをダウンロードして入れ、アプリを起動し直します。会話の途中では入れず、会話が終わるのを待ちます。

アプリは、次のことをすべて確かめてから入れます。1つでも合わなければ入れません。

- APKのSHA-256が、リリースの`SHA256SUMS`と一致する。
- APKがこのアプリで、今より新しいバージョンである。
- APKの署名の証明書が、今入っているアプリと同じである。

自動アップデートは、設定の「接続」にある「自動アップデート」でオフにできます。デバッグビルドとデバイスオーナーでないアプリは、自動ではアップデートしません。

手で入れるときは、新しいバージョンのAPKを、同じコマンドで上書きインストールします。ペアリング、設定、部屋の動画、ウィジェットはそのまま残ります。

```sh
adb install -r -g echo-muse-vX.Y.Z.apk
```

アップデートでセットアップの項目が増えたときは、アップデートのあとに、増えた項目だけを一度表示します。

## 自分でビルドしたAPKから乗り換える

署名の違うAPKは、上書きインストールできません。自分でビルドしたAPK（デバッグ用など）からリリースのAPKに乗り換えるときは、先にアンインストールします。アンインストールすると、ペアリング、設定、部屋の動画、ウィジェット、パスコードが消えます。Echo Museを専用の機械にしている場合は、[kiosk.md](kiosk.md)の「やめる」の手順を先に行ってください。

```sh
adb uninstall jp.nuits.echomuse
```

そのあと、「APKで入れる」から始めます。

## パスコードを忘れたとき

ADBから消せます。消したあとは、誰でも設定を開けるので、設定からもう一度決めてください。

```sh
adb shell am broadcast -n jp.nuits.echomuse/io.github.ttsuru.echomuse.service.AdminCommandReceiver -a jp.nuits.echomuse.ACTION_RESET_PIN
```
