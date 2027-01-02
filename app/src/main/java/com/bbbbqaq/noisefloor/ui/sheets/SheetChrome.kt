package com.bbbbqaq.noisefloor.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.PocketPalette
import kotlinx.coroutines.launch

/**
 * Shared chrome for every bottom sheet, so settings / library / show notes read as one
 * system: quiet grabber, centered title with a single "done" action, letterpress double
 * hairline, flat segments and plain colour fills. No gradients, no elevation.
 */

/** Quiet grab handle; same hairline tone as the recessed grooves of the shell. */
@Composable
internal fun SheetGrabber(palette: PocketPalette) {
    Box(
        modifier = Modifier
            .padding(top = 10.dp, bottom = 4.dp)
            .size(width = 36.dp, height = 3.5.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.45f else 0.32f))
    )
}

@Composable
internal fun SheetHeader(title: String, onDismiss: () -> Unit) {
    val palette = LocalPocketPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Centered title mirrors the tuner header's centered wordmark.
            Text(
                text = title,
                color = palette.inkPrimary,
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.1.sp,
                    shadow = Shadow(
                        color = palette.letterpressShadow,
                        offset = Offset(0f, 1f),
                        blurRadius = 0.5f
                    )
                ),
                modifier = Modifier.align(Alignment.Center)
            )
            Text(
                text = "完成",
                color = palette.accentInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        // Letterpress double hairline lifted from the main header — one visual voice.
        Canvas(modifier = Modifier.fillMaxWidth().height(1.4.dp)) {
            drawLine(
                color = palette.divider,
                start = Offset.Zero,
                end = Offset(size.width, 0f),
                strokeWidth = 0.65.dp.toPx()
            )
            drawLine(
                color = palette.dividerHighlight,
                start = Offset(0f, 0.65.dp.toPx()),
                end = Offset(size.width, 0.65.dp.toPx()),
                strokeWidth = 0.65.dp.toPx()
            )
        }
    }
}

@Composable
internal fun HairlineDivider() {
    val palette = LocalPocketPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.65.dp)
            .background(palette.divider)
    )
}

@Composable
internal fun SectionLabel(text: String) {
    val palette = LocalPocketPalette.current
    Text(
        text = text,
        color = palette.inkSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/**
 * A shallow inset track with flat segments; the active one is a plain fill of accent
 * or ink. No gradients, no elevation — colour and typography carry the hierarchy.
 *
 * 切换时选中底块像一枚薄片在轨道里平移（长尾减速、约 210ms），文字颜色同步淡变；
 * 不做回弹与高光，维持克制的手感。
 */
@Composable
internal fun <T> SegmentedChoices(
    options: List<T>,
    selected: T,
    selectedBg: Color,
    selectedText: Color,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    val palette = LocalPocketPalette.current
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val thumbColor by animateColorAsState(
        targetValue = selectedBg,
        animationSpec = tween(PocketMotion.Medium, easing = PocketMotion.Standard),
        label = "segThumbColor"
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(palette.trackBg)
            .padding(3.dp)
    ) {
        val count = options.size
        val gap = 3.dp
        val segWidth = if (count > 0) (maxWidth - gap * (count - 1)) / count else 0.dp
        val thumbOffset by animateDpAsState(
            targetValue = (segWidth + gap) * selectedIndex,
            animationSpec = tween(PocketMotion.Medium, easing = PocketMotion.EmphasizedDecel),
            label = "segThumbX"
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segWidth)
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(thumbColor)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) selectedText else palette.inkSecondary,
                    animationSpec = tween(PocketMotion.Fast + 20, easing = PocketMotion.Standard),
                    label = "segTextColor"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = remember(option) { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(option) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label(option),
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * 统一弹窗容器：内容轻微上浮放大 + 淡入（约 200ms，长尾减速）；
 * 关闭时先柔和淡出再通知宿主移除，避免系统 Dialog 直接消失的生硬感。
 * 宿主通过 [onDismissRequest] 真正销毁弹窗；内容拿到 [animateClose] 处理按钮关闭，
 * 传入的 after 回调会在退场动画结束后、销毁前执行。
 */
@Composable
internal fun PocketDialog(
    onDismissRequest: () -> Unit,
    dismissEnabled: Boolean = true,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable (animateClose: (after: () -> Unit) -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.955f) }
    var closing by remember { mutableStateOf(false) }
    val enabledState = rememberUpdatedState(dismissEnabled)
    val dismissState = rememberUpdatedState(onDismissRequest)

    LaunchedEffect(Unit) {
        launch {
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(PocketMotion.Medium - 20, easing = PocketMotion.EmphasizedDecel)
            )
        }
        scale.animateTo(
            targetValue = 1f,
            animationSpec = tween(PocketMotion.Medium + 10, easing = PocketMotion.EmphasizedDecel)
        )
    }

    val animateClose: (() -> Unit) -> Unit = { after ->
        if (!closing) {
            closing = true
            scope.launch {
                launch {
                    alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(PocketMotion.Fast - 10, easing = PocketMotion.Standard)
                    )
                }
                scale.animateTo(
                    targetValue = 0.975f,
                    animationSpec = tween(PocketMotion.Fast, easing = PocketMotion.Standard)
                )
                after()
                dismissState.value()
            }
        }
    }

    Dialog(
        // 点遮罩/返回键仅在允许关闭时退场；程序化的成功自动关闭不受此限制
        onDismissRequest = { if (enabledState.value) animateClose {} },
        properties = properties
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale.value
                scaleY = scale.value
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
        ) {
            content(animateClose)
        }
    }
}

/** 全屏侧滑菜单的滑入边：Start = 从左向右推出，End = 从右向左推出 */
enum class SidePanelEdge { Start, End }

/**
 * 全屏侧滑菜单容器：整屏宽度的面板从屏幕边缘推入（长尾减速 300ms），退场沿同侧收回（240ms），
 * 背景同步淡入一层轻遮罩把主界面压暗；返回键由 [BackHandler] 接管，与面板可见性同步。
 * 面板内容自行绘制底色与安全区（通常为 MatteGrainSurface），容器只负责位移与遮罩。
 * 容器在遮罩与内容层各注册了一处消费触摸的 pointerInput：面板可见时是真正的模态层，
 * 空白处的点按 / 滑动不会穿透到底下的主界面（历史上会误触模式拨钮，把播客库点成电台库）。
 */
@Composable
internal fun FullScreenSidePanel(
    visible: Boolean,
    edge: SidePanelEdge,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalPocketPalette.current
    BackHandler(enabled = visible) { onDismissRequest() }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(PocketMotion.Medium + 30, easing = PocketMotion.Standard)),
        exit = fadeOut(tween(PocketMotion.Medium - 30, easing = PocketMotion.Standard)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.30f))
                // 遮罩与内容层都必须吃掉触摸：没有 pointer input 的覆盖层不参与命中测试，
                // 点按会穿透到底下的主界面（如模式拨钮），面板空白处的轻触会误触发主屏控件
                .pointerInput(Unit) { detectTapGestures { } }
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            animationSpec = tween(PocketMotion.Slow + 40, easing = PocketMotion.EmphasizedDecel),
            initialOffsetX = { full -> if (edge == SidePanelEdge.Start) -full else full }
        ),
        exit = slideOutHorizontally(
            animationSpec = tween(PocketMotion.Medium + 30, easing = PocketMotion.Standard),
            targetOffsetX = { full -> if (edge == SidePanelEdge.Start) -full else full }
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            content()
        }
    }
}
