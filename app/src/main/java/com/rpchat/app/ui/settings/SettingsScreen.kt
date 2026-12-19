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
    var message by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = container.backupManager.export()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                message = "备份已导出"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text != null) {
                scope.launch {
                    val result = container.backupManager.import(text)
                    message = result.fold({ it }, { "导入失败：${it.message}" })
                }
            }
        }
    }

    Scaffold(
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
                    onError = { message = it }
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("点击头像更换", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = settings.userName,
                        onValueChange = { scope.launch { vm.setUserName(it) } },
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
                value = settings.tokenBudget.toString(),
                onValueChange = { v -> v.toIntOrNull()?.let { vm.setTokenBudget(it.coerceIn(1000, 1000000)) } },
                label = { Text("精确数值") },
                singleLine = true,
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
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
            SettingsItem("导出全部备份", "角色 + 会话 + 消息 + API 配置") {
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

            message?.let { msg ->
                Snackbar(modifier = Modifier.padding(8.dp), action = { TextButton(onClick = { message = null }) { Text("知道了") } }) { Text(msg) }
            }
        }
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
