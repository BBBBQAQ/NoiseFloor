package com.bbbbqaq.noisefloor.ui.screen

// 从 TunerScreen.kt 拆出的独立界面片段：顶栏、频率读数、直播态指示灯条、进度/错误槽、轻提示。
// 只接收显式参数与主题调色板，不持有调频状态机，便于单独阅读与复用。

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.AppMode
import com.bbbbqaq.noisefloor.data.formatChannel
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.ui.components.HeaderIconKey
import com.bbbbqaq.noisefloor.ui.components.ProgressTrack
import com.bbbbqaq.noisefloor.ui.components.TactilePill
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion

/** 顶栏：左「资料库」目录图标、中「底噪FM」标题、右「设置」齿轮，底部双细线压痕分隔 */
@Composable
internal fun TunerHeaderBar(
    headerInk: Color,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalPocketPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Minimal header with subtle letterpress hairline groove beneath
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                HeaderIconKey(
                    size = 44.dp,
                    contentDescription = "打开资料库",
                    onClick = onOpenLibrary,
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    // 资料库/发现：三行「圆点 + 条目」目录图标，不再使用容易被误读为「返回」的箭头
                    Canvas(modifier = Modifier.size(20.dp)) {
                        val w = size.width
                        val rowY = floatArrayOf(0.20f, 0.50f, 0.80f)
                        val rowEnd = floatArrayOf(0.92f, 0.74f, 0.86f)
                        val dotR = 1.68.dp.toPx()
                        val sw = 2.15.dp.toPx()
                        for (i in 0 until 3) {
                            val y = size.height * rowY[i]
                            drawCircle(
                                color = headerInk,
                                radius = dotR,
                                center = Offset(size.width * 0.145f, y)
                            )
                            drawLine(
                                color = headerInk,
                                start = Offset(w * 0.36f, y),
                                end = Offset(w * rowEnd[i], y),
                                strokeWidth = sw,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                Text(
                    text = "底噪FM",
                    color = headerInk,
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.6.sp,
                        shadow = Shadow(
                            color = palette.letterpressShadow,
                            offset = Offset(0f, 1f),
                            blurRadius = 0.5f
                        )
                    ),
                    modifier = Modifier.align(Alignment.Center)
                )

                HeaderIconKey(
                    size = 44.dp,
                    contentDescription = "打开设置",
                    onClick = onOpenSettings,
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    // 设置：齿轮图标，替换容易被读成「更多菜单」的三点
                    Canvas(modifier = Modifier.size(20.dp)) {
                        val c = Offset(size.width * 0.5f, size.height * 0.5f)
                        val ringR = size.width * 0.27f
                        val ringW = 2.9.dp.toPx()
                        val toothInner = size.width * 0.30f
                        val toothOuter = size.width * 0.435f
                        val toothW = 2.9.dp.toPx()
                        val teeth = 8
                        for (i in 0 until teeth) {
                            val a = (i * (360f / teeth) - 90f) * (Math.PI.toFloat() / 180f)
                            val dx = kotlin.math.cos(a)
                            val dy = kotlin.math.sin(a)
                            drawLine(
                                color = headerInk,
                                start = Offset(c.x + dx * toothInner, c.y + dy * toothInner),
                                end = Offset(c.x + dx * toothOuter, c.y + dy * toothOuter),
                                strokeWidth = toothW,
                                cap = StrokeCap.Round
                            )
                        }
                        drawCircle(
                            color = headerInk,
                            radius = ringR,
                            center = c,
                            style = Stroke(width = ringW)
                        )
                    }
                }
            }

            // Ultra-subtle letterpress double-hairline separating header from body
            Canvas(modifier = Modifier.fillMaxWidth().height(1.5.dp)) {
                drawLine(color = palette.divider, start = Offset.Zero, end = Offset(size.width, 0f), strokeWidth = 0.7.dp.toPx())
                drawLine(
                    color = palette.dividerHighlight,
                    start = Offset(0f, 0.7.dp.toPx()),
                    end = Offset(size.width, 0.7.dp.toPx()),
                    strokeWidth = 0.7.dp.toPx()
                )
            }
    }
}

/** 频率读数：播客显示频道号（CH）、调频显示 MHz；右上角珠宝灯珠指示锁频 / 漫游 / 缓冲呼吸 */
@Composable
internal fun TunerFrequencyReadout(
    appMode: AppMode,
    podcastFrequency: Float,
    radioFrequency: Float,
    podcastAlpha: Float,
    radioAlpha: Float,
    isRoaming: Boolean,
    isLocked: Boolean,
    isPlayerBuffering: Boolean,
    isPlaying: Boolean,
    hasActiveShow: Boolean
) {
    val palette = LocalPocketPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = if (appMode == AppMode.RADIO) {
                "调频 ${formatFreq(radioFrequency)} 兆赫"
            } else {
                "频道 ${if (isRoaming) "--.-" else formatChannel(podcastFrequency)}"
            }
        }
    ) {
        // 两个模式的读数始终参与测量：外框取两者较大宽高，切换只做原位淡入淡出，不会横跳或竖跳
        ReadoutLine(
            value = if (isRoaming) "--.-" else formatChannel(podcastFrequency),
            unit = "CH",
            ink = if (isRoaming) palette.inkSecondary else palette.inkPrimary,
            muted = palette.inkMuted,
            shadowColor = palette.letterpressShadow,
            modifier = Modifier.graphicsLayer {
                alpha = podcastAlpha.coerceIn(0f, 1f)
            }
        )
        ReadoutLine(
            value = formatFreq(radioFrequency),
            unit = "MHz",
            ink = palette.inkPrimary,
            muted = palette.inkMuted,
            shadowColor = palette.letterpressShadow,
            modifier = Modifier.graphicsLayer {
                alpha = radioAlpha.coerceIn(0f, 1f)
            }
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-10).dp, y = 10.dp)
        ) {
            // 缓冲中：珠宝红灯以约 1.4s 周期缓慢呼吸，出声即恢复常亮（不弹转圈遮罩）
            val isBreathingLed = isPlayerBuffering && isPlaying && (appMode == AppMode.RADIO || hasActiveShow)
            val activeDotColor = when {
                isBreathingLed -> palette.coral
                isRoaming -> palette.sage
                isLocked -> palette.coral
                else -> palette.inkMuted.copy(alpha = 0.4f)
            }
            JewelLedBead(
                color = activeDotColor,
                isLit = isBreathingLed || isRoaming || isLocked,
                diameterDp = 7.5f,
                isBreathing = isBreathingLed,
                // 出声且已锁频/漫游时，光晕随人声电平呼吸抖动；缓冲呼吸与声音驱动互斥
                voiceReactive = isPlaying && !isBreathingLed && (isLocked || isRoaming)
            )
        }
    }
}

@Composable
private fun ReadoutLine(
    value: String,
    unit: String,
    ink: Color,
    muted: Color,
    shadowColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = value,
            color = ink,
            style = TextStyle(
                fontSize = 53.sp,
                fontWeight = FontWeight.Normal,
                fontFeatureSettings = "tnum",
                letterSpacing = (-1.4).sp,
                shadow = Shadow(
                    color = shadowColor,
                    offset = Offset(0f, 1.4f),
                    blurRadius = 0.8f
                )
            )
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = unit,
            color = muted,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(bottom = 10.dp)
        )
    }
}

/** 调频直播态指示灯条：未锁频 / 连接中 / 直播中 / 已暂停 */
@Composable
internal fun TunerLiveStatusRow(
    isLive: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean
) {
    val palette = LocalPocketPalette.current
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .padding(horizontal = 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    JewelLedBead(
                        color = when {
                            !isLive -> palette.inkMuted.copy(alpha = 0.5f)
                            isPlaying -> palette.coral
                            else -> palette.inkMuted
                        },
                        isLit = isLive && isPlaying,
                        diameterDp = 6.5f,
                        isBreathing = isLive && isPlaying
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            !isLive -> "未锁频"
                            isBuffering && isPlaying -> "连接中"
                            isPlaying -> "直播中"
                            else -> "已暂停"
                        },
                        color = palette.inkMuted,
                        style = TextStyle(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.6.sp
                        )
                    )
                }
}

/** 进度槽：正常态显示进度条 + 书签标记；出错时同高淡入内联错误条（原因 + 重试 / 下一集） */
@Composable
internal fun TunerProgressSlot(
    progressError: String?,
    progressRatio: Float,
    bookmarkRatios: List<Float>,
    hasNextEpisode: Boolean,
    onSeekRatio: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onRetry: () -> Unit,
    onNextEpisode: () -> Unit
) {
    val palette = LocalPocketPalette.current
                    Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .padding(horizontal = 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = progressError == null,
                        enter = fadeIn(tween(PocketMotion.Fast, easing = PocketMotion.Standard)),
                        exit = fadeOut(tween(90, easing = PocketMotion.Standard))
                    ) {
                        ProgressTrack(
                            progress = progressRatio,
                            bookmarkPositions = bookmarkRatios,
                            onSeek = onSeekRatio,
                            onSeekFinished = onSeekFinished,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = progressError != null,
                        enter = fadeIn(tween(160, easing = PocketMotion.Standard)) +
                            slideInVertically(tween(210, easing = PocketMotion.EmphasizedDecel)) { it / 3 },
                        exit = fadeOut(tween(110, easing = PocketMotion.Standard)) +
                            slideOutVertically(tween(160, easing = PocketMotion.Standard)) { -it / 4 }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = progressError.orEmpty(),
                                color = palette.coral,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TactilePill(
                                label = "重试：重新加载这一集",
                                onClick = onRetry
                            ) {
                                Text(
                                    text = "重试",
                                    color = palette.coral,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (hasNextEpisode) {
                                Spacer(modifier = Modifier.width(6.dp))
                                TactilePill(
                                    label = "下一集：切换到下一集播放",
                                    onClick = onNextEpisode
                                ) {
                                    Text(
                                        text = "下一集",
                                        color = palette.capsuleText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
}

/** 顶层轻提示胶囊：全屏菜单打开时也浮在最上层 */
@Composable
internal fun TunerToast(text: String?, modifier: Modifier = Modifier) {
    val palette = LocalPocketPalette.current
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(tween(160, easing = PocketMotion.Standard)) +
            slideInVertically(tween(210, easing = PocketMotion.EmphasizedDecel)) { it / 4 },
        exit = fadeOut(tween(110, easing = PocketMotion.Standard)) +
            slideOutVertically(tween(160, easing = PocketMotion.Standard)) { -it / 5 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(palette.inkPrimary.copy(alpha = 0.88f))
                .padding(horizontal = 15.dp, vertical = 6.dp)
        ) {
            Text(text = text.orEmpty(), color = palette.surfaceElev, fontSize = 12.sp)
        }
    }
}
