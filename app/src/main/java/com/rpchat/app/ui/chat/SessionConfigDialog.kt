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
    onClearMessages: () -> Unit
) {
    val configVm: ConfigViewModel = viewModel(factory = ConfigViewModel.Factory(container))
    val configState by configVm.state.collectAsState()
    val profiles = configState.profiles

    var enabled by remember { mutableStateOf(session?.useSessionOverride ?: false) }
    var profileId by remember { mutableStateOf(session?.overrideProfileId ?: configState.activeProfileId) }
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

    val selectedProfileName = profiles.firstOrNull { it.id == profileId }?.name ?: "全局默认"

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
                    "关闭时本会话沿用「配置」页的全局默认模型与参数。",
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
                            onClick = { profileId = null; profileExpanded = false }
                        )
                        profiles.forEach { p ->
                            DropdownMenuItem(
                                text = { Text("${p.name}（${p.model}）") },
                                onClick = { profileId = p.id; model = ""; profileExpanded = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = model, onValueChange = { model = it },
                    label = { Text("模型名（留空用配置的模型）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(value = temperature, onValueChange = { temperature = it }, label = { Text("temperature") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(value = topP, onValueChange = { topP = it }, label = { Text("top_p") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(value = maxTokens, onValueChange = { maxTokens = it }, label = { Text("max_tokens") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Box(Modifier.weight(1f)) {
                        OutlinedTextField(value = context, onValueChange = { context = it }, label = { Text("上下文条数") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }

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
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
