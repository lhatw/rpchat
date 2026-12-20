package com.rpchat.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.data.model.PresetScope
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onThemeChanged: (Int) -> Unit,
    onDeveloperChanged: (Boolean) -> Unit
) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory(container))
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    val c = LocalAesthetic.current

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = container.backupManager.export()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                showMessage("备份已导出")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text.isNullOrBlank()) {
                showMessage("读取备份文件失败或文件为空")
            } else {
                // 先暂存，弹出确认框后再覆盖现有数据
                pendingImport = text
            }
        }
    }

    var nameText by remember { mutableStateOf(settings.userName) }
    var budgetText by remember { mutableStateOf(settings.tokenBudget.toString()) }
    var budgetFocused by remember { mutableStateOf(false) }
    // 外部变化（如滑块）时同步输入框；输入过程中不打断光标
    LaunchedEffect(settings.userName) { if (nameText != settings.userName) nameText = settings.userName }
    LaunchedEffect(settings.tokenBudget) {
        if (!budgetFocused && budgetText != settings.tokenBudget.toString()) budgetText = settings.tokenBudget.toString()
    }
    LaunchedEffect(budgetFocused) {
        if (!budgetFocused) budgetText = settings.tokenBudget.toString()
    }

    AestheticPage(snackbarHostState = snackbarHostState, snackbarBottomOffset = 168.dp) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(title = "设置", subtitle = "把这里调成你喜欢的样子")
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            // ===== 个人信息 =====
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(c.primary, c.secondary)))
                            .padding(2.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AvatarPicker(
                            currentPath = settings.userAvatarUri,
                            name = settings.userName,
                            size = 69.dp,
                            onPicked = { path ->
                                container.avatarStore.delete(settings.userAvatarUri)
                                scope.launch { vm.setUserAvatar(path) }
                            },
                            onError = { showMessage(it) }
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "你好，${settings.userName.ifBlank { "旅人" }}",
                            style = TextStyle(
                                fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                                fontSize = 19.sp, lineHeight = 27.sp, letterSpacing = 0.3.sp
                            ),
                            color = c.ink, maxLines = 1
                        )
                        Spacer(Modifier.height(6.dp))
                        PeachTextField(
                            value = nameText,
                            onValueChange = { v ->
                                nameText = v
                                scope.launch { vm.setUserName(v) }
                            },
                            placeholder = "你的昵称（用于头像末字与 {{user}}）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // ===== 01 外观 =====
            SectionMarker("01", "外观", "主题、气泡与聊天字体")
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Text("主题模式", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
                Spacer(Modifier.height(6.dp))
                val themeLabels = listOf("跟随系统", "浅色", "深色")
                PillTabs(
                    options = themeLabels,
                    selected = settings.themeMode,
                    onSelect = { index ->
                        vm.setTheme(index)
                        onThemeChanged(index)
                    }
                )

                HairDivider(Modifier.padding(vertical = 12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("字体大小", style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.weight(1f))
                    PillTag("${settings.fontSize}sp")
                }
                PeachSlider(
                    value = settings.fontSize.toFloat(),
                    onValueChange = { vm.setFontSize(it.toInt()) },
                    range = 12f..24f,
                    steps = 11,
                    modifier = Modifier.fillMaxWidth()
                )

                HairDivider(Modifier.padding(vertical = 12.dp))

                Text("主题色", style = MaterialTheme.typography.bodySmall, color = c.inkSoft)
                Spacer(Modifier.height(10.dp))
                val themeSwatches = listOf(
                    0xFF6750A4L, 0xFF1E88E5L, 0xFF00897BL, 0xFF43A047L, 0xFF00ACC1L,
                    0xFFFB8C00L, 0xFFE53935L, 0xFFD81B60L, 0xFF8E24AAL, 0xFF6D4C41L,
                    0xFF3949ABL, 0xFF546E7AL
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 默认（桃色晨雾）
                    ThemeSwatch(
                        selected = settings.themePrimary == 0L,
                        brush = Brush.linearGradient(listOf(c.primary, c.secondary)),
                        checkTint = Color.White,
                        description = "默认主题色"
                    ) { vm.setThemePrimary(0L) }
                    themeSwatches.forEach { argb ->
                        ThemeSwatch(
                            selected = settings.themePrimary == argb,
                            brush = Brush.linearGradient(listOf(Color(argb), Color(argb))),
                            checkTint = Color.White,
                            description = "已选主题色"
                        ) { vm.setThemePrimary(argb) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (settings.themePrimary == 0L) "当前：默认 · 桃色晨雾" else "当前：自定义主题色",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.inkFaint
                )

                HairDivider(Modifier.padding(vertical = 12.dp))

                Text("气泡样式", style = MaterialTheme.typography.bodySmall, color = c.inkSoft)
                Spacer(Modifier.height(6.dp))
                PillTabs(
                    options = listOf("圆角", "直角", "胶囊", "极简"),
                    selected = settings.bubbleStyle,
                    onSelect = { vm.setBubbleStyle(it) }
                )
                if (settings.bubbleStyle == 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("气泡圆角", style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.weight(1f))
                        PillTag("${settings.bubbleRadius}dp")
                    }
                    PeachSlider(
                        value = settings.bubbleRadius.toFloat(),
                        onValueChange = { vm.setBubbleRadius(it.roundToInt()) },
                        range = 0f..28f,
                        steps = 27,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("气泡不透明度", style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.weight(1f))
                    PillTag("${(settings.bubbleAlpha * 100).roundToInt()}%")
                }
                PeachSlider(
                    value = settings.bubbleAlpha.coerceIn(0.2f, 1f),
                    onValueChange = { v ->
                        // 量化到 5% 步进，避免拖动时每帧写盘
                        val a = (v * 20f).roundToInt() / 20f
                        if (a != settings.bubbleAlpha) vm.setBubbleAlpha(a)
                    },
                    range = 0.2f..1f,
                    steps = 15,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("聊天字体", style = MaterialTheme.typography.bodySmall, color = c.inkSoft)
                Spacer(Modifier.height(6.dp))
                PillTabs(
                    options = listOf("默认", "衬线", "等宽", "手写"),
                    selected = settings.chatFont,
                    onSelect = { vm.setChatFont(it) }
                )
            }

            // ===== 02 对话与上下文 =====
            SectionMarker("02", "对话与上下文")
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                SwitchRow(
                    label = "启用工具调用（function calling）",
                    checked = settings.toolsEnabled,
                    onChange = { vm.setToolsEnabled(it) }
                )
                HairDivider(Modifier.padding(vertical = 10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("全局 token 预算", style = MaterialTheme.typography.bodySmall, color = c.inkSoft, modifier = Modifier.weight(1f))
                    PillTag("${settings.tokenBudget}")
                }
                Text("上限 1,000,000", style = MaterialTheme.typography.labelSmall, color = c.inkFaint)
                PeachSlider(
                    value = settings.tokenBudget.toFloat().coerceIn(2000f, 1000000f),
                    onValueChange = { vm.setTokenBudget(it.toInt()) },
                    range = 2000f..1000000f,
                    steps = 20,
                    modifier = Modifier.fillMaxWidth()
                )
                PeachTextField(
                    value = budgetText,
                    onValueChange = { v ->
                        // 只允许数字，输入过程中不强制改写文本；合法范围(1000..1000000)才写盘
                        val digits = v.filter { it.isDigit() }.take(7)
                        budgetText = digits
                        digits.toIntOrNull()?.let { n ->
                            if (n in 1000..1000000) vm.setTokenBudget(n)
                        }
                    },
                    label = "精确数值（1000–1000000）",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { budgetFocused = it.isFocused }
                )
                HairDivider(Modifier.padding(vertical = 10.dp))
                SwitchRow(
                    label = "开发者模式（查看 Prompt）",
                    checked = settings.developerMode,
                    onChange = {
                        vm.setDeveloperMode(it)
                        onDeveloperChanged(it)
                    }
                )
                SwitchRow(
                    label = "配置中明文显示 API Key",
                    checked = settings.showKeyPlain,
                    onChange = { vm.setShowKeyPlain(it) }
                )
            }

            // ===== 03 全局预设 =====
            SectionMarker("03", "全局预设", "酒馆格式 · 对所有会话生效（最低优先级）")
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                PresetManager(container, PresetScope.GLOBAL, 0L, "全局预设（酒馆格式）")
            }

            // ===== 04 数据与备份 =====
            SectionMarker("04", "数据与备份")
            GlassCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                SettingsItem(
                    icon = Icons.Filled.FileDownload,
                    title = "导出全部备份",
                    subtitle = "角色 + 会话 + 消息 + 记忆 + 预设 + API 配置"
                ) { exportLauncher.launch("rpchat-backup-${System.currentTimeMillis()}.json") }
                HairDivider(Modifier.padding(horizontal = 16.dp))
                SettingsItem(
                    icon = Icons.Filled.FileUpload,
                    title = "导入备份",
                    subtitle = "从 JSON 备份恢复（会覆盖现有数据）"
                ) { importLauncher.launch("application/json") }
            }

            // ===== 页脚 =====
            val versionName = remember {
                try {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                } catch (e: Exception) { "未知" }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = bottomBarSpacer()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "千桃",
                    style = TextStyle(
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = 2.sp
                    ),
                    color = c.primaryDeep
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "v$versionName · 仅本机测试使用\n数据不上传 · API Key 混淆存储",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.inkFaint,
                    textAlign = TextAlign.Center,
                    lineHeight = 17.sp
                )
            }
            }
        }

        pendingImport?.let { text ->
            AestheticConfirmDialog(
                title = "导入备份",
                message = "导入会覆盖当前所有角色、会话、消息、记忆、预设与 API 配置，且不可恢复。确定继续吗？",
                confirmText = "覆盖导入",
                onConfirm = {
                    pendingImport = null
                    scope.launch {
                        val result = container.backupManager.import(text)
                        showMessage(result.fold({ it }, { "导入失败：${it.message}" }))
                    }
                },
                onDismiss = { pendingImport = null }
            )
        }
    }
}

@Composable
private fun ThemeSwatch(
    selected: Boolean,
    brush: Brush,
    checkTint: Color,
    description: String,
    onClick: () -> Unit
) {
    val c = LocalAesthetic.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) c.primary else c.outline,
                shape = CircleShape
            )
            .padding(3.dp)
            .clip(CircleShape)
            .background(brush)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(Icons.Filled.Check, description, tint = checkTint, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val c = LocalAesthetic.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.primarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(18.dp), tint = c.primaryDeep)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = c.ink)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.inkFaint)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = c.inkFaint)
    }
}
