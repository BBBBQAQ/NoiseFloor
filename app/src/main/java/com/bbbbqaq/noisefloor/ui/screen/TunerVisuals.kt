package com.bbbbqaq.noisefloor.ui.screen

// 从 TunerScreen.kt 拆出的独立视觉原语：状态灯珠与空态刻度图形。
// 只依赖主题调色板与组合动画，不触及调频状态机。

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.bbbbqaq.noisefloor.playback.PlaybackLevelMeter
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Tiny recessed jewel LED indicator bead with halo glow, dark seat collar,
 * radial lit dome, and crisp specular pinpoint highlight.
 *
 * voiceReactive 打开时，光晕随实时播放电平（PlaybackLevelMeter）抖动：
 * 人声起音时外晕放大变亮，停顿即回落；电平只在绘制阶段读取，不触发重组。
 */
@Composable
internal fun JewelLedBead(
    color: Color,
    isLit: Boolean,
    diameterDp: Float,
    isBreathing: Boolean = false,
    voiceReactive: Boolean = false
) {
    val palette = LocalPocketPalette.current
    // 状态切换时灯珠颜色与光晕柔和淡变，不做瞬间跳色
    val litColor by animateColorAsState(
        targetValue = color,
        animationSpec = tween(PocketMotion.Medium, easing = PocketMotion.Standard),
        label = "jewelLedColor"
    )
    val litGlow by animateFloatAsState(
        targetValue = if (isLit) 1f else 0f,
        animationSpec = tween(PocketMotion.Medium, easing = PocketMotion.Standard),
        label = "jewelLedGlow"
    )
    // 只在需要呼吸时调度帧（15fps 三角波，约 2.8s 一个来回）；不呼吸时完全不调度，
    // 且 alpha 在 graphicsLayer 块内读取，只失效图层属性而不触发组合重组。
    val breathState = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(isBreathing) {
        if (!isBreathing) {
            breathState.floatValue = 1f
            return@LaunchedEffect
        }
        val start = SystemClock.uptimeMillis()
        while (true) {
            val t = ((SystemClock.uptimeMillis() - start) % 2800L) / 1400f
            val tri = if (t <= 1f) t else 2f - t
            breathState.floatValue = 0.22f + tri * 0.78f
            delay(66L)
        }
    }
    // 随声抖动的光晕强度：只在绘制阶段读取，值变化只重绘 Canvas 不重建组合。
    // 直接读未平滑的瞬时 RMS（currentRaw），用很短的包络跟住音节，再叠一层瞬态火花。
    val voiceLevel = remember { mutableFloatStateOf(0f) }
    val voiceSpark = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(voiceReactive, isLit) {
        if (!voiceReactive || !isLit) {
            voiceLevel.floatValue = 0f
            voiceSpark.floatValue = 0f
            return@LaunchedEffect
        }
        val rng = kotlin.random.Random(System.nanoTime())
        var env = 0f
        var prev = 0f
        var spark = 0f
        while (true) {
            val raw = PlaybackLevelMeter.currentRaw()
            // 瞬态 RMS 约 0.006–0.09 映射到 0..1，0.62 次幂把轻声也提起来
            val norm = (((raw - 0.006f) / 0.09f).coerceIn(0f, 1f)).pow(0.62f)
            // 起音几乎立即跟上（约 15ms），回落约 50ms：跟得住音节又不拖尾
            env = if (norm > env) env + (norm - env) * 0.82f else env + (norm - env) * 0.46f
            // 瞬态火花：电平突然抬升时闪一下，约 70ms 内衰减完
            val onset = (norm - prev).coerceAtLeast(0f)
            spark = maxOf(spark * 0.55f, onset * 2.6f)
            prev = norm
            // 细小高频颤动：轻微调制外晕，让光看起来是「活」的
            val shake = 1f + (rng.nextFloat() * 2f - 1f) * 0.07f * env
            voiceLevel.floatValue = (env * shake).coerceIn(0f, 1f)
            voiceSpark.floatValue = spark.coerceIn(0f, 1f)
            delay(28L)
        }
    }
    Canvas(
        modifier = Modifier
            .size(diameterDp.dp)
            .graphicsLayer { alpha = if (isBreathing) breathState.floatValue else 1f }
    ) {
        val r = size.minDimension * 0.5f
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        val voice = if (voiceReactive) voiceLevel.floatValue else 0f
        val spark = if (voiceReactive) voiceSpark.floatValue else 0f
        val drive = (voice * 0.88f + spark * 0.38f).coerceIn(0f, 1f)
        if (litGlow > 0.01f) {
            val haloR = r * (1.55f + 1.5f * drive + 0.25f * spark)
            val haloAlpha = ((0.09f + 0.70f * drive) * litGlow).coerceAtMost(0.85f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(litColor.copy(alpha = haloAlpha), Color.Transparent),
                    center = c,
                    radius = haloR
                ),
                radius = haloR,
                center = c
            )
        }
        // 随声音抖动的近核光晕：紧贴灯珠的一圈短晕，起音时先亮起来
        if (drive > 0.01f && litGlow > 0.01f) {
            val coreR = r * (1.15f + 0.85f * drive + 0.35f * spark)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        litColor.copy(alpha = (0.55f * drive * litGlow).coerceAtMost(0.75f)),
                        litColor.copy(alpha = 0.18f * drive * litGlow),
                        Color.Transparent
                    ),
                    center = c,
                    radius = coreR
                ),
                radius = coreR,
                center = c
            )
        }
        // Subtle recessed seat ring
        drawCircle(
            color = Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.10f),
            radius = r * 1.06f,
            center = Offset(c.x, c.y + 0.35.dp.toPx())
        )
        val beadR = r * (1f + 0.14f * voice * litGlow + 0.10f * spark * litGlow)
        drawCircle(color = litColor, radius = beadR, center = c)
        // 瞬态白热：起音那一瞬灯珠整体提亮
        if (spark > 0.02f && litGlow > 0.01f) {
            drawCircle(
                color = Color.White.copy(alpha = 0.30f * spark * litGlow),
                radius = beadR * 0.72f,
                center = Offset(c.x - beadR * 0.10f, c.y - beadR * 0.12f)
            )
        }
        drawCircle(
            color = Color.White.copy(alpha = 0.45f + 0.30f * drive * litGlow),
            radius = beadR * 0.30f,
            center = Offset(c.x - r * 0.28f, c.y - r * 0.30f)
        )
    }
}



/** 空态图形：一圈断线刻度 + 一根停在中间的指针，暗示「表盘上还没有台」 */
@Composable
internal fun EmptyDeckGlyph(tint: Color, glyphSize: androidx.compose.ui.unit.Dp = 30.dp) {
    Canvas(modifier = Modifier.size(glyphSize)) {
        val w = size.width
        val c = Offset(w * 0.5f, w * 0.5f)
        val r = w * 0.40f
        val sw = 1.35.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        for (i in 0 until 8) {
            drawArc(
                color = tint.copy(alpha = 0.55f),
                startAngle = i * 45f,
                sweepAngle = 24f,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(r * 2f, r * 2f),
                style = stroke
            )
        }
        drawLine(
            color = tint.copy(alpha = 0.75f),
            start = c,
            end = Offset(c.x + r * 0.52f, c.y - r * 0.44f),
            strokeWidth = sw * 1.25f,
            cap = StrokeCap.Round
        )
        drawCircle(color = tint.copy(alpha = 0.85f), radius = sw * 1.5f, center = c)
    }
}

