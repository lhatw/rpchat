package com.rpchat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.delay
import com.rpchat.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rpchat.app.ui.character.CharacterScreen
import com.rpchat.app.ui.chat.ChatScreen
import com.rpchat.app.ui.chat.SessionListScreen
import com.rpchat.app.ui.config.ConfigScreen
import com.rpchat.app.ui.memory.MemoryScreen
import com.rpchat.app.ui.settings.SettingsScreen
import com.rpchat.app.ui.settings.SettingsViewModel
import com.rpchat.app.ui.theme.RPChatTheme
import com.rpchat.app.util.CrashHandler

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashHandler.install(this)
        val container = AppContainer(this)
        // 仅冷启动（非重建）展示封面预加载页
        val showSplashOnLaunch = savedInstanceState == null
        setContent {
            val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
            val settings by settingsVm.settings.collectAsState()
            var themeMode by remember { mutableIntStateOf(settings.themeMode) }
            var developerMode by remember { mutableStateOf(settings.developerMode) }
            LaunchedEffect(settings.themeMode) { themeMode = settings.themeMode }
            LaunchedEffect(settings.developerMode) { developerMode = settings.developerMode }

            var splashVisible by remember { mutableStateOf(showSplashOnLaunch) }
            LaunchedEffect(Unit) {
                if (showSplashOnLaunch) {
                    delay(1500)
                    splashVisible = false
                }
            }

            RPChatTheme(
                themeMode = themeMode,
                fontSize = settings.fontSize,
                themePrimary = settings.themePrimary,
                bubbleStyle = settings.bubbleStyle,
                bubbleRadius = settings.bubbleRadius,
                bubbleAlpha = settings.bubbleAlpha,
                chatFont = settings.chatFont
            ) {
                Box(Modifier.fillMaxSize()) {
                    AppNavigation(
                        container = container,
                        developerMode = developerMode,
                        onThemeChanged = { themeMode = it }
                    )
                    // 封面预加载页：全屏封面图 + 淡出，主界面在其下已提前渲染
                    AnimatedVisibility(
                        visible = splashVisible,
                        enter = androidx.compose.animation.EnterTransition.None,
                        exit = fadeOut(tween(450))
                    ) {
                        SplashCover()
                    }
                }
            }
        }
    }
}

/** 应用封面（预加载页面）：全屏铺满的插画 */
@Composable
private fun SplashCover() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFAD4DE)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.splash_cover),
            contentDescription = "千桃启动封面",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    object Characters : Screen("characters", "角色", Icons.Filled.Favorite)
    object Config : Screen("config", "配置", Icons.Filled.Api)
    object Settings : Screen("settings", "设置", Icons.Filled.Settings)
}

@Composable
private fun AppNavigation(
    container: AppContainer,
    developerMode: Boolean,
    onThemeChanged: (Int) -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val bottomScreens = listOf(Screen.Characters, Screen.Config, Screen.Settings)
    val showBottomBar = bottomScreens.any { screen ->
        currentDestination?.hierarchy?.any { it.route == screen.route } == true
    }
    // 统一的顶层导航：所有进入底部 tab 的入口都用同一策略，避免回退栈出现重复实例
    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val selectedTabRoute = bottomScreens.firstOrNull { screen ->
        currentDestination?.hierarchy?.any { it.route == screen.route } == true
    }?.route

    // 外层不再使用 Scaffold：页面铺满全屏（背景延伸到状态栏/导航栏背后），
    // 底部导航以悬浮玻璃胶囊覆盖在页面上方；Tab 页自行在滚动内容底部留出导航栏高度。
    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Screen.Characters.route,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(Screen.Characters.route) {
                CharacterScreen(
                    container = container,
                    onOpenCharacter = { id -> navController.navigate("sessions/$id") },
                    onEditCharacter = { id -> navController.navigate("character/edit/$id") },
                    onSettings = { navigateToTab(Screen.Settings.route) }
                )
            }
            composable(
                route = "character/edit/{characterId}",
                arguments = listOf(navArgument("characterId") { type = NavType.LongType })
            ) { backStackEntry ->
                val cid = backStackEntry.arguments?.getLong("characterId") ?: 0L
                com.rpchat.app.ui.character.CharacterEditScreen(
                    container = container,
                    characterId = cid,
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }
            composable(Screen.Config.route) {
                ConfigScreen(
                    container = container,
                    onEditProfile = { id -> navController.navigate("config/edit/$id") }
                )
            }
            composable(
                route = "config/edit/{profileId}",
                arguments = listOf(navArgument("profileId") { type = NavType.StringType })
            ) { backStackEntry ->
                val pid = backStackEntry.arguments?.getString("profileId") ?: "new"
                com.rpchat.app.ui.config.ConfigEditScreen(
                    container = container,
                    profileId = pid,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    container = container,
                    onBack = { navController.popBackStack() },
                    onThemeChanged = onThemeChanged,
                    onDeveloperChanged = {}
                )
            }
            composable(
                route = "sessions/{characterId}",
                arguments = listOf(navArgument("characterId") { type = NavType.LongType })
            ) { backStackEntry ->
                val characterId = backStackEntry.arguments?.getLong("characterId") ?: 0L
                SessionListScreen(
                    container = container,
                    characterId = characterId,
                    onBack = { navController.popBackStack() },
                    onOpenSession = { id -> navController.navigate("chat/$id") },
                    onEditCharacter = { id -> navController.navigate("character/edit/$id") }
                )
            }
            composable(
                route = "chat/{sessionId}",
                arguments = listOf(navArgument("sessionId") { type = NavType.LongType })
            ) { backStackEntry ->
                val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                ChatScreen(
                    container = container,
                    sessionId = sessionId,
                    developerMode = developerMode,
                    onBack = { navController.popBackStack() },
                    onOpenMemory = { cid, sid, name ->
                        navController.navigate("memory/$cid/$sid/${java.net.URLEncoder.encode(name, "UTF-8")}")
                    },
                    onOpenSkills = { navController.navigate("skills") },
                    onBranchCreated = { newId -> navController.navigate("chat/$newId") },
                    onEditCharacter = { id -> navController.navigate("character/edit/$id") }
                )
            }
            composable("skills") {
                com.rpchat.app.ui.skill.SkillScreen(
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = "memory/{characterId}/{sessionId}/{name}",
                arguments = listOf(
                    navArgument("characterId") { type = NavType.LongType },
                    navArgument("sessionId") { type = NavType.LongType },
                    navArgument("name") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val cid = backStackEntry.arguments?.getLong("characterId") ?: 0L
                val sid = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                val name = backStackEntry.arguments?.getString("name")?.let {
                    runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                } ?: "角色"
                MemoryScreen(
                    container = container,
                    characterId = cid,
                    sessionId = sid,
                    characterName = name,
                    onBack = { navController.popBackStack() }
                )
            }
        }
        AnimatedVisibility(
            visible = showBottomBar,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 2 }
        ) {
            PeachBottomBar(
                screens = bottomScreens,
                selectedRoute = selectedTabRoute,
                onSelect = { navigateToTab(it.route) }
            )
        }
    }
}

/** 唯美底部导航：悬浮玻璃胶囊，选中项为桃粉胶囊 */
@Composable
private fun PeachBottomBar(
    screens: List<Screen>,
    selectedRoute: String?,
    onSelect: (Screen) -> Unit
) {
    val c = LocalAesthetic.current
    val barShape = RoundedCornerShape(31.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .then(
                    if (!c.isDark) Modifier.shadow(
                        12.dp, barShape, clip = false,
                        ambientColor = c.primary.copy(alpha = 0.18f),
                        spotColor = c.primary.copy(alpha = 0.24f)
                    ) else Modifier
                )
                .clip(barShape)
                .background(c.surface.copy(alpha = if (c.isDark) 0.88f else 0.9f))
                .border(
                    1.dp,
                    if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.9f),
                    barShape
                )
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            screens.forEach { screen ->
                val selected = selectedRoute == screen.route
                val bg by animateColorAsState(
                    if (selected) c.primary else Color.Transparent, label = "navItemBg"
                )
                val fg by animateColorAsState(
                    if (selected) c.onPrimary else c.inkSoft, label = "navItemFg"
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(25.dp))
                        .background(bg)
                        .clickable { onSelect(screen) }
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(screen.icon, contentDescription = screen.label, modifier = Modifier.size(20.dp), tint = fg)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        screen.label,
                        color = fg,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    )
                }
            }
        }
    }
}
