# リリースを出す

タグをpushすると、GitHub Actions（`.github/workflows/hd8-release.yml`）が署名済みのAPKを作り、[GitHub Releases](https://github.com/dolphag/MuseRooms-for-FireHD8/releases)で公開します。

## バージョンの付け方

`0.5.0-hd8-2`は、フォーク元の0.5.0をもとにした2回目のリリースです。フォーク元と同じ番号を使うと、取り込むときにタグがぶつかるので、分けています。

| 部分 | 決まる場所 |
| --- | --- |
| `0.5.0` | `app/build.gradle.kts`の`versionName`。フォーク元のままにする |
| `2` | `hd8/release.txt`。リリースのたびに1つ上げ、フォーク元の新しいバージョンを取り込んだら`1`に戻す（最大99） |

`versionCode`は、フォーク元の番号の100倍に`hd8/release.txt`の数を足したものです。

## 手順

1. `hd8/release.txt`の数を決めます。
2. `hd8/CHANGELOG.md`の「次のバージョン」を、`## 0.5.0-hd8-2 - YYYY-MM-DD`に変えます。リリースの説明文になります。
3. コミットして`hd8`にpushします。
4. タグを付けてpushします。

   ```powershell
   git tag -a v0.5.0-hd8-2 -m "v0.5.0-hd8-2"
   git push origin v0.5.0-hd8-2
   ```

タグとバージョンが合わないとき、変更履歴に節がないとき、テストに失敗したときは、公開せずに止まります。

公開せずに試すときは、GitHubの「Actions」から「HD8 Release」を手動で実行します。説明文が実行結果に、チェックサムと署名の証明書が実行の記録に出ます。APKは残りません。

## 署名の鍵

署名の鍵は、リポジトリのSecretsの`HD8_RELEASE_KEYSTORE_BASE64`（キーストアをBase64にしたもの）と`HD8_RELEASE_KEY_PASSWORD`に入れます。フォーク元のワークフローがこの鍵を使わないように、名前を分けています。

- 鍵とパスワードは、リポジトリに入れません。
- **鍵をなくすと、配布したアプリを上書きで更新できなくなります。** GitHubのSecretsからは取り出せないので、別の場所に控えを保管します。

自分でビルドしたアプリとリリースのAPKは、署名が違うので上書きできません。乗り換えるときは、先にアンインストールします。設定とペアリングは消えます。
