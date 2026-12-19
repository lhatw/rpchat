package com.rpchat.app.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.SessionEntity
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("「${character?.name ?: "角色"}」的会话") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = { onEditCharacter(characterId) }) {
                        Icon(Icons.Filled.Settings, "角色设置")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Filled.Add, "新会话") }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (sessions.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.ChatBubbleOutline, null, Modifier.size(64.dp), MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text("还没有会话", style = MaterialTheme.typography.titleMedium)
                        Text("点右下角 + 开始新对话", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("新建会话") },
            text = {
                OutlinedTextField(
                    value = newSessionTitle,
                    onValueChange = { newSessionTitle = it },
                    label = { Text("会话标题（可留空）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val title = newSessionTitle.ifBlank { "新对话 ${SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())}" }
                    scope.launch {
                        val id = vm.create(characterId, title)
                        showCreate = false
                        newSessionTitle = ""
                        onOpenSession(id)
                    }
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("取消") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除会话") },
            text = { Text("确定删除会话「${target.title}」吗？其中的所有消息都会一并删除，且不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { vm.delete(target) }
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun SessionCard(session: SessionEntity, onClick: () -> Unit, onTogglePin: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ChatBubble, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(session.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(session.updatedAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (session.pinned) Icon(Icons.Filled.PushPin, null, tint = MaterialTheme.colorScheme.primary)
            IconButton(onClick = onTogglePin) { Icon(Icons.Filled.PushPin, "置顶") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "删除") }
        }
    }
}
