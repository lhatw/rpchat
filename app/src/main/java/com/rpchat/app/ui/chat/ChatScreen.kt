package com.rpchat.app.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.paint
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.MessageEntity
import com.rpchat.app.data.model.MessageRole
import com.rpchat.app.domain.CharacterState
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
    onBranchCreated: (Long) -> Unit,
    onEditCharacter: (Long) -> Unit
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
    val summarizing by vm.summarizing.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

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
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmDeleteMessages by remember { mutableStateOf(false) }
    var contextExpanded by remember { mutableStateOf(false) }
    var showSummarize by remember { mutableStateOf(false) }
    var summarizeReq by remember { mutableStateOf("总结刚才的对话，提取需要记住的事实") }
    var summarizeAppend by remember { mutableStateOf(false) }
    var summarizeResult by remember { mutableStateOf<String?>(null) }

    var errorText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        vm.error.collect { errorText = it }
    }

    // 角色背景铺满整屏（含 TopAppBar 背后），TopAppBar 半透明即可透出背景图
    val bgModifier = remember(character?.backgroundUri, character?.backgroundColor) {
        val uri = character?.backgroundUri
        val color = character?.backgroundColor
        when {
            uri != null && java.io.File(uri).exists() -> {
                val bmp = com.rpchat.app.util.ImageDecode.decodeSampled(uri, 1280)?.asImageBitmap()
                if (bmp != null) Modifier.paint(
                    androidx.compose.ui.graphics.painter.BitmapPainter(bmp),
                    contentScale = ContentScale.Crop
                ) else Modifier
            }
            color != null -> Modifier.background(
                runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrDefault(Color.Transparent)
            )
            else -> Modifier
        }
    }

    // 根容器：聊天页与错误提示条都放在这个 Box 内。
    // 注意：NavHost 会以「撑满」的最小约束测量页面内容，若把 Snackbar 直接作为页面根的兄弟节点，
    // 它会被拉成整屏 Surface 盖住聊天页，因此必须用本 Box 包裹并用 align 精确定位。
    Box(Modifier.fillMaxSize()) {
    // 兜底主题底色：角色未设置背景图/背景色时窗口背景透明也不会透出桌面
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 底层：角色背景（铺满，含顶栏背后）
        Box(Modifier.matchParentSize().then(bgModifier))
        Scaffold(
            containerColor = Color.Transparent,
            // 外层 Scaffold 已不预留任何系统栏/键盘 insets：这里全部自己处理，
            // 状态栏交给 TopAppBar 的 windowInsets，底部交给输入区的 ime∪navigationBars
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
            // 紧凑顶栏：状态栏下方紧贴内容（无 TopAppBar 的 64dp 留白），半透明底可透出背景
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f))
                    .statusBarsPadding()
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (multiSelectMode) {
                        IconButton(
                            onClick = { multiSelectMode = false; selectedIds = emptySet() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Filled.Close, "取消多选", modifier = Modifier.size(20.dp))
                        }
                    } else {
                        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.ArrowBack, "返回", modifier = Modifier.size(20.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 2.dp)) {
                        Text(
                            if (multiSelectMode) "选择消息（${selectedIds.size}）" else (character?.name ?: "对话"),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (developerMode && !multiSelectMode) {
                            Text("开发者模式", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (multiSelectMode) {
                        TextButton(
                            onClick = { selectedIds = messages.map { it.id }.toSet() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) { Text("全选") }
                        IconButton(
                            onClick = { confirmDeleteMessages = true },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Filled.Delete, "删除所选", modifier = Modifier.size(20.dp))
                        }
                    } else {
                        if (developerMode) {
                            IconButton(onClick = { showDebug = true }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.BugReport, "查看 Prompt", modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = onOpenSkills, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.AutoAwesome, "技能", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = {
                            val cid = character?.id ?: 0L
                            if (cid > 0) onOpenMemory(cid, sessionId, character?.name ?: "角色")
                        }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Psychology, "记忆系统", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { showSessionConfig = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Tune, "本会话设置", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { vm.regenerate() }, enabled = !generating, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Refresh, "重新生成", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    ) { padding ->
        val listState = rememberLazyListState()
        // 挂起式滚动：由 LaunchedEffect 直接调用，新 token 到达时旧滚动被取消，不会堆积排队
        val scrollToBottom: suspend () -> Unit = {
            val total = messages.size + if (streamingText.isNotEmpty()) 1 else 0
            if (total > 0) {
                // scrollToItem(index) 默认只把该消息的「顶部」对齐视口顶部，
                // 长消息的底部会超出屏幕被输入框盖住；再向下滚到底，
                // 让最后一条消息的「底部」紧贴输入框顶部。
                listState.scrollToItem(total - 1)
                listState.scrollBy(100_000f)
            }
        }
        LaunchedEffect(messages.size, streamingText) {
            scrollToBottom()
        }
        // 键盘弹出/收起时自动滚动到底部。等键盘动画和 imePadding 布局稳定后再滚，
        // 否则会按旧布局定位导致停在半路。
        val density = LocalDensity.current
        val imeBottom = WindowInsets.ime.getBottom(density)
        LaunchedEffect(imeBottom) {
            // 键盘动画期间布局会多次变化，滚动两次确保最终贴到最新一条
            kotlinx.coroutines.delay(120)
            scrollToBottom()
            kotlinx.coroutines.delay(250)
            scrollToBottom()
        }

        // 注意：不在 Column 上加 bottom padding（那会让空白区露出背景图）。
        // 键盘适配交给输入区 Row 自身的 imePadding + 外层 surface 背景。
        Column(Modifier.padding(padding).fillMaxSize()) {
            // 角色状态面板：可折叠小卡片，展示每轮解析并持久化的结构化状态（变量/好感度/时间地点）
            if (session?.stateEnabled == true) {
                val stateFields = remember(session?.stateSchema) {
                    CharacterState.fields(session?.stateSchema ?: "")
                }
                val stateItems = remember(session?.stateJson, stateFields) {
                    CharacterState.items(session?.stateJson ?: "", stateFields)
                }
                var stateExpanded by rememberSaveable(sessionId) { mutableStateOf(true) }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.74f)
                    )
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "角色状态",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showSessionConfig = true }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.Tune, "状态字段设置", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { stateExpanded = !stateExpanded }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    if (stateExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    "展开/折叠角色状态",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (stateExpanded) {
                            if (stateItems.none { it.second.text.isNotBlank() }) {
                                Text(
                                    "暂无状态，发送消息后会自动更新",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            } else {
                                FlowRow(
                                    modifier = Modifier.padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    stateItems.forEach { (name, item) ->
                                        if (item.text.isNotBlank()) StateChip(name, item)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (breakdown.budget > 0) {
                val pct = breakdown.usagePercent
                // 预算来源：会话单独设置（>0）优先，否则跟随设置页的全局预算
                val budgetSource = if ((session?.tokenBudget ?: 0) > 0) "会话预算" else "全局预算"
                Column(Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { contextExpanded = !contextExpanded },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "上下文 ${breakdown.totalTokens}/${breakdown.budget} tokens（$pct%）· $budgetSource",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pct > 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (contextExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            "展开/折叠上下文",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (pct.coerceIn(0, 100) / 100f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = if (pct > 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    if (contextExpanded) {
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
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                // bottom = 0：最后一条消息的底边直接贴住输入区顶部分割线
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 0.dp),
                // 消息不足一屏时也贴底排列，避免消息与输入框之间出现大片空白
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
            ) {
                items(messages, key = { it.id }) { msg ->
                    if (multiSelectMode) {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = msg.id in selectedIds,
                                onCheckedChange = {
                                    selectedIds = if (msg.id in selectedIds) selectedIds - msg.id else selectedIds + msg.id
                                }
                            )
                            MessageBubble(
                                message = msg,
                                characterName = character?.name ?: "角色",
                                characterAvatar = character?.avatarUri,
                                userName = userName,
                                userAvatar = userAvatar,
                                onEdit = {},
                                onLongPress = {},
                                onAvatarClick = { character?.id?.let(onEditCharacter) }
                            )
                        }
                    } else {
                        MessageBubble(
                            message = msg,
                            characterName = character?.name ?: "角色",
                            characterAvatar = character?.avatarUri,
                            userName = userName,
                            userAvatar = userAvatar,
                            onEdit = { editingMessage = msg },
                            onLongPress = { longPressMessage = msg },
                            onAvatarClick = { character?.id?.let(onEditCharacter) }
                        )
                    }
                }
                if (streamingText.isNotEmpty()) {
                    // 状态面板开启时，流式气泡隐藏 <state> 状态块（落库前还会再剥离一次）
                    val displayText = if (session?.stateEnabled == true) {
                        CharacterState.stripForDisplay(streamingText)
                    } else streamingText
                    item {
                        MessageBubble(
                            message = MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = displayText),
                            characterName = character?.name ?: "角色",
                            characterAvatar = character?.avatarUri,
                            userName = userName,
                            userAvatar = userAvatar,
                            streaming = true,
                            onEdit = {},
                            onLongPress = {},
                            onAvatarClick = { character?.id?.let(onEditCharacter) }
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

            // 输入区整块用半透明底色：背景画在整个 Column 上（含底部 inset 区域），
            // 底部只留 max(键盘高度, 系统导航栏高度) 一个来源，输入框精确贴住键盘/导航栏，不留缝隙。
            val bottomInset = WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.62f))
                    .windowInsetsPadding(bottomInset)
            ) {
                HorizontalDivider(thickness = 1.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var inputFocused by remember { mutableStateOf(false) }
                    // 紧凑输入框：自绘边框，文字几乎贴边（仅 2dp 纵向 / 6dp 横向内边距）
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it; commandSelected = -1 },
                        modifier = Modifier.weight(1f).heightIn(max = 90.dp)
                            .onFocusChanged { focus ->
                                inputFocused = focus.isFocused
                                // 点击输入框/键盘弹起时强制滚到底部，确保能看到最新文字
                                if (focus.isFocused) scope.launch {
                                    kotlinx.coroutines.delay(200)
                                    scrollToBottom()
                                }
                            },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = if (generating) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 5,
                        enabled = !generating,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 26.dp)
                                    .border(
                                        1.dp,
                                        if (inputFocused) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (input.isEmpty()) {
                                    Text(
                                        "输入消息…（输入 / 查看指令）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                Spacer(Modifier.width(4.dp))
                FilledTonalIconButton(
                    onClick = { showSummarize = true },
                    modifier = Modifier.size(36.dp),
                    enabled = !generating
                ) {
                    Icon(Icons.Filled.BookmarkAdd, "记忆助手", modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(4.dp))
                if (generating) {
                    FilledTonalIconButton(onClick = { vm.stop() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Stop, "停止生成", modifier = Modifier.size(18.dp))
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            if (input.isNotBlank()) {
                                vm.send(input)
                                input = ""
                            }
                        },
                        modifier = Modifier.size(36.dp),
                        enabled = input.isNotBlank()
                    ) {
                        Icon(Icons.Filled.Send, "发送", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        }
    }
    }

    // 错误提示条：悬浮在输入区上方（不遮挡聊天内容与输入框），带底部 insets 适配
    errorText?.let { msg ->
        Snackbar(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
                .padding(start = 8.dp, end = 8.dp, bottom = 52.dp),
            action = { TextButton(onClick = { errorText = null }) { Text("知道了") } }
        ) { Text(msg) }
    }
    }

    if (confirmDeleteMessages) {
        AlertDialog(
            onDismissRequest = { confirmDeleteMessages = false },
            title = { Text("删除消息") },
            text = { Text("确定删除选中的 ${selectedIds.size} 条消息吗？删除后 AI 将无法再读取这些内容，且不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteMessages(selectedIds)
                    confirmDeleteMessages = false
                    multiSelectMode = false
                    selectedIds = emptySet()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteMessages = false }) { Text("取消") } }
        )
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
            onStateConfig = { enabled, schema -> vm.setStateConfig(enabled, schema) },
            onClearState = { vm.clearState() },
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
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ActionIcon(Icons.Filled.ContentCopy, "复制") {
                        clipboard.setText(AnnotatedString(msg.content))
                        longPressMessage = null
                    }
                    ActionIcon(Icons.Filled.PlayArrow, "续写") {
                        vm.continueFrom(msg.id); longPressMessage = null
                    }
                    ActionIcon(Icons.Filled.Refresh, "重答") {
                        vm.regenerateAt(msg.id); longPressMessage = null
                    }
                    ActionIcon(Icons.Filled.Edit, "编辑") {
                        editingMessage = msg; longPressMessage = null
                    }
                    ActionIcon(Icons.Filled.Delete, "撤回") {
                        // 删除默认进入多选模式，并预选当前消息
                        selectedIds = setOf(msg.id)
                        multiSelectMode = true
                        longPressMessage = null
                    }
                    ActionIcon(Icons.Filled.CallSplit, "分支") {
                        vm.createBranch(msg.id) { newId -> onBranchCreated(newId) }
                        longPressMessage = null
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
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
                TextButton(
                    enabled = !summarizing,
                    onClick = {
                        summarizeResult = null
                        vm.summarizeInChat(summarizeReq, summarizeAppend) { result ->
                            summarizeResult = result
                        }
                    }
                ) { Text(if (summarizing) "总结中…" else "开始总结") }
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
    onLongPress: () -> Unit,
    onAvatarClick: () -> Unit
) {
    val isUser = message.role == MessageRole.USER
    // 自定义外观：气泡样式（圆角/直角/胶囊/极简无底色）、圆角、透明度、聊天字体
    val appearance = com.rpchat.app.ui.theme.LocalAppearance.current
    val minimal = appearance.bubbleStyle == 3
    val baseBubble = if (isUser) MaterialTheme.colorScheme.primaryContainer
                     else MaterialTheme.colorScheme.surfaceVariant
    val bubbleColor = if (minimal) Color.Transparent
                      else baseBubble.copy(alpha = appearance.bubbleAlpha.coerceIn(0.1f, 1f))
    val textColor = when {
        minimal -> MaterialTheme.colorScheme.onSurface
        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bubbleShape = when (appearance.bubbleStyle) {
        1 -> RoundedCornerShape(4.dp)
        2 -> RoundedCornerShape(26.dp)
        else -> RoundedCornerShape(appearance.bubbleRadius.coerceIn(0, 28).dp)
    }
    val fontFamily = appearance.fontFamily
    val animAlpha by animateFloatAsState(if (streaming) 0.85f else 1f, label = "alpha")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(Modifier.clickable { onAvatarClick() }) {
                Avatar(imagePath = characterAvatar, name = characterName, size = 36.dp)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .alpha(animAlpha)
                .background(bubbleColor, bubbleShape)
                .padding(
                    horizontal = if (minimal) 6.dp else 14.dp,
                    vertical = if (minimal) 4.dp else 10.dp
                )
                .combinedClickable(
                    enabled = !streaming,
                    onClick = onEdit,
                    onLongClick = onLongPress
                )
        ) {
            Text(
                if (isUser) userName else characterName,
                style = MaterialTheme.typography.labelSmall,
                color = if (minimal) MaterialTheme.colorScheme.primary else textColor
            )
            Spacer(Modifier.height(4.dp))
            Text(
                message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                fontFamily = fontFamily
            )
            if (streaming) {
                Spacer(Modifier.height(4.dp))
                Text("▍", style = MaterialTheme.typography.bodyMedium, color = textColor, fontFamily = fontFamily)
            }
        }
        if (isUser) {
            Spacer(Modifier.width(8.dp))
            Avatar(imagePath = userAvatar, name = userName, size = 36.dp)
        }
    }
}

@Composable
private fun StateChip(name: String, item: CharacterState.Item) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // 0-100 的数值字段（如好感度）附加进度条，更直观
                if (item.number != null) {
                    Spacer(Modifier.width(6.dp))
                    LinearProgressIndicator(
                        progress = { (item.number / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.width(56.dp).height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
