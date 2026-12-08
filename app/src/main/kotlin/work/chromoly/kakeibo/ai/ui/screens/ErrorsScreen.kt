package work.chromoly.kakeibo.ai.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import work.chromoly.kakeibo.ai.core.ErrorKind
import work.chromoly.kakeibo.ai.core.ErrorRecord
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.EmptyState
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.KakeiboTextButton
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.formatDateTime
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/** 送信エラー履歴。恒久的な失敗と、通信断による再試行待ちの両方を残す。 */
@Composable
fun ErrorsScreen(
    errors: List<ErrorRecord>,
    items: List<OutboxItem>,
    onRetry: (OutboxItem) -> Unit,
    onClear: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${errors.size} 件の履歴",
                    style = MaterialTheme.typography.bodySmall,
                    color = KakeiboColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                KakeiboTextButton(onClick = onClear, enabled = errors.isNotEmpty()) {
                    Text("履歴を消去")
                }
            }
        }

        if (errors.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.CheckCircle,
                    title = "送信エラーはありません",
                    body = "解析や登録に失敗すると、ここに理由と再試行の導線が出ます。",
                )
            }
        }

        items(errors.reversed(), key = { it.id }) { record ->
            ErrorCard(
                record = record,
                item = items.firstOrNull { it.id == record.target },
                onRetry = onRetry,
            )
        }
    }
}

@Composable
private fun ErrorCard(
    record: ErrorRecord,
    item: OutboxItem?,
    onRetry: (OutboxItem) -> Unit,
) {
    val (label, bg, fg) = when (record.kind) {
        ErrorKind.ANALYZE -> Triple("AI 解析", KakeiboColors.InfoSoft, KakeiboColors.InfoInk)
        ErrorKind.SUBMIT -> Triple("仕訳登録", KakeiboColors.WarningSoft, KakeiboColors.WarningInk)
        ErrorKind.AUTH -> Triple("ログイン", KakeiboColors.DangerSoft, KakeiboColors.DangerInk)
        ErrorKind.SYNC -> Triple("同期", KakeiboColors.SurfaceAlt, KakeiboColors.Muted)
    }
    KakeiboCard {
        KakeiboCardHeader(
            title = formatDateTime(record.at),
            badge = label,
            badgeBackground = bg,
            badgeForeground = fg,
            trailing = if (record.resolved) {
                { Badge("解決済み", KakeiboColors.SuccessSoft, KakeiboColors.SuccessInk) }
            } else {
                null
            },
        )
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = if (record.transient) KakeiboColors.Warning else KakeiboColors.Danger,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(record.message, style = MaterialTheme.typography.bodyMedium)
                    val details = buildList {
                        record.status?.let { add("HTTP $it") }
                        if (record.transient) add("再試行で解決する可能性があります")
                        if (record.count > 1) add("${record.count} 回")
                    }
                    if (details.isNotEmpty()) {
                        MutedText(details.joinToString("・"))
                    }
                }
            }
            if (item != null && !record.resolved) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    KakeiboTextButton(onClick = { onRetry(item) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("再試行")
                    }
                }
            }
            if (record.resolved) {
                Spacer(Modifier.height(0.dp))
                MutedText("その後の送信で解決しました。", color = KakeiboColors.Success)
            }
        }
    }
}
