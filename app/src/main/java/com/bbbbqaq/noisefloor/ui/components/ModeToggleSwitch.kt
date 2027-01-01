package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.screen.smoothStep01
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlin.math.abs

/**
 * 主界面顶部「播客 / 调频」模式拨钮：仿实体滑动开关，本体 84×30dp（占位 84×36dp，纵向版式不变）。
 *  - 凹口：嵌进机身的圆角凹槽，外沿环境闭塞上深下浅；槽壁反向渐变（上壁背光收暗、下壁受光提亮），
 *    上壁内投影、下壁回光与上暗下亮的沿口描边，读作凹进去的槽。
 *  - 滑槽：整条保持彩色——圆钮左侧为调频的鼠尾草绿、右侧为播客的珊瑚，两色分界就压在圆钮下面，
 *    随圆钮一起推进：钮滑到哪，颜色边界跟到哪，滑过之处才换色（不是整条槽原地交叉淡入）。
 *    槽面保留竖向明暗、穹顶柔光、随钮移动的釉面柔光带、顶缘内阴影、底缘回光与左右内壁收暗。
 *  - 圆钮：27dp 扁平盘面（浅色白瓷 / 深色石墨）。平直斜向渐变 + 左上偏置的宽柔光 + 下缘槽色映染，
 *    边缘一道细倒角亮暗弧（左上受光、右下背光、底缘槽色回光），只留盘面厚度不做球面鼓包；
 *    双层投影随速度拖尾、变软、抬升，按下收紧。
 *  - 丝印标签：印在彩色滑条上，与滑条一起随圆钮平移——左「调频」、右「播客」，始终待在各自颜色一侧，
 *    进出时被槽口圆角裁切，而不是原地淡入淡出。
 *  - 浅色档在整颗拨钮上叠机身同款陶瓷微颗粒（ceramicGrainTile），与象牙机身同一材质语言。
 */
@Composable
internal fun ModeToggleSwitch(
    modeProgress: Float,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val dark = palette.isDark
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "modeToggleScale"
    )
    val pressSink by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "modeToggleSink"
    )

    // 机身同款陶瓷微颗粒（浅色档用；深色档机身是干净阳极氧化面，不叠颗粒）
    val grainBrush = remember(materials.ceramicGrainTile) {
        ShaderBrush(ImageShader(materials.ceramicGrainTile, TileMode.Repeated, TileMode.Repeated))
    }
    val motion = remember { MotionState() }

    // —— 配色：浅色档明快、深色档沉郁但保留色相 ——
    val podMid = palette.coral
    val radMid = palette.sage
    val podInk = if (dark) lerp(palette.coral, Color.White, 0.76f) else lerp(palette.coralDeep, Color.Black, 0.34f)
    val radInk = if (dark) lerp(palette.sage, Color.White, 0.74f) else lerp(palette.sage, Color.Black, 0.44f)
    // 圆钮下缘反光在两色之间经暖灰过渡，避免珊瑚直混绿发土
    val neutralMid = if (dark) Color(0xFF3D4147) else Color(0xFFCEC9C0)

    // 凹槽：上壁背光收暗、下壁受光提亮（与凸起件相反）；浅色档取象牙机身阴影里的暖灰，不发冷发脏
    val socketTop = if (dark) Color(0xFF0F1115) else Color(0xFFD2CCC1)
    val socketMid = if (dark) Color(0xFF1C1F24) else Color(0xFFE0DBD2)
    val socketBottom = if (dark) Color(0xFF31353C) else Color(0xFFF4F1EB)
    // 圆钮盘面：浅色档为白瓷（左上受光 → 右下收暗的平直渐变），深色档为深石墨；盘面扁平，不做球面鼓包
    val knobA = if (dark) Color(0xFF55585F) else Color(0xFFF8F6F2)
    val knobB = if (dark) Color(0xFF4A4D54) else Color(0xFFF2EFE9)
    val knobD = if (dark) Color(0xFF33363C) else Color(0xFFE4DFD8)
    val knobE = if (dark) Color(0xFF222429) else Color(0xFFD8D2CA)
    val castInk = if (dark) Color.Black else Color(0xFF2A2118)

    // 丝印标签（印在槽底，被滑钮遮住 / 露出）
    val textMeasurer = rememberTextMeasurer()
    val radioStyle = TextStyle(
        color = radInk,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp
    )
    val podcastStyle = TextStyle(
        color = podInk,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp
    )
    val radioLayout = remember(textMeasurer, radioStyle) { textMeasurer.measure("调频", radioStyle) }
    val podcastLayout = remember(textMeasurer, podcastStyle) { textMeasurer.measure("播客", podcastStyle) }

    // 与界面模式切换同频：同一 560ms 主进度，用三次 S 曲线铺满全程（峰速比五次曲线低 20%），
    // 起止与内容淡出 / 落定同步，不再中段突然加速冲过去
    val eased = smoothStep01(modeProgress)

    Box(
        modifier = modifier
            .size(width = 84.dp, height = 36.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .drawBehind {
                val w = size.width
                val h = 30.dp.toPx()
                val r = h * 0.5f
                val top = (size.height - h) * 0.5f
                val t = eased
                val inset = 2.5.dp.toPx()
                val trackH = h - inset * 2f
                val trackR = trackH * 0.5f
                val span = w - inset * 2f
                val knobR = h * 0.45f
                val knobCy = h * 0.5f
                val leftCx = inset + knobR
                val rightCx = w - inset - knobR
                val knobCx = leftCx + (rightCx - leftCx) * t
                // 圆钮下缘反光取当前槽色（停靠时即所在侧颜色，途中经暖灰）
                val spillColor = blendThroughNeutral(podMid, neutralMid, radMid, t)

                // —— 运动状态：由进度变化率估算圆钮速度（约 -3.4..3.4 单位/秒），驱动投影拖尾与高光惯性 ——
                val nowNs = System.nanoTime()
                if (motion.lastProgress.isNaN()) {
                    motion.lastProgress = modeProgress
                    motion.lastTimeNs = nowNs
                }
                val dt = ((nowNs - motion.lastTimeNs) / 1e9f).coerceIn(0.004f, 0.05f)
                val rawVel = (modeProgress - motion.lastProgress) / dt
                motion.velocity = motion.velocity * 0.55f + rawVel * 0.45f
                motion.lastProgress = modeProgress
                motion.lastTimeNs = nowNs
                val vel = motion.velocity.coerceIn(-4.5f, 4.5f)
                val velSign = if (vel > 0.04f) 1f else if (vel < -0.04f) -1f else 0f
                val motion01 = (abs(vel) / 3.2f).coerceIn(0f, 1f)
                val lagX = -velSign * motion01 * 1.1.dp.toPx()          // 投影拖尾（与运动方向相反）
                val specLagX = -vel * 0.16.dp.toPx()                    // 高光惯性滞后
                val sink = pressSink.coerceIn(0f, 1f)

                translate(top = top) {
                    val pillPath = Path().apply {
                        addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(r, r)))
                    }

                    // 0) 凹口外沿的环境闭塞：上缘与两侧略深、下缘最浅（光从左上来）；八层细步进，晕开更匀
                    val haloN = 8
                    val haloA = if (dark) 0.055f else 0.020f
                    val haloStep = 0.3.dp.toPx()
                    val haloBrush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = haloA),
                            0.55f to Color.Black.copy(alpha = haloA * 0.82f),
                            1f to Color.Black.copy(alpha = haloA * 0.18f)
                        ),
                        startY = -haloN * haloStep,
                        endY = h + haloN * haloStep
                    )
                    for (i in haloN downTo 1) {
                        val grow = i * haloStep
                        drawRoundRect(
                            brush = haloBrush,
                            topLeft = Offset(-grow, -grow),
                            size = Size(w + grow * 2f, h + grow * 2f),
                            cornerRadius = CornerRadius(r + grow, r + grow)
                        )
                    }

                    // 1) 凹槽壁：反向竖向渐变（上暗下亮）
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(0f to socketTop, 0.46f to socketMid, 1f to socketBottom),
                            startY = 0f,
                            endY = h
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(r, r)
                    )
                    clipPath(pillPath) {
                        // 上壁内投影（机身沿口压在槽壁上，越往下越淡）
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = if (dark) 0.55f else 0.10f),
                                    Color.Black.copy(alpha = if (dark) 0.16f else 0.03f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = h * 0.52f
                            ),
                            topLeft = Offset.Zero,
                            size = Size(w, h)
                        )
                        // 左上主光带来的横向衰减：槽壁左侧略深
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = if (dark) 0.10f else 0.055f), Color.Transparent),
                                startX = 0f,
                                endX = w * 0.46f
                            ),
                            topLeft = Offset.Zero,
                            size = Size(w, h)
                        )
                        // 下壁受光（光从上方落进凹口，照亮朝上的下沿）
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = if (dark) 0.09f else 0.34f)),
                                startY = h * 0.60f,
                                endY = h
                            ),
                            topLeft = Offset.Zero,
                            size = Size(w, h)
                        )
                    }
                    // 沿口描边：上缘暗线（外沿背光）、下缘亮唇（机身沿口受光）
                    val edgeW = 0.65.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = if (dark) 0.66f else 0.12f),
                                0.40f to Color.Black.copy(alpha = if (dark) 0.18f else 0.03f),
                                0.60f to Color.Transparent,
                                1f to Color.White.copy(alpha = if (dark) 0.09f else 0.58f)
                            ),
                            startY = 0f,
                            endY = h
                        ),
                        topLeft = Offset(edgeW * 0.5f, edgeW * 0.5f),
                        size = Size(w - edgeW, h - edgeW),
                        cornerRadius = CornerRadius(r - edgeW * 0.5f, r - edgeW * 0.5f),
                        style = Stroke(width = edgeW)
                    )
                    // 沿口内侧一线细倒角（下缘受光）：比外唇更细更淡，给凹口边缘一点机加工的精致感
                    val bevelW = 0.5.dp.toPx()
                    val bevelInset = 1.05.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.52f to Color.Transparent,
                                0.84f to Color.White.copy(alpha = if (dark) 0.05f else 0.26f),
                                1f to Color.White.copy(alpha = if (dark) 0.09f else 0.40f)
                            ),
                            startY = 0f,
                            endY = h
                        ),
                        topLeft = Offset(bevelInset, bevelInset),
                        size = Size(w - bevelInset * 2f, h - bevelInset * 2f),
                        cornerRadius = CornerRadius(r - bevelInset, r - bevelInset),
                        style = Stroke(width = bevelW)
                    )

                    // 2) 内凹滑槽：整条保持彩色，左（调频绿）/ 右（播客珊瑚）的分界压在圆钮下、随钮推进
                    val trackPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                Rect(inset, inset, w - inset, h - inset),
                                CornerRadius(trackR, trackR)
                            )
                        )
                    }
                    val bx = ((knobCx - inset) / span).coerceIn(0f, 1f)
                    val fw = (knobR * 0.86f / span).coerceIn(0.02f, 0.48f)
                    val ga = (bx - fw).coerceIn(0f, 1f)
                    val gb = (bx + fw).coerceIn(0f, 1f)
                    drawPath(
                        path = trackPath,
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to radMid,
                                ga to radMid,
                                gb to podMid,
                                1f to podMid
                            ),
                            startX = inset,
                            endX = w - inset
                        )
                    )
                    clipPath(trackPath) {
                        // 竖向明暗：上浅下深，给彩色塑面一点厚度
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (dark) 0.06f else 0.16f),
                                    Color.Transparent
                                ),
                                startY = inset,
                                endY = inset + trackH * 0.46f
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(span, trackH)
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = if (dark) 0.22f else 0.10f)
                                ),
                                startY = inset + trackH * 0.54f,
                                endY = h - inset
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(span, trackH)
                        )
                        // 上表面柔和穹顶高光：塑面中上部微微鼓起受光（随主光略偏左）
                        val domeX = w * 0.44f
                        val domeY = inset + trackH * 0.32f
                        scale(scaleX = 1f, scaleY = 0.62f, pivot = Offset(domeX, domeY)) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = if (dark) 0.10f else 0.22f),
                                        Color.Transparent
                                    ),
                                    center = Offset(domeX, domeY),
                                    radius = w * 0.44f
                                ),
                                topLeft = Offset(inset, inset),
                                size = Size(span, trackH)
                            )
                        }
                        // 随圆钮滑动的塑面柔光：圆钮右后侧露出的槽面被照亮，像釉面上滑过的一条竖向柔光带
                        val glintX = knobCx + knobR * 0.92f
                        val glintW = knobR * 1.25f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.30f to Color.White.copy(alpha = if (dark) 0.11f else 0.15f),
                                    0.60f to Color.White.copy(alpha = if (dark) 0.07f else 0.10f),
                                    1.00f to Color.Transparent
                                ),
                                startX = glintX,
                                endX = glintX + glintW
                            ),
                            topLeft = Offset(glintX, inset),
                            size = Size(glintW, trackH)
                        )
                        // 顶缘内阴影：凹口上沿压在滑槽上的一圈暗边
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = if (dark) 0.50f else 0.24f),
                                    Color.Black.copy(alpha = if (dark) 0.15f else 0.06f),
                                    Color.Transparent
                                ),
                                startY = inset,
                                endY = inset + trackH * 0.48f
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(span, trackH)
                        )
                        // 底缘反光：滑槽底壁接到凹口下沿的回光
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = if (dark) 0.07f else 0.11f)),
                                startY = h - inset - trackH * 0.50f,
                                endY = h - inset
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(span, trackH)
                        )
                        // 左右内壁收暗
                        val wallW = trackH * 0.34f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Black.copy(alpha = if (dark) 0.32f else 0.16f), Color.Transparent),
                                startX = inset,
                                endX = inset + wallW
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(wallW, trackH)
                        )
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.32f else 0.16f)),
                                startX = w - inset - wallW,
                                endX = w - inset
                            ),
                            topLeft = Offset(w - inset - wallW, inset),
                            size = Size(wallW, trackH)
                        )
                        // 上表面薄薄一层抛光柔光
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (dark) 0.05f else 0.10f),
                                    Color.White.copy(alpha = 0f)
                                ),
                                startY = inset + trackH * 0.08f,
                                endY = inset + trackH * 0.64f
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(span, trackH)
                        )
                    }

                    // 3) 浅色档陶瓷微颗粒：只叠在凹槽壁与滑槽上（圆钮保持瓷面光洁、丝印保持锐利）
                    if (!dark) {
                        clipPath(pillPath) {
                            drawRect(
                                brush = grainBrush,
                                topLeft = Offset.Zero,
                                size = Size(w, h),
                                alpha = 0.42f
                            )
                        }
                    }

                    // 3.5) 丝印标签：印在滑条上，与滑条一起随圆钮平移（左「调频」在绿侧、右「播客」在珊瑚侧）
                    //      位置固定在圆钮坐标系的 s = ±stripOuter 处，进出槽口时被圆角槽裁切；带一层极淡的下沉印影
                    clipPath(trackPath) {
                        val labelInset = 17.dp.toPx()
                        val stripOuter = (w - labelInset) - leftCx
                        val radioX = knobCx + (labelInset - rightCx)
                        val podcastX = knobCx + stripOuter - podcastLayout.size.width
                        val labelY = (h - radioLayout.size.height) * 0.5f
                        val textShadow = if (dark) Color.Black else Color(0xFF3A2418)
                        val shadowAlpha = if (dark) 0.45f else 0.20f
                        val shadowDy = 0.45.dp.toPx()
                        if (radioX + radioLayout.size.width > inset && radioX < w - inset) {
                            drawText(
                                textLayoutResult = radioLayout,
                                color = textShadow,
                                topLeft = Offset(radioX, labelY + shadowDy),
                                alpha = shadowAlpha
                            )
                            drawText(radioLayout, topLeft = Offset(radioX, labelY))
                        }
                        if (podcastX + podcastLayout.size.width > inset && podcastX < w - inset) {
                            drawText(
                                textLayoutResult = podcastLayout,
                                color = textShadow,
                                topLeft = Offset(podcastX, labelY + shadowDy),
                                alpha = shadowAlpha
                            )
                            drawText(podcastLayout, topLeft = Offset(podcastX, labelY))
                        }
                    }

                    // 4) 圆钮投影：环境柔影 + 贴地接触影（落在滑槽与槽壁上，不溢出凹口轮廓）
                    //    滑行时投影向运动反方向拖尾并略微放大变淡（抬升感），按下时收紧压暗
                    clipPath(pillPath) {
                        val ambA = ((if (dark) 0.58f else 0.30f) * (1f - 0.12f * motion01) + 0.06f * sink)
                            .coerceIn(0f, 0.9f)
                        val ambC = Offset(
                            knobCx + 0.6.dp.toPx() + lagX * 0.8f,
                            knobCy + 1.7.dp.toPx() - 0.45.dp.toPx() * sink
                        )
                        val ambR = knobR * (1.55f + 0.10f * motion01)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to castInk.copy(alpha = ambA),
                                    0.55f to castInk.copy(alpha = ambA * 0.80f),
                                    0.72f to castInk.copy(alpha = ambA * 0.42f),
                                    0.88f to castInk.copy(alpha = ambA * 0.12f),
                                    1.00f to Color.Transparent
                                ),
                                center = ambC,
                                radius = ambR
                            ),
                            radius = ambR,
                            center = ambC
                        )
                        val conA = ((if (dark) 0.55f else 0.36f) * (1f - 0.08f * motion01) + 0.08f * sink)
                            .coerceIn(0f, 0.9f)
                        val conC = Offset(
                            knobCx + 0.3.dp.toPx() + lagX * 0.5f,
                            knobCy + 0.95.dp.toPx() - 0.30.dp.toPx() * sink
                        )
                        val conR = knobR * (1.15f + 0.06f * motion01)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to castInk.copy(alpha = conA),
                                    0.74f to castInk.copy(alpha = conA * 0.72f),
                                    0.88f to castInk.copy(alpha = conA * 0.26f),
                                    1.00f to Color.Transparent
                                ),
                                center = conC,
                                radius = conR
                            ),
                            radius = conR,
                            center = conC
                        )
                    }

                    // 5) 圆钮：扁平盘面（缎面陶瓷 / 石墨），不做球面鼓包
                    val knobCenter = Offset(knobCx, knobCy)
                    val knobPath = Path().apply {
                        addOval(Rect(knobCx - knobR, knobCy - knobR, knobCx + knobR, knobCy + knobR))
                    }
                    // 5.1 盘面底色：左上受光、右下收暗的平直渐变（只给薄薄一层明暗，不造球面热点）
                    drawCircle(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.00f to knobA,
                                0.30f to knobB,
                                0.75f to knobD,
                                1.00f to knobE
                            ),
                            start = Offset(knobCx - knobR * 0.62f, knobCy - knobR * 0.72f),
                            end = Offset(knobCx + knobR * 0.68f, knobCy + knobR * 0.78f)
                        ),
                        radius = knobR,
                        center = knobCenter
                    )
                    clipPath(knobPath) {
                        // 5.2 下缘槽色映染：槽面彩色反光只贴底边薄薄染一弯，随钮所在槽色变化
                        val spillTint = lerp(spillColor, Color.White, 0.30f)
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    spillTint.copy(alpha = if (dark) 0.18f else 0.14f)
                                ),
                                startY = knobCy + knobR * 0.30f,
                                endY = knobCy + knobR
                            ),
                            topLeft = Offset(knobCx - knobR, knobCy - knobR),
                            size = Size(knobR * 2f, knobR * 2f)
                        )
                        // 5.3 盘面缎面柔光：左上偏置一片很宽的柔光，边界散开，不聚点、不发油
                        val sheenC = Offset(
                            knobCx - knobR * 0.26f + specLagX * 0.5f,
                            knobCy - knobR * 0.30f
                        )
                        scale(scaleX = 1.20f, scaleY = 0.92f, pivot = sheenC) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.White.copy(alpha = (if (dark) 0.13f else 0.20f) * (1f - 0.25f * sink)),
                                        0.45f to Color.White.copy(alpha = if (dark) 0.07f else 0.10f),
                                        1.00f to Color.White.copy(alpha = 0f)
                                    ),
                                    center = sheenC,
                                    radius = knobR * 0.78f
                                ),
                                radius = knobR * 0.78f,
                                center = sheenC
                            )
                        }
                        // 5.4 盘面下沿内收暗：贴着下边缘一线柔暗，收住盘面厚度
                        drawCircle(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.55f to Color.Transparent,
                                    1.00f to castInk.copy(alpha = if (dark) 0.22f else 0.07f)
                                ),
                                start = Offset(knobCx - knobR * 0.5f, knobCy - knobR * 0.6f),
                                end = Offset(knobCx + knobR * 0.62f, knobCy + knobR * 0.78f)
                            ),
                            radius = knobR,
                            center = knobCenter
                        )
                    }
                    // 5.5 圆钮边缘：细倒角亮暗弧（左上受光、右下背光、底缘槽色回光），薄而利落
                    val rimW = 0.9.dp.toPx()
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.03f to Color.Transparent,
                                0.075f to castInk.copy(alpha = if (dark) 0.42f else 0.18f),
                                0.125f to castInk.copy(alpha = if (dark) 0.50f else 0.22f),
                                0.18f to castInk.copy(alpha = if (dark) 0.16f else 0.12f),
                                0.24f to Color.Transparent,
                                0.42f to Color.Transparent,
                                0.50f to Color.White.copy(alpha = if (dark) 0.10f else 0.14f),
                                0.58f to Color.White.copy(alpha = if (dark) 0.30f else 0.44f),
                                0.625f to Color.White.copy(alpha = if (dark) 0.34f else 0.48f),
                                0.67f to Color.White.copy(alpha = if (dark) 0.18f else 0.26f),
                                0.74f to Color.Transparent,
                                1.00f to Color.Transparent
                            ),
                            center = knobCenter
                        ),
                        radius = knobR - rimW * 0.5f,
                        center = knobCenter,
                        style = Stroke(width = rimW)
                    )
                    val bounceW = 0.85.dp.toPx()
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colorStops = arrayOf(
                                0.15f to Color.Transparent,
                                0.20f to spillColor.copy(alpha = if (dark) 0.14f else 0.10f),
                                0.25f to spillColor.copy(alpha = if (dark) 0.20f else 0.14f),
                                0.30f to spillColor.copy(alpha = if (dark) 0.10f else 0.07f),
                                0.35f to Color.Transparent,
                                1.00f to Color.Transparent
                            ),
                            center = knobCenter
                        ),
                        radius = knobR - 0.4.dp.toPx() - bounceW * 0.5f,
                        center = knobCenter,
                        style = Stroke(width = bounceW)
                    )

                    // 6) 按压时的轻微压暗
                    if (pressSink > 0.01f) {
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.055f * pressSink),
                            topLeft = Offset.Zero,
                            size = Size(w, h),
                            cornerRadius = CornerRadius(r, r)
                        )
                    }
                }
            }
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Switch
                onClick(label = label) {
                    onClick()
                    true
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    )
}

/** 记录上一帧的进度与时刻，用于估算圆钮速度（仅绘制线程读写，不参与重组） */
private class MotionState {
    var lastProgress = Float.NaN
    var lastTimeNs = 0L
    var velocity = 0f
}

/**
 * 两色之间经过中性灰过渡：0–0.5 从 a 褪到 neutral，0.5–1 从 neutral 点染到 b
 */
private fun blendThroughNeutral(a: Color, neutral: Color, b: Color, t: Float): Color {
    val tt = t.coerceIn(0f, 1f)
    return if (tt < 0.5f) lerp(a, neutral, tt * 2f) else lerp(neutral, b, (tt - 0.5f) * 2f)
}
