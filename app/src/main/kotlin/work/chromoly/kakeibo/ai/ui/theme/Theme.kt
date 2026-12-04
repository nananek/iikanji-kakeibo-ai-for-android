package work.chromoly.kakeibo.ai.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Web アプリ (Bootstrap 5.3) の見た目をそのまま持ってくる。
 * 色は Bootstrap のテーマ色、背景は body (#F8F9FA)、カードは白 + 8dp 角丸。
 */
object KakeiboColors {
    val Primary = Color(0xFF0D6EFD)
    val PrimaryDark = Color(0xFF0A58CA)
    val PrimarySoft = Color(0xFFCFE2FF)
    val Success = Color(0xFF198754)
    val SuccessSoft = Color(0xFFD1E7DD)
    val SuccessInk = Color(0xFF0A3622)
    val Danger = Color(0xFFDC3545)
    val DangerSoft = Color(0xFFF8D7DA)
    val DangerInk = Color(0xFF58151C)
    val Warning = Color(0xFFFFC107)
    val WarningSoft = Color(0xFFFFF3CD)
    val WarningInk = Color(0xFF664D03)
    val Info = Color(0xFF0DCAF0)
    val InfoSoft = Color(0xFFCFF4FC)
    val InfoInk = Color(0xFF055160)

    val Dark = Color(0xFF212529)
    val DarkSoft = Color(0xFF343A40)
    val Body = Color(0xFFF8F9FA)
    val SurfaceAlt = Color(0xFFF1F3F5)
    val Card = Color(0xFFFFFFFF)
    val Border = Color(0xFFDEE2E6)
    val Text = Color(0xFF212529)
    val Muted = Color(0xFF6C757D)
    val Subtle = Color(0xFFADB5BD)
    val RowHover = Color(0xFFE3EDFD)
}

private val KakeiboColorScheme = lightColorScheme(
    primary = KakeiboColors.Primary,
    onPrimary = Color.White,
    primaryContainer = KakeiboColors.PrimarySoft,
    onPrimaryContainer = Color(0xFF001233),
    secondary = KakeiboColors.Muted,
    onSecondary = Color.White,
    secondaryContainer = KakeiboColors.SurfaceAlt,
    onSecondaryContainer = KakeiboColors.Text,
    tertiary = KakeiboColors.Success,
    onTertiary = Color.White,
    tertiaryContainer = KakeiboColors.SuccessSoft,
    onTertiaryContainer = KakeiboColors.SuccessInk,
    error = KakeiboColors.Danger,
    onError = Color.White,
    errorContainer = KakeiboColors.DangerSoft,
    onErrorContainer = KakeiboColors.DangerInk,
    background = KakeiboColors.Body,
    onBackground = KakeiboColors.Text,
    surface = KakeiboColors.Card,
    onSurface = KakeiboColors.Text,
    surfaceVariant = KakeiboColors.SurfaceAlt,
    onSurfaceVariant = KakeiboColors.Muted,
    outline = KakeiboColors.Border,
    outlineVariant = Color(0xFFE9ECEF),
    scrim = Color(0x99000000),
)

private val KakeiboShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

/** モバイルの Web (≤576px で h2 が 1.2rem) に合わせた文字サイズ。 */
private val KakeiboTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun KakeiboTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KakeiboColorScheme,
        shapes = KakeiboShapes,
        typography = KakeiboTypography,
        content = content,
    )
}
