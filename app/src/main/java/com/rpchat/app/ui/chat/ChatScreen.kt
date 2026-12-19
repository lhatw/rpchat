package com.rpchat.app.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.model.MessageRole
import com.rpchat.app.ui.components.Avatar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    container: AppContainer,
    sessionId: Long,
    developerMode: Boolean,
    onBack: () -> Unit,
    onOpenMemory: (characterId: Long, sessionId: Long, characterName: String) -> Unit,
    onOpenSkills: () -> Unit,
    onBranchCreated: (Long) -> Unit
) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModel.Factory(container, sessionId))
    val messages by vm.messages.collectAsState()
    val character by vm.character.collectAsState()
    val session by vm.session.collectAsState()
    val generating by vm.generating.collectAsState()
    val streamingText by vm.streamingText.collectAsState()
    val debugPrompt by vm.debugPrompt.collectAsState()
    val breakdown by vm.contextBreakdown.collectAsState()
    val retrievalUsed by vm.retrievalUsed.collectAsState()
    val scope = rememberCoroutineScope()

    var userName by remember { mutableStateOf("用户") }
    var userAvatar by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val s = container.settingsRepo.settings.first()
        userName = s.userName
        userAvatar = s.userAvatarUri
    }

    var input by remember { mutableStateOf("") }
    val commandSuggestions = remember(input) { Commands.filter(input) }
    var commandSelected by remember { mutableStateOf(-1) }
    var showSessionConfig by remember { mutableStateOf(false) }
    var showDebug by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var longPressMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var showSummarize by remember { mutableStateOf(false) }
    var summarizeReq by remember { mutableStateOf("总结刚才的对话，提取需要记住的事实") }
    var summarizeAppend by remember { mutableStateOf(false) }
    var summarizeResult by remember { mutableStateOf<String?>(null) }

    var errorText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        vm.error.collect { errorText = it }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(character?.name ?: "对话")
                        if (developerMode) {
                            Text("开发者模式", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = {
                    if (developerMode) {
                        IconButton(onClick = { showDebug = true }) { Icon(Icons.Filled.BugReport, "查看 Prompt") }
                    }
                    IconButton(onClick = onOpenSkills) { Icon(Icons.Filled.AutoAwesome, "技能") }
                    IconButton(onClick = {
                        val cid = character?.id ?: 0L
                        if (cid > 0) onOpenMemory(cid, sessionId, character?.name ?: "角色")
                    }) { Icon(Icons.Filled.Psychology, "记忆系统") }
                    IconButton(onClick = { showSessionConfig = true }) { Icon(Icons.Filled.Tune, "本会话设置") }
                    IconButton(onClick = { vm.regenerate() }, enabled = !generating) {
                        Icon(Icons.Filled.Refresh, "重新生成")
                    }
                }
            )
        }
    ) { padding ->
        val listState = rememberLazyListState()
        LaunchedEffect(messages.size, streamingText) {
            val total = messages.size + if (streamingText.isNotEmpty()) 1 else 0
            if (total > 0) listState.animateScrollToItem(total - 1)
        }
        // 键盘弹出/收起时自动滚动到底部，避免最新消息被遮挡
        val density = LocalDensity.current
        val imeBottom = WindowInsets.ime.getBottom(density)
        LaunchedEffect(imeBottom) {
            val total = messages.size + if (streamingText.isNotEmpty()) 1 else 0
            if (total > 0) listState.animateScrollToItem(total - 1)
        }

        Column(Modifier.padding(padding).fillMaxSize()) {
            if (breakdown.budget > 0) {
                val pct = breakdown.usagePercent
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "上下文 ${breakdown.totalTokens}/${breakdown.budget} tokens（$pct%）",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pct > 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (pct.coerceIn(0, 100) / 100f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = if (pct > 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "系统${breakdown.systemTokens} · 技能${breakdown.skillListTokens} · 记忆${breakdown.memoryTokens} · RAG${breakdown.ragTokens} · 摘要${breakdown.summaryTokens} · 历史${breakdown.historyTokens} · 预留${breakdown.reserveTokens}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        "语义检索：$retrievalUsed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        characterName = character?.name ?: "角色",
                        characterAvatar = character?.avatarUri,
                        userName = userName,
                        userAvatar = userAvatar,
                        onEdit = { editingMessage = msg },
                        onLongPress = { longPressMessage = msg }
                    )
                }
                if (streamingText.isNotEmpty()) {
                    item {
                        MessageBubble(
                            message = MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = streamingText),
                            characterName = character?.name ?: "角色",
                            characterAvatar = character?.avatarUri,
                            userName = userName,
                            userAvatar = userAvatar,
                            streaming = true,
                            onEdit = {},
                            onLongPress = {}
                        )
                    }
                }
                if (generating && streamingText.isEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("思考中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (input.startsWith("/") && commandSuggestions.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(4.dp)) {
                        commandSuggestions.take(6).forEachIndexed { index, cmd ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        input = cmd.usage + if (cmd.needsArg) " " else ""
                                        commandSelected = -1
                                    }
                                    .background(
                                        if (index == commandSelected) MaterialTheme.colorScheme.primaryContainer
                                        else androidx.compose.ui.graphics.Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(cmd.usage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Text(cmd.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().imePadding().padding(8.dp).background(MaterialTheme.colorScheme.surface),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; commandSelected = -1 },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp, max = 160.dp),
                    placeholder = { Text("输入消息…（输入 / 查看指令）") },
                    maxLines = 6,
                    enabled = !generating
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = { showSummarize = true },
                    modifier = Modifier.size(56.dp),
                    enabled = !generating
                ) {
                    Icon(Icons.Filled.BookmarkAdd, "记忆助手")
                }
                Spacer(Modifier.width(8.dp))
                if (generating) {
                    FilledTonalIconButton(onClick = { vm.stop() }, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Filled.Stop, "停止生成")
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            if (input.isNotBlank()) {
                                vm.send(input)
                                input = ""
                            }
                        },
                        modifier = Modifier.size(56.dp),
                        enabled = input.isNotBlank()
                    ) {
                        Icon(Icons.Filled.Send, "发送")
                    }
                }
            }
        }
    }

    errorText?.let { msg ->
        Snackbar(
            modifier = Modifier.padding(8.dp),
            action = { TextButton(onClick = { errorText = null }) { Text("知道了") } }
        ) { Text(msg) }
    }

    if (showSessionConfig && session != null) {
        SessionConfigDialog(
            container = container,
            session = session,
            onDismiss = { showSessionConfig = false },
            onSave = { enabled, profileId, model, temperature, topP, maxTokens, context, memoryDoc, ragEnabled, ragTopK, contextStrategy, tokenBudget, toolsEnabled, title, note ->
                vm.updateSessionMeta(title, note)
                vm.updateSessionConfig(enabled, profileId, model, temperature, topP, maxTokens, context, memoryDoc, ragEnabled, ragTopK)
                vm.updateContextTools(contextStrategy, tokenBudget, toolsEnabled)
                showSessionConfig = false
            },
            onFunctionProfiles = { memoryId, embeddingId, ttsId, imageId, mode ->
                vm.setFunctionProfiles(memoryId, embeddingId, ttsId, imageId, mode)
            },
            onClearMessages = {
                vm.clearAllMessages()
                showSessionConfig = false
            }
        )
    }

    if (showDebug) {
        AlertDialog(
            onDismissRequest = { showDebug = false },
            title = { Text("本次请求的 Prompt") },
            text = {
                Text(
                    debugPrompt.ifBlank { "发送一条消息后可查看" },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 400.dp)
                )
            },
            confirmButton = { TextButton(onClick = { showDebug = false }) { Text("关闭") } }
        )
    }

    editingMessage?.let { msg ->
        var text by remember(msg.id) { mutableStateOf(msg.content) }
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("编辑消息") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("内容（保存后从此重发）") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    maxLines = 8
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.editAndResend(msg.id, text)
                    editingMessage = null
                }) { Text("保存并重发") }
            },
            dismissButton = { TextButton(onClick = { editingMessage = null }) { Text("取消") } }
        )
    }

    longPressMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { longPressMessage = null },
            title = { Text("消息操作") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        msg.content.take(120) + if (msg.content.length > 120) "…" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        vm.createBranch(msg.id) { newId -> onBranchCreated(newId) }
                        longPressMessage = null
                    }) { Text("从此处建分支（复制记忆，消息截断至此）") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteMessage(msg.id)
                    longPressMessage = null
                }) { Text("删除此条", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { longPressMessage = null }) { Text("取消") } }
        )
    }

    if (showSummarize) {
        AlertDialog(
            onDismissRequest = { showSummarize = false },
            title = { Text("记忆助手 · 增量总结") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "只总结上次节点之后的新消息，结果合并为一条会话记忆，并自动标记新节点。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = summarizeReq, onValueChange = { summarizeReq = it },
                        label = { Text("总结要求") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp), maxLines = 5
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("同时追加到角色记忆文档", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = summarizeAppend, onCheckedChange = { summarizeAppend = it })
                    }
                    summarizeResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.summarizeInChat(summarizeReq, summarizeAppend) { result ->
                        summarizeResult = result
                    }
                }) { Text("开始总结") }
            },
            dismissButton = { TextButton(onClick = { showSummarize = false }) { Text("关闭") } }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    characterName: String,
    characterAvatar: String?,
    userName: String,
    userAvatar: String?,
    streaming: Boolean = false,
    onEdit: () -> Unit,
    onLongPress: () -> Unit
) {
    val isUser = message.role == MessageRole.USER
    val bubbleColor = if (isUser) MaterialTheme.colorScheme.primaryContainer
                      else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
    val animAlpha by animateFloatAsState(if (streaming) 0.85f else 1f, label = "alpha")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Avatar(imagePath = characterAvatar, name = characterName, size = 36.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .alpha(animAlpha)
                .background(bubbleColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .combinedClickable(
                    enabled = !streaming,
                    onClick = { if (!isUser) onEdit() },
                    onLongClick = onLongPress
                )
        ) {
            Text(
                if (isUser) userName else characterName,
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
            Spacer(Modifier.height(4.dp))
            Text(message.content, style = MaterialTheme.typography.bodyMedium, color = textColor)
            if (streaming) {
                Spacer(Modifier.height(4.dp))
                Text("▍", style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
        }
        if (isUser) {
            Spacer(Modifier.width(8.dp))
            Avatar(imagePath = userAvatar, name = userName, size = 36.dp)
        }
    }
}
