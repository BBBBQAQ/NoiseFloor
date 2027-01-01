package com.bbbbqaq.noisefloor.ui.components

// 列表 / 宫格 / 菜单项的柔和按压反馈：
// 不用 Material 默认的圆形扩散水波纹（起落生硬、明暗跳变大），改为整块圆角底色
// 淡入淡出——按下约 90ms 浮起一层极淡的墨色，抬起约 220ms 退净，与全站克制动效同一语气。

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationInstance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import kotlinx.coroutines.flow.collectLatest

private const val PRESS_FADE_IN_MS = 90
private const val PRESS_FADE_OUT_MS = 220

/**
 * 柔和按压指示：浅色主题叠一层稀薄墨色（压暗），深色主题叠一层微亮白雾（提亮），
 * 圆角半径由调用方按条目形状传入（列表行 10dp / 宫格 16dp / 胶囊 99dp）。
 */
@Composable
internal fun rememberSoftPressIndication(cornerRadius: Dp = 10.dp): Indication {
    val palette = LocalPocketPalette.current
    val tint = if (palette.isDark) {
        Color.White.copy(alpha = 0.075f)
    } else {
        palette.inkPrimary.copy(alpha = 0.055f)
    }
    return remember(cornerRadius, tint) { SoftPressIndication(cornerRadius, tint) }
}

/** 列表条目的柔和点按：替代默认水波纹，按下时整行浮起一层圆角底色 */
@Composable
internal fun Modifier.softClick(
    enabled: Boolean = true,
    cornerRadius: Dp = 10.dp,
    onClickLabel: String? = null,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val indication = rememberSoftPressIndication(cornerRadius)
    return this.clickable(
        interactionSource = interaction,
        indication = indication,
        enabled = enabled,
        onClickLabel = onClickLabel,
        onClick = onClick
    )
}

/** 可长按条目（在听 / 更新 / 订阅宫格 / 电台订阅 / 菜单项）的柔和点按 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.softCombinedClick(
    cornerRadius: Dp = 10.dp,
    enabled: Boolean = true,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val indication = rememberSoftPressIndication(cornerRadius)
    return this.combinedClickable(
        interactionSource = interaction,
        indication = indication,
        enabled = enabled,
        onClickLabel = null,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
        onClick = onClick
    )
}

private class SoftPressIndication(
    private val cornerRadius: Dp,
    private val tint: Color
) : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance {
        val instance = remember(interactionSource, cornerRadius, tint) {
            SoftPressInstance(interactionSource, cornerRadius, tint)
        }
        LaunchedEffect(instance) { instance.observe() }
        return instance
    }

    override fun equals(other: Any?): Boolean =
        other is SoftPressIndication && other.cornerRadius == cornerRadius && other.tint == tint

    override fun hashCode(): Int = 31 * cornerRadius.hashCode() + tint.hashCode()
}

private class SoftPressInstance(
    private val interactionSource: InteractionSource,
    private val cornerRadius: Dp,
    private val tint: Color
) : IndicationInstance {
    private val strength = Animatable(0f)

    suspend fun observe() {
        interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press ->
                    strength.animateTo(1f, tween(PRESS_FADE_IN_MS, easing = PocketMotion.Standard))
                is PressInteraction.Release, is PressInteraction.Cancel ->
                    strength.animateTo(0f, tween(PRESS_FADE_OUT_MS, easing = PocketMotion.Standard))
            }
        }
    }

    override fun ContentDrawScope.drawIndication() {
        drawContent()
        val s = strength.value
        if (s > 0.004f) {
            val radius = cornerRadius.toPx()
            drawRoundRect(
                color = tint.copy(alpha = tint.alpha * s),
                cornerRadius = CornerRadius(radius, radius)
            )
        }
    }
}
