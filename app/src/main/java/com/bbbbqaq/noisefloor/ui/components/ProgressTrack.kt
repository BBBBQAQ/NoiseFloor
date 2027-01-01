package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlin.math.roundToInt

/**
 * Carved recessed progress groove with inner top AO shadow, lower ceramic bounce rim,
 * cylindrical coral enamel fill, and a pre-baked spherical coral bead thumb casting
 * a soft warm coral shadow onto the chassis below.
 */
@Composable
fun ProgressTrack(
    progress: Float,
    bookmarkPositions: List<Float>,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnFinish by rememberUpdatedState(onSeekFinished)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .semantics {
                contentDescription = "播放进度"
                progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
                // TalkBack 上下滑动调节进度
                setProgress { value ->
                    currentOnSeek(value.coerceIn(0f, 1f))
                    currentOnFinish()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    currentOnSeek((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                    currentOnFinish()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentOnSeek((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                    },
                    onDragEnd = { currentOnFinish() },
                    onDragCancel = { currentOnFinish() }
                )
            }
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        val thumbDiameter = 15.dp.toPx()
        val thumbR = thumbDiameter * 0.5f
        val trackH = 3.8.dp.toPx()
        val centerY = size.height * 0.56f
        val startX = thumbR
        val endX = (size.width - thumbR).coerceAtLeast(startX + 1f)
        val span = endX - startX
        val thumbX = startX + clamped * span
        val cr = CornerRadius(trackH * 0.5f, trackH * 0.5f)
        val topY = centerY - trackH * 0.5f

        // Bottom specular bounce highlight below the carved groove
        drawRoundRect(
            color = palette.trackBottomBounce,
            topLeft = Offset(startX, topY + 0.75.dp.toPx()),
            size = Size(span, trackH),
            cornerRadius = cr
        )
        // Recessed groove fill
        drawRoundRect(
            color = palette.trackBg,
            topLeft = Offset(startX, topY),
            size = Size(span, trackH),
            cornerRadius = cr
        )
        // Top inner wall AO shadow inside groove
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(palette.trackTopShadow, Color.Transparent),
                startY = topY,
                endY = topY + trackH * 0.68f
            ),
            topLeft = Offset(startX, topY),
            size = Size(span, trackH * 0.68f),
            cornerRadius = cr
        )

        // Small bookmark indicator dots above track
        bookmarkPositions.forEach { bmRatio ->
            val bx = startX + bmRatio.coerceIn(0f, 1f) * span
            drawCircle(
                color = palette.coral.copy(alpha = 0.45f),
                radius = 1.6.dp.toPx(),
                center = Offset(bx, centerY - 8.5.dp.toPx())
            )
        }

        // Matte coral enamel active progress bar: a quiet top-lit fall-off instead of a
        // glossy cylinder, so the fill reads as a painted groove matching the keycaps.
        if (thumbX > startX) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFD9856A), palette.coral, palette.coralDeep),
                    startY = topY,
                    endY = topY + trackH
                ),
                topLeft = Offset(startX, topY),
                size = Size(thumbX - startX, trackH),
                cornerRadius = cr
            )
        }

        // Warm tinted soft cast shadow sprite under the coral bead
        val shadowD = (thumbDiameter * 2.25f).roundToInt()
        drawImage(
            image = materials.coralBeadShadow,
            dstOffset = IntOffset((thumbX - shadowD * 0.5f).roundToInt(), (centerY - shadowD * 0.5f).roundToInt()),
            dstSize = IntSize(shadowD, shadowD),
            filterQuality = FilterQuality.High
        )
        // Pre-baked plano-convex coral ceramic disc (same family as the transport keys)
        val beadD = thumbDiameter.roundToInt()
        drawImage(
            image = materials.coralBeadThumb,
            dstOffset = IntOffset((thumbX - beadD * 0.5f).roundToInt(), (centerY - beadD * 0.5f).roundToInt()),
            dstSize = IntSize(beadD, beadD),
            filterQuality = FilterQuality.High
        )
        // Hairline pressed edge: invisible at the top, settling in along the lower lip
        drawCircle(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFB74A28).copy(alpha = 0.000f),
                    0.48f to Color(0xFFA63F1E).copy(alpha = if (palette.isDark) 0.080f else 0.055f),
                    1.00f to Color(0xFF8E3417).copy(alpha = if (palette.isDark) 0.200f else 0.160f)
                ),
                startY = centerY - thumbR,
                endY = centerY + thumbR
            ),
            radius = thumbR - 0.35.dp.toPx(),
            center = Offset(thumbX, centerY),
            style = Stroke(width = 0.7.dp.toPx())
        )
    }
}
