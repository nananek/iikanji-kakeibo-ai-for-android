# AI証憑仕訳 for いいかんじ™家計簿

いいかんじ™家計簿の **AI 証憑仕訳だけ** を扱う Android アプリです。
`work.chromoly.kakeibo.ai` / 表示名「AI証憑仕訳 for いいかんじ™家計簿」。

守備範囲は 4 つだけです。

- **起票**: 写真を撮る / フォトアルバムから選ぶ（最初のタブ）。撮影・選択のあとに
  確認画面が出て、送信前に任意のコメントを 1 つ添えられる
- AI 下書き一覧と下書き編集（日付・摘要・勘定科目・金額）
- 未送信一覧（解析待ち・登録待ち）
- 送信エラー履歴と再試行

ホーム画面ウィジェットからも「撮影」「アルバム」を直接開けます。

**モバイル通信中は撮りため、Wi-Fi につながったときに自動で送る** のがこのアプリの存在理由です。
（それが不要なら PWA で足ります。）

## インストール (F-Droid)

F-Droid クライアントで下の QR を読み取るか、リポジトリ URL を追加してください。

![F-Droid リポジトリ追加用 QR](docs/fdroid-qr.png)

```
https://nananek.github.io/iikanji-kakeibo-ai-for-android/repo
```

- 指紋 (SHA-256): `FC:88:AA:C7:13:6C:24:D8:5F:CE:22:BA:C5:A0:B0:0F:B8:33:8F:56:D1:4D:4F:BE:0D:84:F9:4E:DC:66:6F:2E`
- F-Droid 本体: <https://f-droid.org/F-Droid.apk>
- 追加: F-Droid → 設定 → リポジトリ → ＋ → QR を読み取る（または URL を入力）
- QR にはリポジトリ URL と指紋が含まれます。指紋は [配布ページ](https://nananek.github.io/iikanji-kakeibo-ai-for-android/) にも表示されます
- バージョンを上げて GitHub Release を公開すると、GitHub Actions が APK をビルドして配布します（手順は [fdroid/README.md](fdroid/README.md)）
- このリポジトリの署名鍵は自分のビルド用です。APK は自己署名（`CN=nananek`）。

## 使い方

1. 初回起動で **設定 → サーバー URL** に自分の いいかんじ™家計簿 の URL を入れる
2. **パスキーでログイン** を押す → ブラウザ (Custom Tabs) が開く → パスキーで認証 → アプリに戻る
3. 「起票」タブの「撮影する」から領収書を撮る（または「アルバムから選ぶ」）。
   確認画面で「送信」（必要なら「コメントを付記する」）
4. Wi-Fi につながると AI 解析が走り、「下書き」に仕訳案が並ぶ
5. 下書きを開いて確認・修正し「仕訳を登録」

- 撮影した写真は端末の **DCIM/レシート** にも保存されます（Google フォトでは「レシート」アルバム）。
  撮影画面のプレビューは上下のバーの間だけで、撮った写真もその範囲にトリムされます（見えたまま）
- パスワードはアプリに入力しません。認証は OAuth 2.1（認可コード + PKCE）で、
  ブラウザ側のログインページのパスキーを使います
- アクセストークンは Android Keystore の AES-GCM 鍵で暗号化して保存します

### 未送信と送信のきまり

| 状態 | 意味 | 次に起きること |
|---|---|---|
| 解析待ち | 撮影済み・アップロード前 | Wi-Fi 接続で `POST /api/v1/ai/analyze/stream` |
| 登録待ち | 内容確定・仕訳登録前 | Wi-Fi 接続で `POST /api/v1/journals` |
| 失敗 | 4xx など、待っても直らない | エラー履歴から再試行（内容を直す） |

- 送信は WorkManager の `UNMETERED` 制約で動きます。アプリを閉じても OS が引き継ぎます
- 「今すぐ送信」は明示操作として `CONNECTED`（モバイル可）で 1 回だけ流します。
  送信中はボタンを押せません（同じ未送信を二重に登録しないため）
- 送信の前にサーバーへの疎通を確かめます。Wi-Fi が上がった直後は Tailscale の
  トンネルがまだ張れていないことがあり、そのまま送ると通信エラーだけが履歴に残るためです。
  届かなければ何も記録せず、少し置いて再試行します
- 解析はアップロードから下書き作成まで 1 本の SSE 接続で行います
  （`POST /api/v1/ai/analyze/stream`）。解析中もサーバーが keep-alive と進捗を
  返し続けるので、途中でリクエストを打ち直しません
- 再送が起きても二重にならないよう、解析には未送信アイテムの ID、仕訳登録には
  下書き ID から決まる `Idempotency-Key` を付けます（サーバー側で同じ下書き・
  同じ仕訳に畳まれる）
- 通信断・5xx は状態を変えず再試行、4xx は「失敗」として履歴に残します
- 解析が済むと未送信から消え、画像は端末の下書きキャッシュに移ります

## ビルド

JDK 17 と Android SDK（platform 37 / build-tools 37）が要ります。

```sh
export JAVA_HOME=$HOME/android-sdk/jdk
export ANDROID_HOME=$HOME/android-sdk
./gradlew :core:test :app:testDebugUnitTest     # JVM テスト 51 件
./gradlew :app:assembleRelease                  # 署名は ~/.config/kakeibo-ai/keystore.properties
```

- `:core` は Android に依存しない純 Kotlin（API クライアント・PKCE・送信キュー）。
  テストはここで完結します
- release は R8 で縮小（APK 約 4.7MB）
- 署名鍵は `KAKEIBO_KEYSTORE_PROPERTIES` か `~/.config/kakeibo-ai/keystore.properties`。
  無ければ未署名でビルドされます（CI 用）

## サーバー側に必要なもの

このアプリは いいかんじ™家計簿 **v4.6.0 以降** の次の API を使います。

- `POST /api/v1/ai/analyze/stream` — アップロードから下書きまで 1 接続の SSE 解析
  （`Idempotency-Key` で再送を同じ下書きに畳む）
- `POST /api/v1/journals` — 仕訳登録（`Idempotency-Key` で再送を同じ仕訳に畳む）
- `GET /api/v1/accounts` — 下書き編集の科目選択
- `GET /api/v1/ai/drafts/<id>/image` — 下書き画像（Web で作った下書きも表示）
- `POST /oauth/register` の `redirect_uris` に `work.chromoly.kakeibo.ai:/oauth2redirect`
  のような **private-use scheme**（RFC 8252）を許可

スコープは `ai:analyze journals:create journals:read accounts:read` を要求します。

## 構成

```
core/  純 Kotlin: Models, ApiClient, OAuthClient/PKCE, JournalForm, SyncEngine
app/   Compose UI, CameraX, MediaStore (レシートアルバム), WorkManager, Keystore
docs/  DESIGN.md (Web 由来のデザイントークン), icon.svg, F-Droid QR
```

- 画面は Web アプリ（Bootstrap 5.3）に準拠: 背景 `#F8F9FA`、カードは白 + 8dp 角丸、
  ナビバー `#212529`、primary `#0D6EFD`、success `#198754`、danger `#DC3545`
- 詳細は [docs/DESIGN.md](docs/DESIGN.md)

## プライバシー

- サーバー URL とトークン、下書きキャッシュ、未送信画像、エラー履歴は端末内のみ
- 画像は AI 解析のため設定したサーバーへ送られます（サーバー側の AI 設定に従う）
- 解析が済んだ画像は `files/drafts/images/` に残ります（オフラインで下書きを見るため）

## ライセンス

`LICENSE`（Sustainable Use License v1.0）を参照してください。
