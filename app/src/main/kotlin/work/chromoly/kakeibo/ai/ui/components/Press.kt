package work.chromoly.kakeibo.ai.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role

/**
 * 押下の手応え。
 *
 * このアプリの面はベタ塗り + 枠線のフラットな作りなので、押しても色が変わらず
 * 波紋だけでは「押せたのか押せていないのか」が分からない。そこで
 * **指が触れた瞬間から縮み、離すと戻る** 動きをすべての操作要素に付ける。
 * 波紋 (ripple) は残したまま重ねるので、押し込みと離した両方が目で追える。
 *
 * 新しいボタンを足すときは Material3 の Button / OutlinedButton / TextButton /
 * IconButton を直接使わず、このファイルの Kakeibo* を使うこと。
 * 生の clickable を使う場面は Modifier.pressable を使うこと。
 */
object PressDefaults {
    /** 塗り・枠線・テキスト・アイコンの標準ボタン。 */
    const val SCALE = 0.95f

    /** 画面幅いっぱいの大きなボタン。縮みが目立ちすぎないよう浅くする。 */
    const val SCALE_LARGE = 0.97f

    /** シャッターなど、特に強く応答を返したいもの。 */
    const val SCALE_STRONG = 0.90f

    /** 押し込みは速く、戻りはわずかに跳ねる。 */
    private val Spec = spring<Float>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)

    fun spec() = Spec
}

/**
 * 押している間だけ [PressDefaults.SCALE] まで縮める Modifier。
 * 同じ [interactionSource] を対象のボタン / clickable に渡すこと。
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    scaleDown: Float = PressDefaults.SCALE,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = PressDefaults.spec(),
        label = "pressScale",
    )
    return this.scale(scale)
}

@Composable
fun rememberPressSource(): MutableInteractionSource = remember { MutableInteractionSource() }

/**
 * 生の clickable に押下の縮みを足す。波紋は今のテーマのものをそのまま使う。
 * 暗い面 (撮影画面) では [indication] に白い ripple を渡す。
 */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    scaleDown: Float = PressDefaults.SCALE,
    role: Role? = null,
    indication: Indication? = LocalIndication.current,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit,
): Modifier = this
    .pressScale(interactionSource, enabled, scaleDown)
    .clickable(
        interactionSource = interactionSource,
        indication = indication,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )

/** 塗りボタン (primary / success など)。 */
@Composable
fun KakeiboButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    scaleDown: Float = PressDefaults.SCALE,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = rememberPressSource()
    Button(
        onClick = onClick,
        modifier = modifier.pressScale(interaction, enabled, scaleDown),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

/** 枠線ボタン。 */
@Composable
fun KakeiboOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    scaleDown: Float = PressDefaults.SCALE,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = rememberPressSource()
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.pressScale(interaction, enabled, scaleDown),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

/** 文字だけのボタン。 */
@Composable
fun KakeiboTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    scaleDown: Float = PressDefaults.SCALE,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = rememberPressSource()
    TextButton(
        onClick = onClick,
        modifier = modifier.pressScale(interaction, enabled, scaleDown),
        enabled = enabled,
        shape = shape,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interaction,
        content = content,
    )
}

/** アイコンだけのボタン。暗い面では [contentColor] に白を渡す (波紋の色も変わる)。 */
@Composable
fun KakeiboIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    contentColor: Color? = null,
    scaleDown: Float = PressDefaults.SCALE,
    content: @Composable () -> Unit,
) {
    val interaction = rememberPressSource()
    CompositionLocalProvider(
        LocalContentColor provides (contentColor ?: LocalContentColor.current)
    ) {
        IconButton(
            onClick = onClick,
            modifier = modifier.pressScale(interaction, enabled, scaleDown),
            enabled = enabled,
            colors = colors,
            interactionSource = interaction,
            content = content,
        )
    }
}
