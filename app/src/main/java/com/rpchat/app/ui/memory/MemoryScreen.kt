package com.rpchat.app.ui.memory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MemoryEntity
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("记忆系统 · $characterName") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FloatingActionButton(onClick = { showImport = true }) {
                        Icon(Icons.Filled.ContentPaste, "从文档导入")
                    }
                    FloatingActionButton(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.Add, "添加记忆")
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("记忆条目") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("记忆提问") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("记忆助手") })
            }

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

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除记忆") },
            text = { Text("确定删除记忆「${target.content.take(40)}」吗？删除后 AI 将无法再读取，且不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { vm.delete(target) }
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { SectionHeader("角色记忆（跨会话生效）") }
        if (charEntries.isEmpty()) {
            item { EmptyHint("暂无角色记忆，点右下角添加或从文档导入") }
        }
        items(charEntries, key = { it.id }) { entry ->
            MemoryCard(entry, onToggle, onEdit, onDelete)
        }
        if (hasSession) {
            item { SectionHeader("会话记忆（仅本对话生效）") }
            if (sessionEntries.isEmpty()) {
                item { EmptyHint("暂无会话记忆") }
            }
            items(sessionEntries, key = { it.id }) { entry ->
                MemoryCard(entry, onToggle, onEdit, onDelete)
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun EmptyHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun MemoryCard(
    entry: MemoryEntity,
    onToggle: (MemoryEntity) -> Unit,
    onEdit: (MemoryEntity) -> Unit,
    onDelete: (MemoryEntity) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Checkbox(checked = entry.enabled, onCheckedChange = { onToggle(entry) })
            Column(Modifier.weight(1f)) {
                if (entry.category.isNotBlank()) {
                    Text(entry.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(entry.content, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = { onEdit(entry) }) { Icon(Icons.Filled.Edit, "编辑") }
            IconButton(onClick = { onDelete(entry) }) { Icon(Icons.Filled.Delete, "删除") }
        }
    }
}

@Composable
private fun MemoryAskTab(
    question: String,
    onQuestionChange: (String) -> Unit,
    answerState: MemoryViewModel.AnswerState,
    onAsk: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "基于已保存的记忆文档与记忆条目回答问题。系统会自动检索相关记忆（RAG），再交给模型作答。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = question,
            onValueChange = onQuestionChange,
            label = { Text("输入你的问题") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
            maxLines = 4
        )
        Button(onClick = onAsk, enabled = question.isNotBlank() && answerState !is MemoryViewModel.AnswerState.Loading) {
            Text(if (answerState is MemoryViewModel.AnswerState.Loading) "思考中…" else "提问")
        }
        when (answerState) {
            is MemoryViewModel.AnswerState.Success -> {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("问：${answerState.question}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { clipboard.setText(AnnotatedString(answerState.answer)) }) {
                                Icon(Icons.Filled.ContentCopy, "复制回答")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(answerState.answer, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text("参考了 ${answerState.usedMemories} 条相关记忆", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            is MemoryViewModel.AnswerState.Error -> {
                Text(answerState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            else -> {}
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "添加记忆" else "编辑记忆") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = content, onValueChange = { content = it },
                    label = { Text("记忆内容 *") }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp), maxLines = 6
                )
                OutlinedTextField(
                    value = category, onValueChange = { category = it },
                    label = { Text("分类标签（可选，如：人物 / 世界观 / 剧情）") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("作用域：", style = MaterialTheme.typography.bodyMedium)
                    FilterChip(selected = scope == 0, onClick = { scope = 0 }, label = { Text("角色级") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = scope == 1, onClick = { scope = 1 }, label = { Text("会话级") })
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (content.isBlank()) { error = "内容必填"; return@TextButton }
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
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportDialog(
    onDismiss: () -> Unit,
    onImport: (String, Int) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var scope by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从记忆文档导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("把记忆文档内容粘贴进来，每行作为一条记忆条目。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("记忆文档内容") }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp), maxLines = 10
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("导入到：", style = MaterialTheme.typography.bodyMedium)
                    FilterChip(selected = scope == 0, onClick = { scope = 0 }, label = { Text("角色记忆") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = scope == 1, onClick = { scope = 1 }, label = { Text("会话记忆") })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onImport(text, scope) }, enabled = text.isNotBlank()) { Text("导入") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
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
    val selectedName = profiles.firstOrNull { it.id == selectedProfileId }?.name
        ?: "全局默认"
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "记忆助手按你的要求，从本会话对话与现有记忆中提炼事实，生成结构化记忆条目。可勾选同时追加到角色记忆文档。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text("专用 API 配置（本会话）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        ExposedDropdownMenuBox(expanded = profileExpanded, onExpandedChange = { onProfileExpandedChange(it) }) {
            OutlinedTextField(
                value = selectedName, onValueChange = {}, readOnly = true,
                label = { Text("记忆助手使用的模型") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(profileExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = profileExpanded, onDismissRequest = { onProfileExpandedChange(false) }) {
                DropdownMenuItem(
                    text = { Text("全局默认") },
                    onClick = { onProfileSelected(null); onProfileExpandedChange(false) }
                )
                profiles.forEach { p ->
                    DropdownMenuItem(
                        text = { Text("${p.name}（${p.model}）") },
                        onClick = { onProfileSelected(p.id); onProfileExpandedChange(false) }
                    )
                }
            }
        }

        OutlinedTextField(
            value = requirement, onValueChange = onRequirementChange,
            label = { Text("总结要求") },
            placeholder = { Text("例如：总结用户提到的人物关系与已建立的约定，忽略临时闲聊") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
            maxLines = 6
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("同时追加到角色记忆文档", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = appendToDoc, onCheckedChange = onAppendToDocChange)
        }
        Button(
            onClick = onSummarize,
            enabled = requirement.isNotBlank() && summaryState !is MemoryViewModel.SummaryState.Loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (summaryState is MemoryViewModel.SummaryState.Loading) "总结中…" else "生成记忆")
        }

        when (summaryState) {
            is MemoryViewModel.SummaryState.Success -> {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("已生成 ${summaryState.entries.size} 条记忆并保存：", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        summaryState.entries.forEach { entry ->
                            Text("· $entry", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                        }
                        if (summaryState.appended) {
                            Spacer(Modifier.height(8.dp))
                            Text("已追加到角色记忆文档", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            is MemoryViewModel.SummaryState.Error -> {
                Text(summaryState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            else -> {}
        }
    }
}
