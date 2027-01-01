package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.PresetCatalog
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Symmetrical studio-lit micro rotary knobs powered by pre-baked procedural sprites:
 * - Left VOLUME dial: ceramic dome sprite + soft blurred shadow + normal-lit concave dot
 * - Right TUNING dial: CNC lathe-turned brushed aluminum sprite with FIXED upper-left
 *   anisotropic sheen (metallic reflection NEVER spins when turning the knob!)
 */
@Composable
fun DualMicroKnobsRow(
    leftKnobRole: LeftKnobRole,
    leftValueNormalized: Float,
    frequency: Float,
    isMuted: Boolean,
    onLeftDragDelta: (Float) -> Unit,
    onLeftTap: () -> Unit,
    onRightDragFreqDelta: (Float) -> Unit,
    onRightDragStateChange: (Boolean) -> Unit,
    onRightLongPressRoam: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val currentOnLeftDelta by rememberUpdatedState(onLeftDragDelta)
    val currentOnLeftTap by rememberUpdatedState(onLeftTap)
    val currentOnRightDelta by rememberUpdatedState(onRightDragFreqDelta)
    val currentOnRightDragState by rememberUpdatedState(onRightDragStateChange)
    val currentOnLongPressRoam by rememberUpdatedState(onRightLongPressRoam)

    // TalkBack 标签：两个旋钮都是纯 Canvas + 拖动手势，没有可见文本以外的语义节点
    val leftKnobLabel = when (leftKnobRole) {
        LeftKnobRole.VOLUME ->
            if (isMuted) "音量旋钮，已静音"
            else "音量旋钮，当前 ${(leftValueNormalized.coerceIn(0f, 1f) * 100f).roundToInt()}%"
        LeftKnobRole.SLEEP_TIMER -> {
            val mins = (leftValueNormalized.coerceIn(0f, 1f) * 60f).roundToInt()
            if (mins > 0) "睡眠定时旋钮，当前 $mins 分钟" else "睡眠定时旋钮，未开启"
        }
        LeftKnobRole.SCRUB -> "播放进度微调旋钮"
    }
    val rightKnobLabel = "调频旋钮，当前 ${formatFreq(frequency)} MHz"
    val leftKnobTapLabel = when (leftKnobRole) {
        LeftKnobRole.VOLUME -> if (isMuted) "取消静音" else "静音"
        LeftKnobRole.SLEEP_TIMER -> "切换到下一个定时档位"
        LeftKnobRole.SCRUB -> "查看使用提示"
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left ceramic micro knob
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clearAndSetSemantics {
                    contentDescription = leftKnobLabel
                    role = Role.Button
                    onClick(label = leftKnobTapLabel) {
                        currentOnLeftTap()
                        true
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { currentOnLeftTap() }) }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        currentOnLeftDelta((-dragAmount.y + dragAmount.x * 0.45f) / 140f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.size(25.dp)) {
                val knobSize = size.minDimension
                val shadowSize = (knobSize * 1.92f).roundToInt()
                val shadowOffset = ((knobSize - shadowSize) * 0.5f).roundToInt()
                drawImage(
                    image = materials.volumeKnobShadow,
                    dstOffset = IntOffset(shadowOffset, shadowOffset),
                    dstSize = IntSize(shadowSize, shadowSize),
                    filterQuality = FilterQuality.High
                )
                drawImage(
                    image = materials.volumeKnobFace,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.High
                )
                // Hairline outline ring: the small ceramic dial reads as a crisp inlaid disc
                val cc = Offset(size.width * 0.5f, size.height * 0.5f)
                val rimR = knobSize * 0.48f - 0.5.dp.toPx()
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFF8A867E).copy(alpha = if (palette.isDark) 0.24f else 0.16f),
                            0.35f to Color(0xFF86827A).copy(alpha = if (palette.isDark) 0.32f else 0.24f),
                            0.75f to Color(0xFF7E7A72).copy(alpha = if (palette.isDark) 0.38f else 0.35f),
                            1.00f to Color(0xFF76726A).copy(alpha = if (palette.isDark) 0.44f else 0.50f)
                        ),
                        startY = cc.y - rimR,
                        endY = cc.y + rimR
                    ),
                    radius = rimR,
                    center = cc,
                    style = Stroke(width = 1.0.dp.toPx())
                )

                // Rotating concave indicator dot lit by fixed upper-left studio light
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val r = knobSize * 0.48f
                val angleRad = ((-135f + leftValueNormalized.coerceIn(0f, 1f) * 270f) - 90f) * PI / 180.0
                val dotR = r * 0.52f
                val dx = c.x + (cos(angleRad) * dotR).toFloat()
                val dy = c.y + (sin(angleRad) * dotR).toFloat()
                val dotSize = 1.45.dp.toPx()

                if (isMuted && leftKnobRole == LeftKnobRole.VOLUME) {
                    drawCircle(color = palette.coral, radius = dotSize, center = Offset(dx, dy))
                } else {
                    // Concave pit: upper-left shadow wall + bottom-right bright bounce rim
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.50f), Color.White.copy(alpha = 0.30f)),
                            start = Offset(dx - dotSize, dy - dotSize),
                            end = Offset(dx + dotSize, dy + dotSize)
                        ),
                        radius = dotSize,
                        center = Offset(dx, dy)
                    )
                    drawCircle(
                        color = palette.inkSecondary.copy(alpha = 0.78f),
                        radius = dotSize * 0.60f,
                        center = Offset(dx, dy)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = leftKnobRole.label,
                color = palette.inkSecondary.copy(alpha = 0.84f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.9.sp
            )
        }

        // Right CNC brushed aluminum TUNING knob (reflection fixed!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clearAndSetSemantics {
                    contentDescription = rightKnobLabel
                    role = Role.Button
                    customActions = listOf(
                        CustomAccessibilityAction("漫游到下一档节目") {
                            currentOnLongPressRoam()
                            true
                        }
                    )
                }
                .pointerInput(Unit) { detectTapGestures(onLongPress = { currentOnLongPressRoam() }) }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { currentOnRightDragState(true) },
                        onDragEnd = { currentOnRightDragState(false) },
                        onDragCancel = { currentOnRightDragState(false) },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            currentOnRightDelta((dragAmount.x * 0.65f - dragAmount.y * 0.85f) * 0.045f)
                        }
                    )
                }
        ) {
            Text(
                text = "TUNING",
                color = palette.inkSecondary.copy(alpha = 0.84f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.9.sp
            )
            Spacer(modifier = Modifier.width(10.dp))

            val ratio = ((frequency - PresetCatalog.MIN_FREQ) / PresetCatalog.FREQ_SPAN).coerceIn(0f, 1f)
            Canvas(modifier = Modifier.size(48.dp)) {
                val knobSize = size.minDimension
                val shadowSize = (knobSize * 1.98f).roundToInt()
                val shadowOffset = ((knobSize - shadowSize) * 0.5f).roundToInt()

                // Dual-layer blurred Gaussian AO + offset cast shadow sprite
                drawImage(
                    image = materials.tuningKnobShadow,
                    dstOffset = IntOffset(shadowOffset, shadowOffset),
                    dstSize = IntSize(shadowSize, shadowSize),
                    filterQuality = FilterQuality.High
                )
                // High-res CNC lathe-turned brushed aluminum sprite (fixed world lighting!)
                drawImage(
                    image = materials.tuningKnobFace,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.High
                )
                // Fine machined outline ring around the spun-aluminium dial
                val ringC = Offset(size.width * 0.5f, size.height * 0.5f)
                val ringR = knobSize * 0.485f - 0.5.dp.toPx()
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFF6B6862).copy(alpha = if (palette.isDark) 0.36f else 0.28f),
                            0.40f to Color(0xFF615E58).copy(alpha = if (palette.isDark) 0.44f else 0.36f),
                            0.78f to Color(0xFF58554F).copy(alpha = if (palette.isDark) 0.46f else 0.42f),
                            1.00f to Color(0xFF4E4B45).copy(alpha = if (palette.isDark) 0.50f else 0.56f)
                        ),
                        startY = ringC.y - ringR,
                        endY = ringC.y + ringR
                    ),
                    radius = ringR,
                    center = ringC,
                    style = Stroke(width = 1.1.dp.toPx())
                )

                // Orbiting machined concave dimple (internal pit light stays locked to upper-left!)
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                val r = knobSize * 0.485f
                val angleRad = ((ratio * 1080f) - 90f) * PI / 180.0
                val notchR = r * 0.58f
                val nx = c.x + (cos(angleRad) * notchR).toFloat()
                val ny = c.y + (sin(angleRad) * notchR).toFloat()
                val dimpleR = 1.75.dp.toPx()

                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (palette.isDark) 0.72f else 0.34f),
                            Color.White.copy(alpha = if (palette.isDark) 0.24f else 0.66f)
                        ),
                        start = Offset(nx - dimpleR, ny - dimpleR),
                        end = Offset(nx + dimpleR, ny + dimpleR)
                    ),
                    radius = dimpleR,
                    center = Offset(nx, ny)
                )
                drawCircle(
                    color = Color.Black.copy(alpha = if (palette.isDark) 0.32f else 0.14f),
                    radius = dimpleR * 0.58f,
                    center = Offset(nx - 0.15.dp.toPx(), ny - 0.15.dp.toPx())
                )
            }
        }
    }
}
