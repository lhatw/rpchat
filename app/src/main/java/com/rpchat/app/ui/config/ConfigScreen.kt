package com.rpchat.app.ui.config

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch

@Composable
fun ConfigScreen(container: AppContainer, onEditProfile: (String) -> Unit) {
    val vm: ConfigViewModel = viewModel(factory = ConfigViewModel.Factory(container))
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    val c = LocalAesthetic.current

    // 测试反馈改为各卡片内显示（见 ConfigCard），避免全局 Snackbar 被列表遮挡
    var deleteTargetId by remember { mutableStateOf<String?>(null) }

    // 按分类分组（保留 ApiCategory.ALL 顺序，未知分类归到"其他"）
    val grouped = remember(state.profiles) {
        ApiCategory.ALL.associateWith { cat ->
            state.profiles.filter { (it.category.ifBlank { ApiCategory.CHAT }) == cat }
        }.filterValues { it.isNotEmpty() }
    }

    AestheticPage {
        Column(Modifier.fillMaxSize()) {
            PageHeader(title = "API 配置", subtitle = "仅存本机 · API Key 混淆保存")
            if (state.profiles.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.CloudOff,
                        title = "还没有 API 配置",
                        subtitle = "添加你的第一个 AI 连接",
                        actionText = "新增配置"
                    ) { onEditProfile("new") }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 20.dp, end = 20.dp, top = 4.dp,
                        bottom = bottomBarSpacer() + 84.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    grouped.forEach { (category, profiles) ->
                        item(key = "header_$category") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(8.dp).clip(CircleShape).background(c.primary)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    category,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = c.ink
                                )
                                Spacer(Modifier.width(8.dp))
                                PillTag("${profiles.size}")
                            }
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

        if (state.profiles.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 96.dp)
            ) {
                PeachButton(
                    text = "新增配置",
                    onClick = { onEditProfile("new") },
                    icon = Icons.Filled.Add
                )
            }
        }

        deleteTargetId?.let { id ->
            val target = state.profiles.firstOrNull { it.id == id }
            AestheticConfirmDialog(
                title = "删除 API 配置",
                message = "确定删除配置「${target?.name ?: ""}」吗？删除后不可恢复。",
                confirmText = "删除",
                onConfirm = {
                    vm.deleteProfile(id)
                    deleteTargetId = null
                },
                onDismiss = { deleteTargetId = null }
            )
        }
    }
}

private fun categoryIcon(category: String): ImageVector = when (category) {
    ApiCategory.EMBEDDING -> Icons.Filled.BlurOn
    ApiCategory.TTS -> Icons.Filled.RecordVoiceOver
    ApiCategory.IMAGE -> Icons.Filled.Image
    else -> Icons.Filled.ChatBubbleOutline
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
    val c = LocalAesthetic.current
    var expanded by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    GlassCard(onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(c.primarySoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(categoryIcon(profile.category), null, Modifier.size(22.dp), tint = c.primaryDeep)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        profile.name,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp
                        ),
                        color = c.ink,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (isActive) {
                        Spacer(Modifier.width(6.dp))
                        PillTag("使用中", icon = Icons.Filled.Check)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    profile.model.ifBlank { "未设置模型" },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = c.inkFaint, modifier = Modifier.size(22.dp)
            )
        }

        if (expanded) {
            Spacer(Modifier.height(12.dp))
            HairDivider()
            Spacer(Modifier.height(12.dp))
            InfoRow("Base URL", profile.baseUrl)
            InfoRow("模型", profile.model)
            InfoRow("API Key", profile.maskedKey())
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PillTag("temp ${"%.2f".format(java.util.Locale.US, profile.temperature)}")
                PillTag("top_p ${"%.2f".format(java.util.Locale.US, profile.topP)}")
                PillTag("max ${profile.maxTokens}")
                PillTag("上下文 ${profile.contextMessages} 条")
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isActive) {
                    PeachGhostButton(
                        text = "设为默认",
                        onClick = onActivate,
                        modifier = Modifier.weight(1f),
                        height = 44.dp
                    )
                }
                PeachButton(
                    text = if (testing) "测试中…" else "测试连接",
                    onClick = {
                        testing = true
                        testResult = null
                        onTest { msg, ok -> testResult = msg to ok; testing = false }
                    },
                    enabled = !testing,
                    loading = testing,
                    modifier = Modifier.weight(1f),
                    height = 44.dp
                )
            }
            if (testing) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = c.primary, trackColor = c.outline
                )
            }
            testResult?.let { (msg, ok) ->
                Spacer(Modifier.height(10.dp))
                val tone = if (ok) c.success else c.error
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(tone.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                        null, Modifier.size(16.dp), tint = tone
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) c.ink else c.error,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PeachGhostButton("编辑", onEdit, icon = Icons.Filled.Edit, height = 34.dp)
                PeachGhostButton("复制", onDuplicate, icon = Icons.Filled.ContentCopy, height = 34.dp)
                PeachGhostButton("删除", onDelete, icon = Icons.Filled.Delete, tint = c.error, height = 34.dp)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val c = LocalAesthetic.current
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = c.inkFaint,
            modifier = Modifier.width(76.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = c.ink,
            modifier = Modifier.weight(1f)
        )
    }
}
