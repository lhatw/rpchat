package com.rpchat.app.ui.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MemoryEntity
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    container: AppContainer,
    characterId: Long,
    sessionId: Long = 0L,
    characterName: String = "角色",
    onBack: () -> Unit
) {
    val vm: MemoryViewModel = viewModel(factory = MemoryViewModel.Factory(container, characterId, sessionId))
    val charEntries by vm.getCharacterEntries().collectAsState(initial = emptyList())
    val sessionEntries by vm.getSessionEntries().collectAsState(initial = emptyList())
    val answerState by vm.answer.collectAsState()
    val scope = rememberCoroutineScope()

    val configState by container.apiConfigRepo.state.collectAsState(
        com.rpchat.app.data.datastore.ApiConfigState()
    )
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<MemoryEntity?>(null) }
    var question by remember { mutableStateOf("") }
    var summaryRequirement by remember { mutableStateOf("") }
    var appendToDoc by remember { mutableStateOf(false) }
    var profileExpanded by remember { mutableStateOf(false) }
    val summaryState by vm.summary.collectAsState()
    val memoryProfileId by vm.memoryProfileId.collectAsState()

    AestheticPage {
        Column(Modifier.fillMaxSize()) {
            PageHeader(title = "记忆", subtitle = "与 $characterName 的回忆", onBack = onBack)
            PillTabs(
                options = listOf("记忆条目", "记忆提问", "记忆助手"),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> MemoryEntriesTab(
                        charEntries = charEntries,
                        sessionEntries = sessionEntries,
                        hasSession = sessionId > 0,
                        onToggle = { scope.launch { vm.toggle(it) } },
                        onEdit = { editing = it },
                        onDelete = { deleteTarget = it }
                    )
                    1 -> MemoryAskTab(
                        question = question,
                        onQuestionChange = { question = it },
                        answerState = answerState,
                        onAsk = { vm.ask(question) }
                    )
                    2 -> MemoryAssistantTab(
                        requirement = summaryRequirement,
                        onRequirementChange = { summaryRequirement = it },
                        profiles = configState.profiles,
                        selectedProfileId = memoryProfileId,
                        onProfileSelected = { vm.setMemoryProfile(it) },
                        profileExpanded = profileExpanded,
                        onProfileExpandedChange = { profileExpanded = it },
                        appendToDoc = appendToDoc,
                        onAppendToDocChange = { appendToDoc = it },
                        summaryState = summaryState,
                        onSummarize = { vm.summarize(summaryRequirement, appendToDoc) }
                    )
                }
            }
        }

        if (tab == 0) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    icon = Icons.Filled.ContentPaste,
                    contentDescription = "从文档导入",
                    onClick = { showImport = true },
                    size = 46.dp,
                    iconSize = 20.dp
                )
                PeachButton(
                    text = "添加记忆",
                    onClick = { showAdd = true },
                    icon = Icons.Filled.Add,
                    height = 46.dp
                )
            }
        }

        deleteTarget?.let { target ->
            AestheticConfirmDialog(
                title = "删除记忆",
                message = "确定删除记忆「${target.content.take(40)}」吗？删除后 AI 将无法再读取，且不可恢复。",
                confirmText = "删除",
                onConfirm = {
                    scope.launch { vm.delete(target) }
                    deleteTarget = null
                },
                onDismiss = { deleteTarget = null }
            )
        }

        if (showAdd) {
            MemoryEditDialog(
                initial = null,
                defaultSession = sessionId,
                onDismiss = { showAdd = false },
                onSave = { entry -> scope.launch { vm.addEntry(entry); showAdd = false } }
            )
        }
        editing?.let { entity ->
            MemoryEditDialog(
                initial = entity,
                defaultSession = sessionId,
                onDismiss = { editing = null },
                onSave = { entry -> scope.launch { vm.update(entry); editing = null } }
            )
        }
        if (showImport) {
            ImportDialog(
                onDismiss = { showImport = false },
                onImport = { text, scopeInt ->
                    scope.launch { vm.importFromDoc(text, scopeInt); showImport = false }
                }
            )
        }
    }
}

@Composable
private fun TabSectionHeader(title: String, tag: String? = null) {
    val c = LocalAesthetic.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        if (tag != null) {
            Spacer(Modifier.width(8.dp))
            PillTag(tag)
        }
    }
}

@Composable
private fun EmptyHintCard(text: String) {
    val c = LocalAesthetic.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface.copy(alpha = if (c.isDark) 0.45f else 0.55f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.inkFaint)
    }
}

@Composable
private fun MemoryEntriesTab(
    charEntries: List<MemoryEntity>,
    sessionEntries: List<MemoryEntity>,
    hasSession: Boolean,
    onToggle: (MemoryEntity) -> Unit,
    onEdit: (MemoryEntity) -> Unit,
    onDelete: (MemoryEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomBarSpacer() + 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { TabSectionHeader("角色记忆", "跨会话生效") }
        if (charEntries.isEmpty()) {
            item { EmptyHintCard("暂无角色记忆，点右下角添加或从文档导入") }
        }
        items(charEntries, key = { it.id }) { entry ->
            MemoryCard(entry, onToggle, onEdit, onDelete)
        }
        if (hasSession) {
            item { TabSectionHeader("会话记忆", "仅本对话生效") }
            if (sessionEntries.isEmpty()) {
                item { EmptyHintCard("暂无会话记忆") }
            }
            items(sessionEntries, key = { it.id }) { entry ->
                MemoryCard(entry, onToggle, onEdit, onDelete)
            }
        }
    }
}

@Composable
private fun MemoryCard(
    entry: MemoryEntity,
    onToggle: (MemoryEntity) -> Unit,
    onEdit: (MemoryEntity) -> Unit,
    onDelete: (MemoryEntity) -> Unit
) {
    val c = LocalAesthetic.current
    GlassCard(contentPadding = PaddingValues(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Checkbox(
                checked = entry.enabled,
                onCheckedChange = { onToggle(entry) },
                colors = CheckboxDefaults.colors(
                    checkedColor = c.primary,
                    uncheckedColor = c.outlineStrong,
                    checkmarkColor = c.onPrimary
                )
            )
            Column(Modifier.weight(1f).padding(top = 8.dp)) {
                if (entry.category.isNotBlank()) {
                    PillTag(entry.category)
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    entry.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.ink.copy(alpha = if (entry.enabled) 1f else 0.42f),
                    lineHeight = 22.sp
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(
                    icon = Icons.Filled.Edit,
                    contentDescription = "编辑",
                    onClick = { onEdit(entry) },
                    size = 32.dp, iconSize = 16.dp, tint = c.inkSoft
                )
                Spacer(Modifier.height(4.dp))
                GlassIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "删除",
                    onClick = { onDelete(entry) },
                    size = 32.dp, iconSize = 16.dp, tint = c.error.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun InfoBanner(text: String, isError: Boolean = false) {
    val c = LocalAesthetic.current
    val tone = if (isError) c.error else c.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tone.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            if (isError) Icons.Filled.ErrorOutline else Icons.Filled.AutoAwesome,
            null, Modifier.size(16.dp), tint = tone
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text, style = MaterialTheme.typography.bodySmall,
            color = if (isError) c.error else c.ink, modifier = Modifier.weight(1f), lineHeight = 18.sp
        )
    }
}

@Composable
private fun MemoryAskTab(
    question: String,
    onQuestionChange: (String) -> Unit,
    answerState: MemoryViewModel.AnswerState,
    onAsk: () -> Unit
) {
    val c = LocalAesthetic.current
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "基于已保存的记忆文档与记忆条目回答问题。系统会自动检索相关记忆（RAG），再交给模型作答。",
            style = MaterialTheme.typography.bodySmall,
            color = c.inkSoft, lineHeight = 19.sp
        )
        GlassCard(contentPadding = PaddingValues(16.dp)) {
            PeachTextField(
                value = question,
                onValueChange = onQuestionChange,
                label = "输入你的问题",
                minHeight = 96.dp,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            PeachButton(
                text = if (answerState is MemoryViewModel.AnswerState.Loading) "思考中…" else "提问",
                onClick = onAsk,
                enabled = question.isNotBlank() && answerState !is MemoryViewModel.AnswerState.Loading,
                loading = answerState is MemoryViewModel.AnswerState.Loading,
                icon = Icons.Filled.AutoAwesome,
                modifier = Modifier.fillMaxWidth()
            )
        }
        when (answerState) {
            is MemoryViewModel.AnswerState.Success -> {
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        "问：${answerState.question}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = c.ink, lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    HairDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(
                        answerState.answer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.ink, lineHeight = 23.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PillTag("参考了 ${answerState.usedMemories} 条相关记忆")
                        Spacer(Modifier.weight(1f))
                        PeachGhostButton(
                            text = "复制回答",
                            onClick = { clipboard.setText(AnnotatedString(answerState.answer)) },
                            icon = Icons.Filled.ContentCopy,
                            height = 34.dp
                        )
                    }
                }
            }
            is MemoryViewModel.AnswerState.Error -> {
                InfoBanner(answerState.message, isError = true)
            }
            else -> {}
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MemoryEditDialog(
    initial: MemoryEntity?,
    defaultSession: Long,
    onDismiss: () -> Unit,
    onSave: (MemoryEntity) -> Unit
) {
    var content by remember { mutableStateOf(initial?.content ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var scope by remember { mutableIntStateOf(if (initial?.sessionId ?: 0L > 0) 1 else 0) }
    var error by remember { mutableStateOf<String?>(null) }
    val c = LocalAesthetic.current

    AestheticDialog(
        onDismissRequest = onDismiss,
        title = if (initial == null) "添加记忆" else "编辑记忆",
        confirmText = "保存",
        onConfirm = {
            if (content.isBlank()) {
                error = "内容必填"
            } else {
                onSave(
                    MemoryEntity(
                        id = initial?.id ?: 0,
                        characterId = initial?.characterId ?: 0,
                        sessionId = if (scope == 0) 0L else if (initial?.sessionId ?: 0L > 0) initial!!.sessionId else defaultSession,
                        content = content.trim(),
                        category = category.trim(),
                        enabled = initial?.enabled ?: true,
                        createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        },
        onDismiss = onDismiss
    ) {
        PeachTextField(
            value = content, onValueChange = { content = it },
            label = "记忆内容 *", minHeight = 108.dp, maxLines = 6,
            modifier = Modifier.fillMaxWidth()
        )
        PeachTextField(
            value = category, onValueChange = { category = it },
            label = "分类标签（可选，如：人物 / 世界观 / 剧情）",
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Text("作用域", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
        PillTabs(
            options = listOf("角色级", "会话级"),
            selected = scope,
            onSelect = { scope = it }
        )
        error?.let {
            Text(it, color = c.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ImportDialog(
    onDismiss: () -> Unit,
    onImport: (String, Int) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var scope by remember { mutableIntStateOf(0) }
    val c = LocalAesthetic.current
    AestheticDialog(
        onDismissRequest = onDismiss,
        title = "从记忆文档导入",
        confirmText = "导入",
        confirmEnabled = text.isNotBlank(),
        onConfirm = { onImport(text, scope) },
        onDismiss = onDismiss
    ) {
        Text(
            "把记忆文档内容粘贴进来，每行作为一条记忆条目。",
            style = MaterialTheme.typography.bodySmall, color = c.inkSoft
        )
        PeachTextField(
            value = text, onValueChange = { text = it },
            label = "记忆文档内容", minHeight = 150.dp, maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )
        Text("导入到", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
        PillTabs(
            options = listOf("角色记忆", "会话记忆"),
            selected = scope,
            onSelect = { scope = it }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryAssistantTab(
    requirement: String,
    onRequirementChange: (String) -> Unit,
    profiles: List<com.rpchat.app.data.model.ApiProfile>,
    selectedProfileId: String?,
    onProfileSelected: (String?) -> Unit,
    profileExpanded: Boolean,
    onProfileExpandedChange: (Boolean) -> Unit,
    appendToDoc: Boolean,
    onAppendToDocChange: (Boolean) -> Unit,
    summaryState: MemoryViewModel.SummaryState,
    onSummarize: () -> Unit
) {
    val c = LocalAesthetic.current
    val selectedName = profiles.firstOrNull { it.id == selectedProfileId }?.name
        ?: "全局默认"
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "记忆助手按你的要求，从本会话对话与现有记忆中提炼事实，生成结构化记忆条目。可勾选同时追加到角色记忆文档。",
            style = MaterialTheme.typography.bodySmall,
            color = c.inkSoft, lineHeight = 19.sp
        )

        GlassCard(contentPadding = PaddingValues(16.dp)) {
            Text("专用 API 配置（本会话）", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
            Spacer(Modifier.height(8.dp))
            ExposedDropdownMenuBox(
                expanded = profileExpanded,
                onExpandedChange = { onProfileExpandedChange(it) }
            ) {
                PeachTextField(
                    value = selectedName, onValueChange = {}, readOnly = true,
                    label = "记忆助手使用的模型",
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(profileExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = profileExpanded,
                    onDismissRequest = { onProfileExpandedChange(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text("全局默认", color = c.ink) },
                        onClick = { onProfileSelected(null); onProfileExpandedChange(false) }
                    )
                    profiles.forEach { p ->
                        DropdownMenuItem(
                            text = { Text("${p.name}（${p.model}）", color = c.ink) },
                            onClick = { onProfileSelected(p.id); onProfileExpandedChange(false) }
                        )
                    }
                }
            }
        }

        GlassCard(contentPadding = PaddingValues(16.dp)) {
            PeachTextField(
                value = requirement, onValueChange = onRequirementChange,
                label = "总结要求",
                placeholder = "例如：总结用户提到的人物关系与已建立的约定，忽略临时闲聊",
                minHeight = 100.dp, maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow(
                label = "同时追加到角色记忆文档",
                checked = appendToDoc,
                onChange = onAppendToDocChange
            )
            Spacer(Modifier.height(8.dp))
            PeachButton(
                text = if (summaryState is MemoryViewModel.SummaryState.Loading) "总结中…" else "生成记忆",
                onClick = onSummarize,
                enabled = requirement.isNotBlank() && summaryState !is MemoryViewModel.SummaryState.Loading,
                loading = summaryState is MemoryViewModel.SummaryState.Loading,
                icon = Icons.Filled.AutoAwesome,
                modifier = Modifier.fillMaxWidth()
            )
        }

        when (summaryState) {
            is MemoryViewModel.SummaryState.Success -> {
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        "已生成 ${summaryState.entries.size} 条记忆并保存",
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp, lineHeight = 23.sp
                        ),
                        color = c.ink
                    )
                    Spacer(Modifier.height(10.dp))
                    summaryState.entries.forEach { entry ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Box(
                                Modifier
                                    .padding(top = 8.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(c.primary)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                entry,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.ink, lineHeight = 22.sp
                            )
                        }
                    }
                    if (summaryState.appended) {
                        Spacer(Modifier.height(10.dp))
                        PillTag("已追加到角色记忆文档", icon = Icons.Filled.Check)
                    }
                }
            }
            is MemoryViewModel.SummaryState.Error -> {
                InfoBanner(summaryState.message, isError = true)
            }
            else -> {}
        }
        Spacer(Modifier.height(8.dp))
    }
}
