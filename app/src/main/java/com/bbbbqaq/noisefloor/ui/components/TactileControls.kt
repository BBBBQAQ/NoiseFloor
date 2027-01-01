package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.formatSpeed
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlin.math.roundToInt

/**
 * Symmetric 5-key tactile control deck rendered with baked normal-mapped sprites
 * and analytical soft Gaussian cast shadows (plus colored warm coral bounce light
 * under the center pause key!).
 */
@Composable
fun TactileControlRow(
    isPlaying: Boolean,
    isBookmarkedNearby: Boolean,
    speed: Float,
    enabled: Boolean = true,
    onBookmarkClick: () -> Unit,
    onSeekBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekForward: () -> Unit,
    onCycleSpeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val inkAlpha = if (enabled) 1f else 0.38f
    // 浅色白瓷键面上的图标文字不顶到最黑，往暖灰方向收一档，柔和些也仍清晰
    val glyphColor = if (palette.isDark) palette.inkPrimary else lerp(palette.inkPrimary, palette.inkSecondary, 0.55f)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SecondaryTactileButton(
            onClick = onBookmarkClick,
            label = if (isBookmarkedNearby) "移除书签" else "添加书签",
            enabled = enabled
        ) {
            BookmarkIcon(
                filled = isBookmarkedNearby,
                tint = if (isBookmarkedNearby) palette.coral else glyphColor
            )
        }
        SecondaryTactileButton(onClick = onSeekBack, label = "后退 15 秒", enabled = enabled) {
            EmbossedLabel(
                text = "-15s",
                color = glyphColor.copy(alpha = inkAlpha),
                fontSize = 14.sp
            )
        }
        PrimaryCoralPlayButton(isPlaying = isPlaying, onClick = onPlayPause, enabled = enabled)
        SecondaryTactileButton(onClick = onSeekForward, label = "前进 30 秒", enabled = enabled) {
            EmbossedLabel(
                text = "+30s",
                color = glyphColor.copy(alpha = inkAlpha),
                fontSize = 14.sp
            )
        }
        SecondaryTactileButton(
            onClick = onCycleSpeed,
            label = "播放速度 ${formatSpeed(speed)}，点按切换",
            enabled = enabled
        ) {
            EmbossedLabel(
                text = formatSpeed(speed),
                color = glyphColor.copy(alpha = inkAlpha),
                fontSize = 13.5.sp
            )
        }
    }
}

/**
 * 键帽上的图标字：直接平印在瓷面上，不加任何偏移投影或高光，
 * 避免出现「浮在按钮表面」的贴片感。
 */
@Composable
private fun EmbossedLabel(
    text: String,
    color: Color,
    fontSize: TextUnit
) {
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.3).sp
    )
}

/**
 * Live-radio deck: the same porcelain keys as [TactileControlRow], reduced to
 * previous station / play-pause / next station — seek and speed have no meaning
 * on a live stream, so those two keys are simply not shown.
 */
@Composable
fun RadioControlRow(
    isPlaying: Boolean,
    enabled: Boolean = true,
    onPrevStation: () -> Unit,
    onPlayPause: () -> Unit,
    onNextStation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalPocketPalette.current
    val inkAlpha = if (enabled) 1f else 0.38f
    val glyphColor = if (palette.isDark) palette.inkPrimary else lerp(palette.inkPrimary, palette.inkSecondary, 0.55f)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(44.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SecondaryTactileButton(onClick = onPrevStation, label = "上一台", enabled = enabled) {
            StationSkipGlyph(previous = true, tint = glyphColor.copy(alpha = inkAlpha))
        }
        PrimaryCoralPlayButton(isPlaying = isPlaying, onClick = onPlayPause, enabled = enabled)
        SecondaryTactileButton(onClick = onNextStation, label = "下一台", enabled = enabled) {
            StationSkipGlyph(previous = false, tint = glyphColor.copy(alpha = inkAlpha))
        }
    }
}

@Composable
private fun StationSkipGlyph(previous: Boolean, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = this.size.width
        val h = this.size.height
        val top = h * 0.20f
        val bottom = h * 0.80f
        val mid = h * 0.50f
        val triW = w * 0.34f
        val gap = w * 0.08f
        // 双三角作为整体在画布内水平居中，左右两键盖内图标视觉重心一致
        val startX = (w - (triW * 2f + gap)) * 0.5f

        fun triangle(left: Float, pointLeft: Boolean): Path = Path().apply {
            if (pointLeft) {
                moveTo(left + triW, top)
                lineTo(left, mid)
                lineTo(left + triW, bottom)
            } else {
                moveTo(left, top)
                lineTo(left + triW, mid)
                lineTo(left, bottom)
            }
            close()
        }
        val p1 = triangle(startX, previous)
        val p2 = triangle(startX + triW + gap, previous)
        // 平印图标：单层纯色，不加偏移投影/高光，避免「浮起」
        drawPath(p1, tint)
        drawPath(p2, tint)
    }
}

@Composable
private fun SecondaryTactileButton(
    onClick: () -> Unit,
    label: String,
    size: Dp = 50.dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "secScale"
    )
    val pressDropY by animateDpAsState(
        targetValue = if (pressed) 1.4.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessHigh),
        label = "secDropY"
    )

    Box(
        modifier = Modifier
            .size(size)
            .offset(y = pressDropY)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.42f
            }
            .drawBehind {
                val capPx = this.size.minDimension
                val shadowD = (capPx * 1.84f).roundToInt()
                val shadowOff = ((capPx - shadowD) * 0.5f).roundToInt()
                val shadowSprite = if (pressed) materials.secondaryButtonShadowPressed else materials.secondaryButtonShadow

                // True Gaussian blurred dual-layer AO + directional shadow sprite
                drawImage(
                    image = shadowSprite,
                    dstOffset = IntOffset(shadowOff, shadowOff),
                    dstSize = IntSize(shadowD, shadowD),
                    filterQuality = FilterQuality.High
                )
                // Normal-mapped sculpted porcelain keycap sprite
                drawImage(
                    image = materials.secondaryButtonCap,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                    filterQuality = FilterQuality.High
                )
                // Hairline outline: quiet warm-gray rim, a touch heavier along the shaded lower lip
                val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
                val rimR = capPx * 0.5f - 0.5.dp.toPx()
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFF8A867E).copy(alpha = 0.000f),
                            0.30f to Color(0xFF86827A).copy(alpha = if (palette.isDark) 0.020f else 0.024f),
                            0.72f to Color(0xFF807C74).copy(alpha = if (palette.isDark) 0.110f else 0.100f),
                            1.00f to Color(0xFF7A766E).copy(alpha = if (palette.isDark) 0.210f else 0.235f)
                        ),
                        startY = c.y - rimR,
                        endY = c.y + rimR
                    ),
                    radius = rimR,
                    center = c,
                    style = Stroke(width = 0.75.dp.toPx())
                )
                // Subtle physical dimming when depressed into the chassis
                if (pressed) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.025f),
                        radius = capPx * 0.485f,
                        center = c
                    )
                }
            }
            .clip(CircleShape)
            // 外层合并语义：contentDescription / role / onClick 与键面文字收进同一个无障碍节点，
            // 内部 clickable 只负责触摸与按压反馈；不合并时 TalkBack 会把描述与点击拆成父子两个节点。
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick(label = label) {
                        onClick()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PrimaryCoralPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 56.dp
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessHigh),
        label = "priScale"
    )
    val pressDropY by animateDpAsState(
        targetValue = if (pressed) 1.8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessHigh),
        label = "priDropY"
    )

    val label = if (isPlaying) "暂停" else "播放"

    Box(
        modifier = Modifier
            .size(size)
            .offset(y = pressDropY)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.42f
            }
            .drawBehind {
                val capPx = this.size.minDimension
                val shadowD = (capPx * 1.86f).roundToInt()
                val shadowOff = ((capPx - shadowD) * 0.5f).roundToInt()
                val shadowSprite = if (pressed) materials.primaryButtonShadowPressed else materials.primaryButtonShadow

                // Warm coral-tinted bounce shadow + tight contact AO beneath the dish key
                drawImage(
                    image = shadowSprite,
                    dstOffset = IntOffset(shadowOff, shadowOff),
                    dstSize = IntSize(shadowD, shadowD),
                    filterQuality = FilterQuality.High
                )
                // Normal-mapped concave-dish coral resin keycap sprite
                drawImage(
                    image = materials.primaryButtonDish,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                    filterQuality = FilterQuality.High
                )
                // Fine pressed-edge ring where the matte coral rim rolls into its side wall
                val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color(0xFFB74A28).copy(alpha = 0.020f),
                            0.55f to Color(0xFFA63F1E).copy(alpha = if (palette.isDark) 0.080f else 0.070f),
                            1.00f to Color(0xFF8E3417).copy(alpha = if (palette.isDark) 0.200f else 0.160f)
                        ),
                        startY = c.y - capPx * 0.5f,
                        endY = c.y + capPx * 0.5f
                    ),
                    radius = capPx * 0.5f - 0.5.dp.toPx(),
                    center = c,
                    style = Stroke(width = 0.95.dp.toPx())
                )
                if (pressed) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.032f),
                        radius = capPx * 0.485f,
                        center = c
                    )
                }
            }
            .clip(CircleShape)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick(label = label) {
                        onClick()
                        true
                    }
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            // 珊瑚键上的白色图标：单层平白，不加任何偏移投影/内阴影，
            // 保持印刷般的平贴感，不做成凸起的浮标。
            val glyphColor = Color(0xFFFFFCF8)
            if (isPlaying) {
                val barW = 4.6.dp.toPx()
                val barH = 14.dp.toPx()
                val gap = 5.6.dp.toPx()
                val top = (this.size.height - barH) * 0.5f
                val left1 = this.size.width * 0.5f - gap * 0.5f - barW
                val left2 = this.size.width * 0.5f + gap * 0.5f
                val cr = CornerRadius(1.7.dp.toPx(), 1.7.dp.toPx())
                for (left in listOf(left1, left2)) {
                    drawRoundRect(
                        color = glyphColor,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = cr
                    )
                }
            } else {
                val w = this.size.width
                val h = this.size.height
                val playPath = Path().apply {
                    moveTo(w * 0.25f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.50f)
                    lineTo(w * 0.25f, h * 0.86f)
                    close()
                }
                drawPath(playPath, glyphColor)
            }
        }
    }
}

/**
 * Top-bar icon control (back / menu). Deliberately restrained: no keycap, no cast shadow and
 * no outline — just the glyph on the chassis, with a quiet press scale and a barely-there
 * ink halo for feedback. The hardware identity stays in the dial and transport deck.
 */
@Composable
fun HeaderIconKey(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    content: @Composable () -> Unit
) {
    val palette = LocalPocketPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessHigh),
        label = "hdrIconScale"
    )
    val inkAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.055f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "hdrInkTint"
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                if (inkAlpha > 0.001f) {
                    drawCircle(
                        color = palette.inkPrimary.copy(alpha = inkAlpha),
                        radius = this.size.minDimension * 0.5f
                    )
                }
            }
            .clip(CircleShape)
            .clearAndSetSemantics {
                this.contentDescription = contentDescription
                role = Role.Button
                onClick(label = contentDescription) {
                    onClick()
                    true
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Band switcher. Intentionally quiet: a flush, low-contrast capsule that sits in the chassis
 * rather than on top of it — matte fill, faint top inner shade and a single bottom bounce
 * hairline. No cast shadow, no outline ring, no travel; only a slight press dim.
 * Quiet by design: no cast outline ring and no travel, only a slight press dim.
 * Dark theme: flush recessed chip (matte fill + top inner shade + bottom bounce hairline).
 * Light theme: engine-baked satin porcelain pillow with a very low two-layer contact shadow,
 * so the capsule carries real material response on the bright chassis instead of a flat gradient.
 */
@Composable
fun TactilePill(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
        label = "pillScale"
    )
    val pressDim by animateFloatAsState(
        targetValue = if (pressed) 0.045f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "pillDim"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val w = this.size.width
                val h = this.size.height
                val cr = CornerRadius(h * 0.5f, h * 0.5f)

                if (palette.isDark) {
                    // Dark: flush recessed chip — matte fill, deep top inner shade, and a
                    // whisper-thin bottom bounce hairline kept inside the silhouette.
                    drawRoundRect(
                        color = palette.capsuleBg,
                        topLeft = Offset.Zero,
                        size = this.size,
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(palette.capsuleTopShade, Color.Transparent),
                            startY = 0f,
                            endY = h * 0.62f
                        ),
                        topLeft = Offset.Zero,
                        size = this.size,
                        cornerRadius = cr
                    )
                    val rimW = 0.65.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, palette.capsuleBottomRim),
                            startY = h * 0.48f,
                            endY = h
                        ),
                        topLeft = Offset(rimW * 0.5f, rimW * 0.5f),
                        size = Size(w - rimW, h - rimW),
                        cornerRadius = CornerRadius((h - rimW) * 0.5f, (h - rimW) * 0.5f),
                        style = Stroke(width = rimW)
                    )
                } else {
                    // Light: the flat gradient read too weightless on the bright chassis, so the
                    // pill uses the engine-baked satin porcelain capsule — same studio key/fill/
                    // bounce rig as the body — and a very low two-layer contact shadow. The
                    // sprite is 9-sliced (left cap / straight run / right cap) so the rolled
                    // shoulder keeps its true radius at any label width.
                    val shadow = materials.bandPillShadow
                    val shExt = 1f / 0.72f
                    val sw = w * shExt
                    val sh = h * shExt
                    drawImage(
                        image = shadow,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(shadow.width, shadow.height),
                        dstOffset = IntOffset(
                            ((w - sw) * 0.5f).roundToInt(),
                            ((h - sh) * 0.5f + 0.6.dp.toPx()).roundToInt()
                        ),
                        dstSize = IntSize(
                            sw.roundToInt().coerceAtLeast(1),
                            sh.roundToInt().coerceAtLeast(1)
                        ),
                        filterQuality = FilterQuality.High
                    )
                    val pill = materials.bandPill
                    val pw = pill.width
                    val ph = pill.height
                    val capSrc = ph / 2
                    val wi = w.roundToInt()
                    val hi = h.roundToInt()
                    val capDst = (hi / 2).coerceAtMost(wi / 2)
                    drawImage(
                        image = pill,
                        srcOffset = IntOffset(0, 0),
                        srcSize = IntSize(capSrc, ph),
                        dstOffset = IntOffset(0, 0),
                        dstSize = IntSize(capDst, hi),
                        filterQuality = FilterQuality.High
                    )
                    drawImage(
                        image = pill,
                        srcOffset = IntOffset(capSrc, 0),
                        srcSize = IntSize(pw - capSrc * 2, ph),
                        dstOffset = IntOffset(capDst, 0),
                        dstSize = IntSize((wi - capDst * 2).coerceAtLeast(1), hi),
                        filterQuality = FilterQuality.High
                    )
                    drawImage(
                        image = pill,
                        srcOffset = IntOffset(pw - capSrc, 0),
                        srcSize = IntSize(capSrc, ph),
                        dstOffset = IntOffset(wi - capDst, 0),
                        dstSize = IntSize(capDst, hi),
                        filterQuality = FilterQuality.High
                    )
                }

                if (pressDim > 0.001f) {
                    drawRoundRect(
                        color = palette.inkPrimary.copy(alpha = pressDim),
                        topLeft = Offset.Zero,
                        size = this.size,
                        cornerRadius = cr
                    )
                }
            }
            .clip(RoundedCornerShape(50))
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick(label = label) {
                    onClick()
                    true
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun BookmarkIcon(filled: Boolean, tint: Color) {
    Canvas(modifier = Modifier.size(23.dp)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.14f)
            lineTo(w * 0.80f, h * 0.14f)
            lineTo(w * 0.80f, h * 0.86f)
            lineTo(w * 0.50f, h * 0.67f)
            lineTo(w * 0.20f, h * 0.86f)
            close()
        }
        val outline = Stroke(width = 1.7.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
        // 平印图标：单层纯色
        if (filled) {
            drawPath(path = path, color = tint)
        } else {
            drawPath(path = path, color = tint, style = outline)
        }
    }
}
