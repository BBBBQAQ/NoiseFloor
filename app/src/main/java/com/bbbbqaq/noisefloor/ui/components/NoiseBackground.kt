package com.bbbbqaq.noisefloor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette

/**
 * Full-bleed matte porcelain/anodized chassis surface illuminated by an overhead
 * diffused upper-left studio softbox, layered with our pre-baked multi-octave ceramic grain.
 */
@Composable
fun MatteGrainSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalPocketPalette.current
    val materials = LocalPocketMaterials.current

    val grainBrush = remember(materials.ceramicGrainTile) {
        ShaderBrush(
            ImageShader(
                image = materials.ceramicGrainTile,
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated
            )
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle vertical ambient chassis illumination falloff
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.bgTop, palette.bgMid, palette.bgBottom),
                    startY = 0f,
                    endY = size.height
                )
            )
            // Soft overhead upper-left studio softbox dome around the dial centerpiece
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (palette.isDark) 0.036f else 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.36f, size.height * 0.24f),
                    radius = size.maxDimension * 0.58f
                )
            )
            // Faint bottom-edge grounded studio vignette
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = if (palette.isDark) 0.20f else 0.026f)
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.maxDimension * 0.72f
                )
            )
            // Pre-baked smooth mineral ceramic grain tile
            drawRect(brush = grainBrush)
        }
        content()
    }
}
