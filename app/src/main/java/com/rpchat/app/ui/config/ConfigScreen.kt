package com.rpchat.app.ui.config

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.AppContainer
import com.rpchat.app.ui.components.SliderField
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(container: AppContainer, onEditProfile: (String) -> Unit) {
    val vm: ConfigViewModel = viewModel(factory = ConfigViewModel.Factory(container))
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()

    // 测试反馈改为各卡片内显示（见 ConfigCard），避免全局 Snackbar 被列表遮挡
    var deleteTargetId by remember { mutableStateOf<String?>(null) }

    // 按分类分组（保留 ApiCategory.ALL 顺序，未知分类归到"其他"）
    val grouped = remember(state.profiles) {
        ApiCategory.ALL.associateWith { cat ->
            state.profiles.filter { (it.category.ifBlank { ApiCategory.CHAT }) == cat }
        }.filterValues { it.isNotEmpty() }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopAppBar(title = { Text("API 配置") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEditProfile("new") }) {
                Icon(Icons.Filled.Add, "新增配置")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Text(
                "仅本机测试使用 · 配置保存在本地，API Key 混淆存储",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (state.profiles.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.CloudOff, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text("还没有 API 配置", style = MaterialTheme.typography.titleMedium)
                        Text("点右下角 + 添加你的第一个配置", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    grouped.forEach { (category, profiles) ->
                        item(key = "header_$category") {
                            Text(
                                "$category（${profiles.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                        items(profiles, key = { it.id }) { profile ->
                            ConfigCard(
                                profile = profile,
                                isActive = profile.id == state.activeProfileId,
                                onActivate = { vm.setActive(profile.id) },
                                onEdit = { onEditProfile(profile.id) },
                                onDuplicate = { vm.duplicateProfile(profile.id) },
                                onDelete = { deleteTargetId = profile.id },
                                onTest = { onResult ->
                                    scope.launch {
                                        val r = vm.testConnection(profile)
                                        onResult(r.error ?: r.content, r.error == null)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    deleteTargetId?.let { id ->
        val target = state.profiles.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = { Text("删除 API 配置") },
            text = { Text("确定删除配置「${target?.name ?: ""}」吗？删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteProfile(id)
                    deleteTargetId = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTargetId = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ConfigCard(
    profile: ApiProfile,
    isActive: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onTest: (onResult: (String, Boolean) -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Api, null)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium)
                    Text(profile.model, style = MaterialTheme.typography.bodySmall)
                }
                if (isActive) {
                    AssistChip(onClick = {}, label = { Text("使用中") }, leadingIcon = { Icon(Icons.Filled.Check, null, modifier = Modifier.size(14.dp)) })
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                InfoRow("Base URL", profile.baseUrl)
                InfoRow("模型", profile.model)
                InfoRow("API Key", profile.maskedKey())
                InfoRow("参数", "temp=${profile.temperature} · top_p=${profile.topP} · max=${profile.maxTokens} · 上下文=${profile.contextMessages}条")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!isActive) Button(onClick = onActivate, modifier = Modifier.weight(1f)) { Text("设为默认") }
                    OutlinedButton(
                        onClick = {
                            testing = true
                            testResult = null
                            onTest { msg, ok -> testResult = msg to ok; testing = false }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !testing
                    ) { Text(if (testing) "测试中…" else "测试连接") }
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "编辑") }
                    IconButton(onClick = onDuplicate) { Icon(Icons.Filled.ContentCopy, "复制") }
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "删除") }
                }
                if (testing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
                }
                testResult?.let { (msg, ok) ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text("$label：", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigEditorDialog(
    container: AppContainer,
    initial: ApiProfile?,
    showKeyPlain: Boolean,
    onDismiss: () -> Unit,
    onSave: (ApiProfile) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: ApiCategory.CHAT) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "") }
    var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
    var model by remember { mutableStateOf(initial?.model ?: "") }
    var temperature by remember { mutableStateOf((initial?.temperature ?: 0.8f).toString()) }
    var topP by remember { mutableStateOf((initial?.topP ?: 0.9f).toString()) }
    var maxTokens by remember { mutableStateOf((initial?.maxTokens ?: 2048).toString()) }
    var contextMessages by remember { mutableStateOf((initial?.contextMessages ?: 40).toString()) }
    var keyVisible by remember { mutableStateOf(showKeyPlain) }
    var error by remember { mutableStateOf<String?>(null) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsExpanded by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增 API 配置" else "编辑 API 配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("配置名称", name) { name = it }
                ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                    OutlinedTextField(
                        value = category, onValueChange = {}, readOnly = true,
                        label = { Text("配置分类") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        ApiCategory.ALL.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = { category = cat; categoryExpanded = false }
                            )
                        }
                    }
                }
                Field("Base URL（到 /v1 为止）", baseUrl) { baseUrl = it }
                OutlinedTextField(
                    value = apiKey, onValueChange = { apiKey = it },
                    label = { Text("API Key") }, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { keyVisible = !keyVisible }) {
                            Icon(if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                        }
                    }
                )
                ExposedDropdownMenuBox(expanded = modelsExpanded, onExpandedChange = { modelsExpanded = it }) {
                    OutlinedTextField(
                        value = model, onValueChange = { model = it },
                        label = { Text("模型名") }, singleLine = true,
                        trailingIcon = {
                            if (fetchedModels.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(modelsExpanded)
                        },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    if (fetchedModels.isNotEmpty()) {
                        ExposedDropdownMenu(expanded = modelsExpanded, onDismissRequest = { modelsExpanded = false }) {
                            fetchedModels.forEach { m ->
                                DropdownMenuItem(text = { Text(m) }, onClick = { model = m; modelsExpanded = false })
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        fetchingModels = true
                        error = null
                        scope.launch {
                            val probe = ApiProfile(
                                id = initial?.id ?: "probe",
                                name = name, baseUrl = baseUrl, apiKey = apiKey, model = model,
                                category = ApiCategory.CHAT
                            )
                            val r = container.modelGateway.fetchModels(probe)
                            r.fold(
                                onSuccess = { models ->
                                    fetchedModels = models
                                    if (model.isBlank() && models.isNotEmpty()) model = models.first()
                                    modelsExpanded = models.isNotEmpty()
                                },
                                onFailure = { error = "拉取模型失败：${it.message}" }
                            )
                            fetchingModels = false
                        }
                    },
                    enabled = baseUrl.isNotBlank() && !fetchingModels,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (fetchingModels) "拉取中…" else "拉取模型列表") }
                SliderField("temperature", temperature, (temperature.toFloatOrNull() ?: 0.8f), 0f..2f, 40,
                    { temperature = it.toString() }, { temperature = it })
                SliderField("top_p", topP, (topP.toFloatOrNull() ?: 0.9f), 0f..1f, 40,
                    { topP = it.toString() }, { topP = it })
                SliderField("max_tokens", maxTokens, (maxTokens.toIntOrNull() ?: 2048).toFloat(), 128f..32768f, 40,
                    { maxTokens = it.toInt().toString() }, { maxTokens = it })
                SliderField("上下文条数", contextMessages, (contextMessages.toIntOrNull() ?: 40).toFloat(), 4f..200f, 49,
                    { contextMessages = it.toInt().toString() }, { contextMessages = it })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank() || baseUrl.isBlank() || model.isBlank()) {
                    error = "名称、Base URL、模型名必填"
                    return@TextButton
                }
                val profile = ApiProfile(
                    id = initial?.id ?: UUID.randomUUID().toString(),
                    name = name.trim(),
                    baseUrl = baseUrl.trim(),
                    apiKey = apiKey.trim(),
                    model = model.trim(),
                    category = category,
                    temperature = temperature.toFloatOrNull() ?: 0.8f,
                    topP = topP.toFloatOrNull() ?: 0.9f,
                    maxTokens = maxTokens.toIntOrNull() ?: 2048,
                    contextMessages = contextMessages.toIntOrNull() ?: 40,
                    createdAt = initial?.createdAt ?: System.currentTimeMillis()
                )
                onSave(profile)
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun Field(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        singleLine = true
    )
}
