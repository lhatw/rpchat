package com.rpchat.app.ui.chat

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.data.model.PresetScope
import com.rpchat.app.domain.CharacterState
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.config.ConfigViewModel
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.flow.first

/** 会话右上角独立设置：模型 / 推理参数 / 会话记忆文档 / RAG / 会话备注 / 角色状态面板 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
        mutableStateOf(CharacterState.fields(session?.stateSchema ?: "").joinToString("\n"))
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

    // 全局默认 token 预算：预算留空/填 0 时显示真实生效值；并支持 20k / 2w 这类简写
    val globalBudget by produceState(8000, session?.id) {
        value = runCatching { container.settingsRepo.settings.first().tokenBudget }.getOrDefault(8000)
    }
    val parsedBudget: Int? = parseTokenBudget(tokenBudget)
    val budgetInvalid = parsedBudget == null
    val effectiveBudget = ((parsedBudget ?: 0).takeIf { it > 0 } ?: globalBudget).coerceAtLeast(1024)
    val effectiveMaxTokens = maxTokens.toIntOrNull() ?: fallbackMaxTokens
    // 回复预留 = max_tokens 的一半；若已达到/超过上下文预算，可用上下文会被压到极小
    val reserveOverBudget = effectiveMaxTokens / 2 >= effectiveBudget

    val c = LocalAesthetic.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val strategyLabels = listOf("仅截断（保留最近N条）", "分层摘要（推荐长对话）")
    val modeLabels = listOf("自动（有向量配置则用向量）", "本地字符检索", "向量 API 检索")
    var strategyExpanded by remember { mutableStateOf(false) }
    var modeExpanded by remember { mutableStateOf(false) }

    fun save() {
        // 预算格式非法时不保存，避免静默变成 0 而回退到全局 8000
        if (budgetInvalid) return
        onSave(
            enabled, profileId, model.ifBlank { null },
            temperature.toFloatOrNull(), topP.toFloatOrNull(),
            maxTokens.toIntOrNull(), context.toIntOrNull(),
            memoryDoc, ragEnabled, ragTopK.toIntOrNull() ?: 3,
            contextStrategy, parsedBudget ?: 0, toolsEnabled,
            title, note
        )
        onFunctionProfiles(memoryProfileId, embeddingProfileId, ttsProfileId, imageProfileId, retrievalMode)
        onStateConfig(
            stateEnabled,
            CharacterState.encodeFields(stateFieldsText.lines())
        )
    }

    AestheticTheme {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = c.surfaceElevated,
            contentColor = c.ink,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            tonalElevation = 0.dp,
            dragHandle = {
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(c.primary.copy(alpha = 0.35f))
                    )
                }
            }
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .imePadding()
            ) {
                // 标题
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "本会话独立设置",
                            style = TextStyle(
                                fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                                fontSize = 22.sp, lineHeight = 30.sp, letterSpacing = 0.4.sp
                            ),
                            color = c.ink
                        )
                        if (!session?.title.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                session?.title ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 会话级覆盖开关
                    GlassCard(contentPadding = PaddingValues(16.dp)) {
                        SwitchRow(
                            label = "启用会话级设置",
                            checked = enabled,
                            onChange = { enabled = it },
                            subtitle = "关闭时沿用「配置」页的全局默认模型与参数；修改下方任意模型/推理参数会自动开启覆盖。"
                        )
                    }

                    // 模型与参数
                    SheetCard("模型与参数") {
                        ExposedDropdownMenuBox(
                            expanded = profileExpanded,
                            onExpandedChange = { profileExpanded = it }
                        ) {
                            PeachTextField(
                                value = selectedProfileName, onValueChange = {}, readOnly = true,
                                label = "API 配置",
                                singleLine = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(profileExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = profileExpanded,
                                onDismissRequest = { profileExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("全局默认", color = c.ink) },
                                    onClick = { profileId = null; enabled = true; profileExpanded = false }
                                )
                                profiles.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text("${p.name}（${p.model}）", color = c.ink) },
                                        onClick = { profileId = p.id; model = ""; enabled = true; profileExpanded = false }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PeachTextField(
                            value = model,
                            onValueChange = { model = it; if (it.isNotBlank()) enabled = true },
                            label = "模型名（留空用配置的模型）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        SliderField("temperature（留空跟随全局 $fallbackTemp）", temperature, (temperature.toFloatOrNull() ?: fallbackTemp), 0f..2f, 40,
                            { temperature = it.toString(); enabled = true }, { temperature = it; if (it.isNotBlank()) enabled = true })
                        SliderField("top_p（留空跟随全局 $fallbackTopP）", topP, (topP.toFloatOrNull() ?: fallbackTopP), 0f..1f, 40,
                            { topP = it.toString(); enabled = true }, { topP = it; if (it.isNotBlank()) enabled = true })
                        SliderField("max_tokens·单次回复上限（留空跟随全局 $fallbackMaxTokens）", maxTokens, (maxTokens.toIntOrNull() ?: fallbackMaxTokens).toFloat(), 128f..32768f, 40,
                            { maxTokens = it.toInt().toString(); enabled = true }, { maxTokens = it; if (it.isNotBlank()) enabled = true })
                        SliderField("上下文条数·历史消息条数（留空跟随全局 $fallbackContext）", context, (context.toIntOrNull() ?: fallbackContext).toFloat(), 4f..200f, 49,
                            { context = it.toInt().toString(); enabled = true }, { context = it; if (it.isNotBlank()) enabled = true })
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "留空时依次跟随：酒馆预设（会话>角色>全局）→ 配置页当前配置；手动填写后立即生效。\n" +
                                "注意：max_tokens 只是单次回复长度上限，不决定上下文大小；上下文大小由下方「上下文处理 → 上下文 Token 预算」控制。",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkFaint, lineHeight = 18.sp
                        )
                    }

                    // 记忆与检索
                    SheetCard("记忆与检索") {
                        PeachTextField(
                            value = memoryDoc, onValueChange = { memoryDoc = it },
                            label = "会话记忆文档（每次注入）",
                            placeholder = "本会话专属的长期设定…",
                            minHeight = 88.dp, maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        PeachTextField(
                            value = note, onValueChange = { note = it },
                            label = "会话备注（每次注入）",
                            minHeight = 64.dp, maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        SwitchRow("启用 RAG 检索", ragEnabled, { ragEnabled = it })
                        if (ragEnabled) {
                            PeachTextField(
                                value = ragTopK, onValueChange = { ragTopK = it },
                                label = "RAG 召回条数", singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        HairDivider(Modifier.padding(vertical = 10.dp))
                        Text("各功能 API 配置", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
                        Spacer(Modifier.height(8.dp))
                        ProfileDropdown("记忆助手 API", profiles, memoryProfileId) { memoryProfileId = it }
                        Spacer(Modifier.height(8.dp))
                        ProfileDropdown("向量检索 API", profiles, embeddingProfileId) { embeddingProfileId = it }
                        Spacer(Modifier.height(8.dp))
                        ProfileDropdown("TTS API", profiles, ttsProfileId) { ttsProfileId = it }
                        Spacer(Modifier.height(8.dp))
                        ProfileDropdown("图像生成 API", profiles, imageProfileId) { imageProfileId = it }
                        Spacer(Modifier.height(8.dp))
                        ExposedDropdownMenuBox(
                            expanded = modeExpanded,
                            onExpandedChange = { modeExpanded = it }
                        ) {
                            PeachTextField(
                                value = modeLabels.getOrNull(retrievalMode) ?: modeLabels[0],
                                onValueChange = {}, readOnly = true,
                                label = "语义检索方式",
                                singleLine = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(modeExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = modeExpanded,
                                onDismissRequest = { modeExpanded = false }
                            ) {
                                modeLabels.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        text = { Text(label, color = c.ink) },
                                        onClick = { retrievalMode = index; modeExpanded = false }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PeachGhostButton(
                            text = "会话预设（酒馆格式，最高优先级）",
                            onClick = { showPresets = true },
                            icon = Icons.Filled.Tune,
                            modifier = Modifier.fillMaxWidth(),
                            height = 42.dp
                        )
                    }

                    // 上下文处理
                    SheetCard("上下文处理") {
                        ExposedDropdownMenuBox(
                            expanded = strategyExpanded,
                            onExpandedChange = { strategyExpanded = it }
                        ) {
                            PeachTextField(
                                value = strategyLabels.getOrNull(contextStrategy) ?: strategyLabels[0],
                                onValueChange = {}, readOnly = true,
                                label = "上下文策略",
                                singleLine = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(strategyExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = strategyExpanded,
                                onDismissRequest = { strategyExpanded = false }
                            ) {
                                strategyLabels.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        text = { Text(label, color = c.ink) },
                                        onClick = { contextStrategy = index; strategyExpanded = false }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PeachTextField(
                            value = tokenBudget, onValueChange = { tokenBudget = it },
                            label = "上下文 Token 预算（0 或留空=全局默认 $globalBudget）",
                            placeholder = "例如 20000 或 20k",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when {
                                budgetInvalid -> "格式无法识别：请填数字（如 20000），或带单位简写（如 20k、2w、2万）。当前不会保存。"
                                reserveOverBudget -> "当前生效预算 $effectiveBudget tokens，但 max_tokens=$effectiveMaxTokens 会预留 ${effectiveMaxTokens / 2} tokens 给回复，可用上下文只剩 ${(effectiveBudget - effectiveMaxTokens / 2).coerceAtLeast(512)} tokens。建议降低 max_tokens 或提高预算。"
                                else -> "当前生效预算 $effectiveBudget tokens（聊天页顶部「上下文 已用/预算」的分母）；回复预留 ${effectiveMaxTokens / 2} tokens。可填 20000 或 20k。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (budgetInvalid || reserveOverBudget) c.error else c.inkFaint,
                            lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "分层摘要会在对话变长时自动压缩早期内容为多级摘要，节省上下文空间。",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkFaint, lineHeight = 18.sp
                        )
                    }

                    // 角色状态面板
                    SheetCard("角色状态面板") {
                        SwitchRow("启用角色状态面板", stateEnabled, { stateEnabled = it })
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "开启后每轮要求模型在回复末尾附带 <state>JSON</state> 状态更新，解析后保存并以卡片展示在聊天页顶部；标签不会显示在消息里。若模型未按要求附带，会在后台用一次额外的轻量请求（优先记忆助手 API）从回复中提取状态。",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkFaint, lineHeight = 18.sp
                        )
                        if (stateEnabled) {
                            Spacer(Modifier.height(10.dp))
                            PeachTextField(
                                value = stateFieldsText, onValueChange = { stateFieldsText = it },
                                label = "状态字段（每行一个）",
                                placeholder = "时间\n地点\n好感度\n心情",
                                minHeight = 88.dp, maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "0-100 的数值字段（如好感度）会显示进度条；改名或删除字段后旧值自动清理。",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.inkFaint, lineHeight = 18.sp
                            )
                            if (!session?.stateJson.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                PeachGhostButton(
                                    text = "清空当前状态值",
                                    onClick = onClearState,
                                    icon = Icons.Filled.DeleteSweep,
                                    tint = c.error,
                                    height = 36.dp
                                )
                            }
                        }
                    }

                    // 工具调用
                    SheetCard("工具调用") {
                        SwitchRow(
                            label = "启用本会话工具调用",
                            checked = toolsEnabled,
                            onChange = { toolsEnabled = it },
                            subtitle = "需在「设置」里开启全局工具开关，并在「技能」页导入/启用技能。模型支持 function calling 时可用。"
                        )
                    }

                    // 会话信息与清空
                    SheetCard("会话信息") {
                        PeachTextField(
                            value = title, onValueChange = { title = it },
                            label = "会话标题", singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        if (confirmClear) {
                            Text(
                                "确定清空全部消息？不可撤销。",
                                color = c.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PeachGhostButton(
                                    text = "取消",
                                    onClick = { confirmClear = false },
                                    modifier = Modifier.weight(1f),
                                    height = 40.dp
                                )
                                PeachGhostButton(
                                    text = "确定清空",
                                    onClick = { onClearMessages() },
                                    icon = Icons.Filled.DeleteSweep,
                                    tint = c.error,
                                    modifier = Modifier.weight(1f),
                                    height = 40.dp
                                )
                            }
                        } else {
                            PeachGhostButton(
                                text = "清空聊天记录…",
                                onClick = { confirmClear = true },
                                icon = Icons.Filled.DeleteSweep,
                                tint = c.error,
                                modifier = Modifier.fillMaxWidth(),
                                height = 40.dp
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // 吸底保存栏
                HairDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PeachGhostButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        height = 46.dp
                    )
                    PeachButton(
                        text = "保存",
                        onClick = { save() },
                        icon = Icons.Filled.Check,
                        modifier = Modifier.weight(2f),
                        height = 46.dp
                    )
                }
            }
        }

        if (showPresets && session != null) {
            AestheticDialog(
                onDismissRequest = { showPresets = false },
                title = "会话预设",
                confirmText = "完成",
                onConfirm = { showPresets = false },
                dismissText = null
            ) {
                Box(Modifier.heightIn(max = 460.dp)) {
                    PresetManager(container, PresetScope.SESSION, session.id, "会话预设（酒馆格式）")
                }
            }
        }
    }
}

@Composable
private fun SheetCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalAesthetic.current
    GlassCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            title,
            style = TextStyle(
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = 0.2.sp
            ),
            color = c.ink
        )
        Spacer(Modifier.height(10.dp))
        content()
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
    val c = LocalAesthetic.current
    var expanded by remember { mutableStateOf(false) }
    val name = profiles.firstOrNull { it.id == selectedId }?.name ?: "全局默认"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        PeachTextField(
            value = name, onValueChange = {}, readOnly = true,
            label = label,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("全局默认", color = c.ink) },
                onClick = { onSelect(null); expanded = false }
            )
            profiles.forEach { p ->
                DropdownMenuItem(
                    text = { Text("${p.name}（${p.category}）", color = c.ink) },
                    onClick = { onSelect(p.id); expanded = false }
                )
            }
        }
    }
}

/**
 * 解析上下文 Token 预算输入：
 * 支持 20000 / 20,000 / 20k / 20K / 2w / 2万；留空或 0 表示跟随全局默认；无法识别返回 null。
 */
private fun parseTokenBudget(raw: String): Int? {
    val t = raw.trim().lowercase().replace(",", "").replace("_", "").replace(" ", "")
    if (t.isEmpty()) return 0
    val mult = when {
        t.endsWith("k") || t.endsWith("千") -> 1000L
        t.endsWith("w") || t.endsWith("万") -> 10000L
        else -> 1L
    }
    val numStr = if (mult == 1L) t else t.dropLast(1)
    val num = numStr.toDoubleOrNull() ?: return null
    if (num < 0) return null
    val v = (num * mult).toLong()
    if (v > 10_000_000L) return null
    return v.toInt()
}
