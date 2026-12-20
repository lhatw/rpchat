package com.rpchat.app.ui.theme

import android.app.Activity
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFF625B71),
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    secondary = Color(0xFFCCC2DC),
    background = Color(0xFF1C1B1F),
    surface = Color(0xFF1C1B1F)
)

/** 聊天外观自定义：气泡样式/圆角/透明度/聊天字体（由主题提供） */
@Immutable
data class Appearance(
    val bubbleStyle: Int = 0,
    val bubbleRadius: Int = 16,
    val bubbleAlpha: Float = 1f,
    val chatFont: Int = 0
) {
    val fontFamily: FontFamily
        get() = when (chatFont) {
            1 -> FontFamily.Serif
            2 -> FontFamily.Monospace
            3 -> FontFamily.Cursive
            else -> FontFamily.Default
        }
}

val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** 由用户选择的主题色派生一套完整配色（保留 Material 的明暗层次：容器色、文字对比色等） */
private fun seededScheme(seed: Color, dark: Boolean): ColorScheme {
    return if (!dark) {
        LightColors.copy(
            primary = seed,
            onPrimary = if (seed.luminance() > 0.55f) Color(0xFF1A1A1A) else Color.White,
            primaryContainer = lerp(seed, Color.White, 0.72f),
            onPrimaryContainer = lerp(seed, Color.Black, 0.55f),
            secondary = lerp(seed, Color(0xFF6B6B6B), 0.45f),
            onSecondary = Color.White,
            secondaryContainer = lerp(seed, Color.White, 0.8f),
            onSecondaryContainer = lerp(seed, Color.Black, 0.6f),
            tertiary = lerp(seed, Color(0xFF8A6B4F), 0.4f),
            surfaceVariant = lerp(seed, Color(0xFFF4F2F7), 0.88f),
            onSurfaceVariant = lerp(seed, Color(0xFF49454F), 0.85f),
            outline = lerp(seed, Color(0xFF79747E), 0.75f)
        )
    } else {
        DarkColors.copy(
            primary = lerp(seed, Color.White, 0.35f),
            onPrimary = lerp(seed, Color.Black, 0.72f),
            primaryContainer = lerp(seed, Color.Black, 0.42f),
            onPrimaryContainer = lerp(seed, Color.White, 0.78f),
            secondary = lerp(seed, Color.White, 0.45f),
            onSecondary = Color(0xFF1C1B1F),
            secondaryContainer = lerp(seed, Color.Black, 0.5f),
            onSecondaryContainer = lerp(seed, Color.White, 0.8f),
            tertiary = lerp(seed, Color.White, 0.5f),
            surfaceVariant = lerp(seed, Color(0xFF2B2930), 0.86f),
            onSurfaceVariant = lerp(seed, Color(0xFFCAC4D0), 0.86f),
            outline = lerp(seed, Color(0xFF938F99), 0.8f)
        )
    }
}

/**
 * themeMode: 0 跟随系统 1 浅色 2 深色；fontSize 为基准 16sp 时的字体缩放设置；
 * themePrimary 非 0 时作为自定义主题色（优先于动态取色）；
 * bubble* / chatFont 通过 LocalAppearance 下发给聊天气泡。
 */
@Composable
fun RPChatTheme(
    themeMode: Int = 0,
    fontSize: Int = 16,
    themePrimary: Long = 0L,
    bubbleStyle: Int = 0,
    bubbleRadius: Int = 16,
    bubbleAlpha: Float = 1f,
    chatFont: Int = 0,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        themePrimary != 0L -> seededScheme(Color(themePrimary), darkTheme)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && themeMode == 0 ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            // 全面屏：内容绘制到状态栏/导航栏背后，由各页 Scaffold 自行消费 insets
            WindowCompat.setDecorFitsSystemWindows(window, false)
            // 窗口背景透明 + 状态栏/导航栏透明，否则状态栏区域会露出白色窗口底
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            window.statusBarColor = AndroidColor.TRANSPARENT
            window.navigationBarColor = AndroidColor.TRANSPARENT
            // 强制关闭系统给状态栏/导航栏加的对比度遮罩（否则会变灰/白）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.isNavigationBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    // 字体大小设置：在系统字体缩放基础上按 fontSize/16 缩放所有 sp 文本
    val baseDensity = LocalDensity.current
    val density = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * (fontSize.coerceIn(10, 30) / 16f)
    )
    val appearance = remember(bubbleStyle, bubbleRadius, bubbleAlpha, chatFont) {
        Appearance(
            bubbleStyle = bubbleStyle,
            bubbleRadius = bubbleRadius,
            bubbleAlpha = bubbleAlpha,
            chatFont = chatFont
        )
    }
    // 唯美页面色板：默认「桃色晨雾」，用户自选主题色时只替换主色系；聊天页仍使用上方 MaterialTheme
    val aesthetic = remember(darkTheme, themePrimary) { aestheticColors(darkTheme, themePrimary) }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalAppearance provides appearance,
        LocalAesthetic provides aesthetic
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
