package com.rpchat.app.ui.config

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

/** API 配置编辑页（独立页面，非弹窗）。profileId 为 "new" 时新建 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    val c = LocalAesthetic.current
    if (!loaded) {
        AestheticPage {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        }
        return
    }

    fun save() {
        if (name.isBlank() || baseUrl.isBlank() || model.isBlank()) {
            feedback = "名称、Base URL、模型名必填"
            isError = true
            return
        }
        scope.launch {
            container.apiConfigRepo.saveProfile(
                buildProfile(if (profileId == "new") UUID.randomUUID().toString() else profileId)
            )
            onBack()
        }
    }

    AestheticPage {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.Filled.ArrowBack, "返回", onBack)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (profileId == "new") "新增 API 配置" else "编辑 API 配置",
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = 0.4.sp
                        ),
                        color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (profileId == "new") "连接你的 AI 服务" else name.ifBlank { "连接与采样参数" },
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionMarker("01", "连接信息")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    PeachTextField(
                        value = name, onValueChange = { name = it },
                        label = "配置名称 *", singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    ExposedDropdownMenuBox(
                        expanded = categoryExpanded,
                        onExpandedChange = { categoryExpanded = it }
                    ) {
                        PeachTextField(
                            value = category, onValueChange = {}, readOnly = true,
                            label = "配置分类",
                            singleLine = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false }
                        ) {
                            ApiCategory.ALL.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat, color = c.ink) },
                                    onClick = { category = cat; categoryExpanded = false }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = baseUrl, onValueChange = { baseUrl = it },
                        label = "Base URL（到 /v1 为止）", singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = apiKey, onValueChange = { apiKey = it },
                        label = "API Key", singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            GlassIconButton(
                                icon = if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (keyVisible) "隐藏 Key" else "显示 Key",
                                onClick = { keyVisible = !keyVisible },
                                size = 34.dp, iconSize = 18.dp, tint = c.inkSoft
                            )
                        }
                    )
                }

                SectionMarker("02", "模型")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = modelsExpanded,
                        onExpandedChange = { modelsExpanded = it }
                    ) {
                        PeachTextField(
                            value = model, onValueChange = { model = it },
                            label = "模型名 *（可手动输入或下拉选择）", singleLine = true,
                            trailingIcon = {
                                if (fetchedModels.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(modelsExpanded)
                            },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        if (fetchedModels.isNotEmpty()) {
                            ExposedDropdownMenu(
                                expanded = modelsExpanded,
                                onDismissRequest = { modelsExpanded = false }
                            ) {
                                fetchedModels.forEach { m ->
                                    DropdownMenuItem(
                                        text = { Text(m, color = c.ink) },
                                        onClick = { model = m; modelsExpanded = false }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PeachGhostButton(
                            text = if (busy) "请求中…" else "拉取模型列表",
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
                            icon = Icons.Filled.CloudDownload,
                            modifier = Modifier.weight(1f),
                            height = 44.dp
                        )
                        PeachGhostButton(
                            text = "测试连接",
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
                            icon = Icons.Filled.NetworkCheck,
                            modifier = Modifier.weight(1f),
                            height = 44.dp
                        )
                    }
                    feedback?.let {
                        Spacer(Modifier.height(10.dp))
                        val tone = if (isError) c.error else c.success
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tone.copy(alpha = 0.12f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                if (isError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                                null, Modifier.size(16.dp), tint = tone
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) c.error else c.ink,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                SectionMarker("03", "采样与上下文", "滑条拖动或右侧输入框直接填写数值")
                GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                    SliderField("temperature", temperature, (temperature.toFloatOrNull() ?: 0.8f), 0f..2f, 40,
                        { temperature = it.toString() }, { temperature = it })
                    SliderField("top_p", topP, (topP.toFloatOrNull() ?: 0.9f), 0f..1f, 40,
                        { topP = it.toString() }, { topP = it })
                    SliderField("max_tokens", maxTokens, (maxTokens.toIntOrNull() ?: 2048).toFloat(), 128f..32768f, 40,
                        { maxTokens = it.toInt().toString() }, { maxTokens = it })
                    SliderField("上下文条数", contextMessages, (contextMessages.toIntOrNull() ?: 40).toFloat(), 4f..200f, 49,
                        { contextMessages = it.toInt().toString() }, { contextMessages = it })
                }
                Spacer(Modifier.height(4.dp))
            }

            // 吸底保存栏
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(c.canvas.copy(alpha = 0.94f))
                    .windowInsetsPadding(
                        WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
                    )
            ) {
                HairDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PeachGhostButton(
                        text = "取消",
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        height = 48.dp
                    )
                    PeachButton(
                        text = "保存",
                        onClick = { save() },
                        icon = Icons.Filled.Check,
                        modifier = Modifier.weight(2f),
                        height = 48.dp
                    )
                }
            }
        }
    }
}
