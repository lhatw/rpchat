package com.rpchat.app.ui.skill

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SkillEntity
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch

@Composable
fun SkillScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: SkillViewModel = viewModel(factory = SkillViewModel.Factory(container))
    val skills by vm.skills.collectAsState(initial = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteTarget by remember { mutableStateOf<SkillEntity?>(null) }
    fun showMessage(msg: String) { scope.launch { snackbarHostState.showSnackbar(msg) } }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val r = container.skillRepo.importFromUri(uri)
                showMessage(r.fold({ "已导入 $it 个技能" }, { "导入失败：${it.message}" }))
            }
        }
    }

    val c = LocalAesthetic.current
    AestheticPage(snackbarHostState = snackbarHostState) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(
                title = "技能",
                subtitle = "SKILL.md · 渐进式披露",
                onBack = onBack,
                actions = {
                    GlassIconButton(
                        Icons.Filled.FileUpload, "导入 SKILL.md / ZIP",
                        onClick = { importLauncher.launch("*/*") }
                    )
                }
            )
            Text(
                "兼容 AstrBot / Claude 的 SKILL.md 格式（YAML frontmatter + 正文）。导入后需在会话设置里开启工具调用才会生效。",
                style = MaterialTheme.typography.bodySmall,
                color = c.inkSoft,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            if (skills.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.AutoAwesome,
                        title = "还没有技能",
                        subtitle = "导入 SKILL.md 或 ZIP，让角色学会新能力",
                        actionText = "导入技能"
                    ) { importLauncher.launch("*/*") }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(skills, key = { it.id }) { skill ->
                        SkillCard(
                            skill = skill,
                            onToggle = { scope.launch { vm.setEnabled(skill, !skill.enabled) } },
                            onDelete = { deleteTarget = skill }
                        )
                    }
                }
            }
        }

        deleteTarget?.let { target ->
            AestheticConfirmDialog(
                title = "删除技能",
                message = "确定删除技能「${target.name}」吗？删除后不可恢复。",
                confirmText = "删除",
                onConfirm = {
                    scope.launch { vm.delete(target) }
                    deleteTarget = null
                },
                onDismiss = { deleteTarget = null }
            )
        }
    }
}

@Composable
private fun SkillCard(skill: SkillEntity, onToggle: () -> Unit, onDelete: () -> Unit) {
    val c = LocalAesthetic.current
    GlassCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(c.primarySoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(21.dp), tint = c.primaryDeep)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        skill.name,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp
                        ),
                        color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (skill.description.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            skill.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.inkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            lineHeight = 18.sp
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                PetalSwitch(checked = skill.enabled, onCheckedChange = { onToggle() })
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillTag(if (skill.builtin) "内置" else "自定义")
                Spacer(Modifier.weight(1f))
                GlassIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "删除",
                    onClick = onDelete,
                    size = 34.dp,
                    iconSize = 18.dp,
                    tint = c.error
                )
            }
        }
    }
}
