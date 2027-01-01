package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import kotlinx.coroutines.launch

/** 长按条目弹出的上下文菜单项；[danger] 用珊瑚色强调破坏性操作（如「移除列表」） */
internal data class PocketActionItem(
    val label: String,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

/**
 * 锚定在条目下方左侧的弹出定位：优先向下展开（与条目左沿对齐并随屏幕边缘收边），
 * 下方放不下时翻到条目上方，两侧都放不下则贴着屏幕可用区内收边。
 */
private class AnchoredMenuPositionProvider(
    private val gapPx: Int,
    private val edgePx: Int
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - edgePx).coerceAtLeast(edgePx)
        val x = (anchorBounds.left + edgePx).coerceIn(edgePx, maxX)
        val below = anchorBounds.bottom + gapPx
        val above = anchorBounds.top - popupContentSize.height - gapPx
        val maxY = (windowSize.height - popupContentSize.height - edgePx).coerceAtLeast(edgePx)
        val y = when {
            below <= maxY -> below
            above >= edgePx -> above
            else -> below.coerceIn(edgePx, maxY)
        }
        return IntOffset(x, y)
    }
}

/**
 * 长按上下文菜单：锚定在被长按的条目下方，磨砂底 + 细描边与全站弹窗同一套语气；
 * 入场上浮淡入（左上角为缩放原点、约 180ms 长尾减速），每项最小 44dp 高，
 * 项间用极细分割线隔开，点任意项先收起菜单再执行。
 */
@Composable
internal fun PocketActionMenu(
    expanded: Boolean,
    items: List<PocketActionItem>,
    onDismissRequest: () -> Unit
) {
    if (!expanded) return
    val palette = LocalPocketPalette.current
    val density = LocalDensity.current
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.96f) }
    LaunchedEffect(Unit) {
        launch {
            alpha.animateTo(1f, tween(PocketMotion.Fast + 20, easing = PocketMotion.EmphasizedDecel))
        }
        scale.animateTo(1f, tween(PocketMotion.Fast + 40, easing = PocketMotion.EmphasizedDecel))
    }
    val provider = remember(density) {
        AnchoredMenuPositionProvider(
            gapPx = with(density) { 4.dp.roundToPx() },
            edgePx = with(density) { 14.dp.roundToPx() }
        )
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true)
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = scale.value
                    scaleY = scale.value
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .width(190.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.sheetBg)
                .border(
                    0.65.dp,
                    palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.32f else 0.22f),
                    RoundedCornerShape(14.dp)
                )
                .padding(vertical = 4.dp)
        ) {
            items.forEachIndexed { index, item ->
                if (index > 0) HairlineDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .softClick(cornerRadius = 10.dp) {
                            onDismissRequest()
                            item.onClick()
                        }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = item.label,
                        color = if (item.danger) palette.coral else palette.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
