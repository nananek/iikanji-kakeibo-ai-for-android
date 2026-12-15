package work.chromoly.kakeibo.ai.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import work.chromoly.kakeibo.ai.BuildConfig
import work.chromoly.kakeibo.ai.core.AccountItem
import work.chromoly.kakeibo.ai.core.ApiException
import work.chromoly.kakeibo.ai.core.AppSettings
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.core.DraftCache
import work.chromoly.kakeibo.ai.core.ErrorKind
import work.chromoly.kakeibo.ai.core.ErrorRecord
import work.chromoly.kakeibo.ai.core.JournalForm
import work.chromoly.kakeibo.ai.core.KakeiboApi
import work.chromoly.kakeibo.ai.core.journalIdempotencyKey
import work.chromoly.kakeibo.ai.core.KakeiboApiClient
import work.chromoly.kakeibo.ai.core.NotLoggedInException
import work.chromoly.kakeibo.ai.core.OAuthClient
import work.chromoly.kakeibo.ai.core.OAuthRedirect
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.core.OutboxState
import work.chromoly.kakeibo.ai.core.OutboxStore
import work.chromoly.kakeibo.ai.core.Pkce
import work.chromoly.kakeibo.ai.core.SettingsStore
import work.chromoly.kakeibo.ai.core.SyncEngine
import work.chromoly.kakeibo.ai.core.TokenProvider
import work.chromoly.kakeibo.ai.core.TokenStore
import work.chromoly.kakeibo.ai.core.awaitReachable
import work.chromoly.kakeibo.ai.core.failureMessage
import work.chromoly.kakeibo.ai.core.normalizeServerUrl
import work.chromoly.kakeibo.ai.widget.CaptureWidgetProvider
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val PROBE_TIMEOUT_MS = 3_000L
private const val SERVER_WAIT_MS = 10_000L
private const val SERVER_PROBE_INTERVAL_MS = 1_000L

enum class SyncOutcome { DONE, RETRY }

/** ホーム画面ウィジェットなど、外から画面遷移を頼むための合図。 */
enum class AppAction { Capture, Pick }

/**
 * 画面とバックグラウンド (WorkManager) が共有する唯一の入り口。
 * ここに業務の順序を集め、画面は状態を購読するだけにする。
 */
class Repository(
    private val context: Context,
    val settings: SettingsStore,
    private val tokenStore: TokenStore,
    val outbox: OutboxStore,
    val drafts: DraftCache,
    private val accountStore: AccountStore,
    private val oauth: OAuthClient,
    private val tokenProvider: TokenProvider,
    private val http: OkHttpClient,
    private val scheduler: SyncScheduler,
    private val connectivity: Connectivity,
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val nowIso: () -> String = { Instant.now().toString() },
    private val todayIso: () -> String = { LocalDate.now(ZoneId.systemDefault()).toString() },
) {

    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    val accounts: StateFlow<List<AccountItem>> = accountStore.accounts

    val netStatus: kotlinx.coroutines.flow.Flow<NetStatus> = connectivity.flow

    suspend fun draftImage(id: Long): ByteArray? = drafts.image(id)

    /**
     * 一覧用。端末に無ければサーバーから取得してキャッシュする
     * (Web で作った下書きも画像付きで並ぶ)。
     */
    suspend fun draftImageOrFetch(id: Long): ByteArray? {
        drafts.image(id)?.let { return it }
        if (!_loggedIn.value) return null
        return runCatching {
            api().draftImage(id, thumb = false).also { drafts.putImage(id, it) }
        }.getOrNull()
    }

    suspend fun outboxImage(item: OutboxItem): ByteArray? = outbox.image(item.imageFile)

    private val messagesChannel = Channel<String>(Channel.BUFFERED)
    val messages = messagesChannel.receiveAsFlow()

    private val loginUrlChannel = Channel<String>(Channel.CONFLATED)
    val loginUrls = loginUrlChannel.receiveAsFlow()

    private val actionChannel = Channel<AppAction>(Channel.BUFFERED)
    val actions = actionChannel.receiveAsFlow()

    fun postAction(action: AppAction) {
        actionChannel.trySend(action)
    }

    private val initMutex = Mutex()
    private var initialized = false

    /** ウィジェット用に未送信件数だけを先に読み込むための別ミューテックス。 */
    private val outboxInitMutex = Mutex()
    private var outboxInitialized = false

    /** 送信の同時実行よけ (Worker と「今すぐ送信」の二重起動を防ぐ)。 */
    private val syncMutex = Mutex()

    /** 疎通確認は短いタイムアウトで行う (本送信の 180 秒の設定を引き継がない)。 */
    private val probeHttp: OkHttpClient by lazy {
        http.newBuilder()
            .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    fun today(): String = todayIso()

    init {
        // Wi-Fi が上がったら送信を蹴る。WorkManager の UNMETERED 制約は VPN
        // (Tailscale) が既定になると満たされないことがあるため、こちらからも
        // 合図を出す (F-Droid も Wi-Fi の状態変化で更新を蹴っている)。
        // 実際に送れるかは runSync の疎通確認が決めるので、早すぎる合図でも害はない。
        scope.launch {
            connectivity.flow.drop(1).collect { status ->
                if (status != NetStatus.WIFI) return@collect
                if (!_loggedIn.value || outbox.items.value.isEmpty()) return@collect
                scheduler.schedule(settings.settings.value.wifiOnly)
            }
        }
        // 未送信件数はアプリの画面が開いているかに関係なく反映する。
        // 画面 (Compose) 側で更新すると、バックグラウンド送信やアプリを
        // 開かずに終わったときにウィジェットが古いまま残る。
        scope.launch {
            outbox.items.drop(1).collect { items ->
                CaptureWidgetProvider.refresh(context, items.size)
            }
        }
    }

    // ------------------------------------------------------------ 起動

    suspend fun ensureInitialized() {
        initMutex.withLock {
            if (initialized) return
            settings.load()
            ensureOutboxLoaded()
            drafts.load()
            accountStore.load()
            _loggedIn.value = tokenStore.read() != null
            initialized = true
        }
        if (_loggedIn.value) refreshInBackground()
        if (outbox.items.value.isNotEmpty()) {
            scheduler.schedule(settings.settings.value.wifiOnly)
        }
    }

    /** 未送信キューだけを読み込み、ウィジェットの表示を最新にする。 */
    private suspend fun ensureOutboxLoaded() {
        outboxInitMutex.withLock {
            if (!outboxInitialized) {
                outbox.load()
                outboxInitialized = true
            }
        }
        CaptureWidgetProvider.refresh(context, outbox.items.value.size)
    }

    /**
     * ウィジェットがホーム画面に置かれた / 端末再起動後に呼ばれる。
     * アプリの画面を開かなくても未送信件数を読み直して反映する。
     */
    suspend fun syncWidget() {
        ensureOutboxLoaded()
    }

    // ------------------------------------------------------------ ログイン

    fun startLogin() {
        scope.launch {
            val current = settings.settings.value
            val base = normalizeServerUrl(current.serverUrl)
            if (base == null) {
                toast("サーバー URL を入力してください。")
                return@launch
            }
            _busy.value = true
            try {
                val clientId = current.clientId.ifBlank {
                    oauth.register(
                        base,
                        BuildConfig.OAUTH_REDIRECT_URI,
                        BuildConfig.OAUTH_CLIENT_NAME,
                        BuildConfig.OAUTH_SCOPE,
                    ).also { id ->
                        settings.update { it.copy(serverUrl = base, clientId = id) }
                    }
                }
                val verifier = Pkce.verifier()
                val state = Pkce.newState()
                settings.update {
                    it.copy(
                        serverUrl = base,
                        pendingVerifier = verifier,
                        pendingState = state,
                    )
                }
                loginUrlChannel.trySend(
                    oauth.authorizationUrl(
                        base,
                        clientId,
                        BuildConfig.OAUTH_REDIRECT_URI,
                        Pkce.challenge(verifier),
                        state,
                        BuildConfig.OAUTH_SCOPE,
                    )
                )
            } catch (e: Exception) {
                toast("ログインを開始できません: ${failureMessage(e)}")
            } finally {
                _busy.value = false
            }
        }
    }

    /** ブラウザから戻ってきたカスタムスキーム URI を処理する。 */
    fun handleCallback(uri: String) {
        if (!OAuthRedirect.isCallback(uri, BuildConfig.OAUTH_REDIRECT_URI)) return
        scope.launch {
            ensureInitialized()
            val parsed = OAuthRedirect.parse(uri)
            if (parsed == null) return@launch
            val current = settings.settings.value
            if (parsed.error != null) {
                toast("ログインがキャンセルされました (${parsed.error})")
                return@launch
            }
            if (parsed.state.isNullOrEmpty() || parsed.state != current.pendingState) {
                toast("認証の state が一致しません。もう一度ログインしてください。")
                return@launch
            }
            val code = parsed.code
            val verifier = current.pendingVerifier
            if (code.isNullOrEmpty() || verifier.isEmpty()) {
                toast("認証コードを受け取れませんでした。")
                return@launch
            }
            _busy.value = true
            try {
                val tokens = oauth.exchange(
                    current.serverUrl,
                    current.clientId,
                    BuildConfig.OAUTH_REDIRECT_URI,
                    code,
                    verifier,
                )
                tokenStore.write(tokens.toTokens(nowMillis()))
                settings.update { it.copy(pendingVerifier = "", pendingState = "") }
                _loggedIn.value = true
                toast("ログインしました。")
                refreshDrafts(silent = true)
                refreshAccounts(silent = true)
                if (outbox.items.value.isNotEmpty()) {
                    scheduler.schedule(settings.settings.value.wifiOnly)
                }
            } catch (e: Exception) {
                toast("ログインに失敗しました: ${failureMessage(e)}")
            } finally {
                _busy.value = false
            }
        }
    }

    fun logout() {
        scope.launch {
            tokenStore.clear()
            _loggedIn.value = false
            drafts.replaceAll(emptyList())
            accountStore.replaceAll(emptyList())
            scheduler.cancel()
            settings.update { it.copy(displayName = "", pendingVerifier = "", pendingState = "") }
            toast("ログアウトしました。")
        }
    }

    // ------------------------------------------------------------ 設定

    suspend fun saveServerUrl(raw: String): Boolean {
        val normalized = normalizeServerUrl(raw)
        if (normalized == null) {
            toast("URL の形式が正しくありません (例: https://kakeibo.example.com)。")
            return false
        }
        val current = settings.settings.value
        if (normalized == current.serverUrl) return true
        tokenStore.clear()
        _loggedIn.value = false
        settings.update {
            it.copy(
                serverUrl = normalized,
                clientId = "",
                displayName = "",
                pendingVerifier = "",
                pendingState = "",
            )
        }
        drafts.replaceAll(emptyList())
        accountStore.replaceAll(emptyList())
        scheduler.cancel()
        toast("サーバーを変更しました。パスキーでログインしてください。")
        return true
    }

    suspend fun setWifiOnly(value: Boolean) {
        settings.update { it.copy(wifiOnly = value) }
        if (outbox.items.value.isNotEmpty()) scheduler.schedule(value)
    }

    suspend fun setNotifyOnComplete(value: Boolean) {
        settings.update { it.copy(notifyOnComplete = value) }
    }

    // ------------------------------------------------------------ 撮影・未送信

    /**
     * 撮影したレシートを未送信に積む。Wi-Fi のみ設定なら接続まで待つ
     * (WorkManager の UNMETERED 制約がそのまま「Wi-Fi 待ち」になる)。
     */
    suspend fun enqueueCapture(bytes: ByteArray, mime: String, comment: String) {
        ensureInitialized()
        outbox.addItem(bytes, mime, comment)
        scheduler.schedule(settings.settings.value.wifiOnly)
        val status = connectivity.status()
        toast(
            when {
                status == NetStatus.WIFI -> "未送信に追加しました。AI 解析に送ります。"
                settings.settings.value.wifiOnly -> "未送信に追加しました。Wi-Fi 接続時に送信します。"
                else -> "未送信に追加しました。送信できる状態になったら送ります。"
            }
        )
    }

    suspend fun retryItem(item: OutboxItem) {
        ensureInitialized()
        val next = item.copy(
            state = if (item.payload != null) OutboxState.NEEDS_SEND else OutboxState.CAPTURED,
            lastError = null,
        )
        outbox.update(next)
        outbox.resolveErrors(item.id)
        scheduler.schedule(settings.settings.value.wifiOnly)
        toast("再試行に積みました。")
    }

    suspend fun deleteOutboxItem(item: OutboxItem) {
        outbox.remove(item.id)
        outbox.resolveErrors(item.id)
        toast("未送信から削除しました。")
    }

    fun sendNow() {
        if (_syncing.value) {
            toast("いま送信中です。")
            return
        }
        scope.launch {
            // 実行中の仕事があれば差し替えない (二重送信を避ける)。
            val started = scheduler.sendNow()
            toast(if (started) "送信を開始します。" else "いま送信中です。")
        }
    }

    fun clearErrorHistory() {
        scope.launch {
            outbox.clearErrors()
            toast("送信エラー履歴を消去しました。")
        }
    }

    // ------------------------------------------------------------ 下書き

    fun refreshInBackground(silent: Boolean = true) {
        scope.launch {
            refreshDrafts(silent)
            refreshAccounts(silent)
        }
    }

    suspend fun refreshDrafts(silent: Boolean = false): Boolean {
        ensureInitialized()
        if (!_loggedIn.value) return false
        return try {
            val list = api().listDrafts()
            drafts.replaceAll(list.drafts)
            true
        } catch (e: NotLoggedInException) {
            _loggedIn.value = false
            if (!silent) toast(failureMessage(e))
            false
        } catch (e: Exception) {
            if (!silent) toast("下書きを取得できませんでした: ${failureMessage(e)}")
            false
        }
    }

    suspend fun refreshAccounts(silent: Boolean = false) {
        if (!_loggedIn.value) return
        try {
            accountStore.replaceAll(api().listAccounts())
        } catch (e: Exception) {
            if (!silent) toast("勘定科目を取得できませんでした: ${failureMessage(e)}")
        }
    }

    /** 下書きを開いたときに候補と画像をそろえる (オフラインならキャッシュのまま)。 */
    suspend fun draftDetail(id: Long): Draft? {
        ensureInitialized()
        val cached = drafts.drafts.value.firstOrNull { it.id == id }
        if (cached != null && cached.suggestions != null) {
            ensureDraftImage(id)
            return cached
        }
        return try {
            val fresh = api().getDraft(id)
            drafts.put(fresh)
            ensureDraftImage(id)
            drafts.drafts.value.firstOrNull { it.id == id } ?: fresh
        } catch (e: Exception) {
            toast("下書きを開けませんでした: ${failureMessage(e)}")
            cached
        }
    }

    private suspend fun ensureDraftImage(id: Long) {
        if (drafts.image(id) != null) return
        runCatching { drafts.putImage(id, api().draftImage(id, false)) }
    }

    suspend fun deleteDraft(draft: Draft): Boolean {
        return try {
            api().deleteDraft(draft.id)
            drafts.remove(draft.id)
            toast("下書きを削除しました。")
            true
        } catch (e: NotLoggedInException) {
            _loggedIn.value = false
            toast(failureMessage(e))
            false
        } catch (e: Exception) {
            toast("削除できませんでした: ${failureMessage(e)}")
            false
        }
    }

    /**
     * 編集した仕訳を登録する。Wi-Fi 待ち・オフライン・一時的な失敗は
     * 未送信 (登録待ち) に移し、あとで WorkManager が送る。
     */
    suspend fun submit(form: JournalForm, draft: Draft): Boolean {
        val errors = form.errors()
        if (errors.isNotEmpty()) {
            toast(errors.first())
            return false
        }
        val status = connectivity.status()
        val wifiOnly = settings.settings.value.wifiOnly
        if (status == NetStatus.OFFLINE || (wifiOnly && status != NetStatus.WIFI)) {
            queueSubmission(form, draft)
            toast(
                if (status == NetStatus.OFFLINE) {
                    "オフラインです。未送信に保存し、接続時に登録します。"
                } else {
                    "Wi-Fi 接続時に登録します。未送信に保存しました。"
                }
            )
            return true
        }
        _busy.value = true
        return try {
            api().createJournal(form.toPayload(draft.id), journalIdempotencyKey(draft.id))
            drafts.remove(draft.id)
            toast("仕訳を登録しました。")
            refreshInBackground()
            true
        } catch (e: NotLoggedInException) {
            _loggedIn.value = false
            toast(failureMessage(e))
            false
        } catch (e: ApiException) {
            if (e.transient) {
                queueSubmission(form, draft)
                toast("送信できませんでした。未送信に保存しました。")
                true
            } else {
                toast("登録できませんでした: ${e.message}")
                false
            }
        } catch (e: Exception) {
            queueSubmission(form, draft)
            toast("送信できませんでした。未送信に保存しました。")
            true
        } finally {
            _busy.value = false
        }
    }

    private suspend fun queueSubmission(form: JournalForm, draft: Draft) {
        val item = outbox.addItem(drafts.image(draft.id), "image/jpeg", form.comment)
        outbox.update(
            item.copy(
                state = OutboxState.NEEDS_SEND,
                draftId = draft.id,
                suggestions = draft.suggestions ?: emptyList(),
                payload = form.toPayload(draft.id),
            )
        )
        drafts.remove(draft.id)
        scheduler.schedule(settings.settings.value.wifiOnly)
    }

    /**
     * 一覧カードの「案1で登録」。候補が未取得なら詳細を取りに行ってから登録する。
     */
    suspend fun registerFirstSuggestion(draft: Draft): Boolean {
        val detail = if (draft.suggestions.isNullOrEmpty()) draftDetail(draft.id) else draft
        val suggestion = detail?.suggestions?.firstOrNull()
        if (detail == null || suggestion == null) {
            toast("仕訳案がありません。")
            return false
        }
        val form = JournalForm.fromSuggestion(suggestion, today(), detail.comment)
        return submit(form, detail)
    }

    // ------------------------------------------------------------ 送信 (Worker)

    suspend fun runSync(): SyncOutcome {
        ensureInitialized()
        if (!_loggedIn.value) {
            outbox.addError(
                ErrorRecord(
                    id = UUID.randomUUID().toString(), at = nowIso(), kind = ErrorKind.AUTH,
                    target = "", status = 401,
                    message = "ログインが必要です。設定からログインしてください。",
                )
            )
            return SyncOutcome.DONE
        }
        // 同時に 2 本走らせない。走っている最中に「今すぐ送信」や撮影でもう 1 本
        // 積まれても、同じ未送信を 2 回登録しないよう後発は素通りさせる。
        if (!syncMutex.tryLock()) return SyncOutcome.RETRY
        _syncing.value = true
        return try {
            // Wi-Fi が上がった直後は Tailscale のトンネルがまだ張れていない。
            // ここで送ると通信エラーだけが履歴に積まれるので、疎通してから流す。
            if (!awaitServerReachable()) return SyncOutcome.RETRY
            val report = SyncEngine(outbox, drafts, api(), nowIso, { UUID.randomUUID().toString() }).run()
            if (report.didSomething) {
                refreshDrafts(silent = true)
                refreshAccounts(silent = true)
                if (settings.settings.value.notifyOnComplete) {
                    Notifications.syncFinished(context, report.analyzed, report.submitted)
                }
            }
            val waiting = outbox.items.value.any { it.state != OutboxState.ERROR && it.lastError != null }
            if (waiting) SyncOutcome.RETRY else SyncOutcome.DONE
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 制約を失って WorkManager が止めた場合。RETRY に化けさせない。
            throw e
        } catch (e: NotLoggedInException) {
            _loggedIn.value = false
            outbox.addError(
                ErrorRecord(
                    id = UUID.randomUUID().toString(), at = nowIso(), kind = ErrorKind.AUTH,
                    target = "", status = 401, message = failureMessage(e),
                )
            )
            SyncOutcome.DONE
        } catch (e: Exception) {
            SyncOutcome.RETRY
        } finally {
            _syncing.value = false
            syncMutex.unlock()
        }
    }

    // ------------------------------------------------------------ 内部

    /**
     * サーバーに届くまで少し粘る。Wi-Fi がつながった直後は Tailscale の
     * トンネルが張られておらず、送信すると「通信エラー」だけが履歴に積まれる。
     * 届かなければ何も記録せず、WorkManager のバックオフで次の機会に回す。
     */
    private suspend fun awaitServerReachable(): Boolean {
        val base = normalizeServerUrl(settings.settings.value.serverUrl)
            ?: throw NotLoggedInException("サーバー URL が未設定です。")
        return awaitReachable(
            timeoutMillis = SERVER_WAIT_MS,
            intervalMillis = SERVER_PROBE_INTERVAL_MS,
            nowMillis = nowMillis,
            probe = { probeServer(base) },
        )
    }

    /** HTTP 応答が返れば到達可能とみなす (HEAD なので中身は見ない)。 */
    private suspend fun probeServer(base: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            probeHttp.newCall(Request.Builder().url(base).head().build()).execute().use { }
            true
        }.getOrDefault(false)
    }

    private fun api(): KakeiboApi {
        val current = settings.settings.value
        val base = normalizeServerUrl(current.serverUrl)
            ?: throw NotLoggedInException("サーバー URL が未設定です。")
        return KakeiboApiClient(base, tokenProvider, http)
    }

    private fun toast(message: String) {
        messagesChannel.trySend(message)
    }
}
