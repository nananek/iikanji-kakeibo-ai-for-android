package work.chromoly.kakeibo.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.core.OutboxState
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/**
 * 起票タブ。このアプリの主目的は「証憑をためる認知負荷を下げること」なので、
 * 最初の画面は撮影とアルバムの 2 つだけを大きく置く。
 */
@Composable
fun StartScreen(
    items: List<OutboxItem>,
    draftCount: Int,
    wifiOnly: Boolean,
    onCapture: () -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenOutbox: () -> Unit,
    onOpenDrafts: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val waitingAnalyze = items.count { it.state == OutboxState.CAPTURED }
    val waitingSubmit = items.count { it.state == OutboxState.NEEDS_SEND }
    val failed = items.count { it.state == OutboxState.ERROR }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp + contentPadding.calculateTopPadding(),
                bottom = 24.dp + contentPadding.calculateBottomPadding(),
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(KakeiboColors.PrimarySoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Receipt,
                    contentDescription = null,
                    tint = KakeiboColors.Primary,
                    modifier = Modifier.size(36.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "証憑をためる",
                style = MaterialTheme.typography.headlineSmall,
                color = KakeiboColors.Text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "撮っておくだけで大丈夫です。\nWi-Fi につながったら AI が仕訳案を作ります。",
                style = MaterialTheme.typography.bodySmall,
                color = KakeiboColors.Muted,
                textAlign = TextAlign.Center,
            )
        }

        Button(
            onClick = onCapture,
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Text("撮影する", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = onPickFromGallery,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text("アルバムから選ぶ", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }

        Text(
            "撮影した写真は端末の「レシート」アルバム (DCIM/レシート) にも保存されます。",
            style = MaterialTheme.typography.labelSmall,
            color = KakeiboColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(4.dp))

        KakeiboCard {
            KakeiboCardHeader(
                title = if (wifiOnly) "Wi-Fi 接続時に自動送信" else "接続時に自動送信",
                badge = "${items.size} 件",
                badgeBackground = if (items.isEmpty()) KakeiboColors.SurfaceAlt else KakeiboColors.InfoSoft,
                badgeForeground = if (items.isEmpty()) KakeiboColors.Muted else KakeiboColors.InfoInk,
            )
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        tint = KakeiboColors.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (items.isEmpty()) "送信待ちはありません" else "未送信 ${items.size} 件",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (items.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (waitingAnalyze > 0) {
                            Badge("解析待ち $waitingAnalyze", KakeiboColors.InfoSoft, KakeiboColors.InfoInk)
                        }
                        if (waitingSubmit > 0) {
                            Badge("登録待ち $waitingSubmit", KakeiboColors.WarningSoft, KakeiboColors.WarningInk)
                        }
                        if (failed > 0) {
                            Badge("失敗 $failed", KakeiboColors.DangerSoft, KakeiboColors.DangerInk)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenOutbox) { Text("未送信を見る") }
                }
            }
        }

        KakeiboCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "AI 下書き $draftCount 件",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenDrafts) { Text("下書きを見る") }
            }
        }

        if (items.any { it.state == OutboxState.ERROR }) {
            MutedText(
                "失敗したものは「エラー」タブから再試行できます。",
                color = KakeiboColors.Danger,
            )
        }
    }
}
