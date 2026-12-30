# フォーク元の更新を取り込む

フォーク元の更新は、上書きではなくgitのマージで取り込みます。このフォークの改修はコミットとして残るので、取り込んでも消えません。

## 手順

リポジトリのフォルダで、PowerShell 7から実行します。

```powershell
pwsh hd8/sync-upstream.ps1
```

スクリプトは次のことをします。`hd8`ブランチへの反映、push、端末へのインストールはしません。

1. フォーク元の最新リリースを調べます。もう取り込んであれば、そこで終わります。
2. `sync/vX.Y.Z`ブランチを作り、リリースをマージします。
3. 競合があれば、ファイル名を表示して止まります。
4. テスト、ビルド、lintを実行します。失敗があれば、内容を表示して止まります。
5. すべて通ったら、マージをコミットします。

問題がなければ、端末に入れて動作を確かめます。新しく加わった権限が自動で許可されないように、`-g`は付けません。

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

そのあと、`hd8`に反映します。

```powershell
git switch hd8
git merge --ff-only sync/vX.Y.Z
```

途中で止まったときは、直してから`git commit`で完了します。やめるときは、`git merge --abort`のあとに`git switch hd8`で戻り、`sync/vX.Y.Z`ブランチを削除します。

取り込んだら、`hd8/release.txt`を`1`に戻します（[リリースを出す](release.md)）。

## 改修が消えない仕組み

- **独自の処理は、フォーク元にないファイルに置きます。** コードは`app/src/main/java/io/github/muserooms/hd8/`、文言は`res/values*/hd8.xml`、文書は`hd8/`です。
- **フォーク元のファイルには、短い呼び出しだけを入れます。** 行の終わりに`// HD8`と書きます。
- **テストが見張ります。** `Hd8HooksTest`は、呼び出しがすべて残っているかを確かめます。マージで1つでも消えると失敗し、消えた呼び出しの名前を表示します。
- **READMEは2つに分けています。** GitHubのトップページには`.github/README.md`が表示されます。ルートの`README.md`は、フォーク元のままにします。

## フォーク元のファイルに入れた改修

| ファイル | 改修 |
| --- | --- |
| `service/MuseRoomsRuntime.kt` | `CallTrouble`の呼び出し5か所、`MusicInCall`の呼び出し3か所、`MusicApp`の呼び出し3か所、`MuseUsage`の呼び出し3か所、`MuseMessages`の呼び出し3か所、`Hd8Version.base`の呼び出し、`DeviceProfile`の読み込みと端末情報 |
| `ui/MainActivity.kt` | `CallTroubleView`の追加、`MuseUsageView`の呼び出し2か所、マイクの案内、`Hd8Layout.artY` |
| `service/BluetoothMusic.kt`、`service/DeviceCommandHandler.kt`、`service/MediaControls.kt` | `TabletMusic`の呼び出し |
| `service/RoomControls.kt` | アクションの上限 |
| `screen/ScreenGeometry.kt` | ウィジェットの高さ |
| `kiosk/Kiosk.kt`、`AndroidManifest.xml` | `HomeAlias`、`sensorLandscape`、Spotifyの`<queries>` |
| `app/build.gradle.kts` | `UPDATE_REPOSITORY`、バージョンに足す番号 |
| `service/AppUpdater.kt` | `Hd8Version`の呼び出し2か所 |
| `.github/workflows/` | `release.yml`を止める条件、`ci.yml`のブランチ、`actions.lock`の`hd8-release.yml` |
| `.gitattributes` | 照合用テキストの改行 |
| `ScreenGeometryTest.kt`、`ScreenTextGoldenTest.kt` | ウィジェットの高さの期待値 |

フォーク元がコードを別のファイルへ移すと、競合することがあります。そのときはフォーク元のコードを採用し、移った先に同じ呼び出しを入れ直してください。
