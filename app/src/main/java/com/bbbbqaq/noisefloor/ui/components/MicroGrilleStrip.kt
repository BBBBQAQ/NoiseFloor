package com.bbbbqaq.noisefloor.ui.components

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Restrained pocket-radio micro-perforation speaker grille drawn with our
 * pre-baked 32x32 concave pit sprite (soft upper cavity darkness + lower ceramic rim bounce).
 */
@Composable
fun MicroGrilleStrip(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val materials = LocalPocketMaterials.current
    // 呼吸波只在播放时启用，且用 20fps 阶梯相位（50ms）而不是常驻 infiniteTransition：
    // 暂停时完全不调度帧，屏幕才能真正空闲；播放时也只按 20fps 触发本 Canvas 重绘。
    // 相位保存在 draw 阶段读取，避免每帧触发组合重组。
    val phaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            phaseState.floatValue = 0f
            return@LaunchedEffect
        }
        val start = SystemClock.uptimeMillis()
        while (true) {
            val t = ((SystemClock.uptimeMillis() - start) % 3600L) / 3600f
            phaseState.floatValue = t * (Math.PI * 2.0).toFloat()
            delay(50L)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
    ) {
        val rows = 7
        val cols = 38
        val spritePx = 4.2.dp.toPx().roundToInt().coerceAtLeast(3)
        val half = spritePx * 0.5f
        val gapY = (size.height - spritePx) / (rows - 1).coerceAtLeast(1)
        val stepX = (size.width - spritePx) / (cols - 1).coerceAtLeast(1)
        val dst = IntSize(spritePx, spritePx)

        for (r in 0 until rows) {
            val cy = half + r * gapY
            for (c in 0 until cols) {
                val cx = half + c * stepX
                val distFromCenter = abs(c - (cols - 1) * 0.5f) / ((cols - 1) * 0.5f)
                val breath = if (isPlaying) {
                    val wave = 0.5f + 0.5f * sin(phaseState.floatValue - distFromCenter * 2.4f)
                    0.82f + wave * 0.24f
                } else 0.90f
                val alpha = (breath * (1f - distFromCenter * 0.14f)).coerceIn(0.60f, 1.0f)
                drawImage(
                    image = materials.grillePitDot,
                    dstOffset = IntOffset((cx - half).roundToInt(), (cy - half).roundToInt()),
                    dstSize = dst,
                    alpha = alpha,
                    filterQuality = FilterQuality.High
                )
            }
        }
    }
}
