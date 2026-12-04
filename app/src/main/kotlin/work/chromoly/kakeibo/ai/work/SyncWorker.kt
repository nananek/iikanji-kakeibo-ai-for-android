package work.chromoly.kakeibo.ai.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import work.chromoly.kakeibo.ai.KakeiboApp
import work.chromoly.kakeibo.ai.data.SyncOutcome

/**
 * Wi-Fi がつながったときに未送信キューを流す。制約 (UNMETERED) は
 * SyncScheduler が付けるので、ここは「流すだけ」。
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = (applicationContext as KakeiboApp).container.repository
        return when (repository.runSync()) {
            SyncOutcome.RETRY -> Result.retry()
            SyncOutcome.DONE -> Result.success()
        }
    }
}
