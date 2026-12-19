package com.rpchat.app.ui.character

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.ui.components.Avatar
import com.rpchat.app.util.CharacterJson
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterScreen(
    container: AppContainer,
    onOpenCharacter: (Long) -> Unit,
    onEditCharacter: (Long) -> Unit,
    onSettings: () -> Unit
) {
    val vm: CharacterViewModel = viewModel(factory = CharacterViewModel.Factory(container))
    val characters by vm.characters.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var exportTarget by remember { mutableStateOf<CharacterEntity?>(null) }
    var importResult by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<com.rpchat.app.data.db.CharacterEntity?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && exportTarget != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(CharacterJson.toJson(exportTarget!!).toByteArray())
            }
            importResult = "角色已导出"
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            val parsed = text?.let { CharacterJson.fromJson(it) }
            if (parsed != null) {
                scope.launch { vm.save(parsed.copy(id = 0, name = parsed.name)) }
                importResult = "角色「${parsed.name}」已导入"
            } else {
                importResult = "导入失败：文件格式不正确"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("角色模板") },
                actions = {
                    IconButton(onClick = { importLauncher.launch("application/json") }) {
                        Icon(Icons.Filled.FileUpload, "导入角色")
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "设置") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEditCharacter(0L) }) {
                Icon(Icons.Filled.Add, "新建角色")
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (characters.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.PersonOutline, null, Modifier.size(64.dp), MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text("还没有角色", style = MaterialTheme.typography.titleMedium)
                        Text("用提示词模板创建你的第一个角色", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(characters, key = { it.id }) { character ->
                        Card(
                            Modifier.fillMaxWidth().clickable { onOpenCharacter(character.id) }
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.clickable { onEditCharacter(character.id) }) {
                                    Avatar(imagePath = character.avatarUri, name = character.name, size = 48.dp)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(character.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        character.description.take(50).ifBlank { "（无角色描述）" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                                IconButton(onClick = {
                                    exportTarget = character
                                    exportLauncher.launch("${character.name}.json")
                                }) { Icon(Icons.Filled.FileDownload, "导出") }
                                IconButton(onClick = { deleteTarget = character }) { Icon(Icons.Filled.Delete, "删除") }
                            }
                        }
                    }
                }
            }
            importResult?.let { msg ->
                Snackbar(
                    modifier = Modifier.padding(8.dp),
                    action = { TextButton(onClick = { importResult = null }) { Text("知道了") } }
                ) { Text(msg) }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除角色") },
            text = {
                Text("确定删除「${target.name}」吗？该角色的所有会话、消息、记忆和预设都会一并删除，且不可恢复。")
            },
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
