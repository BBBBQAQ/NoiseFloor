package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.DialSlot
import com.bbbbqaq.noisefloor.data.PresetCatalog
import com.bbbbqaq.noisefloor.data.TunerBand
import com.bbbbqaq.noisefloor.data.formatChannel
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.playback.PlaybackLevelMeter
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.screen.smootherStep01
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.PocketPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Photorealistic recessed optical glass FM dial window:
 * - Pre-baked SDF rounded-rect outer cast shadow + curved inner cavity AO sprite
 * - Stepped CNC-milled metal chamfer bezel catching overhead light
 * - Subtle silkscreened scale printed physically behind thick clear optical glass
 * - Tapered cylindrical vermilion needle floating ~2mm above dial with soft multi-layer penumbra shadow
 * - Whisper-soft curved upper softbox glass veil + top Fresnel rim (no fake diagonal white slashes)
 */
@Composable
fun RadioDialWindow(
    band: TunerBand,
    frequency: Float,
    slots: List<DialSlot>,
    lockedSlot: DialSlot?,
    isRoaming: Boolean,
    isPlaying: Boolean,
    isExternalKnobDragging: Boolean,
    onFrequencyChange: (Float) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    onRatchetStep: () -> Unit,
    /** true = 播客模式：刻度换成频道号 01–11、底标改成 CH，并隐藏 MHz（避免被当成 FM 收音机） */
    podcastFace: Boolean = false,
    /** 两套盘面的显示权重（由外层模式切换动画统一驱动）：播客频道面 / 调频 MHz 面 */
    podcastFaceAlpha: Float = if (podcastFace) 1f else 0f,
    radioFaceAlpha: Float = if (podcastFace) 0f else 1f,
    /** 正在淡出的另一模式刻度点（模式切换时与盘面同步交叉淡化） */
    outgoingSlots: List<DialSlot> = emptyList(),
    outgoingLockedSlot: DialSlot? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    val currentOnFreqChange by rememberUpdatedState(onFrequencyChange)
    val currentOnDragging by rememberUpdatedState(onDraggingChange)
    val currentOnRatchet by rememberUpdatedState(onRatchetStep)
    val currentSlots by rememberUpdatedState(slots)

    val labelStyle = remember(palette.scaleLabel) {
        TextStyle(
            color = palette.scaleLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum"
        )
    }
    val labelEtchStyle = remember(palette.isDark) {
        TextStyle(
            color = if (palette.isDark) Color.Black.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.40f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum"
        )
    }
    val mhzStyle = remember(palette.scaleLabel) {
        TextStyle(
            color = palette.scaleLabel.copy(alpha = 0.66f),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.4.sp
        )
    }
    val bandCodeStyle = remember(palette.inkMuted) {
        TextStyle(
            color = palette.inkMuted.copy(alpha = 0.66f),
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.0.sp
        )
    }

    // 两套盘面丝印文字（频道面 / 调频面）都预先量好，切换时交叉淡化，不重建测量
    val podcastLabels: List<Triple<Int, TextLayoutResult, TextLayoutResult>> =
        remember(labelStyle, labelEtchStyle) {
            (88..108 step 2).map { v ->
                val text = ((v - 88) / 2 + 1).toString().padStart(2, '0')
                Triple(
                    v,
                    textMeasurer.measure(text, style = labelStyle),
                    textMeasurer.measure(text, style = labelEtchStyle)
                )
            }
        }
    val radioLabels: List<Triple<Int, TextLayoutResult, TextLayoutResult>> =
        remember(labelStyle, labelEtchStyle) {
            (88..108 step 2).map { v ->
                val text = v.toString()
                Triple(
                    v,
                    textMeasurer.measure(text, style = labelStyle),
                    textMeasurer.measure(text, style = labelEtchStyle)
                )
            }
        }
    val mhzLayout = remember(mhzStyle) { textMeasurer.measure("MHz", style = mhzStyle) }
    val podcastBandLayout = remember(bandCodeStyle) { textMeasurer.measure("CH", style = bandCodeStyle) }
    val radioBandLayout = remember(band, bandCodeStyle) { textMeasurer.measure(band.shortCode, style = bandCodeStyle) }

    // Warm backlit lamp glow pooled inside the optical window while playing; fades to zero when stopped
    val warmGlow by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 650),
        label = "dialWarmGlow"
    )

    // 老式白炽灯的氛围光：不是逐字跳动的频闪，而是极慢的随声呼吸 + 无规律游移 + 偶发灯丝下沉。
    // 只在 Canvas 的 draw 阶段读取，值变化只触发重绘而不触发重组。
    val voicePulse = remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            voicePulse.floatValue = 0f
            return@LaunchedEffect
        }
        val rng = kotlin.random.Random(System.nanoTime())
        var slowVoice = 0f
        var fastVoice = 0f
        var wander = 0.5f
        var wanderTarget = 0.5f
        var nextWanderAt = 0L
        var sag = 0f
        var sagTarget = 0f
        var nextSagAt = 0L
        var pendingSagAt = -1L
        var pendingSagAmp = 0f
        var pulse = 0.5f
        var tt = 0L
        voicePulse.floatValue = pulse
        while (true) {
            val raw = PlaybackLevelMeter.current()
            // 语音 RMS 通常落在 0.02–0.15，压到 0..1 再做一次开方软压缩，轻的人声也有响应
            val norm = sqrt(((raw - 0.012f) / 0.13f).coerceIn(0f, 1f))
            // 很慢的语音包络（τ≈1s）：灯只跟着说话的整体起伏缓一口气，不追每个音节
            slowVoice += (norm - slowVoice) * 0.055f
            // 中速包络（τ≈0.3s）：跟上说话/停顿的整句起伏，又不会追着每个音节跳
            fastVoice += (norm - fastVoice) * 0.17f

            // 缓慢无规律游移：每 1.5–3 秒换一个落点，像老式灯管电压轻微不稳
            if (tt >= nextWanderAt) {
                wanderTarget = 0.20f + rng.nextFloat() * 0.62f
                nextWanderAt = tt + 1500L + rng.nextLong(1600L)
            }
            wander += (wanderTarget - wander) * 0.035f

            // 偶发「灯丝下沉」：约 3–7 秒一次，很轻地暗一下再慢慢回来；
            // 有小概率补一次更浅的回弹，像老灯泡偶尔的松一口气
            if (pendingSagAt >= 0 && tt >= pendingSagAt) {
                sagTarget = -pendingSagAmp
                pendingSagAt = -1L
            }
            if (tt >= nextSagAt) {
                val amp = 0.13f + rng.nextFloat() * 0.15f
                sagTarget = -amp
                nextSagAt = tt + 3200L + rng.nextLong(4000L)
                if (rng.nextFloat() < 0.25f) {
                    pendingSagAt = tt + 420L + rng.nextLong(360L)
                    pendingSagAmp = amp * 0.5f
                }
            }
            sagTarget += (0f - sagTarget) * 0.03f
            sag += (sagTarget - sag) * 0.09f

            val target = (
                0.50f +
                    (slowVoice - 0.35f) * 0.34f +
                    (fastVoice - 0.35f) * 0.30f +
                    (wander - 0.5f) * 0.22f +
                    sag
                ).coerceIn(0.05f, 0.97f)
            pulse += (target - pulse) * 0.26f
            voicePulse.floatValue = pulse
            tt += 50L
            delay(50L)
        }
    }

    val animFreq = remember {
        Animatable(frequency).apply {
            updateBounds(lowerBound = PresetCatalog.MIN_FREQ, upperBound = PresetCatalog.MAX_FREQ)
        }
    }
    var isTouchingWindow by remember { mutableStateOf(false) }
    val jobRef = remember { arrayOfNulls<Job>(1) }
    val lastTickIndex = remember {
        intArrayOf(((frequency - PresetCatalog.MIN_FREQ) / PresetCatalog.STEP_FREQ).roundToInt())
    }

    // 模式切换的盘窗扫光（0..1，1 = 静止在窗外不绘制）：一条柔和的暖白高光带自左向右掠过玻璃，
    // 呼应频道面 / 调频面换面；只在 podcastFace 变化（真正切换模式）时触发，初次组合不播。
    // 丝印位图本身不再做任何平移/弹跳，换面纯靠原位交叉淡化 + 这道光带带出节奏。
    val modeSweep = remember { Animatable(1f) }
    var sweepArmed by remember { mutableStateOf(false) }
    LaunchedEffect(podcastFace) {
        if (!sweepArmed) {
            sweepArmed = true
            return@LaunchedEffect
        }
        modeSweep.snapTo(0f)
        modeSweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 640, easing = LinearEasing)
        )
    }

    LaunchedEffect(frequency, isExternalKnobDragging) {
        if (!isTouchingWindow) {
            if (isExternalKnobDragging) {
                jobRef[0]?.cancel()
                animFreq.snapTo(frequency.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ))
            } else if (!animFreq.isRunning && abs(animFreq.value - frequency) > 0.03f) {
                jobRef[0]?.cancel()
                jobRef[0] = launch {
                    // 外部改频（切换模式、点表盘外锁定等）用无回弹的减速滑行，指针平滑落位不来回弹跳
                    animFreq.animateTo(
                        targetValue = frequency.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ),
                        animationSpec = tween(durationMillis = 300, easing = PocketMotion.EmphasizedDecel)
                    )
                }
            }
        }
    }

    fun emitFreq(raw: Float) {
        val clamped = raw.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)
        val tickIdx = ((clamped - PresetCatalog.MIN_FREQ) / PresetCatalog.STEP_FREQ).roundToInt()
        if (tickIdx != lastTickIndex[0]) {
            lastTickIndex[0] = tickIdx
            currentOnRatchet()
        }
        currentOnFreqChange(clamped)
    }

    val dialLabel = if (podcastFace) {
        "播客频道表盘，当前频道 ${formatChannel(frequency)}"
    } else {
        "调频表盘，当前 ${formatFreq(frequency)} MHz，左右拖动调谐"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(94.dp)
            .clearAndSetSemantics { contentDescription = dialLabel }
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val totalH = with(density) { maxHeight.toPx() }
        // Machined metal frame: outer contour -> brushed face -> inner groove descending into the glass
        val frameT = with(density) { 5.1.dp.toPx() }
        val innerCorner = with(density) { 8.4.dp.toPx() }
        val padH = with(density) { 18.dp.toPx() }

        val innerLeft = frameT
        val innerTop = frameT
        val innerRight = totalW - frameT
        val innerBottom = totalH - frameT
        val innerW = innerRight - innerLeft
        val innerH = innerBottom - innerTop

        val scaleStartX = innerLeft + padH
        val scaleEndX = innerRight - padH
        val scaleSpan = (scaleEndX - scaleStartX).coerceAtLeast(1f)

        fun freqToX(freq: Float): Float =
            scaleStartX + ((freq - PresetCatalog.MIN_FREQ) / PresetCatalog.FREQ_SPAN) * scaleSpan

        fun xToFreq(x: Float): Float =
            (PresetCatalog.MIN_FREQ + ((x - scaleStartX) / scaleSpan) * PresetCatalog.FREQ_SPAN)
                .coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)

        val needleX = freqToX(animFreq.value)

        val labelsY = innerTop + innerH * 0.24f
        val baselineY = innerTop + innerH * 0.59f
        val dotsY = innerTop + innerH * 0.77f

        // 静态丝印层（刻度线、频率数字、基线、波段码）预渲染成整窗尺寸的位图：
        // 播放时 voicePulse 以 20fps 触发整个 Canvas 重绘，静态内容每帧重画 101 根刻度
        // 与 40 多次 drawText，是播放态重绘里最重的 CPU 部分；换成位图后每帧一次 drawImage。
        // 位图与画布同像素坐标系（0,0 对齐），指针与打点仍按实时坐标计算，不受影响；
        // 换台滑入的 sx(0..20px) 在绘制时用 translate 施加。只在主题/尺寸/波段变化时重建。
        val podcastSilk = remember(
            palette, totalW.roundToInt(), totalH.roundToInt(),
            labelStyle, labelEtchStyle, bandCodeStyle
        ) {
            renderSilkscreenBitmap(
                density = density,
                widthPx = totalW.roundToInt(),
                heightPx = totalH.roundToInt(),
                scaleStartX = scaleStartX,
                scaleEndX = scaleEndX,
                scaleSpan = scaleSpan,
                labelsY = labelsY,
                baselineY = baselineY,
                dotsY = dotsY,
                bandLayout = podcastBandLayout,
                mhzLayout = mhzLayout,
                measuredLabels = podcastLabels,
                palette = palette,
                podcastFace = true
            )
        }
        val radioSilk = remember(
            palette, totalW.roundToInt(), totalH.roundToInt(),
            band, labelStyle, labelEtchStyle, mhzStyle, bandCodeStyle
        ) {
            renderSilkscreenBitmap(
                density = density,
                widthPx = totalW.roundToInt(),
                heightPx = totalH.roundToInt(),
                scaleStartX = scaleStartX,
                scaleEndX = scaleEndX,
                scaleSpan = scaleSpan,
                labelsY = labelsY,
                baselineY = baselineY,
                dotsY = dotsY,
                bandLayout = radioBandLayout,
                mhzLayout = mhzLayout,
                measuredLabels = radioLabels,
                palette = palette,
                podcastFace = false
            )
        }

        val gestureModifier = Modifier
            .pointerInput(totalW) {
                detectTapGestures { offset ->
                    jobRef[0]?.cancel()
                    val tapped = xToFreq(offset.x)
                    val target = PresetCatalog.findLockedSlot(currentSlots, tapped, 0.65f)?.frequency
                        ?: ((tapped / PresetCatalog.STEP_FREQ).roundToInt() * PresetCatalog.STEP_FREQ)
                    isTouchingWindow = true
                    currentOnDragging(true)
                    jobRef[0] = scope.launch {
                        try {
                            animFreq.animateTo(
                                targetValue = target.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ),
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                            ) { emitFreq(value) }
                            emitFreq(target)
                        } finally {
                            isTouchingWindow = false
                            currentOnDragging(false)
                        }
                    }
                }
            }
            .pointerInput(totalW) {
                val velocityTracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        jobRef[0]?.cancel()
                        velocityTracker.resetTracking()
                        isTouchingWindow = true
                        currentOnDragging(true)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val df = (dragAmount / scaleSpan) * PresetCatalog.FREQ_SPAN
                        val next = (animFreq.value + df).coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)
                        scope.launch {
                            animFreq.snapTo(next)
                            emitFreq(next)
                        }
                    },
                    onDragEnd = {
                        val vx = velocityTracker.calculateVelocity().x
                        val vFreq = (vx / scaleSpan) * PresetCatalog.FREQ_SPAN
                        jobRef[0] = scope.launch {
                            try {
                                if (abs(vFreq) > 0.65f) {
                                    animFreq.animateDecay(
                                        initialVelocity = vFreq.coerceIn(-18f, 18f),
                                        animationSpec = exponentialDecay(frictionMultiplier = 2.6f)
                                    ) { emitFreq(value) }
                                }
                                val landed = animFreq.value.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)
                                val snapSlot = PresetCatalog.findLockedSlot(currentSlots, landed, radius = 0.58f)
                                val target = (snapSlot?.frequency
                                    ?: ((landed / PresetCatalog.STEP_FREQ).roundToInt() * PresetCatalog.STEP_FREQ))
                                    .coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)
                                animFreq.animateTo(
                                    targetValue = target,
                                    animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium)
                                ) { emitFreq(value) }
                                emitFreq(target)
                            } finally {
                                isTouchingWindow = false
                                currentOnDragging(false)
                            }
                        }
                    },
                    onDragCancel = {
                        isTouchingWindow = false
                        currentOnDragging(false)
                    }
                )
            }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier)
        ) {
            // 人声微颤：灯口/灯芯（source）比大面积散射光（broad）略微更敏感，像灯丝在呼吸。
            // 浅色底子亮，同样的透明度变化观感更弱，所以浅色给更大的摆幅。
            val pulseLevel = voicePulse.floatValue
            // 把实际电平摆动范围拉伸一点，让「说话—停顿」时灯池的明暗与大小变化肉眼可辨
            val drive = ((pulseLevel - 0.5f) * 1.35f + 0.5f).coerceIn(0f, 1f)
            val broadMod = if (palette.isDark) 0.62f + 0.58f * drive else 0.44f + 0.78f * drive
            val sourceMod = if (palette.isDark) 0.34f + 0.88f * drive else 0.14f + 1.16f * drive

            // 1. 外投影已移除：边框是齐平镶嵌件（flush inlay），原先那张预烘焙外阴影的
            //    圆角半径（≈6.5dp）与边框外轮廓（12.5dp）不匹配，映射尺寸也比画布大，
            //    在四个圆角处露出方形暗角并被画布矩形硬裁，形成「左右上下的硬边」。
            //    收边交给烘焙在边框纹理里的外侧接缝线即可，画布内不再绘制任何越界图元。

            // 2. Pre-baked SDF machined aluminium frame: revolved height profile
            //    (outer shoulder -> satin face -> inner chamfer & dark groove) lit by the
            //    single fixed studio rig, with brushed micro-lines and grain.
            drawImage(
                image = materials.dialBezel,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(totalW.roundToInt(), totalH.roundToInt()),
                filterQuality = FilterQuality.High
            )

            // 3. Recessed curved optical dial cavity
            val cavityPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(innerLeft, innerTop, innerRight, innerBottom),
                        cornerRadius = CornerRadius(innerCorner, innerCorner)
                    )
                )
            }

            clipPath(cavityPath) {
                // Recessed dial plate: gentle convex-curvature shade (soft top roll-off into a warm ivory floor)
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to palette.dialTop,
                            0.14f to palette.dialMid,
                            0.52f to palette.dialMid,
                            0.86f to palette.dialBottom,
                            1.00f to palette.dialBottom
                        ),
                        startY = innerTop,
                        endY = innerBottom
                    ),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )

                // Wide soft studio dome: the plate is faintly brighter at the centre, quieter toward the sides
                scale(scaleX = 1f, scaleY = 0.62f, pivot = Offset(innerLeft + innerW * 0.5f, innerTop + innerH * 0.46f)) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = if (palette.isDark) 0.05f else 0.070f),
                                0.48f to Color.White.copy(alpha = if (palette.isDark) 0.025f else 0.032f),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(innerLeft + innerW * 0.5f, innerTop + innerH * 0.46f),
                            radius = innerW * 0.56f
                        ),
                        topLeft = Offset(innerLeft, innerTop - innerH * 0.4f),
                        size = Size(innerW, innerH * 1.8f)
                    )
                }

                // 2a. 播放时的「内部光」衰减层：灯在刻度板背后，距灯口越远越暗（暖棕暗角）。
                //     中心亮、四周沉下去，光才像从压克力板里面透出来，而不是表面刷了一层暖色。
                if (warmGlow > 0.001f) {
                    val g = warmGlow * broadMod
                    val vx = innerLeft + innerW * 0.50f
                    val vy = innerTop + innerH * 0.42f
                    scale(scaleX = 1f, scaleY = 0.80f, pivot = Offset(vx, vy)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.46f to Color(0xFF5C3A14).copy(alpha = 0.0f),
                                    0.78f to Color(0xFF4A2E10).copy(alpha = (if (palette.isDark) 0.16f else 0.16f) * g),
                                    1.00f to Color(0xFF3A2410).copy(alpha = (if (palette.isDark) 0.26f else 0.30f) * g)
                                ),
                                center = Offset(vx, vy),
                                radius = innerW * 0.60f
                            ),
                            topLeft = Offset(innerLeft, innerTop - innerH * 0.32f),
                            size = Size(innerW, innerH * 1.78f)
                        )
                    }
                }

                // 2b. Back-lit lamp FIELD, drawn BEFORE the printed scale. The lamp sits behind
                //     the dial plate, so opaque silkscreen — ticks, numerals, needle — belongs in
                //     front of this field and must read as crisp dark silhouettes against the lit
                //     diffuser. Only the source haze and a thin halation veil (pass 5b) are laid
                //     over the print; that split is what makes the glow look emitted by a lamp
                //     rather than painted onto the glass.
                if (warmGlow > 0.001f) {
                    val g = warmGlow * broadMod
                    val gs = warmGlow * sourceMod
                    val lampX = innerLeft + innerW * 0.50f
                    val topY = innerTop

                    // (1) Broad spill: light scattered through the diffuser, reaching well down
                    //     the plate. Light theme pushes a golden-amber haze into the ivory so
                    //     the pool visibly warms; dark theme is a dim, low-voltage ochre wash.
                    scale(scaleX = 1f, scaleY = 0.82f, pivot = Offset(lampX, innerTop + innerH * 0.46f)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = if (palette.isDark) {
                                    arrayOf(
                                        0.00f to Color(0xFFF39930).copy(alpha = 0.35f * g),
                                        0.36f to Color(0xFFE48E26).copy(alpha = 0.16f * g),
                                        0.72f to Color(0xFFC88126).copy(alpha = 0.047f * g),
                                        1.00f to Color(0x00D9B47E)
                                    )
                                } else {
                                    arrayOf(
                                        0.00f to Color(0xFFEE8F1C).copy(alpha = 0.42f * g),
                                        0.36f to Color(0xFFF19A2A).copy(alpha = 0.24f * g),
                                        0.72f to Color(0xFFF4AC4A).copy(alpha = 0.08f * g),
                                        1.00f to Color(0x00F5BE72)
                                    )
                                },
                                center = Offset(lampX, innerTop + innerH * 0.46f),
                                radius = innerW * if (palette.isDark) (0.40f + 0.11f * drive) else (0.38f + 0.15f * drive)
                            ),
                            topLeft = Offset(innerLeft, innerTop - innerH * 0.22f),
                            size = Size(innerW, innerH * 1.9f)
                        )
                    }

                    // (2) Soft warm bloom around the source: the hottest zone of the diffuser,
                    //     just under the lip. Wide, gentle falloff — three smooth stops keep the
                    //     gradient continuous, with no hard edge or white-hot band.
                    scale(scaleX = 1f, scaleY = if (palette.isDark) 0.46f else 0.48f, pivot = Offset(lampX, topY)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = if (palette.isDark) {
                                    arrayOf(
                                        0.00f to Color(0xFFF7A136).copy(alpha = 0.38f * gs),
                                        0.30f to Color(0xFFE18D22).copy(alpha = 0.18f * gs),
                                        0.62f to Color(0xFFC87E1E).copy(alpha = 0.05f * gs),
                                        1.00f to Color(0x00CFA670)
                                    )
                                } else {
                                    arrayOf(
                                        0.00f to Color(0xFFF5911A).copy(alpha = 0.52f * gs),
                                        0.30f to Color(0xFFE88014).copy(alpha = 0.30f * gs),
                                        0.62f to Color(0xFFD97612).copy(alpha = 0.10f * gs),
                                        1.00f to Color(0x00F0BC78)
                                    )
                                },
                                center = Offset(lampX, topY),
                                radius = innerW * if (palette.isDark) (0.25f + 0.10f * drive) else (0.24f + 0.13f * drive)
                            ),
                            topLeft = Offset(innerLeft, topY - innerH * 0.1f),
                            size = Size(innerW, innerH * 2.6f)
                        )
                    }

                }


                // 丝印层（缓存位图）：不随声压重绘，也不做任何位移。
                val podAlpha = podcastFaceAlpha.coerceIn(0f, 1f)
                val radioAlpha = radioFaceAlpha.coerceIn(0f, 1f)

                // 模式切换时两套盘面（频道号 / MHz）按统一进度原位淡出、淡入，避免盘面硬切或叠影。
                if (podAlpha > 0.001f) {
                    drawImage(
                        image = podcastSilk,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(podcastSilk.width, podcastSilk.height),
                        alpha = podAlpha,
                        filterQuality = FilterQuality.Low
                    )
                }
                if (radioAlpha > 0.001f) {
                    drawImage(
                        image = radioSilk,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(radioSilk.width, radioSilk.height),
                        alpha = radioAlpha,
                        filterQuality = FilterQuality.Low
                    )
                }

                // Clean printed preset markers (coral = unplayed/new, gray = caught up);
                // 正在听时只在点外加一道随进度填充的细弧（鼠尾草绿），不再叠高光/投影/底环
                // 打点数量少且随「已听/未听/进度」动态变化，保持实时绘制，不进入丝印缓存。
                fun drawSlotDots(list: List<DialSlot>, targetLocked: DialSlot?, opacity: Float) {
                    if (opacity <= 0.002f) return
                    list.forEach { slot ->
                        val dx = scaleStartX + ((slot.frequency - PresetCatalog.MIN_FREQ) / PresetCatalog.FREQ_SPAN) * scaleSpan
                        val isLocked = !isRoaming && targetLocked?.frequency == slot.frequency
                        val dotColor = if (slot.isUnplayed) palette.scaleDotUnplayed else palette.scaleDotRead
                        val dotR = if (isLocked) 2.35.dp.toPx() else 1.9.dp.toPx()
                        drawCircle(
                            color = dotColor.copy(alpha = dotColor.alpha * opacity),
                            radius = dotR,
                            center = Offset(dx, dotsY)
                        )
                        val listenProgress = slot.listenProgress
                        if (listenProgress > 0.001f) {
                            val ringR = dotR + 1.9.dp.toPx()
                            drawArc(
                                color = palette.sage.copy(alpha = palette.sage.alpha * opacity),
                                startAngle = -90f,
                                sweepAngle = 360f * listenProgress.coerceIn(0.06f, 1f),
                                useCenter = false,
                                topLeft = Offset(dx - ringR, dotsY - ringR),
                                size = Size(ringR * 2f, ringR * 2f),
                                style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                }
                drawSlotDots(slots, lockedSlot, if (podcastFace) podAlpha else radioAlpha)
                drawSlotDots(outgoingSlots, outgoingLockedSlot, if (podcastFace) radioAlpha else podAlpha)

                // 4. Tapered floating vermilion needle with soft feathered multi-layer penumbra shadow!
                val needleTop = innerTop + 5.5.dp.toPx()
                val needleBottom = innerBottom - 1.5.dp.toPx()
                // Cast shadow follows the active light: with the overhead backlight lit the
                // needle falls straight down (top of the needle close to the lamp casts short,
                // its lower end further away casts longer) and the shadow warms up; with the
                // lamp off the upper-left studio key pushes it down-right as before.
                val glowT = warmGlow
                val baseOffX = 2.0.dp.toPx()
                val baseOffY = 1.0.dp.toPx()
                val shadowOffsetX = baseOffX * (1f - glowT)
                val topShadowOffsetY = baseOffY * (1f - glowT) + 0.55.dp.toPx() * glowT
                val bottomShadowOffsetY = 2.4.dp.toPx() * glowT
                val penumbraAlpha = (if (palette.isDark) 0.075f else 0.030f) * (1f + 0.45f * glowT)
                val penumbraColor = lerp(Color(0xFF14100C), Color(0xFF421C0A), glowT * 0.85f)

                // Multi-pass soft Gaussian penumbra simulating ~2mm physical air gap behind glass
                for (layer in 4 downTo 0) {
                    val spread = (1.0f + layer * 0.8f).dp.toPx()
                    drawLine(
                        color = penumbraColor.copy(alpha = penumbraAlpha * (1f - layer * 0.14f)),
                        start = Offset(needleX + shadowOffsetX, needleTop + topShadowOffsetY),
                        end = Offset(needleX + shadowOffsetX * 1.1f, needleBottom + bottomShadowOffsetY),
                        strokeWidth = spread,
                        cap = StrokeCap.Round
                    )
                }

                if (lockedSlot != null && !isRoaming) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, palette.coral.copy(alpha = 0.18f), Color.Transparent),
                            startX = needleX - 6.dp.toPx(),
                            endX = needleX + 6.dp.toPx()
                        ),
                        topLeft = Offset(needleX - 6.dp.toPx(), needleTop),
                        size = Size(12.dp.toPx(), needleBottom - needleTop)
                    )
                }

                // 3D cylindrical enameled needle silhouette
                val needlePath = Path().apply {
                    moveTo(needleX - 0.65.dp.toPx(), needleTop)
                    lineTo(needleX + 0.65.dp.toPx(), needleTop)
                    lineTo(needleX + 1.4.dp.toPx(), needleBottom - 3.dp.toPx())
                    lineTo(needleX - 1.4.dp.toPx(), needleBottom - 3.dp.toPx())
                    close()
                }
                drawPath(
                    path = needlePath,
                    brush = Brush.horizontalGradient(
                        colors = if (isRoaming) {
                            listOf(palette.inkPrimary, palette.inkSecondary, palette.inkMuted)
                        } else {
                            listOf(Color(0xFFF98260), palette.coral, palette.coralDeep)
                        },
                        startX = needleX - 1.4.dp.toPx(),
                        endX = needleX + 1.4.dp.toPx()
                    )
                )
                // Seated carriage foot
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = if (isRoaming) {
                            listOf(palette.inkSecondary, palette.inkMuted)
                        } else {
                            listOf(palette.coral, palette.coralDeep)
                        },
                        startY = needleBottom - 5.dp.toPx(),
                        endY = needleBottom
                    ),
                    topLeft = Offset(needleX - 2.9.dp.toPx(), needleBottom - 4.8.dp.toPx()),
                    size = Size(5.8.dp.toPx(), 4.8.dp.toPx()),
                    cornerRadius = CornerRadius(1.3.dp.toPx(), 1.3.dp.toPx())
                )

                // 5. Pre-baked curved SDF inner Ambient Occlusion overlay (soft corner & top-wall depth)
                drawImage(
                    image = materials.dialInnerAO,
                    dstOffset = IntOffset(innerLeft.roundToInt(), innerTop.roundToInt()),
                    dstSize = IntSize(innerW.roundToInt().coerceAtLeast(1), innerH.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.High
                )

                // 5b. Lamp SOURCE pass, above the AO and above the printed scale:
                //     (1) filament warmth tucked under the top lip,
                //     (2) the diffuser hot spot — a soft, wide warm glow just below the lip
                //         overhang. It must read as a slow gradient, not a bright bar: light
                //         theme lifts it toward warm cream, dark theme keeps it dim ochre;
                //     (3) halation: a whisper of warm veil that blooms slightly over the ink and
                //         needle directly beneath the source, as bright print does under glass.
                if (warmGlow > 0.001f) {
                    val g = warmGlow * sourceMod
                    val lampX = innerLeft + innerW * 0.50f
                    val topY = innerTop

                    // (1) Filament warmth tucked right under the top bezel lip
                    scale(scaleX = 1f, scaleY = 0.32f, pivot = Offset(lampX, topY)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = if (palette.isDark) {
                                    arrayOf(
                                        0.00f to Color(0xFFDD8A1E).copy(alpha = 0.13f * g),
                                        0.44f to Color(0xFFD9942C).copy(alpha = 0.042f * g),
                                        1.00f to Color(0x00D49A58)
                                    )
                                } else {
                                    arrayOf(
                                        0.00f to Color(0xFFEC931F).copy(alpha = 0.21f * g),
                                        0.44f to Color(0xFFF0A340).copy(alpha = 0.08f * g),
                                        1.00f to Color(0x00F5C078)
                                    )
                                },
                                center = Offset(lampX, topY),
                                radius = innerW * 0.30f
                            ),
                            topLeft = Offset(innerLeft, topY - innerH * 0.08f),
                            size = Size(innerW, innerH * 2.6f)
                        )
                    }

                    // (2) Diffuser hot spot: broad, low-contrast glow just under the lip
                    val coreY = innerTop + 5.6.dp.toPx()
                    val coreR = innerW * if (palette.isDark) (0.13f + 0.08f * drive) else (0.12f + 0.11f * drive)
                    scale(scaleX = 1f, scaleY = 0.18f, pivot = Offset(lampX, coreY)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = if (palette.isDark) {
                                    arrayOf(
                                        0.00f to Color(0xFFF7AF4E).copy(alpha = 0.10f * g),
                                        0.30f to Color(0xFFEBA240).copy(alpha = 0.045f * g),
                                        0.62f to Color(0xFFD68E32).copy(alpha = 0.015f * g),
                                        1.00f to Color(0x00D89A54)
                                    )
                                } else {
                                    arrayOf(
                                        0.00f to Color(0xFFFFB84A).copy(alpha = 0.27f * g),
                                        0.30f to Color(0xFFF6A634).copy(alpha = 0.14f * g),
                                        0.62f to Color(0xFFE68F26).copy(alpha = 0.05f * g),
                                        1.00f to Color(0x00F7BF76)
                                    )
                                },
                                center = Offset(lampX, coreY),
                                radius = coreR
                            ),
                            topLeft = Offset(lampX - coreR, coreY - coreR),
                            size = Size(coreR * 2f, coreR * 2f)
                        )
                    }

                    // (3) Halation veil over the print
                    val haloR = innerW * if (palette.isDark) (0.32f + 0.08f * drive) else (0.30f + 0.11f * drive)
                    val haloY = innerTop + innerH * 0.18f
                    scale(scaleX = 1f, scaleY = 0.54f, pivot = Offset(lampX, haloY)) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = if (palette.isDark) {
                                    arrayOf(
                                        0.00f to Color(0xFFF7BA6C).copy(alpha = 0.028f * g),
                                        0.52f to Color(0xFFE9A85A).copy(alpha = 0.012f * g),
                                        1.00f to Color(0x00E8AC68)
                                    )
                                } else {
                                    arrayOf(
                                        0.00f to Color(0xFFFFC670).copy(alpha = 0.070f * g),
                                        0.52f to Color(0xFFF4AE4E).copy(alpha = 0.030f * g),
                                        1.00f to Color(0x00F8CC92)
                                    )
                                },
                                center = Offset(lampX, haloY),
                                radius = haloR
                            ),
                            topLeft = Offset(lampX - haloR, haloY - haloR),
                            size = Size(haloR * 2f, haloR * 2f)
                        )
                    }
                }

                // 6b. Very soft crystal glass veil: barely-there overhead mist, no sharp edge lines
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.White.copy(alpha = if (palette.isDark) 0.014f else 0.036f),
                            0.22f to Color.White.copy(alpha = if (palette.isDark) 0.004f else 0.012f),
                            0.50f to Color.Transparent,
                            0.84f to Color.Transparent,
                            1.00f to Color.White.copy(alpha = if (palette.isDark) 0.008f else 0.028f)
                        ),
                        startY = innerTop,
                        endY = innerBottom
                    ),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )
            }

            // 6d. Glass SURFACE reflections. Drawn above the pane, its recess shadow and the
            //     lamp spill because a reflection lives on the outer face of the glass, not on
            //     the dial behind it. Design rules kept here:
            //     • the pane is flat cover glass, so its reflection must stay planar: a single
            //       diagonal gradient that starts at the top-left corner (where the same
            //       softbox that models the chassis first strikes the surface) and dies out
            //       before the centre. No radial blob floating over the print — a soft cloud
            //       with no anchor reads as fog or a smudge, not as glass;
            //     • it stays a whisper so the silkscreened scale keeps its contrast; the
            //       crispness comes from the thin corner glint, not from a bright body;
            //     • where the lamp blooms behind the pane the glass is locally much brighter
            //       and transmission dominates, so the surface sheen eases back with warmGlow
            //       instead of stacking into a grey wash over the amber pool.
            clipPath(cavityPath) {
                val glassAtt = 1f - 0.50f * warmGlow

                // (1) Cover-glass sky wash: a broad horizontal softbox reflection spanning the
                //     full pane width — a bright band under the top lip that eases out toward
                //     the lower half. Purely vertical gradient so the band stays level across
                //     the whole window; this is what makes the pane read as glass over print.
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFFFF8EC).copy(alpha = (if (palette.isDark) 0.020f else 0.085f) * glassAtt),
                            0.08f to Color(0xFFFFF8EC).copy(alpha = (if (palette.isDark) 0.052f else 0.180f) * glassAtt),
                            0.16f to Color(0xFFFFF7EA).copy(alpha = (if (palette.isDark) 0.068f else 0.215f) * glassAtt),
                            0.32f to Color(0xFFFFF6E8).copy(alpha = (if (palette.isDark) 0.038f else 0.155f) * glassAtt),
                            0.50f to Color(0xFFFFF5E7).copy(alpha = (if (palette.isDark) 0.015f else 0.085f) * glassAtt),
                            0.70f to Color(0xFFFFF5E7).copy(alpha = (if (palette.isDark) 0.012f else 0.032f) * glassAtt),
                            0.88f to Color.Transparent
                        ),
                        startY = innerTop,
                        endY = innerTop + innerH * 0.78f
                    ),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )

                // (1a) Glass highlight arcs: pure light layers on the cover surface — a soft
                //      bloom hugging the upper-left corner and a smaller kiss at the upper-right,
                //      where the softbox and the room bounce meet the lens. Highlights only: no
                //      dark wash, so the print underneath stays crisp.
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFFFFDF6).copy(alpha = (if (palette.isDark) 0.030f else 0.240f) * glassAtt),
                            0.18f to Color(0xFFFFFCF4).copy(alpha = (if (palette.isDark) 0.014f else 0.120f) * glassAtt),
                            0.42f to Color(0xFFFFFAF0).copy(alpha = (if (palette.isDark) 0.004f else 0.030f) * glassAtt),
                            0.66f to Color.Transparent
                        ),
                        start = Offset(innerLeft, innerTop),
                        end = Offset(innerLeft + innerW * 0.40f, innerTop + innerH * 0.85f)
                    ),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )
                // Right-hand return: a corner-anchored elliptical bloom rather than a linear
                // gradient. A linear gradient's iso-lines are straight, so over the right third
                // of the pane it read as a diagonal crease running from the top edge down to the
                // right edge (and its tail was cut off by the bottom edge). An elliptical falloff
                // hugging the corner keeps the contours curved and closes inside the pane.
                val cornerR = innerW * 0.42f
                val cornerRy = innerH * 0.90f
                scale(
                    scaleX = 1f,
                    scaleY = cornerRy / cornerR,
                    pivot = Offset(innerRight, innerTop)
                ) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFFFFFDF6).copy(alpha = (if (palette.isDark) 0.018f else 0.130f) * glassAtt),
                                0.35f to Color(0xFFFFFCF4).copy(alpha = (if (palette.isDark) 0.009f else 0.070f) * glassAtt),
                                0.65f to Color(0xFFFFFAF0).copy(alpha = (if (palette.isDark) 0.003f else 0.024f) * glassAtt),
                                1.00f to Color.Transparent
                            ),
                            center = Offset(innerRight, innerTop),
                            radius = cornerR
                        ),
                        topLeft = Offset(innerRight - cornerR, innerTop - cornerR),
                        size = Size(cornerR, cornerR * 2f)
                    )
                }

                // (1b) Faint dielectric veil over the whole pane: glass slightly lifts and cools
                //      the print beneath it, so the silkscreen sits *behind* a surface.
                drawRect(
                    color = Color(0xFFFFFAF2).copy(alpha = (if (palette.isDark) 0.002f else 0.010f) * glassAtt),
                    topLeft = Offset(innerLeft, innerTop),
                    size = Size(innerW, innerH)
                )

                // (1c) Lower glass lip: the bottom edge of the cover catches bounced light from
                //      the chassis and lifts a soft band just above the seat chamfer.
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.55f to Color(0xFFFFF4E2).copy(alpha = (if (palette.isDark) 0.004f else 0.010f) * glassAtt),
                            1.00f to Color(0xFFFFF2DC).copy(alpha = (if (palette.isDark) 0.009f else 0.025f) * glassAtt)
                        ),
                        startY = innerBottom - innerH * 0.20f,
                        endY = innerBottom
                    ),
                    topLeft = Offset(innerLeft, innerBottom - innerH * 0.22f),
                    size = Size(innerW, innerH * 0.22f)
                )

            }

            // 6d2. 模式切换扫光：一条柔和的暖白高光带自左向右掠过玻璃一次，是换面时唯一的「动」——
            //      不含任何版式位移；位置走五次 S 曲线（起步与收束都轻），亮度用高次正弦包络
            //      缓慢起落（sin^1.7），整条光带若隐若现、不刺眼。静止时 modeSweep = 1 跳过绘制。
            val sweepP = modeSweep.value
            if (sweepP < 0.999f) {
                val sweepEase = smootherStep01(sweepP)
                val sweepEnv = sin(PI.toFloat() * sweepEase).coerceIn(0f, 1f).let { it * sqrt(it) }
                val bandW = innerW * 0.52f
                val sweepCx = innerLeft - bandW * 0.55f + (innerW + bandW * 1.1f) * sweepEase
                val sweepA = (if (palette.isDark) 0.17f else 0.28f) * sweepEnv
                clipPath(cavityPath) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                0.36f to Color(0xFFFFF8EA).copy(alpha = sweepA * 0.40f),
                                0.50f to Color(0xFFFFFAF0).copy(alpha = sweepA),
                                0.64f to Color(0xFFFFF8EA).copy(alpha = sweepA * 0.40f),
                                1.00f to Color.Transparent
                            ),
                            startX = sweepCx - bandW * 0.5f,
                            endX = sweepCx + bandW * 0.5f
                        ),
                        topLeft = Offset(innerLeft, innerTop),
                        size = Size(innerW, innerH)
                    )
                }
            }

            // 6d3. Inner-frame hairline: one crisp 1dp bevel line set in from the glass rim,
            //      lit warm at the upper-left and shaded at the lower-right — the inner lip of
            //      the frame that seats the lens. A single hairline only: no broad grey wash.
            //      浅色档原来 0.46/0.24 的 1dp 白线在亮盘上是一条硬边高光，调淡并略加宽，
            //      让它退成一圈柔和的内沿反光（深色档本来就只有 0.10，不动）。
            clipPath(cavityPath) {
                val hairW = 1.2.dp.toPx()
                val hairInset = 3.0.dp.toPx()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFFFFCF3).copy(alpha = if (palette.isDark) 0.10f else 0.26f),
                            0.20f to Color(0xFFFFF9EE).copy(alpha = if (palette.isDark) 0.05f else 0.13f),
                            0.42f to Color(0xFFFFF8EC).copy(alpha = if (palette.isDark) 0.018f else 0.045f),
                            0.60f to Color(0xFFFFF8EC).copy(alpha = if (palette.isDark) 0.006f else 0.012f),
                            0.80f to Color.Transparent,
                            0.92f to Color(0xFF6B5C46).copy(alpha = if (palette.isDark) 0.05f else 0.06f),
                            1.00f to Color(0xFF6B5C46).copy(alpha = if (palette.isDark) 0.14f else 0.15f)
                        ),
                        start = Offset(innerLeft, innerTop),
                        end = Offset(innerRight, innerBottom)
                    ),
                    topLeft = Offset(innerLeft + hairInset, innerTop + hairInset),
                    size = Size(innerW - hairInset * 2, innerH - hairInset * 2),
                    cornerRadius = CornerRadius(innerCorner - hairInset, innerCorner - hairInset),
                    style = Stroke(width = hairW)
                )
            }

            // 6e. Top lip occlusion pass — drawn after the glass surface so the frame overhang
            //     shades the cover glass itself: a thin dark line at the very top edge, with the
            //     sky wash blooming right below it, the way a real bezel shadows its crystal.
            clipPath(cavityPath) {
                val lipH = 5.dp.toPx()
                val lipTopA = if (palette.isDark) 0.33f else 0.460f * (1f - 0.42f * warmGlow)
                val lipMidA = if (palette.isDark) 0.14f else 0.160f * (1f - 0.42f * warmGlow)
                val lipFade = (innerCorner * 1.05f) / innerW
                drawIntoCanvas { canvas ->
                    val lipBounds = Rect(innerLeft, innerTop, innerRight, innerTop + lipH)
                    canvas.saveLayer(lipBounds, Paint())
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFF3A2E20).copy(alpha = lipTopA),
                                0.40f to Color(0xFF3A2E20).copy(alpha = lipMidA),
                                1.00f to Color.Transparent
                            ),
                            startY = innerTop,
                            endY = innerTop + lipH
                        ),
                        topLeft = Offset(innerLeft, innerTop),
                        size = Size(innerW, lipH)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                lipFade to Color.Black,
                                1f - lipFade to Color.Black,
                                1.00f to Color.Transparent
                            ),
                            startX = innerLeft,
                            endX = innerRight
                        ),
                        topLeft = Offset(innerLeft, innerTop),
                        size = Size(innerW, lipH),
                        blendMode = BlendMode.DstIn
                    )
                    canvas.restore()
                }
            }

            // 6f. 内壁台阶（纵深）：视窗底板低于边框平面，光从上方来——左右内壁落在阴影里，
            //     底部内壁翻起接住机身反光。这一圈明暗落差就是「陷进去」的立体线索，
            //     缺了它边框只像平面贴纸。左右避开圆角，免得四角发黑。
            clipPath(cavityPath) {
                val sideW = innerW * 0.045f
                val sideTop = innerTop + innerCorner * 0.62f
                val sideBottom = innerBottom - innerCorner * 0.62f
                val sideA = if (palette.isDark) 0.40f else 0.24f
                // 左右内壁暗带原来是两条矩形渐变，上下端在圆角起点处被水平切断，
                // 浅色档 α0.24 落在亮盘上就是一道横切硬边。外层套 saveLayer + 竖向 DstIn
                // 渐隐遮罩，把上下端各收进一个圆角半径里，暗带自然融进四角。
                drawIntoCanvas { canvas ->
                    val sideBounds = Rect(innerLeft, sideTop, innerRight, sideBottom)
                    canvas.saveLayer(sideBounds, Paint())
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color(0xFF3A2E20).copy(alpha = sideA),
                            0.55f to Color(0xFF3A2E20).copy(alpha = sideA * 0.35f),
                            1.00f to Color.Transparent,
                            startX = innerLeft,
                            endX = innerLeft + sideW
                        ),
                        topLeft = Offset(innerLeft, sideTop),
                        size = Size(sideW, sideBottom - sideTop)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color.Transparent,
                            0.45f to Color(0xFF3A2E20).copy(alpha = sideA * 0.35f),
                            1.00f to Color(0xFF3A2E20).copy(alpha = sideA),
                            startX = innerRight - sideW,
                            endX = innerRight
                        ),
                        topLeft = Offset(innerRight - sideW, sideTop),
                        size = Size(sideW, sideBottom - sideTop)
                    )
                    val spanSide = (sideBottom - sideTop).coerceAtLeast(1f)
                    val fadeK = (innerCorner * 0.85f / spanSide).coerceIn(0f, 0.45f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.Transparent,
                                fadeK to Color.Black,
                                1f - fadeK to Color.Black,
                                1.00f to Color.Transparent
                            ),
                            startY = sideTop,
                            endY = sideBottom
                        ),
                        topLeft = Offset(innerLeft, sideTop),
                        size = Size(innerW, sideBottom - sideTop),
                        blendMode = BlendMode.DstIn
                    )
                    canvas.restore()
                }

                // 底部内壁受光斜面（播放时被灯照亮，稍微再抬一点）
                val slopeH = innerH * 0.085f
                val slopeBoost = 1f + 0.25f * warmGlow
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = if (palette.isDark) {
                            arrayOf(
                                0.00f to Color.Transparent,
                                0.55f to Color(0xFFE8B878).copy(alpha = 0.045f * slopeBoost),
                                0.88f to Color(0xFFF2CE96).copy(alpha = 0.115f * slopeBoost),
                                1.00f to Color(0xFFF6D8A6).copy(alpha = 0.14f * slopeBoost)
                            )
                        } else {
                            arrayOf(
                                0.00f to Color.Transparent,
                                0.50f to Color(0xFFFFF5E2).copy(alpha = 0.10f * slopeBoost),
                                0.85f to Color(0xFFFFF8EA).copy(alpha = 0.30f * slopeBoost),
                                1.00f to Color(0xFFFFFBF0).copy(alpha = 0.36f * slopeBoost)
                            )
                        },
                        startY = innerBottom - slopeH,
                        endY = innerBottom
                    ),
                    topLeft = Offset(innerLeft, innerBottom - slopeH),
                    size = Size(innerW, slopeH)
                )
            }

            // 7. Inner chamfer of the glass seat: continuous soft gradient ring (shadowed top wall -> lit bottom lip)
            val seatInset = 0.55.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x66403A30).copy(alpha = if (palette.isDark) 0.62f else 0.30f),
                        0.18f to Color(0x3A403A30).copy(alpha = if (palette.isDark) 0.40f else 0.12f),
                        0.42f to Color.Transparent,
                        0.70f to Color.Transparent,
                        0.90f to Color(0x554A4842).copy(alpha = if (palette.isDark) 0.08f else 0.08f),
                        1.00f to Color(0x664A4842).copy(alpha = if (palette.isDark) 0.14f else 0.18f)
                    ),
                    startY = innerTop,
                    endY = innerBottom
                ),
                topLeft = Offset(innerLeft + seatInset, innerTop + seatInset),
                size = Size(innerW - seatInset * 2, innerH - seatInset * 2),
                cornerRadius = CornerRadius(innerCorner - seatInset, innerCorner - seatInset),
                style = Stroke(width = 1.15.dp.toPx())
            )

            // 8. Cover-glass edge ring — the polished rim of the glass catching the softbox all
            //    the way around: a bright arc across the top-left, a quieter return at the
            //    bottom-right, plus a thinner inner hairline that reads as the glass thickness.
            //    Drawn last so it sits on the glass itself, above the seat chamfer.
            clipPath(cavityPath) {
                val ringAtt = 1f - 0.42f * warmGlow
                val ringW = 1.6.dp.toPx()
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFFFFDF8).copy(alpha = (if (palette.isDark) 0.16f else 0.24f) * ringAtt),
                            0.14f to Color(0xFFFFFCF6).copy(alpha = (if (palette.isDark) 0.07f else 0.10f) * ringAtt),
                            0.36f to Color(0xFFFFFBF4).copy(alpha = (if (palette.isDark) 0.020f else 0.030f) * ringAtt),
                            0.58f to Color(0xFFFFFBF4).copy(alpha = 0.014f * ringAtt),
                            0.84f to Color(0xFFFFFBF4).copy(alpha = (if (palette.isDark) 0.05f else 0.050f) * ringAtt),
                            1.00f to Color(0xFFFFFBF4).copy(alpha = (if (palette.isDark) 0.11f else 0.10f) * ringAtt)
                        ),
                        start = Offset(innerLeft, innerTop),
                        end = Offset(innerRight, innerBottom)
                    ),
                    topLeft = Offset(innerLeft + ringW * 0.5f, innerTop + ringW * 0.5f),
                    size = Size(innerW - ringW, innerH - ringW),
                    cornerRadius = CornerRadius(innerCorner - ringW * 0.5f, innerCorner - ringW * 0.5f),
                    style = Stroke(width = ringW)
                )
            }

        }
    }
}

/**
 * 预渲染视窗的静态丝印层（波段码 / MHz 小字 / 基线 / 101 根刻度 / 频率数字与蚀刻）
 * 到整窗尺寸的 ARGB 位图。坐标系与原 Canvas 完全一致（绝对像素坐标），
 * 指针、打点、进度弧等动态内容仍实时绘制。
 */
private fun renderSilkscreenBitmap(
    density: Density,
    widthPx: Int,
    heightPx: Int,
    scaleStartX: Float,
    scaleEndX: Float,
    scaleSpan: Float,
    labelsY: Float,
    baselineY: Float,
    dotsY: Float,
    bandLayout: TextLayoutResult,
    mhzLayout: TextLayoutResult,
    measuredLabels: List<Triple<Int, TextLayoutResult, TextLayoutResult>>,
    palette: PocketPalette,
    podcastFace: Boolean
): ImageBitmap {
    val bitmap = ImageBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1))
    val canvas = GraphicsCanvas(bitmap)
    CanvasDrawScope().draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(widthPx.toFloat(), heightPx.toFloat())
    ) {
        drawText(
            textLayoutResult = bandLayout,
            topLeft = Offset(scaleStartX, dotsY - 3.dp.toPx())
        )
        if (!podcastFace) {
            drawText(
                textLayoutResult = mhzLayout,
                topLeft = Offset(scaleEndX - mhzLayout.size.width + 2.dp.toPx(), dotsY - 4.dp.toPx())
            )
        }

        // Hairline silkscreen baseline with whisper light bounce underneath
        drawLine(
            color = Color.White.copy(alpha = if (palette.isDark) 0.06f else 0.55f),
            start = Offset(scaleStartX, baselineY + 0.7.dp.toPx()),
            end = Offset(scaleEndX, baselineY + 0.7.dp.toPx()),
            strokeWidth = 0.6.dp.toPx()
        )
        drawLine(
            color = palette.tickMinor.copy(alpha = 0.65f),
            start = Offset(scaleStartX, baselineY),
            end = Offset(scaleEndX, baselineY),
            strokeWidth = 0.75.dp.toPx()
        )

        // 101 silkscreened ticks across 88.0..108.0
        val totalSteps = 100
        for (i in 0..totalSteps) {
            val tx = scaleStartX + (i / totalSteps.toFloat()) * scaleSpan
            val isEvenMajor = (i % 10 == 0)
            val isOddMajor = (i % 5 == 0 && !isEvenMajor)
            val tickH = when {
                isEvenMajor -> 12.dp.toPx()
                isOddMajor -> 8.2.dp.toPx()
                else -> 5.2.dp.toPx()
            }
            val color = when {
                isEvenMajor -> palette.tickMajor
                isOddMajor -> palette.tickMajor.copy(alpha = 0.64f)
                else -> palette.tickMinor.copy(alpha = 0.85f)
            }
            drawLine(
                color = color,
                start = Offset(tx, baselineY - tickH),
                end = Offset(tx, baselineY),
                strokeWidth = if (isEvenMajor) 1.05.dp.toPx() else 0.72.dp.toPx(),
                cap = StrokeCap.Butt
            )
        }

        // Silkscreened frequency labels with ultra-subtle etch relief behind thick glass
        measuredLabels.forEachIndexed { _, (value, layout, etch) ->
            val lx = scaleStartX + ((value - PresetCatalog.MIN_FREQ) / PresetCatalog.FREQ_SPAN) * scaleSpan
            drawText(
                textLayoutResult = etch,
                topLeft = Offset(lx - etch.size.width * 0.5f, labelsY + 0.45.dp.toPx())
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(lx - layout.size.width * 0.5f, labelsY)
            )
        }
    }
    return bitmap
}
