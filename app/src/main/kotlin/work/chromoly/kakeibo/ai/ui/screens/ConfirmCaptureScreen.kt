package work.chromoly.kakeibo.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import work.chromoly.kakeibo.ai.ui.components.ByteThumbnail
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboOutlinedButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboTextButton
import work.chromoly.kakeibo.ai.ui.components.PressDefaults
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors
import kotlinx.coroutines.launch

/**
 * 撮影 / アルバム選択の直後の確認。撮って即送信にせず、送るかどうかを一度見る。
 * コメントは送信ボタンの下の「コメントを付記する」から任意で添える。
 */
@Composable
fun ConfirmCaptureScreen(
    image: ByteArray,
    fromCamera: Boolean,
    busy: Boolean,
    onSend: suspend (String) -> Boolean,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val scope = rememberCoroutineScope()
    var comment by remember { mutableStateOf("") }
    var showComment by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    // 二度押しで同じ写真を 2 通積まないためのローカルな鍵。
    var sending by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp + contentPadding.calculateTopPadding(),
                    bottom = 12.dp + contentPadding.calculateBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(KakeiboColors.SurfaceAlt)
                    .clickable { zoom = true },
                contentAlignment = Alignment.Center,
            ) {
                ByteThumbnail(
                    bytes = image,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }

            if (showComment) {
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it.take(500) },
                    label = { Text("コメント") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            KakeiboButton(
                onClick = {
                    if (!sending) {
                        sending = true
                        scope.launch {
                            // 積めなかったら押せる状態に戻す (画面は畳まない)。
                            if (!onSend(comment.trim())) sending = false
                        }
                    }
                },
                enabled = !busy && !sending,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(8.dp),
                scaleDown = PressDefaults.SCALE_LARGE,
            ) {
                Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("送信", fontSize = 18.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KakeiboOutlinedButton(
                    onClick = onRetake,
                    modifier = Modifier.weight(1f),
                    enabled = !sending,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(
                        if (fromCamera) Icons.Filled.Replay else Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (fromCamera) "撮り直す" else "選び直す")
                }
                KakeiboTextButton(
                    onClick = { showComment = !showComment },
                    enabled = !sending,
                ) {
                    Text(if (showComment) "コメントを閉じる" else "コメントを付記する")
                }
            }
        }

        if (busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White)
            }
        }
    }

    if (zoom) {
        // 全画面で拡大。閉じ方は 3 つ用意する: 右上の ×、画像 (余白) のタップ、戻る。
        Dialog(
            onDismissRequest = { zoom = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { zoom = false },
            ) {
                ByteThumbnail(
                    bytes = image,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    contentScale = ContentScale.Fit,
                )
                KakeiboIconButton(
                    onClick = { zoom = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    contentColor = Color.White,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "閉じる", tint = Color.White)
                }
            }
        }
    }
}
