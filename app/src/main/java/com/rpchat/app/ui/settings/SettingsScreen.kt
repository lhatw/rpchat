package com.rpchat.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.ui.components.AvatarPicker
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.data.model.PresetScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SectionTitle("个人信息")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarPicker(
                    currentPath = settings.userAvatarUri,
                    name = settings.userName,
                    size = 64.dp,
                    onPicked = { path ->
                        container.avatarStore.delete(settings.userAvatarUri)
                        scope.launch { vm.setUserAvatar(path) }
                    },
                    onError = { showMessage(it) }
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("点击头像更换", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { v ->
                            nameText = v
                            scope.launch { vm.setUserName(v) }
                        },
                        label = { Text("你的昵称（用于头像末字与 {{user}}）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SectionTitle("外观")
            val themeLabels = listOf("跟随系统", "浅色", "深色")
            var themeExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = themeExpanded, onExpandedChange = { themeExpanded = it }) {
                OutlinedTextField(
                    value = themeLabels.getOrNull(settings.themeMode) ?: "跟随系统",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("主题") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(themeExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth().padding(horizontal = 16.dp)
                )
                ExposedDropdownMenu(expanded = themeExpanded, onDismissRequest = { themeExpanded = false }) {
                    themeLabels.forEachIndexed { index, label ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                vm.setTheme(index)
                                onThemeChanged(index)
                                themeExpanded = false
                            }
                        )
                    }
                }
            }

            Text("字体大小：${settings.fontSize}sp", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            Slider(
                value = settings.fontSize.toFloat(),
                onValueChange = { vm.setFontSize(it.toInt()) },
                valueRange = 12f..24f,
                steps = 11,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            SectionTitle("高级")
            SwitchRow("启用工具调用（function calling）", settings.toolsEnabled) {
                vm.setToolsEnabled(it)
            }
            Text("全局 token 预算（上限 1,000,000）", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Slider(
                value = settings.tokenBudget.toFloat().coerceIn(2000f, 1000000f),
                onValueChange = { vm.setTokenBudget(it.toInt()) },
                valueRange = 2000f..1000000f,
                steps = 20,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            OutlinedTextField(
                value = budgetText,
                onValueChange = { v ->
                    // 只允许数字，输入过程中不强制改写文本；合法范围(1000..1000000)才写盘
                    val digits = v.filter { it.isDigit() }.take(7)
                    budgetText = digits
                    digits.toIntOrNull()?.let { n ->
                        if (n in 1000..1000000) vm.setTokenBudget(n)
                    }
                },
                label = { Text("精确数值（1000–1000000）") },
                singleLine = true,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .onFocusChanged { budgetFocused = it.isFocused }
            )
            SwitchRow("开发者模式（查看 Prompt）", settings.developerMode) {
                vm.setDeveloperMode(it)
                onDeveloperChanged(it)
            }
            SwitchRow("配置中明文显示 API Key", settings.showKeyPlain) { vm.setShowKeyPlain(it) }

            SectionTitle("全局预设")
            Column(Modifier.padding(horizontal = 16.dp)) {
                PresetManager(container, PresetScope.GLOBAL, 0L, "全局预设（酒馆格式）")
            }

            SectionTitle("数据")
            SettingsItem("导出全部备份", "角色 + 会话 + 消息 + 记忆 + 预设 + API 配置") {
                exportLauncher.launch("rpchat-backup-${System.currentTimeMillis()}.json")
            }
            SettingsItem("导入备份", "从 JSON 备份恢复（会覆盖现有数据）") {
                importLauncher.launch("application/json")
            }

            val versionName = remember {
                try {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                } catch (e: Exception) { "未知" }
            }
            Text(
                "RP Chat v$versionName · 仅本机测试使用 · 数据不上传 · API Key 混淆存储",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("导入备份") },
            text = { Text("导入会覆盖当前所有角色、会话、消息、记忆、预设与 API 配置，且不可恢复。确定继续吗？") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        val result = container.backupManager.import(text)
                        showMessage(result.fold({ it }, { "导入失败：${it.message}" }))
                    }
                }) { Text("覆盖导入", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingsItem(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, null)
    }
}
