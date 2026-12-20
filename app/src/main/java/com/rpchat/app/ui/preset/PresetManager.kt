package com.rpchat.app.ui.preset

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.PresetEntity
import com.rpchat.app.data.model.PresetScope
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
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
    val c = LocalAesthetic.current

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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = TextStyle(
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.2.sp
                    ),
                    color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when (scope) {
                        PresetScope.GLOBAL -> "对所有会话生效（最低优先级）"
                        PresetScope.CHARACTER -> "对该角色的所有会话生效（中优先级）"
                        else -> "仅对当前会话生效（最高优先级）"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = c.inkFaint
                )
            }
            if (presets.isNotEmpty()) PillTag("${presets.size}")
        }
        Spacer(Modifier.height(10.dp))
        PeachGhostButton(
            text = if (importing) "导入中…" else "导入酒馆预设 JSON",
            onClick = { importLauncher.launch("application/json") },
            enabled = !importing,
            icon = Icons.Filled.FileUpload,
            modifier = Modifier.fillMaxWidth(),
            height = 42.dp
        )
        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = c.primaryDeep)
        }

        if (presets.isEmpty()) {
            Text(
                "暂无预设。可在酒馆导出 preset JSON 后导入。",
                style = MaterialTheme.typography.bodySmall,
                color = c.inkFaint,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { p ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(c.surfaceSoft.copy(alpha = if (c.isDark) 0.55f else 0.65f))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                val parts = mutableListOf<String>()
                                p.temperature?.let { parts += "T=$it" }
                                p.topP?.let { parts += "top_p=$it" }
                                p.topK?.let { parts += "top_k=$it" }
                                p.maxTokens?.let { parts += "max=$it" }
                                if (p.promptTemplate.isNotBlank()) parts += "含提示词"
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    parts.joinToString(" · ").ifBlank { "无覆盖参数" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.inkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            PetalSwitch(
                                checked = p.enabled,
                                onCheckedChange = { scopeCoroutine.launch { container.presetRepo.setEnabled(p, it) } }
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PeachGhostButton(
                                "查看", { viewing = p },
                                icon = Icons.Filled.Visibility, height = 32.dp
                            )
                            PeachGhostButton(
                                "删除", { deleteTarget = p },
                                icon = Icons.Filled.Delete, tint = c.error, height = 32.dp
                            )
                        }
                    }
                }
            }
        }
    }

    viewing?.let { p ->
        AestheticDialog(
            onDismissRequest = { viewing = null },
            title = p.name,
            confirmText = "关闭",
            onConfirm = { viewing = null },
            dismissText = null
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    p.rawJson.ifBlank { "（无原始数据）" },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkSoft
                )
            }
        }
    }

    deleteTarget?.let { p ->
        AestheticConfirmDialog(
            title = "删除预设",
            message = "确定删除预设「${p.name}」吗？删除后不可恢复。",
            confirmText = "删除",
            onConfirm = {
                scopeCoroutine.launch { container.presetRepo.delete(p) }
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }
}
