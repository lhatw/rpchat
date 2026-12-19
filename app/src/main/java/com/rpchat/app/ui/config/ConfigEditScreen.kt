package com.rpchat.app.ui.config

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.ui.components.SliderField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

/** API 配置编辑页（独立页面，非弹窗）。profileId 为 "new" 时新建 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigEditScreen(
    container: AppContainer,
    profileId: String,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ApiCategory.CHAT) }
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var temperature by remember { mutableStateOf("0.8") }
    var topP by remember { mutableStateOf("0.9") }
    var maxTokens by remember { mutableStateOf("2048") }
    var contextMessages by remember { mutableStateOf("40") }
    var keyVisible by remember { mutableStateOf(false) }

    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsExpanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(profileId == "new") }
    // 编辑已有配置时保留其未在表单中展示的字段（createdAt / topK / 惩罚项等）
    var original by remember { mutableStateOf<ApiProfile?>(null) }

    LaunchedEffect(profileId) {
        if (profileId != "new") {
            container.apiConfigRepo.state.first().profiles.firstOrNull { it.id == profileId }?.let { p ->
                original = p
                name = p.name
                category = p.category
                baseUrl = p.baseUrl
                apiKey = p.apiKey
                model = p.model
                temperature = p.temperature.toString()
                topP = p.topP.toString()
                maxTokens = p.maxTokens.toString()
                contextMessages = p.contextMessages.toString()
            }
            loaded = true
        }
        // 遵循设置中的“配置中明文显示 API Key”
        if (container.settingsRepo.settings.first().showKeyPlain) keyVisible = true
    }

    fun buildProfile(id: String): ApiProfile {
        val orig = original
        val edited = (orig ?: ApiProfile(id = id, name = "", baseUrl = "", apiKey = "", model = "")).copy(
            id = id,
            name = name.trim(), baseUrl = baseUrl.trim(), apiKey = apiKey.trim(),
            model = model.trim(), category = category,
            temperature = temperature.toFloatOrNull() ?: 0.8f,
            topP = topP.toFloatOrNull() ?: 0.9f,
            maxTokens = maxTokens.toIntOrNull() ?: 2048,
            contextMessages = contextMessages.toIntOrNull() ?: 40
        )
        return edited
    }

    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (profileId == "new") "新增 API 配置" else "编辑 API 配置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = {
                    TextButton(onClick = {
                        if (name.isBlank() || baseUrl.isBlank() || model.isBlank()) {
                            feedback = "名称、Base URL、模型名必填"; isError = true
                            return@TextButton
                        }
                        scope.launch {
                            container.apiConfigRepo.saveProfile(buildProfile(if (profileId == "new") UUID.randomUUID().toString() else profileId))
                            onBack()
                        }
                    }) { Text("保存") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("配置名称 *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                    OutlinedTextField(
                        value = category, onValueChange = {}, readOnly = true,
                        label = { Text("配置分类") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        ApiCategory.ALL.forEach { cat ->
                            DropdownMenuItem(text = { Text(cat) }, onClick = { category = cat; categoryExpanded = false })
                        }
                    }
                }
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL（到 /v1 为止）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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

                // 模型名 + 拉取模型
                ExposedDropdownMenuBox(expanded = modelsExpanded, onExpandedChange = { modelsExpanded = it }) {
                    OutlinedTextField(
                        value = model, onValueChange = { model = it },
                        label = { Text("模型名 *（可手动输入或下拉选择）") }, singleLine = true,
                        trailingIcon = { if (fetchedModels.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(modelsExpanded) },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            busy = true; feedback = null
                            scope.launch {
                                val r = container.modelGateway.fetchModels(buildProfile("probe"))
                                r.fold(
                                    onSuccess = { models ->
                                        fetchedModels = models
                                        if (model.isBlank() && models.isNotEmpty()) model = models.first()
                                        feedback = "拉取到 ${models.size} 个模型，可在下拉框选择"
                                        isError = false
                                    },
                                    onFailure = { feedback = "拉取失败：${it.message}"; isError = true }
                                )
                                busy = false
                            }
                        },
                        enabled = baseUrl.isNotBlank() && !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (busy) "请求中…" else "拉取模型列表") }
                    OutlinedButton(
                        onClick = {
                            busy = true; feedback = null
                            scope.launch {
                                val r = container.modelGateway.testConnection(buildProfile("probe"))
                                feedback = r.error ?: r.content
                                isError = r.error != null
                                busy = false
                            }
                        },
                        enabled = baseUrl.isNotBlank() && !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("测试连接") }
                }
                feedback?.let {
                    Text(it, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall)
                }

                SliderField("temperature", temperature, (temperature.toFloatOrNull() ?: 0.8f), 0f..2f, 40,
                    { temperature = it.toString() }, { temperature = it })
                SliderField("top_p", topP, (topP.toFloatOrNull() ?: 0.9f), 0f..1f, 40,
                    { topP = it.toString() }, { topP = it })
                SliderField("max_tokens", maxTokens, (maxTokens.toIntOrNull() ?: 2048).toFloat(), 128f..32768f, 40,
                    { maxTokens = it.toInt().toString() }, { maxTokens = it })
                SliderField("上下文条数", contextMessages, (contextMessages.toIntOrNull() ?: 40).toFloat(), 4f..200f, 49,
                    { contextMessages = it.toInt().toString() }, { contextMessages = it })
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
