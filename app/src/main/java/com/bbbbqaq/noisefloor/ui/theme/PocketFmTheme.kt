package com.bbbbqaq.noisefloor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.ui.materials.LocalPocketMaterials
import com.bbbbqaq.noisefloor.ui.materials.OpticalMaterialEngine

@Immutable
data class PocketPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val background: Color,
    val surfaceElev: Color,
    val badgeBg: Color,
    val badgeBorderTop: Color,
    val badgeBorderBottom: Color,
    val badgeText: Color,
    // Header band capsule: same recessed detailing recipe in both themes, tuned per surface
    val capsuleBg: Color,
    val capsuleTopShade: Color,
    val capsuleBottomRim: Color,
    val capsuleText: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val coral: Color,
    val coralDeep: Color,
    // 低饱和陶土色：只用于装饰色块、封面兜底与细边，实心主操作统一用 coral
    val accentSoft: Color,
    // 强调色作为「文字」使用时的加深/提亮版本，保证在浅/深表面上的可读对比度
    val accentInk: Color,
    val sage: Color,
    val bezelOuterTop: Color,
    val bezelOuterMid: Color,
    val bezelOuterBottom: Color,
    val bezelOuterStroke: Color,
    val bezelInnerRim: Color,
    val dialTop: Color,
    val dialMid: Color,
    val dialBottom: Color,
    val tickMajor: Color,
    val tickMinor: Color,
    val scaleLabel: Color,
    val scaleDotUnplayed: Color,
    val scaleDotRead: Color,
    val trackBg: Color,
    val trackTopShadow: Color,
    val trackBottomBounce: Color,
    val divider: Color,
    val dividerHighlight: Color,
    val sheetBg: Color,
    val letterpressShadow: Color
)

val LightPocketPalette = PocketPalette(
    isDark = false,
    bgTop = Color(0xFFF8F7F3),
    bgMid = Color(0xFFF4F3EF),
    bgBottom = Color(0xFFEFEEE9),
    background = Color(0xFFF4F3EF),
    surfaceElev = Color(0xFFFBFAF7),
    badgeBg = Color(0xFFEDEBE5),
    badgeBorderTop = Color(0x12000000),
    badgeBorderBottom = Color(0x80FFFFFF),
    badgeText = Color(0xFF706D67),
    capsuleBg = Color(0xFFEDEBE5),
    capsuleTopShade = Color(0x30000000),
    capsuleBottomRim = Color(0x40FFFFFF),
    capsuleText = Color(0xFF6E6B65),
    inkPrimary = Color(0xFF2F2E2B),
    inkSecondary = Color(0xFF6B6964),
    inkMuted = Color(0xFF9A9790),
    // 陶土珊瑚：介于原先的高饱和朱红与灰褐 accentSoft 之间（S≈53%），各界面统一用这一档强调色
    coral = Color(0xFFC8694B),
    coralDeep = Color(0xFFAA5132),
    accentSoft = Color(0xFFC88B76),
    accentInk = Color(0xFF95523A),
    sage = Color(0xFF6F957F),
    bezelOuterTop = Color(0xFFECE9E2),
    bezelOuterMid = Color(0xFFDFDCD4),
    bezelOuterBottom = Color(0xFFD3D0C7),
    bezelOuterStroke = Color(0xFF9F9B92),
    bezelInnerRim = Color(0xFF8B8579),
    // 浅色盘面整体压低约 8–14 级并略收蓝（更暖）：原值 L≈231–235 已逼近白，灯池只剩
    // 10 来级的抬升空间，发光与暗角都展不开。加深后仍保持象牙奶油色，但给灯池和
    // 内阴影留出动态范围；顶部再略暗一点，保留凸面顶缘的滚降。
    dialTop = Color(0xFFECDCBC),
    dialMid = Color(0xFFF0E3C8),
    dialBottom = Color(0xFFF4E4BF),
    tickMajor = Color(0xFF5E5C57),
    tickMinor = Color(0xFFAFABA1),
    scaleLabel = Color(0xFF4A4843),
    scaleDotUnplayed = Color(0xFFC8694B),
    scaleDotRead = Color(0xFFB9B6AE),
    trackBg = Color(0xFFDEDCD6),
    trackTopShadow = Color(0x1C000000),
    trackBottomBounce = Color(0x4DFFFFFF),
    divider = Color(0x10000000),
    dividerHighlight = Color(0x66FFFFFF),
    sheetBg = Color(0xFFF8F7F3),
    letterpressShadow = Color(0x40FFFFFF)
)

val DarkPocketPalette = PocketPalette(
    isDark = true,
    bgTop = Color(0xFF212429),
    bgMid = Color(0xFF1A1C20),
    bgBottom = Color(0xFF131518),
    background = Color(0xFF191B1E),
    surfaceElev = Color(0xFF23262B),
    badgeBg = Color(0xFF1F2227),
    badgeBorderTop = Color(0x88000000),
    badgeBorderBottom = Color(0x1AFFFFFF),
    badgeText = Color(0xFFA7ABB3),
    capsuleBg = Color(0xFF1F2227),
    capsuleTopShade = Color(0x88000000),
    capsuleBottomRim = Color(0x1AFFFFFF),
    capsuleText = Color(0xFFA7ABB3),
    inkPrimary = Color(0xFFECEEF0),
    inkSecondary = Color(0xFF9FA4AC),
    inkMuted = Color(0xFF6B7079),
    // 深色档同色相提亮一档（S≈66%），在石墨底上仍读得清但不刺眼
    coral = Color(0xFFDC7450),
    coralDeep = Color(0xFFBE5735),
    accentSoft = Color(0xFFBF8A76),
    accentInk = Color(0xFFD89881),
    sage = Color(0xFF6FA082),
    bezelOuterTop = Color(0xFF3E424A),
    bezelOuterMid = Color(0xFF22252A),
    bezelOuterBottom = Color(0xFF101215),
    bezelOuterStroke = Color(0xFF464B54),
    bezelInnerRim = Color(0xFF0A0B0D),
    dialTop = Color(0xFF111316),
    dialMid = Color(0xFF1C1F24),
    dialBottom = Color(0xFF101215),
    tickMajor = Color(0xFFD1D5DC),
    tickMinor = Color(0xFF5D626B),
    scaleLabel = Color(0xFFD4D8DF),
    scaleDotUnplayed = Color(0xFFDC7450),
    scaleDotRead = Color(0xFF545A64),
    trackBg = Color(0xFF121417),
    trackTopShadow = Color(0xAA000000),
    trackBottomBounce = Color(0x1EFFFFFF),
    divider = Color(0x66000000),
    dividerHighlight = Color(0x14FFFFFF),
    sheetBg = Color(0xFF202327),
    letterpressShadow = Color(0x66000000)
)

val LocalPocketPalette = staticCompositionLocalOf { LightPocketPalette }

private val PocketTypography = Typography(
    titleMedium = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    )
)

@Composable
fun PocketFmTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPocketPalette else LightPocketPalette
    // 材质包按主题缓存（另一套主题在启动后由后台预热）：切换主题只换引用，不再重烘焙逐像素贴图
    val materials = remember(darkTheme) {
        OpticalMaterialEngine.cachedPack(isDark = darkTheme)
    }
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.coral,
            background = palette.background,
            surface = palette.sheetBg,
            onBackground = palette.inkPrimary,
            onSurface = palette.inkPrimary
        )
    } else {
        lightColorScheme(
            primary = palette.coral,
            background = palette.background,
            surface = palette.sheetBg,
            onBackground = palette.inkPrimary,
            onSurface = palette.inkPrimary
        )
    }

    CompositionLocalProvider(
        LocalPocketPalette provides palette,
        LocalPocketMaterials provides materials
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PocketTypography,
            content = content
        )
    }
}
