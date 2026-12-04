package work.chromoly.kakeibo.ai.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import work.chromoly.kakeibo.ai.KakeiboApp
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { repository.handleCallback(it) }
    }
}
