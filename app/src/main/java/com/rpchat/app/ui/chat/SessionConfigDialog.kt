package com.rpchat.app.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.ui.config.ConfigViewModel
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.data.model.PresetScope

/** 会话右上角独立设置：模型 / 推理参数 / 会话记忆文档 / RAG / 会话备注 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionConfigDialog(
    container: AppContainer,
    session: SessionEntity?,
    onDismiss: () -> Unit,
    onSave: (
        enabled: Boolean, profileId: String?, model: String?,
        temperature: Float?, topP: Float?, maxTokens: Int?, context: Int?,
        memoryDoc: String, ragEnabled: Boolean, ragTopK: Int,
        contextStrategy: Int, tokenBudget: Int, toolsEnabled: Boolean,
        title: String, note: String
    ) -> Unit,
    onFunctionProfiles: (String?, String?, String?, String?, Int) -> Unit,
    onStateConfig: (Boolean, String) -> Unit,
    onClearState: () -> Unit,
    onClearMessages: () -> Unit
) {
    val configVm: ConfigViewModel = viewModel(factory = ConfigViewModel.Factory(container))
    val configState by configVm.state.collectAsState()
    val profiles = configState.profiles

    var enabled by remember { mutableStateOf(session?.useSessionOverride ?: false) }
    // null 表示显式选择「全局默认」
    var profileId by remember { mutableStateOf(session?.overrideProfileId) }
    var model by remember { mutableStateOf(session?.overrideModel ?: "") }
    var temperature by remember { mutableStateOf(session?.temperature?.toString() ?: "") }
    var topP by remember { mutableStateOf(session?.topP?.toString() ?: "") }
    var maxTokens by remember { mutableStateOf(session?.maxTokens?.toString() ?: "") }
    var context by remember { mutableStateOf(session?.contextMessages?.toString() ?: "") }
    var memoryDoc by remember { mutableStateOf(session?.sessionMemoryDoc ?: "") }
    var note by remember { mutableStateOf(session?.note ?: "") }
    var title by remember { mutableStateOf(session?.title ?: "") }
    var ragEnabled by remember { mutableStateOf(session?.ragEnabled ?: false) }
    var ragTopK by remember { mutableStateOf((session?.ragTopK ?: 3).toString()) }
    var contextStrategy by remember { mutableIntStateOf(session?.contextStrategy ?: 0) }
    var tokenBudget by remember { mutableStateOf((session?.tokenBudget ?: 0).toString()) }
    var toolsEnabled by remember { mutableStateOf(session?.toolsEnabled ?: false) }
    var profileExpanded by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }

    // 各功能专用 API 配置
    var memoryProfileId by remember { mutableStateOf(session?.memoryProfileId) }
    var embeddingProfileId by remember { mutableStateOf(session?.embeddingProfileId) }
    var ttsProfileId by remember { mutableStateOf(session?.ttsProfileId) }
    var imageProfileId by remember { mutableStateOf(session?.imageProfileId) }
    var retrievalMode by remember { mutableIntStateOf(session?.retrievalMode ?: 0) }
    // 角色状态面板
    var stateEnabled by remember { mutableStateOf(session?.stateEnabled ?: false) }
    var stateFieldsText by remember {
        mutableStateOf(
            com.rpchat.app.domain.CharacterState.fields(session?.stateSchema ?: "").joinToString("\n")
        )
    }

    val selectedProfileName = profiles.firstOrNull { it.id == profileId }?.name
        ?: configState.activeProfile?.let { "全局默认（${it.name}）" } ?: "全局默认"

    // 留空时真正生效的全局父级参数：酒馆预设（会话>角色>全局）优先，其次配置页当前配置。
    // 这样界面显示的「全局默认」和请求实际发送的值一致，避免与外部配置看起来冲突。
    val preset by produceState<com.rpchat.app.data.model.Preset?>(
        initialValue = null,
        session?.characterId,
        session?.id,
        configState.profiles.size,
        configState.activeProfileId
    ) {
        value = if (session != null) {
            runCatching { container.presetRepo.resolve(session.characterId, session.id) }.getOrNull()
        } else null
    }
    val baseProfile = profiles.firstOrNull { it.id == profileId } ?: configState.activeProfile
    val fallbackTemp = preset?.temperature ?: baseProfile?.temperature ?: 0.8f
    val fallbackTopP = preset?.topP ?: baseProfile?.topP ?: 0.9f
    val fallbackMaxTokens = preset?.maxTokens ?: baseProfile?.maxTokens ?: 2048
    val fallbackContext = baseProfile?.contextMessages ?: 40

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        title = { Text("本会话独立设置") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用会话级设置", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                Text(
                    "关闭时本会话沿用「配置」页的全局默认模型与参数；修改下方任意模型/推理参数会自动开启会话级覆盖。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()
                Text("模型", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

                ExposedDropdownMenuBox(expanded = profileExpanded, onExpandedChange = { profileExpanded = it }) {
                    OutlinedTextField(
                        value = selectedProfileName, onValueChange = {}, readOnly = true,
                        label = { Text("API 配置") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(profileExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = profileExpanded, onDismissRequest = { profileExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("全局默认") },
                            onClick = { profileId = null; enabled = true; profileExpanded = false }
                        )
                        profiles.forEach { p ->
                            DropdownMenuItem(
                                text = { Text("${p.name}（${p.model}）") },
                                onClick = { profileId = p.id; model = ""; enabled = true; profileExpanded = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = model, onValueChange = { model = it; if (it.isNotBlank()) enabled = true },
                    label = { Text("模型名（留空用配置的模型）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                com.rpchat.app.ui.components.SliderField("temperature（留空跟随全局 $fallbackTemp）", temperature, (temperature.toFloatOrNull() ?: fallbackTemp), 0f..2f, 40,
                    { temperature = it.toString(); enabled = true }, { temperature = it; if (it.isNotBlank()) enabled = true })
                com.rpchat.app.ui.components.SliderField("top_p（留空跟随全局 $fallbackTopP）", topP, (topP.toFloatOrNull() ?: fallbackTopP), 0f..1f, 40,
                    { topP = it.toString(); enabled = true }, { topP = it; if (it.isNotBlank()) enabled = true })
                com.rpchat.app.ui.components.SliderField("max_tokens（留空跟随全局 $fallbackMaxTokens）", maxTokens, (maxTokens.toIntOrNull() ?: fallbackMaxTokens).toFloat(), 128f..32768f, 40,
                    { maxTokens = it.toInt().toString(); enabled = true }, { maxTokens = it; if (it.isNotBlank()) enabled = true })
                com.rpchat.app.ui.components.SliderField("上下文条数（留空跟随全局 $fallbackContext）", context, (context.toIntOrNull() ?: fallbackContext).toFloat(), 4f..200f, 49,
                    { context = it.toInt().toString(); enabled = true }, { context = it; if (it.isNotBlank()) enabled = true })
                Text(
                    "留空时依次跟随：酒馆预设（会话>角色>全局，若有）→ 配置页当前配置；手动填写后立即生效。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()
                Text("记忆", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = memoryDoc, onValueChange = { memoryDoc = it },
                    label = { Text("会话记忆文档（每次注入）") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp), maxLines = 6,
                    placeholder = { Text("本会话专属的长期设定…") }
                )
                OutlinedTextField(
                    value = note, onValueChange = { note = it },
                    label = { Text("会话备注（每次注入）") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), maxLines = 4
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用 RAG 检索", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = ragEnabled, onCheckedChange = { ragEnabled = it })
                }
                if (ragEnabled) {
                    OutlinedTextField(
                        value = ragTopK, onValueChange = { ragTopK = it },
                        label = { Text("RAG 召回条数") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()
                Text("上下文处理", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val strategyLabels = listOf("仅截断（保留最近N条）", "分层摘要（推荐长对话）")
                var strategyExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = strategyExpanded, onExpandedChange = { strategyExpanded = it }) {
                    OutlinedTextField(
                        value = strategyLabels.getOrNull(contextStrategy) ?: strategyLabels[0],
                        onValueChange = {}, readOnly = true,
                        label = { Text("上下文策略") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(strategyExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = strategyExpanded, onDismissRequest = { strategyExpanded = false }) {
                        strategyLabels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { contextStrategy = index; strategyExpanded = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = tokenBudget, onValueChange = { tokenBudget = it },
                    label = { Text("Token 预算（0=用全局默认）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "分层摘要会在对话变长时自动压缩早期内容为多级摘要，节省上下文空间。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()
                Text("角色状态面板", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用角色状态面板", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = stateEnabled, onCheckedChange = { stateEnabled = it })
                }
                Text(
                    "开启后每轮要求模型在回复末尾附带 <state>JSON</state> 状态更新，解析后保存并以卡片展示在聊天页顶部；标签不会显示在消息里。若模型未按要求附带，会在后台用一次额外的轻量请求（优先记忆助手 API）从回复中提取状态。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (stateEnabled) {
                    OutlinedTextField(
                        value = stateFieldsText, onValueChange = { stateFieldsText = it },
                        label = { Text("状态字段（每行一个）") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp), maxLines = 8,
                        placeholder = { Text("时间\n地点\n好感度\n心情") }
                    )
                    Text(
                        "0-100 的数值字段（如好感度）会显示进度条；改名或删除字段后旧值自动清理。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!session?.stateJson.isNullOrBlank()) {
                        TextButton(onClick = { onClearState() }) { Text("清空当前状态值") }
                    }
                }

                HorizontalDivider()
                Text("工具调用", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用本会话工具调用", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = toolsEnabled, onCheckedChange = { toolsEnabled = it })
                }
                Text(
                    "需在「设置」里开启全局工具开关，并在「技能」页导入/启用技能。模型支持 function calling 时可用。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()
                Text("各功能 API 配置", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                ProfileDropdown("记忆助手 API", profiles, memoryProfileId) { memoryProfileId = it }
                ProfileDropdown("向量检索 API", profiles, embeddingProfileId) { embeddingProfileId = it }
                ProfileDropdown("TTS API", profiles, ttsProfileId) { ttsProfileId = it }
                ProfileDropdown("图像生成 API", profiles, imageProfileId) { imageProfileId = it }
                val modeLabels = listOf("自动（有向量配置则用向量）", "本地字符检索", "向量 API 检索")
                var modeExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = modeExpanded, onExpandedChange = { modeExpanded = it }) {
                    OutlinedTextField(
                        value = modeLabels.getOrNull(retrievalMode) ?: modeLabels[0],
                        onValueChange = {}, readOnly = true,
                        label = { Text("语义检索方式") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(modeExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = modeExpanded, onDismissRequest = { modeExpanded = false }) {
                        modeLabels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { retrievalMode = index; modeExpanded = false })
                        }
                    }
                }

                HorizontalDivider()
                TextButton(onClick = { showPresets = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("会话预设（酒馆格式，最高优先级）")
                }
                HorizontalDivider()
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("会话标题") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                if (confirmClear) {
                    Text("确定清空全部消息？不可撤销。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onClearMessages) { Text("确定清空") }
                } else {
                    TextButton(onClick = { confirmClear = true }) { Text("清空聊天记录…") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    enabled, profileId, model.ifBlank { null },
                    temperature.toFloatOrNull(), topP.toFloatOrNull(),
                    maxTokens.toIntOrNull(), context.toIntOrNull(),
                    memoryDoc, ragEnabled, ragTopK.toIntOrNull() ?: 3,
                    contextStrategy, tokenBudget.toIntOrNull() ?: 0, toolsEnabled,
                    title, note
                )
                onFunctionProfiles(memoryProfileId, embeddingProfileId, ttsProfileId, imageProfileId, retrievalMode)
                onStateConfig(
                    stateEnabled,
                    com.rpchat.app.domain.CharacterState.encodeFields(stateFieldsText.lines())
                )
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )

    if (showPresets && session != null) {
        AlertDialog(
            onDismissRequest = { showPresets = false },
            title = { Text("会话预设") },
            text = {
                Box(Modifier.heightIn(max = 460.dp)) {
                    PresetManager(container, PresetScope.SESSION, session.id, "会话预设（酒馆格式）")
                }
            },
            confirmButton = { TextButton(onClick = { showPresets = false }) { Text("完成") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileDropdown(
    label: String,
    profiles: List<com.rpchat.app.data.model.ApiProfile>,
    selectedId: String?,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val name = profiles.firstOrNull { it.id == selectedId }?.name ?: "全局默认"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = name, onValueChange = {}, readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("全局默认") }, onClick = { onSelect(null); expanded = false })
            profiles.forEach { p ->
                DropdownMenuItem(
                    text = { Text("${p.name}（${p.category}）") },
                    onClick = { onSelect(p.id); expanded = false }
                )
            }
        }
    }
}
