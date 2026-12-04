package work.chromoly.kakeibo.ai.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import work.chromoly.kakeibo.ai.core.ApiException
import work.chromoly.kakeibo.ai.core.NotLoggedInException
import work.chromoly.kakeibo.ai.core.OAuthClient
import work.chromoly.kakeibo.ai.core.SettingsStore
import work.chromoly.kakeibo.ai.core.TokenProvider
import work.chromoly.kakeibo.ai.core.TokenStore
import work.chromoly.kakeibo.ai.core.failureMessage

/**
 * アクセストークンの供給。期限切れが近ければリフレッシュトークンで更新し、
 * 更新できなければ「ログインが必要」として扱う。同時に呼ばれても 1 回だけ更新する。
 */
class TokenRefresher(
    private val tokenStore: TokenStore,
    private val settings: SettingsStore,
    private val oauth: OAuthClient,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : TokenProvider {

    private val mutex = Mutex()

    override suspend fun accessToken(forceRefresh: Boolean): String = mutex.withLock {
        val tokens = tokenStore.read() ?: throw NotLoggedInException()
        if (!forceRefresh && tokens.expiresAt - nowMillis() > 60_000) {
            return@withLock tokens.accessToken
        }
        val refresh = tokens.refreshToken
            ?: throw NotLoggedInException("ログインの有効期限が切れました。設定からログインし直してください。")
        val current = settings.settings.value
        if (current.serverUrl.isBlank() || current.clientId.isBlank()) {
            throw NotLoggedInException()
        }
        try {
            val fresh = oauth.refresh(current.serverUrl, current.clientId, refresh)
            val updated = fresh.toTokens(nowMillis()).copy(
                refreshToken = fresh.refreshToken ?: refresh,
            )
            tokenStore.write(updated)
            updated.accessToken
        } catch (e: ApiException) {
            if (!e.transient) tokenStore.clear()
            throw NotLoggedInException(failureMessage(e))
        }
    }
}

/** 画面が知りたい接続の種類。 */
enum class NetStatus { OFFLINE, WIFI, MOBILE, OTHER }

/** 画面に出す「ログイン中か」の状態。 */
data class AuthState(val loggedIn: Boolean = false, val label: String = "")
