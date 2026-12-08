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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.core.OutboxState
import work.chromoly.kakeibo.ai.core.formatYen
import work.chromoly.kakeibo.ai.data.NetStatus
import work.chromoly.kakeibo.ai.ui.components.Amount
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.ByteThumbnail
import work.chromoly.kakeibo.ai.ui.components.EmptyState
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboOutlinedButton
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.formatDateTime
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/**
 * 未送信。撮りためたレシートはここに積まれ、Wi-Fi 制約付きの WorkManager が
 * 送信する。「モバイル通信時の撮りため → Wi-Fi で送信」の見える化が主目的。
 */
@Composable
fun OutboxScreen(
    items: List<OutboxItem>,
    net: NetStatus,
    wifiOnly: Boolean,
    syncing: Boolean,
    onSendNow: () -> Unit,
    onRetry: (OutboxItem) -> Unit,
    onDelete: (OutboxItem) -> Unit,
    loadImage: suspend (OutboxItem) -> ByteArray?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp + contentPadding.calculateTopPadding(),
            bottom = 96.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "summary") {
            KakeiboCard {
                KakeiboCardHeader(
                    title = if (wifiOnly) "Wi-Fi 接続時に自動送信" else "接続時に自動送信",
                    badge = "${items.size} 件",
                    badgeBackground = if (items.isEmpty()) KakeiboColors.SurfaceAlt else KakeiboColors.InfoSoft,
                    badgeForeground = if (items.isEmpty()) KakeiboColors.Muted else KakeiboColors.InfoInk,
                )
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (net == NetStatus.OFFLINE) Icons.Filled.CloudOff else Icons.Filled.CloudUpload,
                            contentDescription = null,
                            tint = KakeiboColors.Muted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (items.isEmpty()) "送信待ちはありません" else "送信待ち ${items.size} 件",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.weight(1f))
                        NetBadge(net)
                    }
                    Text(
                        when {
                            items.isEmpty() -> "撮影したレシートはここに積まれ、Wi-Fi につながると順に送信されます。"
                            wifiOnly -> "Wi-Fi につながると自動で AI 解析・仕訳登録を行います。モバイル通信では送信しません。"
                            else -> "ネットワークにつながると自動で送信します。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = KakeiboColors.Muted,
                    )
                    if (syncing) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    KakeiboButton(
                        onClick = onSendNow,
                        enabled = items.isNotEmpty() && net != NetStatus.OFFLINE && !syncing,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = KakeiboColors.Primary),
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                syncing -> "送信中…"
                                wifiOnly && net == NetStatus.MOBILE -> "モバイル通信で今すぐ送信"
                                else -> "今すぐ送信"
                            }
                        )
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.Receipt,
                    title = "未送信はありません",
                    body = "カメラで撮ったレシートは、Wi-Fi につながるまでここに残ります。",
                )
            }
        }

        items(items, key = { it.id }) { item ->
            OutboxCard(
                item = item,
                loadImage = { loadImage(item) },
                onRetry = { onRetry(item) },
                onDelete = { onDelete(item) },
            )
        }
    }
}

@Composable
private fun NetBadge(net: NetStatus) {
    when (net) {
        NetStatus.WIFI -> Badge("Wi-Fi", KakeiboColors.SuccessSoft, KakeiboColors.SuccessInk)
        NetStatus.MOBILE -> Badge("モバイル", KakeiboColors.WarningSoft, KakeiboColors.WarningInk)
        NetStatus.OFFLINE -> Badge("オフライン", KakeiboColors.DangerSoft, KakeiboColors.DangerInk)
        NetStatus.OTHER -> Badge("接続中", KakeiboColors.SurfaceAlt, KakeiboColors.Muted)
    }
}

@Composable
private fun OutboxCard(
    item: OutboxItem,
    loadImage: suspend () -> ByteArray?,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    var image by remember(item.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(item.id) { image = loadImage() }

    val (label, bg, fg) = when (item.state) {
        OutboxState.CAPTURED -> Triple("解析待ち", KakeiboColors.InfoSoft, KakeiboColors.InfoInk)
        OutboxState.NEEDS_SEND -> Triple("登録待ち", KakeiboColors.WarningSoft, KakeiboColors.WarningInk)
        OutboxState.ERROR -> Triple("失敗", KakeiboColors.DangerSoft, KakeiboColors.DangerInk)
    }

    KakeiboCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ByteThumbnail(
                bytes = image,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
                MutedText(formatDateTime(item.createdAt))
                if (item.amount > 0) {
                    Amount(item.amount)
                }
            }
            Badge(label, bg, fg)
        }
        if (!item.lastError.isNullOrBlank()) {
            MutedText(
                item.lastError ?: "",
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            KakeiboOutlinedButton(onClick = onRetry) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (item.state == OutboxState.ERROR) "再試行" else "すぐ試す")
            }
            KakeiboIconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "削除",
                    tint = KakeiboColors.Danger,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
