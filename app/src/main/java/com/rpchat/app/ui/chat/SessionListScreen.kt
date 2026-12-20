package com.rpchat.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SessionEntity
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SessionListScreen(
    container: AppContainer,
    characterId: Long,
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onEditCharacter: (Long) -> Unit
) {
    val vm: CharacterViewModelForSessions = viewModel(factory = CharacterViewModelForSessions.Factory(container))
    val sessions by vm.sessions(characterId).collectAsState(initial = emptyList())
    val character by vm.character(characterId).collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var newSessionTitle by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SessionEntity?>(null) }
    val c = LocalAesthetic.current

    AestheticPage {
        Column(Modifier.fillMaxSize()) {
            // 顶部：返回 + 角色头像 + 衬线角色名 + 故事数量 + 角色设置
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.Filled.ArrowBack, "返回", onBack)
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(c.primary, c.secondary)))
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Avatar(
                        imagePath = character?.avatarUri,
                        name = character?.name ?: "角色",
                        size = 50.dp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        character?.name ?: "角色",
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = 0.4.sp
                        ),
                        color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "共 ${sessions.size} 段故事",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkSoft
                    )
                }
                GlassIconButton(Icons.Filled.Tune, "角色设置", onClick = { onEditCharacter(characterId) })
            }

            if (sessions.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.ChatBubbleOutline,
                        title = "还没有会话",
                        subtitle = "写下你们故事的第一句",
                        actionText = "开启新篇章"
                    ) { showCreate = true }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 116.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        SessionCard(
                            session = session,
                            onClick = { onOpenSession(session.id) },
                            onTogglePin = { scope.launch { vm.togglePin(session) } },
                            onDelete = { deleteTarget = session }
                        )
                    }
                }
            }
        }

        if (sessions.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 22.dp)
            ) {
                PeachButton(
                    text = "开启新篇章",
                    onClick = { showCreate = true },
                    icon = Icons.Filled.Add
                )
            }
        }

        if (showCreate) {
            AestheticDialog(
                onDismissRequest = { showCreate = false },
                title = "新建会话",
                confirmText = "创建",
                onConfirm = {
                    val title = newSessionTitle.ifBlank {
                        "新对话 ${SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())}"
                    }
                    scope.launch {
                        val id = vm.create(characterId, title)
                        showCreate = false
                        newSessionTitle = ""
                        onOpenSession(id)
                    }
                },
                onDismiss = { showCreate = false }
            ) {
                Text(
                    "为「${character?.name ?: "角色"}」开启一段新的故事",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkSoft
                )
                PeachTextField(
                    value = newSessionTitle,
                    onValueChange = { newSessionTitle = it },
                    label = "会话标题（可留空）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        deleteTarget?.let { target ->
            AestheticConfirmDialog(
                title = "删除会话",
                message = "确定删除会话「${target.title}」吗？其中的所有消息都会一并删除，且不可恢复。",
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
private fun SessionCard(
    session: SessionEntity,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val c = LocalAesthetic.current
    var menuOpen by remember { mutableStateOf(false) }
    GlassCard(onClick = onClick) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    session.title,
                    style = TextStyle(
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp, lineHeight = 26.sp, letterSpacing = 0.2.sp
                    ),
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (session.pinned) {
                    Spacer(Modifier.width(8.dp))
                    PillTag("置顶", icon = Icons.Filled.PushPin)
                }
                Spacer(Modifier.width(4.dp))
                Box {
                    GlassIconButton(
                        icon = Icons.Filled.MoreHoriz,
                        contentDescription = "更多操作",
                        onClick = { menuOpen = true },
                        size = 34.dp,
                        iconSize = 18.dp,
                        tint = c.inkSoft
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = c.surfaceElevated
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (session.pinned) "取消置顶" else "置顶会话", color = c.ink) },
                            leadingIcon = { Icon(Icons.Filled.PushPin, null, tint = c.inkSoft) },
                            onClick = { menuOpen = false; onTogglePin() }
                        )
                        DropdownMenuItem(
                            text = { Text("删除会话", color = c.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = c.error) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(session.updatedAt)),
                style = MaterialTheme.typography.labelSmall,
                color = c.inkFaint
            )
            val tags = buildList {
                if (session.useSessionOverride) add("独立参数")
                if (session.ragEnabled) add("RAG 检索")
                if (session.stateEnabled) add("状态面板")
                if (session.toolsEnabled) add("工具调用")
            }
            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { PillTag(it) }
                }
            }
        }
    }
}
