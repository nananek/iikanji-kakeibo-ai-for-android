package work.chromoly.kakeibo.ai.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import work.chromoly.kakeibo.ai.work.SyncWorker
import java.util.concurrent.TimeUnit

class Connectivity(private val context: Context) {

    /**
     * いま使える回線の種類。
     *
     * `activeNetwork` は見ない。VPN (Tailscale) が既定になると activeNetwork は
     * TRANSPORT_VPN になり、その下の Wi-Fi を見失う (F-Droid の NetworkMonitor も
     * 同じ理由で getActiveNetwork を使っていない)。生きている回線を全部見て、
     * Wi-Fi / 有線 > モバイルの順に返す。
     */
    fun status(): NetStatus {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return NetStatus.OFFLINE
        var wifi = false
        var mobile = false
        var other = false
        for (network in manager.allNetworks) {
            val capabilities = manager.getNetworkCapabilities(network) ?: continue
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> wifi = true
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> mobile = true
                else -> other = true
            }
        }
        return when {
            wifi -> NetStatus.WIFI
            mobile -> NetStatus.MOBILE
            other -> NetStatus.OTHER
            else -> NetStatus.OFFLINE
        }
    }

    fun isWifi(): Boolean = status() == NetStatus.WIFI

    /**
     * 画面のバナー用。ネットワークが変わるたびに現在値を流す。
     *
     * 既定 (VPN を含む) の変化だけを追う registerDefaultNetworkCallback ではなく、
     * INTERNET を持つ全ネットワークを購読する。Tailscale が既定のまま Wi-Fi が
     * 上がった場合も検知できる。
     */
    val flow: Flow<NetStatus> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        trySend(status())
        if (manager == null) {
            awaitClose { }
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(status())
            }

            override fun onLost(network: Network) {
                trySend(status())
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(status())
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { manager.registerNetworkCallback(request, callback) }
        awaitClose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()
}

/**
 * 未送信キューを WorkManager に載せる。
 *
 * Wi-Fi のみ (既定) は UNMETERED、利用者が「今すぐ送信」を押したときは
 * CONNECTED で 1 回だけ流す。同じ unique name を使うので二重実行しない。
 */
class SyncScheduler(private val context: Context) {

    fun schedule(wifiOnly: Boolean) {
        // 自動で積むぶんは APPEND_OR_REPLACE。REPLACE だと実行中の送信を中断して
        // 同じ未送信をもう一度送り直す (サーバーに二重登録) ことがある。
        enqueue(
            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
        )
    }

    /** 利用者の明示操作。待っている (未実行の) 仕事だけを差し替えて、いますぐ流す。 */
    suspend fun sendNow(): Boolean {
        val manager = WorkManager.getInstance(context)
        val running = withContext(Dispatchers.IO) {
            runCatching {
                manager.getWorkInfosForUniqueWork(NAME).get()
                    .any { it.state == WorkInfo.State.RUNNING }
            }.getOrDefault(false)
        }
        // 実行中は差し替えない。REPLACE で中断すると、サーバーが受けた直後の
        // 1 件が端末に残り、次の実行で同じものを送って二重登録になる。
        if (running) return false
        enqueue(NetworkType.CONNECTED, ExistingWorkPolicy.REPLACE)
        return true
    }

    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }

    private fun enqueue(networkType: NetworkType, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(networkType)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(NAME, policy, request)
    }

    companion object {
        const val NAME = "kakeibo-ai-outbox"
    }
}
