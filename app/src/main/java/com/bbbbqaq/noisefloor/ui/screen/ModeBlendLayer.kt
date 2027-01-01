package com.bbbbqaq.noisefloor.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex

/** 0..1 平滑过渡曲线（首尾缓入缓出），用于模式切换的分层淡入淡出 */
internal fun smoothStep01(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 更柔的 S 曲线（五次，首尾二阶导也为 0）：起止几乎无感，适合做细腻的淡入 */
internal fun smootherStep01(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

/**
 * 双模式（播客 / 调频 FM）切换共用的一层：所有随模式变化的内容都由同一个进度驱动，
 * 只做原位透明度过渡——不位移、不缩放，版式完全静止，切换过程不会出现上下抖动。
 * 非当前模式的一层会吞掉触摸，防止不可见控件被误触；当前模式的一层用 zIndex 提到上层，
 * 保证它的控件能正常收到点击（否则被后绘制的那层吞触层挡住）。
 */
@Composable
internal fun ModeBlendLayer(
    alpha: Float,
    interactive: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .zIndex(if (interactive) 1f else 0f)
            .graphicsLayer {
                this.alpha = alpha.coerceIn(0f, 1f)
            }
            .then(
                if (interactive) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    }
                }
            ),
        content = content
    )
}
