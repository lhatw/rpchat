package com.rpchat.app.ui.theme

import android.app.Activity
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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

/** themeMode: 0 跟随系统 1 浅色 2 深色；fontSize 为基准 16sp 时的字体缩放设置 */
@Composable
fun RPChatTheme(
    themeMode: Int = 0,
    fontSize: Int = 16,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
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
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
