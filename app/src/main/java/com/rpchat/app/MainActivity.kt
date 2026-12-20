package com.rpchat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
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
    object Characters : Screen("characters", "角色", Icons.Filled.Person)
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

    // 外层 Scaffold 必须透明且不预留任何系统栏 inset：
    // 否则它会用 surface（白色）盖住状态栏/导航栏，并且把 NavHost 整体顶离状态栏、底离导航栏，
    // 导致聊天页背景铺不到状态栏背后（状态栏发白）、键盘弹起时底部多出一段导航栏高度的空隙。
    // 各页面自己的 Scaffold/TopAppBar 已负责状态栏，底部 Tab 栏由 NavigationBar 自己处理导航栏 inset。
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomScreens.forEach { screen ->
                        NavigationBarItem(
                            icon = { Icon(screen.icon, contentDescription = screen.label) },
                            label = { Text(screen.label) },
                            selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                            onClick = { navigateToTab(screen.route) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Characters.route,
            modifier = Modifier.padding(padding)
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
    }
}
