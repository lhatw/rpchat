package com.rpchat.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 「桃色晨雾 Peach Mist」唯美设计令牌。
 * 只用于除聊天页以外的页面：聊天页继续使用 MaterialTheme 原有配色，不受影响。
 */
@Immutable
data class AestheticColors(
    val isDark: Boolean,
    /** 页面底色（宣纸/夜阑） */
    val canvas: Color,
    val canvasAlt: Color,
    /** 玻璃卡底色（浅色为白，深色为紫黑） */
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSoft: Color,
    /** 主色 桃夭 */
    val primary: Color,
    val primaryDeep: Color,
    val onPrimary: Color,
    val primarySoft: Color,
    /** 辅助 藕荷 */
    val secondary: Color,
    /** 点缀 蜜杏 */
    val accent: Color,
    /** 三级文字：墨褐 / 次级 / 弱 */
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    val outline: Color,
    val outlineStrong: Color,
    val success: Color,
    val error: Color,
    /** 背景柔光 */
    val glowA: Color,
    val glowB: Color
)

private val LightAesthetic = AestheticColors(
    isDark = false,
    canvas = Color(0xFFFFF8F5),
    canvasAlt = Color(0xFFFDF0EC),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFFFCFA),
    surfaceSoft = Color(0xFFFBEFF0),
    primary = Color(0xFFE2798C),
    primaryDeep = Color(0xFFC2586F),
    onPrimary = Color(0xFFFFFFFF),
    primarySoft = Color(0xFFFCE6EA),
    secondary = Color(0xFFB394D1),
    accent = Color(0xFFF0B88A),
    ink = Color(0xFF3A2B2F),
    inkSoft = Color(0xFF7E6C71),
    inkFaint = Color(0xFFA8989D),
    outline = Color(0xFFEEDCDE),
    outlineStrong = Color(0xFFE3CBCD),
    success = Color(0xFF5FA98F),
    error = Color(0xFFD9536A),
    glowA = Color(0xFFF9C7D2),
    glowB = Color(0xFFE5D6F3)
)

private val DarkAesthetic = AestheticColors(
    isDark = true,
    canvas = Color(0xFF17131A),
    canvasAlt = Color(0xFF1D1820),
    surface = Color(0xFF241D26),
    surfaceElevated = Color(0xFF2B232E),
    surfaceSoft = Color(0xFF2A2129),
    primary = Color(0xFFF0A0B2),
    primaryDeep = Color(0xFFE5859B),
    onPrimary = Color(0xFF2B1720),
    primarySoft = Color(0xFF3A2831),
    secondary = Color(0xFFC7B3DF),
    accent = Color(0xFFEBC38F),
    ink = Color(0xFFF5EEF0),
    inkSoft = Color(0xFFC7B8BD),
    inkFaint = Color(0xFF96878D),
    outline = Color(0xFF3D3340),
    outlineStrong = Color(0xFF4A3D4C),
    success = Color(0xFF7FC2AA),
    error = Color(0xFFF08A9B),
    glowA = Color(0xFF4A2C3A),
    glowB = Color(0xFF32294A)
)

/**
 * 生成唯美色板。primarySeed 为 0 时使用默认「桃色晨雾」；
 * 用户在设置里自选主题色时，只替换主色系，奶白/墨褐等中性色保持基底。
 */
fun aestheticColors(dark: Boolean, primarySeed: Long = 0L): AestheticColors {
    val base = if (dark) DarkAesthetic else LightAesthetic
    if (primarySeed == 0L) return base
    val seed = Color(primarySeed)
    return if (!dark) {
        base.copy(
            primary = seed,
            primaryDeep = lerp(seed, Color.Black, 0.2f),
            onPrimary = if (seed.luminance() > 0.62f) Color(0xFF2B1720) else Color.White,
            primarySoft = lerp(seed, Color.White, 0.84f),
            glowA = lerp(seed, Color.White, 0.72f),
            glowB = lerp(lerp(seed, Color(0xFFB394D1), 0.5f), Color.White, 0.66f),
            secondary = lerp(seed, Color(0xFFB394D1), 0.55f)
        )
    } else {
        val lifted = lerp(seed, Color.White, 0.32f)
        base.copy(
            primary = lifted,
            primaryDeep = lerp(seed, Color.White, 0.16f),
            onPrimary = Color(0xFF22161C),
            primarySoft = lerp(seed, Color(0xFF1A141B), 0.68f),
            glowA = lerp(seed, Color(0xFF17131A), 0.68f),
            glowB = lerp(seed, Color(0xFF32294A), 0.6f),
            secondary = lerp(seed, Color(0xFFC7B3DF), 0.55f)
        )
    }
}

val LocalAesthetic = staticCompositionLocalOf { LightAesthetic }

/** 供 Material 组件（下拉菜单、开关、滑条、对话框）在唯美页面内使用的配色 */
fun AestheticColors.toColorScheme(): ColorScheme {
    return if (!isDark) {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primarySoft,
            onPrimaryContainer = ink,
            inversePrimary = primarySoft,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = primarySoft,
            onSecondaryContainer = ink,
            tertiary = accent,
            onTertiary = Color(0xFF3A2415),
            tertiaryContainer = lerp(accent, Color.White, 0.7f),
            onTertiaryContainer = ink,
            background = canvas,
            onBackground = ink,
            surface = surfaceElevated,
            onSurface = ink,
            surfaceVariant = surfaceSoft,
            onSurfaceVariant = inkSoft,
            surfaceTint = primary,
            inverseSurface = ink,
            inverseOnSurface = canvas,
            outline = outlineStrong,
            outlineVariant = outline,
            error = error,
            onError = Color.White,
            errorContainer = lerp(error, Color.White, 0.82f),
            onErrorContainer = error,
            surfaceBright = surfaceElevated,
            surfaceDim = canvasAlt,
            surfaceContainer = surfaceElevated,
            surfaceContainerHigh = surfaceElevated,
            surfaceContainerHighest = surfaceElevated,
            surfaceContainerLow = surface,
            surfaceContainerLowest = surface,
            scrim = Color(0xFF3A2B2F)
        )
    } else {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primarySoft,
            onPrimaryContainer = ink,
            inversePrimary = primarySoft,
            secondary = secondary,
            onSecondary = onPrimary,
            secondaryContainer = primarySoft,
            onSecondaryContainer = ink,
            tertiary = accent,
            onTertiary = Color(0xFF2B1F12),
            tertiaryContainer = lerp(accent, Color.Black, 0.55f),
            onTertiaryContainer = Color(0xFFF8E6D4),
            background = canvas,
            onBackground = ink,
            surface = surfaceElevated,
            onSurface = ink,
            surfaceVariant = surfaceSoft,
            onSurfaceVariant = inkSoft,
            surfaceTint = primary,
            inverseSurface = ink,
            inverseOnSurface = canvas,
            outline = outlineStrong,
            outlineVariant = outline,
            error = error,
            onError = Color(0xFF2A1218),
            errorContainer = lerp(error, Color.Black, 0.62f),
            onErrorContainer = Color(0xFFFFDADF),
            surfaceBright = surfaceElevated,
            surfaceDim = canvas,
            surfaceContainer = surfaceElevated,
            surfaceContainerHigh = surfaceElevated,
            surfaceContainerHighest = surfaceElevated,
            surfaceContainerLow = surface,
            surfaceContainerLowest = canvas,
            scrim = Color(0xFF000000)
        )
    }
}

/** 页面字体：标题类使用衬线字（系统宋体），正文沿用系统无衬线 */
val AestheticTypography: Typography = Typography().let { base ->
    base.copy(
        displayLarge = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
            fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = 0.5.sp
        ),
        displayMedium = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = 0.4.sp
        ),
        headlineLarge = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
            fontSize = 26.sp, lineHeight = 34.sp, letterSpacing = 0.4.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp, lineHeight = 30.sp, letterSpacing = 0.3.sp
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp, lineHeight = 27.sp, letterSpacing = 0.3.sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
            fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,
            fontSize = 15.sp, lineHeight = 23.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,
            fontSize = 14.sp, lineHeight = 21.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal,
            fontSize = 12.sp, lineHeight = 18.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.6.sp
        )
    )
}

val AestheticShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** 常用尺寸：卡片圆角 / 页面左右留白 */
val CardRadius = RoundedCornerShape(24.dp)
val SoftRadius = RoundedCornerShape(16.dp)
