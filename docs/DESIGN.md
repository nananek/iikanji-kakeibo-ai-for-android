# デザイン: Web アプリ準拠

Android 側の見た目は いいかんじ™家計簿 の Web UI（Bootstrap 5.3）に合わせる。
値の出どころは `app/static/css/style.css` と `app/templates/base.html`、
AI 画面は `app/templates/ai_journal/{upload,drafts,review}.html`。

## トークン

| 用途 | Web | Compose (`ui/theme/Theme.kt`) |
|---|---|---|
| 本文背景 | `#f8f9fa` (`style.css:35`) | `KakeiboColors.Body` / `background` |
| カード | 白・枠なし・`0.5rem` 角丸 (`style.css:85`) | `KakeiboCard` (8dp, elevation 2dp) |
| ナビバー | `#212529` (`base.html:13`) | `KakeiboColors.Dark` / TopAppBar |
| primary | `#0d6efd` | `KakeiboColors.Primary` |
| success | `#198754` | `KakeiboColors.Success` |
| danger | `#dc3545` | `KakeiboColors.Danger` |
| warning | `#ffc107` | `KakeiboColors.Warning` |
| info | `#0dcaf0` | `KakeiboColors.Info` |
| 本文 | `#212529` | `KakeiboColors.Text` |
| 補助文字 | `#6c757d` (`text-muted`) | `KakeiboColors.Muted` |
| 罫線/入力枠 | `#dee2e6` | `KakeiboColors.Border` |
| 行ホバー | `#e3edfd` (`style.css:96`) | `KakeiboColors.RowHover`（科目選択の現在行） |
| alert-info | `#cff4fc` / `#055160` | `AlertKind.INFO` |
| alert-warning | `#fff3cd` / `#664d03` | `AlertKind.WARNING` |
| alert-danger | `#f8d7da` / `#58151c` | `AlertKind.DANGER` |
| alert-success | `#d1e7dd` / `#0a3622` | `AlertKind.SUCCESS` |

角丸: Web の `0.375rem`（ボタン・入力）= 6dp、`0.5rem`（カード）= 8dp、
`0.75rem`（仕訳案カード）= 12dp。`Shapes` にそのまま置いてある。

## 文字

Web は Inter を読み込むが、Android では端末標準（Roboto）に任せる。
スマホ幅の Web は `h2` を `1.2rem` に落としている（`style.css:319`）ので、
アプリの見出しは 20sp（`headlineSmall`）、本文 14sp、補助 12.5sp。

## 画面ごとの対応

### 起票（アプリ固有）

- 目的は「証憑をためる認知負荷を下げる」なので、最初の画面は操作を 2 つに絞る
- 上から: 丸い primary-soft のアイコン + 「証憑をためる」20sp
- primary の大きなボタン（88dp・22sp）「撮影する」、outline の 72dp・19sp「アルバムから選ぶ」
- 未送信・下書きの件数はここに置かない。下部タブのバッジで示す
- 説明文・注記は画面に書かない（README へ）。小さな薄い文字で補足を並べない

### 下書き一覧（`ai_journal/drafts.html`）

- ヘッダー行: 左に `N 件`（muted）、右に「再読み込み」テキストボタン
  （Web は「新規アップロード」ボタン。アプリでは撮影 FAB がその役）
- 空状態: `alert-info`「一時保存されたデータはありません」に相当する `EmptyState`
- カード: `card-header`（作成時刻 + `未処理`/`仕訳済み` バッジ）→ 証憑画像
  （高さ 150dp、`ContentScale.Fit`）→ コメント（`bi-chat-left-text`）→
  タイトル / 日付 / 摘要 / `借方 → 貸方` / 金額（primary）→ `他 N 件の仕訳案`
- フッター: success の「案1で登録」＋ outline の「編集」＋ danger のゴミ箱
  （Web と同じ 3 つ。幅は 1:auto:auto）

### 下書き編集（`ai_journal/review.html`）

- 上から: 証憑画像（タップで拡大）→ 仕訳案の切り替えチップ → 「仕訳の確認・修正」
  カード（日付・摘要）→ 「仕訳明細」カード
- Web のタブ（かんたん / 仕訳モード）はアプリでは 1 本の明細エディタに統合した。
  各行が「科目・借方/貸方・金額」を持ち、行の追加/削除ができる（複合仕訳も編集可）
- 明細カードのヘッダーに `一致`/`不一致` バッジ、末尾に借方合計・貸方合計
- 画面下に固定バー: primary の「仕訳を登録」＋ muted の説明＋ danger の「削除」
- 貸借が合うと success の alert「借方と貸方が一致しています」

### 未送信

Web に対応画面はない（アプリ固有）。見た目は同じカード言語で:

- サマリーカード: タイトル「Wi-Fi 接続時に自動送信」＋件数バッジ、接続状態バッジ
  （Wi-Fi=success / モバイル=warning / オフライン=danger）、「今すぐ送信」
- 行: 56dp サムネイル、摘要、作成時刻、金額、状態バッジ
  （解析待ち=info / 登録待ち=warning / 失敗=danger）

### 送信エラー履歴

- カードヘッダー: 時刻 + 種別バッジ（AI 解析 / 仕訳登録 / ログイン / 同期）、
  解決済みは success バッジ
- 本文: `bi-exclamation` 相当のアイコン + サーバーのメッセージ + `HTTP nnn` /
  再試行で直るか / 回数
- フッター: 対象が未送信に残っていれば「再試行」

### 設定

- Web の設定ページ同様、項目ごとにカード（接続先 / ログイン / 送信 / 通知 / このアプリ）
- ログインは `btn-primary` 相当の「パスキーでログイン」。ログイン中は
  サーバーのホスト名と success バッジ

### ホーム画面ウィジェット（アプリ固有）

- 2×3 セル。白カード（16dp 角丸・`#DEE2E6` 1dp 枠）に
  アプリ名、「未送信 N 件」、primary の「撮影」と outline の「アルバム」
- カメラはウィジェットから開けないので、`MainActivity` に extra を渡して
  撮影画面 / 写真選択を開く（アプリと同じ導線）
- 未送信件数は `Repository` が未送信キューの変化を購読して `AppWidgetManager` 経由で更新する
  (画面が開いていなくてもバックグラウンド送信で更新される)。ウィジェットの `onUpdate`
  (ホーム画面に置いた直後・再起動後) は `syncWidget()` でファイルから計数を読み直してから描く

## 押下の手応え（必須）

フラットな面（ベタ塗り・枠線）は押しても色が動かない。波紋だけでは「押せたのか
押せていないのか」が分からないので、**すべての操作要素に縮みを付ける**。

- 実装は `ui/components/Press.kt`。Material3 の `Button` / `OutlinedButton` /
  `TextButton` / `IconButton` を直接使わず、`KakeiboButton` / `KakeiboOutlinedButton` /
  `KakeiboTextButton` / `KakeiboIconButton` を使う（波紋 + 縮みが同時に出る）
- 生の clickable は `Modifier.pressable { }` にする
- 縮み幅: 標準 `0.95` / 画面幅いっぱいの大きなボタン `0.97` / シャッターと撮影画面の
  アイコン `0.90`（`PressDefaults`）
- 暗い面では波紋も白にする。アイコンは `contentColor = Color.White`、
  シャッターは `indication = ripple(color = Color.White)`
- ホーム画面ウィジェットは RemoteViews でアニメーションできないため、
  背景 drawable を `<ripple>` にして波紋だけ返す

## ナビゲーション

- Web のダークな上部ナビバー → アプリでは **ダークな TopAppBar**（同じ `#212529`、
  白文字・白アイコン）
- 画面の切り替えは下部の `NavigationBar`（起票 / 下書き / 未送信 / エラー）。
  selected は primary + `#CFE2FF` のインジケータ
- 撮影は全画面（黒背景）。上部に閉じる・フラッシュ・カメラ切替、
  下部にアルバムとシャッター。音量ボタンでも撮影できる（画面を開いている間だけ）
- プレビューは上下のバーの**間**だけに置く。バーをプレビューに重ねると、撮れた写真には
  見えていなかった範囲が入り「思ってたのと違う構図」になる。撮影画像はプレビューと
  同じ比率に中央トリムして保存する（`ImagePreparer.fromFile(path, cropAspect)`）。
  アルバムから選んだ画像はトリムしない
- 撮影・選択のあとは**確認画面**（`ConfirmCaptureScreen`）: 画像を大きく出し、
  下に primary の「送信」、その下に「撮り直す / 選び直す」（枠線）と
  「コメントを付記する」（テキスト）を横に並べる。押すとコメント欄が開く
  （送信ボタンの下、という位置は変えない）。「撮り直す」は確認画面を捨てて撮影画面へ、
  「選び直す」はフォトピッカーを開き直す
- 画像をタップすると拡大（全画面）。閉じる導線は ×・画像のタップ・戻るの 3 つ。
  下書き編集の拡大も同じ（× と画像タップ）
- 送信ボタンは押した瞬間に `sending` で閉じる（二度押しで同じ写真を 2 件積まない）。
  積めなかったときだけ押せる状態に戻す

## 守ること

- ライトテーマ固定（Web にダークモードが無いため）
- カードの角丸・影・背景色は上の表から動かさない
- 金額は `¥` + 3 桁区切り（`formatYen`）で、右寄せ・太字
- ステータスの色は Bootstrap の意味色（info=未処理, warning=待ち, danger=失敗,
  success=完了）から変えない
