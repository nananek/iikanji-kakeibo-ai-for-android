package work.chromoly.kakeibo.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import work.chromoly.kakeibo.ai.BuildConfig
import work.chromoly.kakeibo.ai.core.AppSettings
import work.chromoly.kakeibo.ai.ui.components.AlertCard
import work.chromoly.kakeibo.ai.ui.components.AlertKind
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.KakeiboOutlinedButton
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    loggedIn: Boolean,
    busy: Boolean,
    onSaveUrl: (String) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onNotify: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    var url by remember { mutableStateOf(settings.serverUrl) }
    LaunchedEffect(settings.serverUrl) { url = settings.serverUrl }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp + contentPadding.calculateTopPadding(),
                bottom = 32.dp + contentPadding.calculateBottomPadding(),
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        KakeiboCard {
            KakeiboCardHeader(title = "接続先")
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("サーバー URL") },
                    placeholder = { Text("https://kakeibo.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                MutedText("いいかんじ™家計簿の公開 URL。変更するとログインし直しになります。")
                KakeiboButton(
                    onClick = { onSaveUrl(url) },
                    enabled = !busy && url.isNotBlank() && url.trim() != settings.serverUrl,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("保存")
                }
            }
        }

        KakeiboCard {
            KakeiboCardHeader(
                title = "ログイン",
                badge = if (loggedIn) "ログイン中" else "未ログイン",
                badgeBackground = if (loggedIn) KakeiboColors.SuccessSoft else KakeiboColors.WarningSoft,
                badgeForeground = if (loggedIn) KakeiboColors.SuccessInk else KakeiboColors.WarningInk,
            )
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.PersonOutline,
                        contentDescription = null,
                        tint = KakeiboColors.Muted,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            if (loggedIn) hostLabel(settings.serverUrl) else "パスキーでログイン",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        MutedText(
                            if (loggedIn) "トークンは端末の Keystore に暗号化して保存しています。"
                            else "ブラウザが開きます。パスキーで認証するとアプリに戻ります。"
                        )
                    }
                }
                if (loggedIn) {
                    KakeiboOutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
                        Text("ログアウト", color = KakeiboColors.Danger)
                    }
                } else {
                    KakeiboButton(
                        onClick = onLogin,
                        enabled = !busy && settings.serverUrl.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("パスキーでログイン")
                    }
                }
                AlertCard(
                    "パスキーはサーバーのドメインに紐づきます。アプリ内で入力するパスワードはありません。",
                    AlertKind.INFO,
                    Icons.Outlined.Info,
                )
            }
        }

        KakeiboCard {
            KakeiboCardHeader(title = "送信")
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ToggleRow(
                    icon = Icons.Outlined.Wifi,
                    title = "Wi-Fi 接続時のみ送信",
                    description = "オン: モバイル通信では送らず、Wi-Fi につながったときにまとめて送ります。",
                    checked = settings.wifiOnly,
                    onCheckedChange = onWifiOnly,
                )
                AlertCard(
                    "撮影はオフラインでもできます。未送信は端末に残り、アプリを閉じても消えません。",
                    AlertKind.INFO,
                    Icons.Outlined.CloudUpload,
                )
            }
        }

        KakeiboCard {
            KakeiboCardHeader(title = "通知")
            Column(modifier = Modifier.padding(14.dp)) {
                ToggleRow(
                    icon = Icons.Outlined.Notifications,
                    title = "送信の完了を知らせる",
                    description = "AI 解析と仕訳登録が終わったときに通知します。",
                    checked = settings.notifyOnComplete,
                    onCheckedChange = onNotify,
                )
            }
        }

        KakeiboCard {
            KakeiboCardHeader(title = "このアプリ")
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Badge(
                        "v${BuildConfig.VERSION_NAME}",
                        KakeiboColors.PrimarySoft,
                        KakeiboColors.PrimaryDark,
                    )
                    Badge(
                        BuildConfig.APPLICATION_ID,
                        KakeiboColors.SurfaceAlt,
                        KakeiboColors.Muted,
                    )
                }
                Spacer(Modifier.height(6.dp))
                MutedText(
                    "AI証憑仕訳 for いいかんじ™家計簿。証憑画像と仕訳案はサーバーに送られ、" +
                        "端末には未送信のぶんだけが残ります。"
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = KakeiboColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            MutedText(description)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun hostLabel(url: String): String =
    url.removePrefix("https://").removePrefix("http://").trimEnd('/').ifBlank { "ログイン中" }
