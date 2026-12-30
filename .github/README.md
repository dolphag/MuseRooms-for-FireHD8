# MuseRooms for Fire HD 8

Amazon Fire HD 8（第10世代）を、[Muse](https://muse.ai/)のスマートディスプレイにするAndroidアプリです。Echo Show 5向けの[muserooms/android](https://github.com/muserooms/android)をフォークし、Fire HD 8の画面とタブレットとしての使い方に合わせて直しています。

> 個人が作った非公式のフォークです。Meta、Amazon、フォーク元の開発者が作ったものでも、認めたものでもありません。

![アバターの部屋と時計が出ている待機画面](../docs/ja/images/home.jpg)

画像はフォーク元のもので、Echo Show 5（960×480）の画面です。Fire HD 8でも横向きで表示します。縦向きには対応していません。

## できること

待機画面では、Museと一緒に作った部屋にアバターがいます。画面をタップするか「Hey Muse」と言うと、字幕付きで会話できます。ウィジェット、iPhoneの通知の表示など、機能はフォーク元のv0.5.0をもとにしています。iPhoneの電話をこの端末で受ける機能は、Echo Show 5専用の設定が必要なので使えません。

### 端末に入れたSpotifyを操作する

Fire HD 8にSpotifyを[Google Playストアから入れる](#動作を確認した環境)と、待機画面の再生中カードに曲名、アーティスト、ジャケットが出ます。カードのボタンやMuseから、再生、一時停止、曲送りができます。使う前に、[「通知へのアクセス」の許可](../hd8/fire-hd-8.md#端末の音楽アプリを操作する)が必要です。MuseがSpotifyと連携していれば、「Spotifyで〇〇を再生して」と曲名でも頼めます。曲が始まると会話を閉じ、カードを出します。

### Museの使用量を見る

待機画面のロゴの下に、使用量を小さな円グラフで出せます。値はMuseが定期的に送るので、はじめに[Museへの頼み方](../hd8/fire-hd-8.md#museの使用量)の文をMuseに渡してください。v0.5.0-hd8-2から使えます。

### スマートフォンのBluetoothスピーカーにする

もとのLineageOSでは、スマートフォンの音楽の出力先にFire HD 8を選べません。[別の設定](../hd8/bt-speaker.md)をすると選べるようになり、iPhoneの音楽が鳴ることを確かめました。端末のシステム領域を書き換えるので、必要な人だけ行ってください。

- つなげるスマートフォンは、同時に1台だけです。
- 曲名、ジャケット、再生中カードは出ません。Fire HD 8やMuseから、一時停止や曲送りもできません。
- 設定をしている間は、Fire HD 8の音をBluetoothのヘッドホンへ流せません。

詳しくは[フォーク元の説明](../docs/ja/README.md)と[使い方](../docs/ja/user-guide.md)を参照してください。

## Fire HD 8向けに直したところ

| 項目 | フォーク元（Echo Show 5向け） | このフォーク |
| --- | --- | --- |
| ウィジェットと再生中カード | 高さは960×480の画面に合わせて固定 | 横向きの1280×800の画面に合わせて、高さを伸ばす |
| 画面の向き | 横向きの片方だけ | 左右どちらの横向きにも回る（縦向きには非対応）。Androidの「画面の自動回転」をオンにして使う |
| Museに伝える端末の情報 | 「Echo Show 5」で固定 | 端末名、型番、Androidのバージョンを端末から取得 |
| ホームアプリ | いつもホームアプリの候補になる | キオスクを有効にしたときだけ候補になる |
| マイクの音が届かないときの案内 | 本体上部のボタンを指す | Fire HD 8にはそのボタンがないので、文字だけで知らせる |
| 利用上限などで会話できないとき | 画面に何も出ない | 理由を画面に出す |
| 保存できるアクション（動画） | 16本 | 32本 |
| 再生中カード | スマートフォンで再生している曲の情報を表示 | 端末に入れた音楽アプリの曲情報を表示 |
| Museの使用量 | 出ない（ウィジェットとして追加することは可能） | 待機画面のロゴの下に、円グラフで出せる |
| 新しいバージョンの確認先 | フォーク元 | このリポジトリ |

画面全体の拡大には、フォーク元の仕組みをそのまま使っています。Echo Show 5で動かしたときの画面の大きさと端末の情報は、フォーク元と同じです。変更したファイルなどの詳細は[Fire HD 8で使う](../hd8/fire-hd-8.md)にまとめています。

## 動作を確認した環境

| 項目 | 内容 |
| --- | --- |
| 端末 | Fire HD 8 第10世代（`onyx`、1280×800） |
| OS | LineageOS 18.1（Android 11） |
| 追加で入れたもの | MindTheGapps（`MindTheGapps-11.0.0-arm64-20230922_081122.zip`）。Google Playストアを含むGoogleアプリのパッケージ |
| 音楽アプリ | Spotify 9.2.10（Google Playストアから） |

Android 11以降が必要なので、Fire OSのままでは動きません。LineageOSの入れ方は、このリポジトリでは扱いません。

**LineageOSだけでは、Google Playストアは入りません。** Spotifyなどをストアから入れるときは、Googleアプリのパッケージも必要です。LineageOSの公式サイトの[Google apps](https://wiki.lineageos.org/gapps/)に、入手先と注意点があります。LineageOSを入れたあと、最初に起動する前に入れます。MuseRooms自体は、Google Playがなくても使えます。

次の動作は、Fire HD 8ではまだ確かめていません。

- キオスク（Googleアカウントが入っている端末では設定できません。[詳しい説明](../hd8/fire-hd-8.md#キオスク)）
- スマートフォンのBluetoothスピーカーにする設定を取り消して、入れる前の状態に戻すこと

## インストール

[Releases](https://github.com/dolphag/MuseRooms-for-FireHD8/releases/latest)にある、署名済みのAPKを使います。パソコンに[Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools)（`adb`）を入れ、端末のUSBデバッグをオンにしておきます。

1. `muserooms-vX.Y.Z-hd8-N.apk`をダウンロードします。
2. 端末をUSBでつなぎ、ダウンロードしたフォルダで、インストールして起動します。

   ```powershell
   adb install -g muserooms-vX.Y.Z-hd8-N.apk
   adb shell appops set io.github.muserooms SYSTEM_ALERT_WINDOW allow
   adb shell am start -n io.github.muserooms/.ui.MainActivity
   ```

3. 画面の案内に沿って、SDKトークンの登録とペアリングをします。手順は[インストール](../docs/ja/install.md#セットアップとペアリング)にあります。

新しいバージョンが出ると、待機画面で知らせます。新しいAPKをダウンロードし、`adb install -r`で上書きしてください。設定とペアリングは残ります。

フォーク元のアプリや、自分でビルドしたアプリが入っているときは、署名が違うので上書きできません。先にアンインストールします。設定とペアリングは消えます。

APKの署名の証明書（SHA-256）は次のとおりです。Android SDKの`apksigner verify --print-certs`で確かめられます。

```text
574c8e725fe6cd111af619c117637e6d567b622b4b35f4228aa1e7dd781525e3
```

### 自分でビルドする

パソコンにAndroid Studio（Android SDKを含む）を入れ、端末のUSBデバッグをオンにしておきます。次はWindowsのPowerShellでの手順です。

1. ソースコードを取得します。

   ```powershell
   git clone -b hd8 https://github.com/dolphag/MuseRooms-for-FireHD8.git
   cd MuseRooms-for-FireHD8
   ```

2. ビルドします。

   ```powershell
   $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   .\gradlew.bat :app:assembleDebug
   ```

3. 端末をUSBでつなぎ、インストールして起動します。

   ```powershell
   $adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
   & $adb install -r -g app\build\outputs\apk\debug\app-debug.apk
   & $adb shell appops set io.github.muserooms SYSTEM_ALERT_WINDOW allow
   & $adb shell am start -n io.github.muserooms/.ui.MainActivity
   ```

4. 画面の案内に沿って、SDKトークンの登録とペアリングをします。手順は[インストール](../docs/ja/install.md#セットアップとペアリング)にあります。

自分でビルドしたアプリでは、アプリ内の「更新」を使えません。新しくするときは、`git pull`のあとに2を行い、`-g`を付けずに上書きします。設定とペアリングは残ります。`-g`を付けると、新しく加わった権限（v0.5.0では連絡先と通話履歴）も自動で許可されます。

```powershell
& $adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## echo-museと一緒に使うとき

[echo-muse](https://github.com/nuitsjp/echo-muse)とはアプリIDが違うので、同じ端末に両方を入れられます。ただし、どちらも常駐してマイクを使うため、片方に音が届かなくなることがあります。使わないほうは「設定」アプリから強制停止してください。

## 文書

| 文書 | 内容 |
| --- | --- |
| [Fire HD 8で使う](../hd8/fire-hd-8.md) | このフォークの変更点、ビルド、Windowsでのテスト |
| [Bluetoothスピーカーにする](../hd8/bt-speaker.md) | スマートフォンの音楽を鳴らす手順と、使えない機能 |
| [使い方](../docs/ja/user-guide.md) | 会話、部屋、ウィジェット、音楽、設定 |
| [アバターの部屋](../docs/ja/rooms.md) | Museに部屋を作ってもらう流れと頼み方 |
| [セキュリティ](../docs/ja/security.md) | 送る情報、保存する情報 |
| [フォーク元の説明](../docs/ja/README.md) | すべての機能と文書の一覧 |
| [変更履歴](../hd8/CHANGELOG.md) | このフォークの変更（フォーク元の変更は[CHANGELOG.md](../CHANGELOG.md)） |
| [リリースを出す](../hd8/release.md) | バージョンの付け方、手順、署名の鍵 |
| [フォーク元の更新を取り込む](../hd8/upstream-sync.md) | 取り込みの手順と、改修の置き場所 |

`hd8/`にある文書は、このフォークのものです。それ以外はフォーク元の文書を引き継いだもので、「Echo Show」と書かれているところは、Fire HD 8に読み替えてください。英語の説明は[フォーク元のREADME](https://github.com/muserooms/android#readme)にあります。

## フォークの系譜

1. [nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)：Echo Show 5（第2世代）向けの元のアプリ
2. [muserooms/android](https://github.com/muserooms/android)：アバターの部屋などを加えたフォーク
3. このリポジトリ：Fire HD 8向けのフォーク

Museとの接続には、Metaの[Muse Gadget SDK](https://github.com/meta/muse-gadget-sdk)のフォークである[muserooms/muse-gadget-android](https://github.com/muserooms/muse-gadget-android)を使います。

## ライセンス

[MIT](../LICENSE)です。[nuitsjp/echo-muse](https://github.com/nuitsjp/echo-muse)と[muserooms/android](https://github.com/muserooms/android)のコード（MIT）と、Gradle Wrapper（Apache-2.0）を含みます。

Museとその名前、アイコン、声、アバター、音はMetaのものです。このリポジトリに含むMuseのロゴと、接続時と切断時の音は、Meta Platforms, Inc.の著作物で、MITライセンスの対象ではありません。詳しくは[third-party-notices.md](../docs/third-party-notices.md)を参照してください。
