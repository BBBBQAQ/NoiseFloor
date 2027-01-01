package com.bbbbqaq.noisefloor.ui.materials

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Baked procedural studio-lighting textures and analytical Gaussian soft shadows.
 * Inspired by classic Smartisan OS / Octane-baked hardware sprites:
 * - Single consistent upper-left diffused studio key light (-0.36, -0.74, 0.57)
 * - Soft lower-right warm/cool bounce fill
 * - Triangular 1-LSB dithering to eliminate 8-bit gradient banding on OLED/LCD displays
 * - Zero external PNG assets, 100% consistent across Android API 26..35 GPUs.
 */
@Immutable
data class PocketMaterialPack(
    val isDark: Boolean,
    val ceramicGrainTile: ImageBitmap,
    val tuningKnobFace: ImageBitmap,
    val tuningKnobShadow: ImageBitmap,
    val volumeKnobFace: ImageBitmap,
    val volumeKnobShadow: ImageBitmap,
    val primaryButtonDish: ImageBitmap,
    val primaryButtonShadow: ImageBitmap,
    val primaryButtonShadowPressed: ImageBitmap,
    val secondaryButtonCap: ImageBitmap,
    val secondaryButtonShadow: ImageBitmap,
    val secondaryButtonShadowPressed: ImageBitmap,
    val coralBeadThumb: ImageBitmap,
    val coralBeadShadow: ImageBitmap,
    val grillePitDot: ImageBitmap,
    val dialInnerAO: ImageBitmap,
    val dialBezel: ImageBitmap,
    val bandPill: ImageBitmap,
    val bandPillShadow: ImageBitmap
)

val LocalPocketMaterials = staticCompositionLocalOf<PocketMaterialPack> {
    error("PocketMaterialPack not provided")
}

object OpticalMaterialEngine {

    // Normalized fixed upper-left studio softbox key light vector
    private val keyDir: FloatArray = normalize(-0.36f, -0.74f, 0.57f)
    private val fillDir: FloatArray = normalize(0.42f, 0.68f, 0.60f)
    private val halfKey: FloatArray = normalize(keyDir[0], keyDir[1], keyDir[2] + 1.0f)

    // 按浅/深两套主题缓存烘焙结果：主题切换只换引用，不再在主线程重跑逐像素烘焙
    private val packCache = arrayOfNulls<PocketMaterialPack>(2)
    private val baking = BooleanArray(2)
    private val packLock = Any()

    /** 取当前主题的材质包：已烘焙过直接命中缓存，否则同步烘焙一次 */
    fun cachedPack(isDark: Boolean): PocketMaterialPack {
        val idx = if (isDark) 1 else 0
        synchronized(packLock) { packCache[idx]?.let { return it } }
        val baked = bakePack(isDark)
        synchronized(packLock) { packCache[idx] = baked }
        return baked
    }

    /** 在后台线程预热另一套主题的材质包，切换主题时不再卡顿 */
    fun prewarm(isDark: Boolean) {
        val idx = if (isDark) 1 else 0
        synchronized(packLock) {
            if (packCache[idx] != null || baking[idx]) return
            baking[idx] = true
        }
        try {
            val baked = bakePack(isDark)
            synchronized(packLock) {
                packCache[idx] = baked
                baking[idx] = false
            }
        } catch (_: Throwable) {
            synchronized(packLock) { baking[idx] = false }
        }
    }

    fun bakePack(isDark: Boolean): PocketMaterialPack {
        return PocketMaterialPack(
            isDark = isDark,
            ceramicGrainTile = bakeCeramicGrainTile(size = 192, isDark = isDark),
            tuningKnobFace = bakeBrushedAluminumKnob(size = 256, isDark = isDark),
            tuningKnobShadow = bakeSoftCircularShadow(
                size = 256,
                coreRadiusNorm = 0.245f,
                aoSigma = 0.014f,
                aoAlpha = if (isDark) 0.22f else 0.058f,
                castSigma = 0.040f,
                castAlpha = if (isDark) 0.09f else 0.024f,
                offX = 0.008f,
                offY = 0.018f,
                r = 0, g = 0, b = 0
            ),
            volumeKnobFace = bakeCeramicMicroKnob(size = 160, isDark = isDark),
            volumeKnobShadow = bakeSoftCircularShadow(
                size = 160,
                coreRadiusNorm = 0.26f,
                aoSigma = 0.010f,
                aoAlpha = if (isDark) 0.24f else 0.082f,
                castSigma = 0.032f,
                castAlpha = if (isDark) 0.10f else 0.042f,
                offX = 0.003f,
                offY = 0.020f,
                r = 0, g = 0, b = 0
            ),
            primaryButtonDish = bakeCoralDishButton(size = 256, isDark = isDark),
            primaryButtonShadow = bakePrimaryCoralShadow(size = 256, pressed = false, isDark = isDark),
            primaryButtonShadowPressed = bakePrimaryCoralShadow(size = 256, pressed = true, isDark = isDark),
            secondaryButtonCap = bakePorcelainKeycap(size = 192, isDark = isDark),
            secondaryButtonShadow = bakeSoftCircularShadow(
                size = 192,
                coreRadiusNorm = if (isDark) 0.255f else 0.256f,
                aoSigma = 0.011f,
                aoAlpha = if (isDark) 0.21f else 0.072f,
                castSigma = if (isDark) 0.034f else 0.024f,
                castAlpha = if (isDark) 0.10f else 0.054f,
                offX = if (isDark) 0.003f else 0.003f,
                offY = if (isDark) 0.013f else 0.013f,
                r = if (isDark) 0 else 42,
                g = if (isDark) 0 else 36,
                b = if (isDark) 0 else 28
            ),
            secondaryButtonShadowPressed = bakeSoftCircularShadow(
                size = 192,
                coreRadiusNorm = 0.245f,
                aoSigma = 0.010f,
                aoAlpha = if (isDark) 0.24f else 0.086f,
                castSigma = 0.020f,
                castAlpha = if (isDark) 0.07f else 0.034f,
                offX = 0.002f,
                offY = 0.008f,
                r = if (isDark) 0 else 42,
                g = if (isDark) 0 else 36,
                b = if (isDark) 0 else 28
            ),
            coralBeadThumb = bakeCoralBead(size = 96),
            coralBeadShadow = bakeSoftCircularShadow(
                size = 96,
                coreRadiusNorm = 0.21f,
                aoSigma = 0.016f,
                aoAlpha = if (isDark) 0.24f else 0.105f,
                castSigma = if (isDark) 0.045f else 0.038f,
                castAlpha = if (isDark) 0.14f else 0.092f,
                offX = 0.004f,
                offY = if (isDark) 0.014f else 0.028f,
                r = 204, g = 92, b = 62
            ),
            grillePitDot = bakeGrillePitDot(size = 32, isDark = isDark),
            dialInnerAO = bakeRoundedRectInnerAO(
                w = 320,
                h = 112,
                cornerR = 0.092f,
                isDark = isDark
            ),
            dialBezel = bakeDialBezel(w = 1144, h = 296, isDark = isDark),
            bandPill = bakeBandPill(w = 560, h = 220, isDark = isDark),
            bandPillShadow = bakeCapsuleShadow(w = 256, h = 101, isDark = isDark)
        )
    }

    /**
     * SDF-baked machined aluminium bezel for the recessed dial window.
     * A rounded-rectangle revolved height profile (outer shoulder -> satin face -> inner
     * chamfer rolling down into the glass groove) is lit by the fixed studio rig, so every
     * highlight and shade obeys one light direction: lit upper-left shoulder, quiet lower
     * right, dark groove channel, lit lower inner chamfer. Micro grain + fine brushed lines
     * give the frame a tangible satin-anodised surface instead of a flat gradient.
     */
    private fun bakeDialBezel(w: Int, h: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(w * h)
        val aspect = w.toFloat() / h.toFloat()
        val rng = Random(5103)

        val halfW = aspect * 0.5f
        val halfH = 0.5f
        val inset = 0.0035f
        val rOut = 12.5f / 94f
        val rIn = 8.4f / 94f
        val frameT = 5.1f / 94f
        // Flush inlay, not a raised ring: the satin face is dead flat and sits a hair below
        // the chassis plane, so it generates NO lit top shoulder / dark bottom bevel at all
        // (that bevel pair is what reads as a protruding torus). The only modelled geometry
        // left is the inner wall rolling down into the glass, which shades light-correctly as
        // a well: dark upper wall, faintly lit lower lip. The outer boundary is closed by a
        // hairline shadow seam (edgeDark) rather than a highlight, and the outer cast shadow
        // is nearly eliminated so nothing suggests the ring stands proud of the shell.
        val rollW = 0.0170f
        val faceDepth = -0.14f
        val hw = halfW - inset
        val hh = halfH - inset

        val faceEnd = frameT - rollW
        fun profile(uIn: Float): Float {
            val u = uIn.coerceIn(0f, frameT)
            return when {
                // Flat satin band: the 0.0012 term is a whisper of crown, far too shallow to
                // catch a directional shoulder highlight (it only keeps the tone from banding).
                u < faceEnd -> faceDepth - 0.0012f * sin((u / faceEnd) * PI.toFloat())
                else -> {
                    val t = ((u - faceEnd) / rollW).coerceIn(0f, 1f)
                    val s = t * t * (3f - 2f * t)
                    faceDepth - 0.81f * s
                }
            }
        }

        // Secondary bounce from the bright chassis below the window
        val bounceDir = normalize(-0.18f, 0.60f, 0.78f)

        for (y in 0 until h) {
            val yn = y / (h - 1f) - 0.5f
            for (x in 0 until w) {
                val xn = (x / (w - 1f) - 0.5f) * aspect
                val dOut = sdRoundBox(xn, yn, hw, hh, rOut)
                val dIn = sdRoundBox(xn, yn, hw - frameT, hh - frameT, rIn)
                val insideOuter = -dOut
                val insideCavity = -dIn
                val idx = y * w + x

                if (insideOuter <= 0f || insideCavity > 0f) {
                    pixels[idx] = 0
                    continue
                }
                val aa = smoothstep(0f, if (isDark) 0.0020f else 0.0017f, insideOuter)
                val u = insideOuter

                // Numeric gradient of the outer SDF gives the outward unit normal
                val e = 0.0015f
                val gx = (sdRoundBox(xn + e, yn, hw, hh, rOut) - sdRoundBox(xn - e, yn, hw, hh, rOut)) / (2f * e)
                val gy = (sdRoundBox(xn, yn + e, hw, hh, rOut) - sdRoundBox(xn, yn - e, hw, hh, rOut)) / (2f * e)
                val gl = sqrt(gx * gx + gy * gy).coerceAtLeast(1e-4f)
                val ox = gx / gl
                val oy = gy / gl
                val ix = -ox
                val iy = -oy

                // Profile slope dh/du
                val du = 0.0012f
                val dh = (profile(u + du) - profile(u - du)) / (2f * du)

                // 3D normal in screen space: local basis = (inward, up)
                val nx = -dh * ix
                val ny = -dh * iy
                val nz = 1f
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                val NX = nx / nl
                val NY = ny / nl
                val NZ = nz / nl

                val ndl = max(0f, NX * keyDir[0] + NY * keyDir[1] + NZ * keyDir[2])
                val fill = max(0f, NX * fillDir[0] + NY * fillDir[1] + NZ * fillDir[2])
                val bounce = max(0f, NX * bounceDir[0] + NY * bounceDir[1] + NZ * bounceDir[2])
                val ndh = max(0f, NX * halfKey[0] + NY * halfKey[1] + NZ * halfKey[2])
                // Restrained satin glint only: a flush ring must not flash like a raised rim
                val spec = ndh.pow(24f) * (if (isDark) 0.085f else 0.060f) +
                    ndh.pow(5f) * (if (isDark) 0.040f else 0.020f)

                // Faint satin micro-sheen following the band; no stochastic per-pixel grain
                // (aliases into harsh speckle at 1dp≈2.6px) — only a sub-LSB dither.
                val brush = sin(u * 96f + 0.5f * sin(u * 27f)) * (if (isDark) 0.0034f else 0.0026f) +
                    sin(u * 39f + 1.9f) * (if (isDark) 0.0024f else 0.0018f)
                val grain = (rng.nextFloat() - rng.nextFloat()) * 0.0014f

                // Gentle top-to-bottom chassis falloff only: the rail reads as one continuous
                // part, so side-to-side modulation is dropped (it looked like a light leak).
                val macro = 1f - yn * (if (isDark) 0.085f else 0.030f)

                // Outer seam: hairline shadow hugging the ring perimeter. Light mode makes it
                // directional \u2014 the bottom/right lip keeps a readable seam (the inlay
                // boundary the user asked to keep crisp), while the top/left seam fades almost
                // to nothing, because an even dark outline all around is exactly what makes an
                // inlaid ring read as a separate raised part casting its own contour shadow.
                val seamStrength = if (isDark) {
                    0.34f
                } else {
                    // 浅色外缝：原来 0.34/0.64 配 0.0070（≈0.9px 的硬 1px 黑线），在亮底上
                    // 读成「把高光带硬裁了一圈」的刀口。改为更宽更缓的过渡（0.0125），峰值
                    // 降下来（顶/左右 0.30、底部 0.52 仍略重），收边仍在但不再是硬线。
                    0.16f + 0.28f * smoothstep(0.05f, 0.90f, oy)
                }
                val seamWidth = if (isDark) 0.0072f else 0.0125f
                val edgeDark = 1f - (1f - smoothstep(0f, seamWidth, u)) * seamStrength

                // Inner wall (u -> frameT) into the glass groove. Physically the upper wall faces
                // away from the key light (deep shade) while the lower wall faces up and catches
                // the chassis bounce, so light mode fades the roll shade toward the bottom lip
                // instead of darkening the whole ring uniformly (which smeared the bottom edge).
                val rollMask = smoothstep(frameT - rollW, frameT, u)
                val rollShade = if (isDark) {
                    1f - rollMask * 0.30f
                } else {
                    val upness = (-iy).coerceIn(-1f, 1f) // +1 lower wall, -1 upper wall
                    1f - rollMask * 0.40f * (0.55f - 0.25f * upness)
                }
                // Light ring is a flush inlay at the chassis plane: the satin band sits only a
                // gentle step below the ivory chassis (faint cool metal, ~12 levels) so the
                // frame is legible on all four sides without reading as a raised strip; the
                // crispness comes from the hairline seam and inner groove, not from tone weight.
                val flushLift = if (isDark) 0f else 0.088f
                // 浅色缎面在平面法线 (0,0,1) 上，ndl/fill/bounce 全是常数 → 整条环带只有一个亮度，
                // 像贴了条等亮的白胶带，边界立刻变成「高亮硬边」。给一层真实照度：
                // 沿环带左上→右下渐暗（along），横截面外缘亮→内缘收（across），让亮带成为
                // 连续过渡的金属面；深色档保持原值（其暗基色下这条带本来就看不出平）。
                val along = (yn + 0.5f) * 0.62f + (xn / aspect + 0.5f) * 0.38f
                val faceGrad = if (isDark) 1f else {
                    (1.012f - 0.075f * along) * (1.010f - 0.060f * (u / frameT).coerceIn(0f, 1f))
                }
                val shade = (0.560f + ndl * 0.305f + fill * 0.120f + bounce * 0.085f + flushLift) *
                    macro * edgeDark * rollShade * faceGrad
                val lr: Float
                val lg: Float
                val lb: Float
                if (isDark) {
                    // Faint brushed-steel rail: a restrained lift above the near-black chassis
                    // (~9 levels) so the frame is readable but stays flush with the shell.
                    lr = 0.168f; lg = 0.177f; lb = 0.201f
                } else {
                    // Cool-neutral satin metal, a touch darker than the warm ivory chassis: reads as
                    // a separate inlaid part by material tone, not by shadow or highlight.
                    lr = 0.936f; lg = 0.928f; lb = 0.912f
                }
                val rr = ((lr * shade + spec + grain + brush) * 255f).toInt().coerceIn(0, 255)
                val gg = ((lg * shade + spec + grain + brush) * 255f).toInt().coerceIn(0, 255)
                val bb = ((lb * shade + spec * 0.94f + grain + brush) * 255f).toInt().coerceIn(0, 255)
                val ca = (aa * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(ca, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, w, h)
    }

    /**
     * SDF-baked raised glazed-porcelain capsule for the top band switcher.
     * Full-round capsule ends with a rolled shoulder, quiet satin face and a soft lower
     * bounce lip, lit by the same studio rig as the rest of the hardware.
     */
    private fun bakeBandPill(w: Int, h: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(w * h)
        val aspect = w.toFloat() / h.toFloat()
        val rng = Random(7741)
        val halfW = aspect * 0.5f
        val halfH = 0.5f
        val inset = 0.004f
        val hw = halfW - inset
        val hh = halfH - inset
        val r = hh
        // Light keeps a shallower shoulder so the pill stays quiet on the bright chassis
        val rimW = if (isDark) 0.055f else 0.024f
        val bounceDir = normalize(-0.18f, 0.60f, 0.78f)

        fun profile(uIn: Float): Float {
            val u = uIn.coerceIn(0f, hh)
            return if (u < rimW) sin((u / rimW) * PI.toFloat() * 0.5f) else 1f
        }

        val baseR = if (isDark) 0.170f else 0.978f
        val baseG = if (isDark) 0.184f else 0.973f
        val baseB = if (isDark) 0.212f else 0.957f

        for (y in 0 until h) {
            val yn = y / (h - 1f) - 0.5f
            for (x in 0 until w) {
                val xn = (x / (w - 1f) - 0.5f) * aspect
                val dOut = sdRoundBox(xn, yn, hw, hh, r)
                val inside = -dOut
                val idx = y * w + x
                if (inside <= 0f) {
                    pixels[idx] = 0
                    continue
                }
                val aa = smoothstep(0f, 0.0035f, inside)
                val u = inside

                val e = 0.0022f
                val gx = (sdRoundBox(xn + e, yn, hw, hh, r) - sdRoundBox(xn - e, yn, hw, hh, r)) / (2f * e)
                val gy = (sdRoundBox(xn, yn + e, hw, hh, r) - sdRoundBox(xn, yn - e, hw, hh, r)) / (2f * e)
                val gl = sqrt(gx * gx + gy * gy).coerceAtLeast(1e-4f)
                val ix = -gx / gl
                val iy = -gy / gl

                val du = 0.0020f
                val dh = (profile(u + du) - profile(u - du)) / (2f * du)
                val nx = -dh * ix
                val ny = -dh * iy
                val nl = sqrt(nx * nx + ny * ny + 1f)
                val NX = nx / nl
                val NY = ny / nl
                val NZ = 1f / nl

                val ndl = max(0f, NX * keyDir[0] + NY * keyDir[1] + NZ * keyDir[2])
                val fill = max(0f, NX * fillDir[0] + NY * fillDir[1] + NZ * fillDir[2])
                val bounce = max(0f, NX * bounceDir[0] + NY * bounceDir[1] + NZ * bounceDir[2])
                val ndh = max(0f, NX * halfKey[0] + NY * halfKey[1] + NZ * halfKey[2])
                val spec = ndh.pow(16f) * (if (isDark) 0.030f else 0.013f) +
                    ndh.pow(44f) * (if (isDark) 0.012f else 0.005f)

                val macroY = 1f - yn * (if (isDark) 0.12f else 0.035f)
                val shade = (if (isDark) {
                    0.62f + ndl * 0.30f + fill * 0.10f + bounce * 0.06f
                } else {
                    0.880f + ndl * 0.085f + fill * 0.030f + bounce * 0.030f
                }) * macroY
                // Soft bounce lip catching chassis light along the bottom shoulder
                val bottomLip = (1f - smoothstep(0f, 0.075f, u)) * smoothstep(0.10f, 0.45f, yn) *
                    (if (isDark) 0.035f else 0.012f)
                val edgeDark = 1f - (1f - smoothstep(0f, 0.010f, u)) * (if (isDark) 0.18f else 0.026f)
                val dither = (rng.nextFloat() - rng.nextFloat()) * 0.0016f

                val rr = ((baseR * shade * edgeDark + spec + bottomLip + dither) * 255f).toInt().coerceIn(0, 255)
                val gg = ((baseG * shade * edgeDark + spec + bottomLip + dither) * 255f).toInt().coerceIn(0, 255)
                val bb = ((baseB * shade * edgeDark + spec * 0.96f + bottomLip + dither) * 255f).toInt().coerceIn(0, 255)
                val ca = (aa * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(ca, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, w, h)
    }

    /**
     * Analytical two-layer soft shadow for the capsule pill: tight contact AO plus a
     * downward-biased diffuse cast. Silhouette occupies 72% of the sprite so the caller
     * scales the sprite by 1/0.72 around the pill centre.
     */
    private fun bakeCapsuleShadow(w: Int, h: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(w * h)
        val aspect = w.toFloat() / h.toFloat()
        val hh = 0.36f
        val hw = hh * 2.545f
        val r = hh
        for (y in 0 until h) {
            val yn = y / (h - 1f) - 0.5f
            for (x in 0 until w) {
                val xn = (x / (w - 1f) - 0.5f) * aspect
                val dT = sdRoundBox(xn, yn - 0.020f, hw, hh, r)
                val dS = sdRoundBox(xn, yn - 0.062f, hw, hh, r)
                val outT = max(0f, dT)
                val outS = max(0f, dS)
                val edgeFade = smoothstep(0.50f, 0.46f, max(abs(xn) / aspect, abs(yn)))
                val aT = exp(-0.5f * (outT / 0.022f).pow(2f)) * (if (isDark) 0.30f else 0.010f)
                val aS = exp(-0.5f * (outS / 0.065f).pow(2f)) * (if (isDark) 0.18f else 0.008f)
                val a = (1f - (1f - aT) * (1f - aS)) * edgeFade
                pixels[y * w + x] = packArgb((a * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
            }
        }
        return toImageBitmap(pixels, w, h)
    }

    /**
     * Multi-octave smooth matte ceramic / archival paper micro-grain tile.
     * Three seamlessly wrapped value-noise octaves (mineral mottle -> fibre cloud -> fine tooth)
     * plus sparse fired-clay specks: enough surface life to kill sterile digital flatness while
     * staying well under the threshold where it would read as noise.
     */
    private fun bakeCeramicGrainTile(size: Int, isDark: Boolean): ImageBitmap {
        // Dark chassis stays a clean machined anodised surface: no mottled ceramic texture.
        if (isDark) return toImageBitmap(IntArray(size * size), size, size)
        val rng = Random(202601)

        fun valueLayer(cells: Int): FloatArray {
            val lattice = FloatArray(cells * cells) { rng.nextFloat() * 2f - 1f }
            val out = FloatArray(size * size)
            for (y in 0 until size) {
                val fy = y.toFloat() / size * cells
                val iy = fy.toInt()
                val y0 = iy % cells
                val y1 = (y0 + 1) % cells
                val ty = fy - iy
                val sy = ty * ty * (3f - 2f * ty)
                for (x in 0 until size) {
                    val fx = x.toFloat() / size * cells
                    val ix = fx.toInt()
                    val x0 = ix % cells
                    val x1 = (x0 + 1) % cells
                    val tx = fx - ix
                    val sx = tx * tx * (3f - 2f * tx)
                    val a = lattice[y0 * cells + x0]
                    val b = lattice[y0 * cells + x1]
                    val c = lattice[y1 * cells + x0]
                    val d = lattice[y1 * cells + x1]
                    val top = a + (b - a) * sx
                    val bottom = c + (d - c) * sx
                    out[y * size + x] = top + (bottom - top) * sy
                }
            }
            return out
        }

        val broad = valueLayer(8)
        val cloud = valueLayer(20)
        val tooth = valueLayer(48)

        // Near-white glazed surfaces only have headroom on the dark side, so pores carry the
        // texture while the bright speckle stays at whisper alpha (keeps the chassis mean stable).
        val lightMax = if (isDark) 24f else 22f
        val darkMax = if (isDark) 18f else 7.0f

        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            val fine = rng.nextFloat() * 2f - 1f
            val v = broad[i] * 0.20f + cloud[i] * 0.28f + tooth[i] * 0.29f + fine * 0.23f
            // Sparse fired-mineral pores
            if (rng.nextFloat() < 0.003f) {
                val a = (5f + rng.nextFloat() * 7f).toInt().coerceAtMost(16)
                pixels[i] = packArgb(a, 86, 74, 60)
                continue
            }
            pixels[i] = if (v >= 0f) {
                packArgb((v * lightMax).toInt().coerceIn(0, 26), 255, 252, 245)
            } else {
                packArgb((-v * darkMax).toInt().coerceIn(0, 14), 62, 54, 44)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * CNC lathe-turned brushed aluminum knob sprite.
     * Fixed anisotropic dual-lobe metallic reflection aligned to the upper-left studio light
     * stays completely stationary while only the small concave indicator pit rotates.
     */
    private fun bakeBrushedAluminumKnob(size: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val rng = Random(946)
        val center = (size - 1) * 0.5f
        val maxR = size * 0.485f
        val lightAng = atan2(keyDir[1], keyDir[0])

        // Radial lathe micro-grooves cached per radius bucket for crisp concentric lines
        val ringLut = FloatArray(1024) { idx ->
            val rf = idx / 1024f
            (
                0.44f * sin(rf * 170f) +
                    0.30f * sin(rf * 318f + 1.3f) +
                    0.18f * sin(rf * 510f + 2.9f) +
                    0.08f * (rng.nextFloat() * 2f - 1f)
                ) * 0.013f
        }

        for (y in 0 until size) {
            val dy = (y - center) / maxR
            for (x in 0 until size) {
                val dx = (x - center) / maxR
                val r = sqrt(dx * dx + dy * dy)
                if (r > 1.005f) {
                    pixels[y * size + x] = 0
                    continue
                }
                val edgeAA = smoothstep(1.005f, 0.985f, r)
                val theta = atan2(dy, dx)
                val diffAng = theta - lightAng

                // Smooth anisotropic brushed-metal bow-tie reflection
                val cos2 = cos(2f * diffAng)
                val cos2Shift = cos(2f * diffAng + 0.28f)
                val anisoSoft = 0.5f + 0.5f * cos2
                val anisoSharp = max(0f, 0.5f + 0.5f * cos2Shift).pow(2.8f)

                val keyDot = (dx * keyDir[0] + dy * keyDir[1]).coerceIn(-1f, 1f)
                val ringIdx = (r.coerceIn(0f, 0.999f) * 1023f).toInt()
                val groove = ringLut[ringIdx]

                // Very restrained micro-knurl subtle outer rim modulation
                val outerKnurlZone = smoothstep(0.92f, 0.985f, r) * (1f - smoothstep(0.985f, 1.0f, r))
                val knurl = sin(theta * 96f) * 0.016f * outerKnurlZone

                val baseLum = if (!isDark) {
                    val dish = -0.010f * (1f - (r / 0.88f).coerceIn(0f, 1f).pow(2f))
                    // Fine spun-metal fan wedges converging on the lathe centre
                    val fan = cos(6f * diffAng + 0.9f) * smoothstep(0.10f, 0.52f, r) * (1f - smoothstep(0.84f, 0.96f, r))
                    val sheen = 0.876f + 0.050f * keyDot + 0.072f * (anisoSoft - 0.5f) + 0.052f * anisoSharp + 0.030f * fan + groove + dish
                    // Precision 45-deg machined outer bevel chamfer
                    val bevelBand = smoothstep(0.855f, 0.915f, r) * (1f - smoothstep(0.955f, 0.995f, r))
                    val bevelLip = bevelBand * (0.040f * keyDot + 0.012f)
                    // Tight groove seam separating top face from outer chamfer
                    val seam = -0.030f * exp(-((r - 0.855f) / 0.013f).pow(2f))
                    // Grounded dark side-wall edge reflection (crisp outline)
                    val edgeRim = -0.155f * smoothstep(0.945f, 1.0f, r).pow(1.5f) * (0.72f - 0.32f * keyDot)
                    sheen + bevelLip + seam + edgeRim + knurl
                } else {
                    val dish = -0.018f * (1f - (r / 0.85f).coerceIn(0f, 1f).pow(2f))
                    val sheen = 0.228f + 0.050f * keyDot + 0.060f * (anisoSoft - 0.5f) + 0.050f * anisoSharp + groove * 0.60f + dish
                    val bevelBand = smoothstep(0.84f, 0.91f, r) * (1f - smoothstep(0.955f, 0.995f, r))
                    val bevelLip = bevelBand * (0.060f * keyDot + 0.012f)
                    val seam = -0.028f * exp(-((r - 0.85f) / 0.014f).pow(2f))
                    val edgeRim = -0.075f * smoothstep(0.935f, 1.0f, r).pow(1.6f)
                    sheen + bevelLip + seam + edgeRim + knurl * 0.8f
                }

                // Triangular 1-LSB dither eliminates subtle radial banding
                val dither = (rng.nextFloat() - rng.nextFloat()) * 0.0045f
                val l = (baseLum + dither).coerceIn(0.03f, 0.988f)
                // Slight cool-silver aluminum tint (subtle warm bounce in light theme)
                val cr = ((l + if (isDark) -0.006f else 0.004f) * 255f).toInt().coerceIn(0, 255)
                val cg = (l * 255f).toInt().coerceIn(0, 255)
                val cb = ((l + if (isDark) 0.014f else -0.008f) * 255f).toInt().coerceIn(0, 255)
                val ca = (edgeAA * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = packArgb(ca, cr, cg, cb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Left VOLUME matte ceramic micro-dial with subtle sculpted rim & satin dome lighting.
     */
    private fun bakeCeramicMicroKnob(size: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val rng = Random(108)
        val center = (size - 1) * 0.5f
        val maxR = size * 0.48f

        // Precompute smooth radial height profile (flat satin dish with gentle chamfered rim)
        val height = FloatArray(size * size)
        val rMap = FloatArray(size * size)
        for (y in 0 until size) {
            val dy = (y - center) / maxR
            for (x in 0 until size) {
                val dx = (x - center) / maxR
                val r = sqrt(dx * dx + dy * dy)
                val idx = y * size + x
                rMap[idx] = r
                val outer = if (r <= 1f) sin(smoothstep(1.0f, 0.80f, r) * (PI * 0.5).toFloat()) else 0f
                val innerDip = if (r < 0.78f) 0.88f + 0.12f * (r / 0.78f).pow(2f) else 1.0f
                height[idx] = if (r > 0.78f) outer else innerDip
            }
        }

        val normalScale = 11f
        for (y in 0 until size) {
            val yU = max(0, y - 1)
            val yD = min(size - 1, y + 1)
            for (x in 0 until size) {
                val idx = y * size + x
                val r = rMap[idx]
                if (r > 1.01f) {
                    pixels[idx] = 0
                    continue
                }
                val xL = max(0, x - 1)
                val xR = min(size - 1, x + 1)
                val gx = (height[y * size + xR] - height[y * size + xL]) * 0.5f
                val gy = (height[yD * size + x] - height[yU * size + x]) * 0.5f
                val n = normalize(-gx * normalScale, -gy * normalScale, 1f)

                val ndotl = max(0f, dot(n, keyDir))
                val fill = max(0f, dot(n, fillDir))
                val spec = max(0f, dot(n, halfKey)).pow(26f) * (if (isDark) 0.018f else 0.030f)
                val grain = (rng.nextFloat() - rng.nextFloat()) * 0.008f
                val edgeAA = smoothstep(1.01f, 0.975f, r)

                val baseR = if (isDark) 0.190f else 0.955f
                val baseG = if (isDark) 0.200f else 0.950f
                val baseB = if (isDark) 0.230f else 0.935f
                val shade = (if (isDark) 0.760f else 0.90f) + ndotl * (if (isDark) 0.220f else 0.095f) +
                    fill * (if (isDark) 0.030f else 0.040f)
                val rimDark = -(if (isDark) 0.040f else 0.070f) * smoothstep(0.90f, 1.0f, r)

                val rr = ((baseR * shade + spec + rimDark + grain) * 255f).toInt().coerceIn(0, 255)
                val gg = ((baseG * shade + spec + rimDark + grain) * 255f).toInt().coerceIn(0, 255)
                val bb = ((baseB * shade + spec + rimDark + grain) * 255f).toInt().coerceIn(0, 255)
                val aa = (edgeAA * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(aa, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Primary vermilion-coral button. Plano-convex in both themes: flat face with a
     * rounded rim fillet, normal-mapped from the heightfield gradient; only base colour,
     * sheen and shading rig vary per theme.
     */
    private fun bakeCoralDishButton(size: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val rng = Random(303)
        val center = (size - 1) * 0.5f
        val maxR = size * 0.485f

        val height = FloatArray(size * size)
        val rMap = FloatArray(size * size)
        for (y in 0 until size) {
            val dy = (y - center) / maxR
            for (x in 0 until size) {
                val dx = (x - center) / maxR
                val r = sqrt(dx * dx + dy * dy)
                val idx = y * size + x
                rMap[idx] = r
                // Both themes share the plano-convex profile: the face is dead flat (a
                // lens flat, not a pillow), and only the rim rolls over through a short
                // convex fillet. No dome and no side wall: the film of light lives entirely
                // in the fillet, so the key feels flush in either theme.
                if (r <= 0.84f) {
                    height[idx] = 1f
                } else {
                    val t = ((r - 0.84f) / 0.16f).coerceIn(0f, 1f)
                    val sm = t * t * (3f - 2f * t)
                    height[idx] = 1f - 0.52f * sm
                }
            }
        }

        val normalScale = 4.9f
        // 与 PocketPalette.coral 同步：浅色 #C8694B / 深色 #DC7450 的中饱和陶土珊瑚
        val baseR = if (isDark) 0.863f else 0.784f
        val baseG = if (isDark) 0.455f else 0.412f
        val baseB = if (isDark) 0.314f else 0.294f

        for (y in 0 until size) {
            val yU = max(0, y - 1)
            val yD = min(size - 1, y + 1)
            for (x in 0 until size) {
                val idx = y * size + x
                val r = rMap[idx]
                if (r > 1.008f) {
                    pixels[idx] = 0
                    continue
                }
                val xL = max(0, x - 1)
                val xR = min(size - 1, x + 1)
                val gx = (height[y * size + xR] - height[y * size + xL]) * 0.5f
                val gy = (height[yD * size + x] - height[yU * size + x]) * 0.5f
                val n = normalize(-gx * normalScale, -gy * normalScale, 1f)

                val ndotl = max(0f, dot(n, keyDir))
                val fill = max(0f, dot(n, fillDir))
                // Satin-resin sheen: broad soft sheen plus a small tight core on the upper
                // rim, enough to read as a glazed cap without a glossy plastic hotspot.
                val ndoth = max(0f, dot(n, halfKey))
                val spec = if (isDark) {
                    ndoth.pow(10f) * 0.005f + ndoth.pow(42f) * 0.004f
                } else {
                    ndoth.pow(12f) * 0.007f + ndoth.pow(50f) * 0.005f
                }
                // Subtle satin matte resin micro-grain + dither
                val grain = (rng.nextFloat() - rng.nextFloat()) * 0.007f
                val edgeAA = smoothstep(1.008f, 0.985f, r)

                // Fine pressed-edge shading where the satin rim rolls into its side wall
                val outerRimDark = (if (isDark) -0.062f else -0.044f) * smoothstep(0.90f, 1.0f, r) * (0.60f + 0.40f * (1f - ndotl))
                val shade = if (isDark) {
                    0.952f + ndotl * 0.048f + fill * 0.015f + outerRimDark
                } else {
                    0.963f + ndotl * 0.054f + fill * 0.012f + outerRimDark
                }

                val rr = ((baseR * shade + spec * 0.95f + grain) * 255f).toInt().coerceIn(0, 255)
                val gg = ((baseG * shade + spec * 0.85f + grain) * 255f).toInt().coerceIn(0, 255)
                val bb = ((baseB * shade + spec * 0.78f + grain) * 255f).toInt().coerceIn(0, 255)
                val aa = (edgeAA * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(aa, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Secondary tactile porcelain / anodised circular keycap. Same plano-convex profile
     * as the primary key (flat face, rounded rim fillet) in both themes.
     */
    private fun bakePorcelainKeycap(size: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val rng = Random(515)
        val center = (size - 1) * 0.5f
        val maxR = size * 0.485f

        val height = FloatArray(size * size)
        val rMap = FloatArray(size * size)
        for (y in 0 until size) {
            val dy = (y - center) / maxR
            for (x in 0 until size) {
                val dx = (x - center) / maxR
                val r = sqrt(dx * dx + dy * dy)
                val idx = y * size + x
                rMap[idx] = r
                // Shared plano-convex cap geometry: the face is exactly flat — no dome, no
                // side wall — and only the rim rolls over through a convex fillet
                // (0.84 -> 1.0). That fillet carries all the modelling: a clean lit lip
                // upper-left, a soft fall-off lower-right. It reads as a flat key with a
                // rounded edge, not a swollen pill, in both themes.
                if (r <= 0.84f) {
                    height[idx] = 1f
                } else {
                    val t = ((r - 0.84f) / 0.16f).coerceIn(0f, 1f)
                    val sm = t * t * (3f - 2f * t)
                    height[idx] = 1f - 0.58f * sm
                }
            }
        }

        // Dark caps are bead-blasted anodised, not glazed: low relief and low sheen keep them
        // matte instead of reading as glossy plastic. Light caps get a flatter pillow too, so
        // the four aux keys stop looking chunky next to the coral primary.
        val normalScale = 4.9f
        val baseR = if (isDark) 0.170f else 0.992f
        val baseG = if (isDark) 0.180f else 0.988f
        val baseB = if (isDark) 0.202f else 0.974f

        for (y in 0 until size) {
            val yU = max(0, y - 1)
            val yD = min(size - 1, y + 1)
            for (x in 0 until size) {
                val idx = y * size + x
                val r = rMap[idx]
                if (r > 1.01f) {
                    pixels[idx] = 0
                    continue
                }
                val xL = max(0, x - 1)
                val xR = min(size - 1, x + 1)
                val gx = (height[y * size + xR] - height[y * size + xL]) * 0.5f
                val gy = (height[yD * size + x] - height[yU * size + x]) * 0.5f
                val n = normalize(-gx * normalScale, -gy * normalScale, 1f)

                val ndotl = max(0f, dot(n, keyDir))
                val fill = max(0f, dot(n, fillDir))
                // Matte porcelain: whisper-soft broad sheen, no polished crescent highlight
                val ndoth = max(0f, dot(n, halfKey))
                // Light glaze: broad satin sheen plus a small tight core, still far from a
                // mirror crescent; dark stays bead-blasted matte.
                val spec = if (isDark) {
                    ndoth.pow(18f) * 0.010f
                } else {
                    ndoth.pow(14f) * 0.008f + ndoth.pow(64f) * 0.005f
                }
                val grain = (rng.nextFloat() - rng.nextFloat()) * (if (isDark) 0.0028f else 0.0035f)
                val edgeAA = smoothstep(1.01f, 0.98f, r)

                // Light: the side-wall roll is shaded by its own normal (ndotl) as well as a
                // directional lip term, so upper-left keeps a clean bright rim while the
                // lower-right wall darkens into a crisp cap edge. Dark keeps its low matte skirt.
                val shade = if (isDark) {
                    val skirt = -0.016f * smoothstep(0.90f, 1.0f, r)
                    0.870f + ndotl * 0.135f + fill * 0.022f + skirt
                } else {
                    val lip = smoothstep(0.88f, 1.0f, r)
                    val skirt = -0.085f * lip * (1f - 0.80f * ndotl)
                    0.951f + ndotl * 0.070f + fill * 0.016f + skirt
                }

                val rr = ((baseR * shade + spec + grain) * 255f).toInt().coerceIn(0, 255)
                val gg = ((baseG * shade + spec + grain) * 255f).toInt().coerceIn(0, 255)
                val bb = ((baseB * shade + spec + grain) * 255f).toInt().coerceIn(0, 255)
                val aa = (edgeAA * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(aa, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Matte coral-glazed disc for the linear progress thumb. Plano-convex like the transport
     * keys: a flat face with a rounded rim fillet, soft upper-left key light and a whisper of
     * satin sheen — a pressed ceramic disc, not a glossy sphere.
     */
    private fun bakeCoralBead(size: Int): ImageBitmap {
        val pixels = IntArray(size * size)
        val center = (size - 1) * 0.5f
        val maxR = size * 0.485f

        val height = FloatArray(size * size)
        val rMap = FloatArray(size * size)
        for (y in 0 until size) {
            val dy = (y - center) / maxR
            for (x in 0 until size) {
                val dx = (x - center) / maxR
                val r = sqrt(dx * dx + dy * dy)
                val idx = y * size + x
                rMap[idx] = r
                if (r <= 0.80f) {
                    height[idx] = 1f
                } else {
                    val t = ((r - 0.80f) / 0.20f).coerceIn(0f, 1f)
                    val sm = t * t * (3f - 2f * t)
                    height[idx] = 1f - 0.42f * sm
                }
            }
        }

        val normalScale = 4.6f
        for (y in 0 until size) {
            val yU = max(0, y - 1)
            val yD = min(size - 1, y + 1)
            for (x in 0 until size) {
                val idx = y * size + x
                val r = rMap[idx]
                if (r > 1.02f) {
                    pixels[idx] = 0
                    continue
                }
                val xL = max(0, x - 1)
                val xR = min(size - 1, x + 1)
                val gx = (height[y * size + xR] - height[y * size + xL]) * 0.5f
                val gy = (height[yD * size + x] - height[yU * size + x]) * 0.5f
                val n = normalize(-gx * normalScale, -gy * normalScale, 1f)
                val ndotl = max(0f, dot(n, keyDir))
                val fill = max(0f, dot(n, fillDir))
                val ndoth = max(0f, dot(n, halfKey))
                val spec = ndoth.pow(14f) * 0.006f + ndoth.pow(56f) * 0.004f
                val rim = -0.034f * smoothstep(0.86f, 1.0f, r) * (0.60f + 0.40f * (1f - ndotl))
                val shade = 0.958f + ndotl * 0.056f + fill * 0.014f + rim
                val edgeAA = smoothstep(1.02f, 0.96f, r)
                val rr = ((0.784f * shade + spec) * 255f).toInt().coerceIn(0, 255)
                val gg = ((0.412f * shade + spec * 0.86f) * 255f).toInt().coerceIn(0, 255)
                val bb = ((0.294f * shade + spec * 0.80f) * 255f).toInt().coerceIn(0, 255)
                val aa = (edgeAA * 255f).toInt().coerceIn(0, 255)
                pixels[idx] = packArgb(aa, rr, gg, bb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Authentic colored coral bounce + dark contact AO cast shadow under the center pause button.
     */
    private fun bakePrimaryCoralShadow(size: Int, pressed: Boolean, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val coreR = if (pressed) 0.238f else 0.247f
        val aoSig = if (pressed) 0.009f else if (isDark) 0.011f else 0.011f
        val aoA = if (isDark) 0.26f else 0.072f
        val castSig = if (pressed) 0.017f else if (isDark) 0.031f else 0.027f
        val castA = when {
            isDark && pressed -> 0.085f
            isDark -> 0.14f
            pressed -> 0.032f
            else -> 0.130f
        }
        val offX = if (pressed) 0.0015f else if (isDark) 0.003f else 0.003f
        val offY = if (pressed) 0.006f else if (isDark) 0.015f else 0.015f

        for (y in 0 until size) {
            val yn = y / (size - 1f) - 0.5f
            for (x in 0 until size) {
                val xn = x / (size - 1f) - 0.5f
                val dAo = max(0f, sqrt(xn * xn + (yn - offY * 0.35f).pow(2f)) - coreR)
                val dCast = max(0f, sqrt((xn - offX).pow(2f) + (yn - offY).pow(2f)) - coreR)
                val borderFade = smoothstep(0.50f, 0.43f, max(abs(xn), abs(yn)))

                val aAo = exp(-0.5f * (dAo / aoSig).pow(2f)) * aoA
                val aCast = exp(-0.5f * (dCast / castSig).pow(2f)) * castA
                val totalA = (1f - (1f - aAo) * (1f - aCast)) * borderFade

                // Blend neutral AO near the rim into warm vermilion bounce glow further out!
                val wCast = if (totalA > 1e-4f) aCast / (aAo + aCast + 1e-4f) else 0f
                // In light theme the cast is a warm vermilion bounce; on a dark shell that same
                // bright tint reads as an outer glow, so dark mode uses a deep warm brown-black.
                val warmR = if (isDark) 72f else 176f
                val warmG = if (isDark) 42f else 86f
                val warmB = if (isDark) 34f else 62f
                val neutralR = if (isDark) 4f else 44f
                val neutralG = if (isDark) 5f else 34f
                val neutralB = if (isDark) 6f else 26f
                val cr = (warmR * wCast + neutralR * (1f - wCast)).toInt().coerceIn(0, 255)
                val cg = (warmG * wCast + neutralG * (1f - wCast)).toInt().coerceIn(0, 255)
                val cb = (warmB * wCast + neutralB * (1f - wCast)).toInt().coerceIn(0, 255)
                val ca = (totalA * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = packArgb(ca, cr, cg, cb)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Multi-layer analytical Gaussian circular shadow (tight AO + diffused directional cast).
     * Strictly windowed to 0 before bitmap borders so zero square clipping seam ever appears.
     */
    private fun bakeSoftCircularShadow(
        size: Int,
        coreRadiusNorm: Float,
        aoSigma: Float,
        aoAlpha: Float,
        castSigma: Float,
        castAlpha: Float,
        offX: Float,
        offY: Float,
        r: Int,
        g: Int,
        b: Int
    ): ImageBitmap {
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val yn = y / (size - 1f) - 0.5f
            for (x in 0 until size) {
                val xn = x / (size - 1f) - 0.5f
                val dAo = max(0f, sqrt(xn * xn + (yn - offY * 0.25f).pow(2f)) - coreRadiusNorm)
                val dCast = max(0f, sqrt((xn - offX).pow(2f) + (yn - offY).pow(2f)) - coreRadiusNorm)
                val borderFade = smoothstep(0.50f, 0.43f, max(abs(xn), abs(yn)))

                val aAo = exp(-0.5f * (dAo / aoSigma).pow(2f)) * aoAlpha
                val aCast = exp(-0.5f * (dCast / castSigma).pow(2f)) * castAlpha
                val totalA = (1f - (1f - aAo) * (1f - aCast)) * borderFade
                val ca = (totalA * 255f).toInt().coerceIn(0, 255)
                pixels[y * size + x] = packArgb(ca, r, g, b)
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * True micro-perforation pit dot: dark concave cavity upper-left inside the hole
     * fading gently into a soft warm lower bounce lip on the ceramic surface.
     */
    private fun bakeGrillePitDot(size: Int, isDark: Boolean): ImageBitmap {
        val pixels = IntArray(size * size)
        val c = (size - 1) * 0.5f
        val pitR = size * 0.34f
        for (y in 0 until size) {
            val dy = (y - c) / pitR
            for (x in 0 until size) {
                val dx = (x - c) / pitR
                val r = sqrt(dx * dx + dy * dy)
                if (r <= 1.0f) {
                    // Inside perforation hole: upper-left wall darkest, bottom-right subtly lighter
                    val depth = (1f - smoothstep(0.75f, 1.0f, r)) * 0.72f + 0.28f
                    val wallLight = ((-dx * 0.35f - dy * 0.75f) * 0.5f + 0.5f).coerceIn(0f, 1f)
                    val a = if (isDark) {
                        (depth * (0.38f + wallLight * 0.34f) * 255f).toInt().coerceIn(0, 255)
                    } else {
                        (depth * (0.085f + wallLight * 0.15f) * 255f).toInt().coerceIn(0, 255)
                    }
                    pixels[y * size + x] = packArgb(a, 24, 24, 22)
                } else if (r <= 1.38f && dy > 0.1f) {
                    // Whisper subtle lower bounce highlight on ceramic rim around perforation
                    val rimMask = smoothstep(1.38f, 1.08f, r) * smoothstep(0.1f, 0.75f, dy)
                    val a = (rimMask * (if (isDark) 0.12f else 0.50f) * 255f).toInt().coerceIn(0, 255)
                    pixels[y * size + x] = packArgb(a, 255, 255, 255)
                } else {
                    pixels[y * size + x] = 0
                }
            }
        }
        return toImageBitmap(pixels, size, size)
    }

    /**
     * Exact SDF rounded-rectangle concave inner Ambient Occlusion overlay for the dial cavity.
     * Wide, slow falloff: the top wall casts a broad soft shadow under the frame, the sides and
     * floor only a whisper-light vignette so the recess feels deep rather than outlined.
     */
    private fun bakeRoundedRectInnerAO(
        w: Int,
        h: Int,
        cornerR: Float,
        isDark: Boolean
    ): ImageBitmap {
        val pixels = IntArray(w * h)
        val aspect = w.toFloat() / h.toFloat()
        for (y in 0 until h) {
            val yn = y / (h - 1f) - 0.5f
            for (x in 0 until w) {
                val xn = x / (w - 1f) - 0.5f
                // Distance inside cavity walls (>0 = close to outer edge)
                val dWall = sdRoundBox(xn * aspect, yn, 0.5f * aspect, 0.5f, cornerR)
                val insideDist = max(0f, -dWall)
                // Overhead key light: upper wall casts a deeper, broader shadow than the floor
                val topBias = (0.5f - yn).coerceIn(0f, 1f)
                // Left inner wall turns away from the upper-left key light, right catches a little
                val sideBias = 1f + 0.14f * (-xn * 2f)
                // Corners gather extra occlusion where two shaded walls meet
                val corner = smoothstep(0.34f, 0.5f, abs(xn)) * smoothstep(0.24f, 0.5f, abs(yn))
                val strength = if (isDark) {
                    0.360f + 0.220f * topBias + 0.110f * corner
                } else {
                    // 浅色内阴影原值只有深色的约 1/3，盘面提亮后几乎看不见凹槽的纵深；
                    // 加强到约 1/2，让顶壁与四角在象牙盘上也有可读的压暗过渡。
                    0.105f + 0.130f * topBias + 0.095f * corner
                }
                val span = if (isDark) {
                    0.085f + 0.090f * topBias
                } else {
                    0.095f + 0.170f * topBias
                }
                // Two-scale occlusion: a tight contact seam hugging the wall (the shaded edge of
                // the recessed glass) layered under a wide, slow penumbra that reads as depth.
                val falloff = exp(-(insideDist / span).pow(1.28f))
                val wide = falloff * strength * sideBias
                val seamStrength = if (isDark) {
                    0.20f + 0.18f * topBias + 0.06f * corner
                } else {
                    0.065f + 0.140f * topBias + 0.075f * corner
                }
                val seam = exp(-(insideDist / (if (isDark) 0.0155f else 0.019f)).pow(1.12f)) * seamStrength * sideBias
                val wallShadow = 1f - (1f - wide) * (1f - seam)

                // Soft bounce glow lifting the lower floor edge, strongest at the bottom centre
                val centreWeight = 1f - smoothstep(0.26f, 0.46f, abs(xn))
                val bottomGlow = smoothstep(0.30f, 0.50f, yn) * exp(-insideDist / 0.065f) * centreWeight *
                    (if (isDark) 0.025f else 0.140f)

                val idx = y * w + x
                if (bottomGlow > wallShadow) {
                    val ga = ((bottomGlow - wallShadow) * 255f).toInt().coerceIn(0, 255)
                    pixels[idx] = packArgb(ga, 255, 255, 255)
                } else {
                    val sa = ((wallShadow - bottomGlow) * 255f).toInt().coerceIn(0, 255)
                    pixels[idx] = packArgb(sa, 24, 22, 18)
                }
            }
        }
        return toImageBitmap(pixels, w, h)
    }

    private fun sdRoundBox(px: Float, py: Float, bw: Float, bh: Float, r: Float): Float {
        val qx = abs(px) - (bw - r)
        val qy = abs(py) - (bh - r)
        val outLen = sqrt(max(qx, 0f).pow(2f) + max(qy, 0f).pow(2f))
        val inLen = min(max(qx, qy), 0f)
        return outLen + inLen - r
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun normalize(x: Float, y: Float, z: Float): FloatArray {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        return floatArrayOf(x / len, y / len, z / len)
    }

    private fun dot(a: FloatArray, b: FloatArray): Float = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun toImageBitmap(pixels: IntArray, width: Int, height: Int): ImageBitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, width, 0, 0, width, height)
        return bmp.asImageBitmap()
    }
}
