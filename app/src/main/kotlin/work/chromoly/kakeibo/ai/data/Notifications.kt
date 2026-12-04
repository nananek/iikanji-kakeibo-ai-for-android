package work.chromoly.kakeibo.ai.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import work.chromoly.kakeibo.ai.R
import work.chromoly.kakeibo.ai.ui.MainActivity

object Notifications {

    private const val CHANNEL = "sync"
    private const val ID = 1001

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "送信の完了", NotificationManager.IMPORTANCE_LOW).apply {
                description = "AI 解析と仕訳登録が終わったことを知らせます。"
                setShowBadge(false)
            }
        )
    }

    fun syncFinished(context: Context, analyzed: Int, submitted: Int) {
        if (analyzed == 0 && submitted == 0) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val parts = buildList {
            if (analyzed > 0) add("AI 解析 ${analyzed} 件")
            if (submitted > 0) add("仕訳登録 ${submitted} 件")
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("未送信を送信しました")
            .setContentText(parts.joinToString("・"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID, notification) }
    }
}
