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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.ui.components.AlertCard
import work.chromoly.kakeibo.ai.ui.components.AlertKind
import work.chromoly.kakeibo.ai.ui.components.Amount
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.ByteThumbnail
import work.chromoly.kakeibo.ai.ui.components.EmptyState
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboOutlinedButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboTextButton
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.formatDateTime
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/**
 * AI 下書き一覧。Web の ai_journal/drafts.html と同じ並び
 * (作成時刻 + 未処理バッジ / 証憑画像 / 候補の要約 / 3 つのボタン)。
 */
@Composable
fun DraftsScreen(
    drafts: List<Draft>,
    refreshing: Boolean,
    loggedIn: Boolean,
    onRefresh: () -> Unit,
    onEdit: (Draft) -> Unit,
    onQuickAccept: (Draft) -> Unit,
    onDelete: (Draft) -> Unit,
    loadImage: suspend (Long) -> ByteArray?,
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
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${drafts.size} 件",
                    style = MaterialTheme.typography.bodySmall,
                    color = KakeiboColors.Muted,
                    modifier = Modifier.weight(1f),
                )
                if (refreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                KakeiboTextButton(onClick = onRefresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("再読み込み")
                }
            }
        }

        if (!loggedIn) {
            item(key = "logged-out") {
                AlertCard(
                    "ログインすると AI 下書きの一覧が表示されます。設定からパスキーでログインしてください。",
                    AlertKind.WARNING,
                )
            }
        }

        if (drafts.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.Receipt,
                    title = "下書きはありません",
                    body = "領収書を撮影すると、AI が仕訳案を作ってここに並びます。",
                )
            }
        }

        items(drafts, key = { it.id }) { draft ->
            DraftCard(
                draft = draft,
                loadImage = loadImage,
                onEdit = { onEdit(draft) },
                onQuickAccept = { onQuickAccept(draft) },
                onDelete = { onDelete(draft) },
            )
        }
    }
}

@Composable
private fun DraftCard(
    draft: Draft,
    loadImage: suspend (Long) -> ByteArray?,
    onEdit: () -> Unit,
    onQuickAccept: () -> Unit,
    onDelete: () -> Unit,
) {
    var image by remember(draft.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(draft.id) { image = loadImage(draft.id) }

    val summary = draft.summary
    KakeiboCard {
        KakeiboCardHeader(
            title = formatDateTime(draft.createdAt),
            badge = if (draft.isDone) "仕訳済み" else "未処理",
            badgeBackground = if (draft.isDone) KakeiboColors.SuccessSoft else KakeiboColors.InfoSoft,
            badgeForeground = if (draft.isDone) KakeiboColors.SuccessInk else KakeiboColors.InfoInk,
        )
        Column(modifier = Modifier.padding(14.dp)) {
            if (image != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(KakeiboColors.SurfaceAlt),
                    contentAlignment = Alignment.Center,
                ) {
                    ByteThumbnail(
                        bytes = image,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            if (draft.comment.isNotBlank()) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        tint = KakeiboColors.Muted,
                        modifier = Modifier.size(14.dp).padding(top = 2.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        draft.comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = KakeiboColors.Muted,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            if (summary != null) {
                if (summary.title.isNotBlank()) {
                    Text(summary.title, style = MaterialTheme.typography.bodyMedium)
                }
                if (summary.date.isNotBlank()) {
                    MutedText(summary.date)
                }
                if (summary.description.isNotBlank()) {
                    Text(summary.description, style = MaterialTheme.typography.bodyMedium)
                }
                val lines = draft.suggestions?.firstOrNull()?.lines.orEmpty()
                if (lines.isNotEmpty()) {
                    MutedText(
                        lines.filter { it.debit > 0 }.joinToString(" / ") { it.accountName } +
                            " → " +
                            lines.filter { it.credit > 0 }.joinToString(" / ") { it.accountName }
                    )
                }
                if (summary.amount > 0) {
                    Spacer(Modifier.height(4.dp))
                    Amount(summary.amount)
                }
                if (summary.suggestionCount > 1) {
                    MutedText("他 ${summary.suggestionCount - 1} 件の仕訳案")
                }
            } else {
                MutedText("解析結果がありません。")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, bottom = 12.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KakeiboButton(
                onClick = onQuickAccept,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = KakeiboColors.Success),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text("案1で登録")
            }
            KakeiboOutlinedButton(
                onClick = onEdit,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("編集")
            }
            KakeiboIconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "下書きを削除",
                    tint = KakeiboColors.Danger,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
