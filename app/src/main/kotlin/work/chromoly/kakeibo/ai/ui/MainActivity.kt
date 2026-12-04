package work.chromoly.kakeibo.ai.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import work.chromoly.kakeibo.ai.KakeiboApp
import work.chromoly.kakeibo.ai.data.AppAction
import work.chromoly.kakeibo.ai.data.Repository
import work.chromoly.kakeibo.ai.ui.theme.KakeiboTheme

class MainActivity : ComponentActivity() {

    private val repository: Repository
        get() = (application as KakeiboApp).container.repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 上部は Web のナビバー (濃色) に合わせて明るいアイコン、
        // 下部は白いカード面なので暗いアイコン。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            KakeiboTheme {
                KakeiboRoot(repository)
            }
        }
        intent?.dataString?.let { repository.handleCallback(it) }
        handleAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { repository.handleCallback(it) }
        handleAction(intent)
    }

    /** 撮影画面では音量ボタンをシャッターにする。 */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val handler = ShutterController.handler
        if (isShutterKey(keyCode) && handler != null) {
            if (event.repeatCount == 0 && handler.invoke()) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isShutterKey(keyCode) && ShutterController.handler != null) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isShutterKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    /** ホーム画面ウィジェットからの「撮影 / アルバム」。 */
    private fun handleAction(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_ACTION)) {
            ACTION_CAPTURE -> repository.postAction(AppAction.Capture)
            ACTION_PICK -> repository.postAction(AppAction.Pick)
        }
        intent?.removeExtra(EXTRA_ACTION)
    }

    companion object {
        const val EXTRA_ACTION = "work.chromoly.kakeibo.ai.EXTRA_ACTION"
        const val ACTION_CAPTURE = "capture"
        const val ACTION_PICK = "pick"
    }
}
