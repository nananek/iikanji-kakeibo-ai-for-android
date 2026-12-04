package work.chromoly.kakeibo.ai.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.Card
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/** Bootstrap の .card (白・枠なし・8dp 角丸・薄い影)。 */
@Composable
fun KakeiboCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = KakeiboColors.Card),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(content = content)
    }
}

/** .card-header (薄いグレー + 下線) + 右端のバッジ。 */
@Composable
fun KakeiboCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    badgeBackground: Color = KakeiboColors.InfoSoft,
    badgeForeground: Color = KakeiboColors.InfoInk,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(KakeiboColors.SurfaceAlt)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = KakeiboColors.Muted,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) Badge(badge, badgeBackground, badgeForeground)
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** .badge (小さな角丸・白/濃色文字)。 */
@Composable
fun Badge(
    text: String,
    background: Color = KakeiboColors.InfoSoft,
    foreground: Color = KakeiboColors.InfoInk,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = foreground,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

enum class AlertKind { INFO, SUCCESS, WARNING, DANGER }

/** .alert (alert-info / alert-warning / ...)。 */
@Composable
fun AlertCard(
    text: String,
    kind: AlertKind = AlertKind.INFO,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = when (kind) {
        AlertKind.INFO -> KakeiboColors.InfoSoft to KakeiboColors.InfoInk
        AlertKind.SUCCESS -> KakeiboColors.SuccessSoft to KakeiboColors.SuccessInk
        AlertKind.WARNING -> KakeiboColors.WarningSoft to KakeiboColors.WarningInk
        AlertKind.DANGER -> KakeiboColors.DangerSoft to KakeiboColors.DangerInk
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = fg)
    }
}

/** 空状態 (alert-info と同じ見た目 + アイコン)。 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, KakeiboColors.Border, RoundedCornerShape(8.dp))
            .background(KakeiboColors.Card)
            .padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = KakeiboColors.Subtle, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = KakeiboColors.Muted,
            textAlign = TextAlign.Center,
        )
    }
}

/** カード内の見出し (Web の <strong> 相当)。 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier,
    )
}

/**
 * 画像のサムネイル。バイト列から縮小デコードし、読み込み中は薄い箱を出す。
 */
@Composable
fun ByteThumbnail(
    bytes: ByteArray?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: Boolean = true,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, bytes) {
        value = bytes?.let {
            withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
                BitmapFactory.decodeByteArray(
                    it, 0, it.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )?.asImageBitmap()
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else if (placeholder) {
        Box(
            modifier = modifier.background(KakeiboColors.SurfaceAlt),
        ) {
            Icon(
                Icons.Outlined.Receipt,
                contentDescription = null,
                tint = KakeiboColors.Subtle,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(22.dp),
            )
        }
    }
}

@Composable
fun HorizontalDivider(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(KakeiboColors.Border)
    )
}

@Composable
fun RowSpace() {
    Spacer(Modifier.width(8.dp))
}

@Composable
fun VerticalSpace(height: Int) {
    Spacer(Modifier.height(height.dp))
}

@Composable
fun Amount(value: Long, color: Color = KakeiboColors.Primary, bold: Boolean = true) {
    Text(
        text = work.chromoly.kakeibo.ai.core.formatYen(value),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = color,
    )
}

@Composable
fun MutedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = KakeiboColors.Muted,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier,
    )
}

@Composable
fun RowSpaced(
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(modifier = modifier, horizontalArrangement = arrangement, content = content)
}
