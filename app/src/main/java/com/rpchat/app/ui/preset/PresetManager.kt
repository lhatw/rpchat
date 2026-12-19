package com.rpchat.app.ui.preset

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.PresetEntity
import com.rpchat.app.data.model.PresetScope
import kotlinx.coroutines.launch

/**
 * 通用预设管理组件：导入酒馆 preset JSON、列表、启用/停用、删除、查看内容。
 * scope + ownerId 决定作用范围（全局/角色/会话）。
 */
@Composable
fun PresetManager(
    container: AppContainer,
    scope: Int,
    ownerId: Long,
    title: String = "推理预设（酒馆格式）"
) {
    val context = LocalContext.current
    val scopeCoroutine = rememberCoroutineScope()
    val presets by container.presetRepo.getByOwner(scope, ownerId).collectAsState(initial = emptyList())
    var importing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<PresetEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<PresetEntity?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scopeCoroutine.launch {
            importing = true
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (text.isNullOrBlank()) {
                    message = "读取文件失败或文件为空"
                } else {
                    val parsed = container.presetRepo.parse(text)
                    parsed.onSuccess { p ->
                        container.presetRepo.insert(scope, ownerId, p)
                        message = "已导入预设：${p.name}"
                    }.onFailure { e ->
                        message = "解析失败：${e.message ?: "不是有效的预设 JSON"}"
                    }
                }
            } finally {
                importing = false
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(
            when (scope) {
                PresetScope.GLOBAL -> "对所有会话生效（最低优先级）"
                PresetScope.CHARACTER -> "对该角色的所有会话生效（中优先级）"
                else -> "仅对当前会话生效（最高优先级）"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { importLauncher.launch("application/json") },
            enabled = !importing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.FileUpload, null)
            Spacer(Modifier.width(8.dp))
            Text(if (importing) "导入中…" else "导入酒馆预设 JSON")
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (presets.isEmpty()) {
            Text(
                "暂无预设。可在酒馆导出 preset JSON 后导入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { p ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyMedium)
                                val parts = mutableListOf<String>()
                                p.temperature?.let { parts += "T=$it" }
                                p.topP?.let { parts += "top_p=$it" }
                                p.topK?.let { parts += "top_k=$it" }
                                p.maxTokens?.let { parts += "max=$it" }
                                if (p.promptTemplate.isNotBlank()) parts += "含提示词"
                                Text(
                                    parts.joinToString(" · ").ifBlank { "无覆盖参数" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = p.enabled,
                                onCheckedChange = { scopeCoroutine.launch { container.presetRepo.setEnabled(p, it) } }
                            )
                            IconButton(onClick = { viewing = p }) { Icon(Icons.Filled.Visibility, "查看") }
                            IconButton(onClick = { deleteTarget = p }) { Icon(Icons.Filled.Delete, "删除") }
                        }
                    }
                }
            }
        }
    }

    viewing?.let { p ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(p.name) },
            text = {
                Text(
                    p.rawJson.ifBlank { "（无原始数据）" },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 400.dp)
                )
            },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("关闭") } }
        )
    }

    deleteTarget?.let { p ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除预设") },
            text = { Text("确定删除预设「${p.name}」吗？删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scopeCoroutine.launch { container.presetRepo.delete(p) }
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}
