package work.chromoly.kakeibo.ai

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import work.chromoly.kakeibo.ai.data.AccountStore
import work.chromoly.kakeibo.ai.data.Connectivity
import work.chromoly.kakeibo.ai.data.FileDraftCache
import work.chromoly.kakeibo.ai.data.FileOutboxStore
import work.chromoly.kakeibo.ai.data.FileSettingsStore
import work.chromoly.kakeibo.ai.data.KeystoreTokenStore
import work.chromoly.kakeibo.ai.data.Notifications
import work.chromoly.kakeibo.ai.data.Repository
import work.chromoly.kakeibo.ai.data.SyncScheduler
import work.chromoly.kakeibo.ai.data.TokenRefresher
import work.chromoly.kakeibo.ai.core.OAuthClient
import java.util.concurrent.TimeUnit

class KakeiboApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.ensureChannel(this)
    }
}

class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // AI 解析は 30〜60 秒かかることがある
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val files = appContext.filesDir

    val settingsStore = FileSettingsStore(File(files, "settings.json"))
    private val tokenStore = KeystoreTokenStore(appContext)
    val oauth = OAuthClient(http)
    val outbox = FileOutboxStore(File(files, "outbox"))
    val drafts = FileDraftCache(File(files, "drafts"))
    val accountStore = AccountStore(File(files, "accounts.json"))
    val connectivity = Connectivity(appContext)
    val scheduler = SyncScheduler(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenProvider = TokenRefresher(tokenStore, settingsStore, oauth)

    val repository = Repository(
        context = appContext,
        settings = settingsStore,
        tokenStore = tokenStore,
        outbox = outbox,
        drafts = drafts,
        accountStore = accountStore,
        oauth = oauth,
        tokenProvider = tokenProvider,
        http = http,
        scheduler = scheduler,
        connectivity = connectivity,
        scope = scope,
    )
}
