package work.chromoly.kakeibo.ai.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import work.chromoly.kakeibo.ai.work.SyncWorker
import java.util.concurrent.TimeUnit

class Connectivity(private val context: Context) {

    fun status(): NetStatus {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return NetStatus.OFFLINE
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return NetStatus.OFFLINE
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return NetStatus.OFFLINE
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetStatus.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetStatus.MOBILE
            else -> NetStatus.OTHER
        }
    }

    fun isWifi(): Boolean = status() == NetStatus.WIFI

    /** 画面のバナー用。ネットワークが変わるたびに現在値を流す。 */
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
        manager.registerDefaultNetworkCallback(callback)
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
        enqueue(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
    }

    fun sendNow() {
        enqueue(NetworkType.CONNECTED)
    }

    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }

    private fun enqueue(networkType: NetworkType) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(networkType)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val NAME = "kakeibo-ai-outbox"
    }
}
