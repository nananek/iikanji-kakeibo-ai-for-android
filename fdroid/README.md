# F-Droid 配布

Android APK は GitHub Pages 上の自前 F-Droid リポジトリで配布します。
`.github/workflows/fdroid.yml` が GitHub Release の公開（`published`、または手動実行）を起点に、
署名済み APK のビルド、F-Droid リポジトリの生成、GitHub Pages へのデプロイまで行います。

- リポジトリ URL: `https://nananek.github.io/iikanji-kakeibo-ai-for-android/repo`
- ランディングページ: `https://nananek.github.io/iikanji-kakeibo-ai-for-android/`
- applicationId: `work.chromoly.kakeibo.ai`
- メタデータ: [`metadata/work.chromoly.kakeibo.ai.yml`](metadata/work.chromoly.kakeibo.ai.yml)

GitHub Pages のルートには従来どおり `index.html`、`fdroid-qr.png`、`repo/` を置きます。
登録済みの F-Droid クライアントが参照する URL とレイアウトは変えません。
README と配布ページの QR はリポジトリ URL と署名 fingerprint を一緒に含めます。

## 鍵と GitHub Secrets

アプリ署名鍵と F-Droid リポジトリ index 署名鍵は別の鍵です。
鍵ファイルとパスワードは GitHub Secrets にだけ保存し、リポジトリにはコミットしません。
ワークフローは実行時に Secrets から一時ファイルを組み立て、終了時に破棄します。

| secret | 内容 |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | アプリ署名 keystore の base64 |
| `ANDROID_KEYSTORE_PASSWORD` | アプリ署名 keystore のパスワード |
| `ANDROID_KEY_ALIAS` | アプリ署名 key の alias |
| `ANDROID_KEY_PASSWORD` | アプリ署名 key のパスワード |
| `FDROID_KEYSTORE_BASE64` | F-Droid index 署名 keystore の base64 |
| `FDROID_KEYSTORE_PASSWORD` | F-Droid index 署名 keystore のパスワード |
| `FDROID_KEY_ALIAS` | F-Droid index 署名 key の alias |
| `FDROID_KEY_PASSWORD` | F-Droid index 署名 key のパスワード |

## リリース手順

1. `app/build.gradle.kts` の `versionName` と `versionCode` を上げる。
   - `versionName` は Release のタグ名から先頭の `v` を除いた文字列と一致させる。
   - `versionCode` は `app/build.gradle.kts` の明示値を使う（`GITHUB_RUN_NUMBER` は使わない）。
2. 変更を `main` にマージする。
3. GitHub Release を作成し、新しいタグ（例: `v1.5.2`）を付けて公開する。

```sh
gh release create v1.5.2 --title "v1.5.2" --notes "AI証憑仕訳 1.5.2"
```

Release が `published` になると `fdroid.yml` が起動します。

`fdroid.yml` は次の順で処理します。

1. `KAKEIBO_KEYSTORE_PROPERTIES` を設定して `./gradlew :app:assembleRelease` を実行し、署名済み APK を作る
2. 今回の APK を `work.chromoly.kakeibo.ai_<versionCode>.apk` として F-Droid リポジトリに置く
3. `fdroid update` で `index-v2.json` / `index-v1.jar` / `index.xml` などを生成する
4. `public/` にランディングページ、fingerprint 付き URL の QR、`repo/` を組み立て、GitHub Pages にデプロイする

この workflow は `gh-pages` ブランチを参照せず、今回の APK だけからリポジトリを生成します。
Release のタグと `versionName` が一致しない場合や、必要な Secret が空の場合は失敗します。

## GitHub Pages の設定

リポジトリの **Settings → Pages** で Source を **GitHub Actions** にします。
Actions の成果物をデプロイするため、`gh-pages` ブランチは不要です。ブランチが存在しない状態からでも
Release の公開を起点に Pages artifact を作成できます。現在のリリースを最初に公開するときは、
Actions → `fdroid` → **Run workflow** から `main` を選んで手動実行してください。
Environment `github-pages` にデプロイ制限がある場合は、Deployment branches and tags で
`v*` タグと `main` ブランチを許可してください（リリースはタグ、初回の手動実行は main から動きます）。

## 初回・ローカルでの確認

リポジトリ index の署名鍵フィンガープリントは、デプロイ後のランディングページに表示されます。
手元では次のコマンドで確認できます。

```sh
keytool -list -v -keystore fdroid/keystore.jks -alias <FDROID_KEY_ALIAS> | grep SHA256
```
