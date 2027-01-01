package com.bbbbqaq.noisefloor.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import kotlin.math.roundToInt

/**
 * 全局面板/菜单动效语言。
 *
 * 克制、细腻、顺滑：时长压在 140–260ms，位移距离只占容器 4%–12%，
 * 曲线采用长尾减速（快起、缓停），不做过冲回弹、不做夸张缩放。
 * 所有常驻画面（旋钮、表盘、播放）保持原样，动效只在切换瞬间介入。
 */
object PocketMotion {
    /** 长尾减速：起步利落、收尾绵长，像实体旋钮停稳 */
    val EmphasizedDecel = CubicBezierEasing(0.16f, 1f, 0.30f, 1f)

    /** 标准缓动：用于退场与颜色过渡，避免退场拖泥带水 */
    val Standard = CubicBezierEasing(0.20f, 0f, 0f, 1f)

    const val Fast = 140
    const val Medium = 210
    const val Slow = 260
}

/** 水平面板切换（标签页）：方向 +1 向右进新面板、-1 向左进新面板；淡入为主，位移极轻 */
internal fun horizontalPanelTransform(direction: Int): ContentTransform {
    val enter = fadeIn(
        tween(PocketMotion.Medium, delayMillis = 35, easing = PocketMotion.EmphasizedDecel)
    ) + slideInHorizontally(
        tween(PocketMotion.Slow, easing = PocketMotion.EmphasizedDecel)
    ) { full -> direction * (full * 0.05f).roundToInt() }

    val exit = fadeOut(
        tween(PocketMotion.Fast - 30, easing = PocketMotion.Standard)
    ) + slideOutHorizontally(
        tween(PocketMotion.Medium - 30, easing = PocketMotion.Standard)
    ) { full -> -direction * (full * 0.035f).roundToInt() }

    return ContentTransform(
        enter,
        exit,
        0f,
        SizeTransform(clip = false, sizeAnimationSpec = { _, _ ->
            tween(PocketMotion.Medium, easing = PocketMotion.EmphasizedDecel)
        })
    )
}

/** 纵向面板切换（播客/调频模式、胶囊文字）：方向 +1 自下而上、-1 自上而下 */
internal fun verticalPanelTransform(direction: Int): ContentTransform {
    val enter = fadeIn(
        tween(PocketMotion.Medium + 10, delayMillis = 25, easing = PocketMotion.EmphasizedDecel)
    ) + slideInVertically(
        tween(PocketMotion.Slow, easing = PocketMotion.EmphasizedDecel)
    ) { full -> direction * (full * 0.12f).roundToInt() }

    val exit = fadeOut(
        tween(PocketMotion.Fast - 20, easing = PocketMotion.Standard)
    ) + slideOutVertically(
        tween(PocketMotion.Medium - 30, easing = PocketMotion.Standard)
    ) { full -> -direction * (full * 0.08f).roundToInt() }

    return ContentTransform(
        enter,
        exit,
        0f,
        SizeTransform(clip = false, sizeAnimationSpec = { _, _ ->
            tween(PocketMotion.Medium, easing = PocketMotion.EmphasizedDecel)
        })
    )
}

/** 行内确认态（如退订确认）左右展开：温和滑入 + 宽度顺滑过渡 */
internal fun inlineSwapTransform(direction: Int = 1): ContentTransform {
    val enter = fadeIn(
        tween(PocketMotion.Fast + 10, easing = PocketMotion.Standard)
    ) + slideInHorizontally(
        tween(PocketMotion.Medium, easing = PocketMotion.EmphasizedDecel)
    ) { full -> direction * (full * 0.12f).roundToInt() }

    val exit = fadeOut(
        tween(PocketMotion.Fast - 40, easing = PocketMotion.Standard)
    ) + slideOutHorizontally(
        tween(PocketMotion.Fast, easing = PocketMotion.Standard)
    ) { full -> -direction * (full * 0.08f).roundToInt() }

    return ContentTransform(
        enter,
        exit,
        0f,
        SizeTransform(clip = false, sizeAnimationSpec = { _, _ ->
            tween(PocketMotion.Medium - 20, easing = PocketMotion.EmphasizedDecel)
        })
    )
}
