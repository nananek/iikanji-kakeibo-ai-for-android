package work.chromoly.kakeibo.ai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import work.chromoly.kakeibo.ai.R
import work.chromoly.kakeibo.ai.ui.MainActivity

/**
 * ホーム画面ウィジェット。撮影とアルバムの 2 つだけを置く
 * (ウィジェットからカメラは開けないので、アプリの撮影画面 / 写真選択へ飛ばす)。
 */
class CaptureWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id -> manager.updateAppWidget(id, build(context)) }
    }

    companion object {
        private const val PREFS = "widget"
        private const val KEY_COUNT = "unsent"

        fun build(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_capture)
            val count = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_COUNT, 0)
            views.setTextViewText(
                R.id.widget_status,
                if (count > 0) "未送信 $count 件" else "送信待ちはありません",
            )
            views.setViewVisibility(R.id.widget_status, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.widget_capture, pending(context, MainActivity.ACTION_CAPTURE, 1))
            views.setOnClickPendingIntent(R.id.widget_pick, pending(context, MainActivity.ACTION_PICK, 2))
            views.setOnClickPendingIntent(R.id.widget_root, pending(context, null, 3))
            return views
        }

        /** 未送信件数が変わったらアプリから呼ぶ。 */
        fun refresh(context: Context, unsent: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_COUNT, unsent).apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CaptureWidgetProvider::class.java))
            ids.forEach { id -> manager.updateAppWidget(id, build(context)) }
        }

        private fun pending(context: Context, action: String?, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (action != null) putExtra(MainActivity.EXTRA_ACTION, action)
            }
            return PendingIntent.getActivity(
                context, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
