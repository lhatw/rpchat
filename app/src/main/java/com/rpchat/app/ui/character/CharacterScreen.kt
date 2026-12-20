package com.rpchat.app.ui.character

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.theme.LocalAesthetic
import com.rpchat.app.util.CharacterJson
import kotlinx.coroutines.launch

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
    val snackbarHostState = remember { SnackbarHostState() }

    var exportTarget by remember { mutableStateOf<CharacterEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CharacterEntity?>(null) }
    fun showMessage(msg: String) { scope.launch { snackbarHostState.showSnackbar(msg) } }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && exportTarget != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(CharacterJson.toJson(exportTarget!!).toByteArray())
            }
            showMessage("角色已导出")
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
                showMessage("角色「${parsed.name}」已导入")
            } else {
                showMessage("导入失败：文件格式不正确")
            }
        }
    }

    AestheticPage(snackbarHostState = snackbarHostState, snackbarBottomOffset = 168.dp) {
        Column(Modifier.fillMaxSize()) {
            PageHeader(
                title = "千桃",
                subtitle = "与角色开始一段故事",
                actions = {
                    GlassIconButton(
                        Icons.Filled.FileUpload, "导入角色",
                        onClick = { importLauncher.launch("application/json") }
                    )
                    GlassIconButton(Icons.Filled.Settings, "设置", onSettings)
                }
            )
            if (characters.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Filled.FavoriteBorder,
                        title = "还没有角色",
                        subtitle = "用提示词模板，种下第一位角色",
                        actionText = "新建角色"
                    ) { onEditCharacter(0L) }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 20.dp, end = 20.dp, top = 6.dp,
                        bottom = bottomBarSpacer() + 76.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(characters, key = { it.id }) { character ->
                        CharacterCard(
                            character = character,
                            onOpen = { onOpenCharacter(character.id) },
                            onEditAvatar = { onEditCharacter(character.id) },
                            onExport = {
                                exportTarget = character
                                exportLauncher.launch("${character.name}.json")
                            },
                            onDelete = { deleteTarget = character }
                        )
                    }
                }
            }
        }

        if (characters.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 96.dp)
            ) {
                PeachButton(
                    text = "新建角色",
                    onClick = { onEditCharacter(0L) },
                    icon = Icons.Filled.Add
                )
            }
        }

        deleteTarget?.let { target ->
            AestheticConfirmDialog(
                title = "删除角色",
                message = "确定删除「${target.name}」吗？该角色的所有会话、消息、记忆和预设都会一并删除，且不可恢复。",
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
private fun CharacterCard(
    character: CharacterEntity,
    onOpen: () -> Unit,
    onEditAvatar: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val c = LocalAesthetic.current
    var menuOpen by remember { mutableStateOf(false) }
    GlassCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(c.primary, c.secondary)))
                    .clickable(onClick = onEditAvatar)
                    .padding(2.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Avatar(imagePath = character.avatarUri, name = character.name, size = 65.dp)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    character.name,
                    style = TextStyle(
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = 0.3.sp
                    ),
                    color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    character.description.take(64).ifBlank { "还没有写下这位角色的故事…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.inkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
                val tags = buildList {
                    if (character.opening.isNotBlank()) add("开场白")
                    if (character.memoryDoc.isNotBlank()) add("记忆")
                    if (character.exampleDialogue.isNotBlank()) add("对白")
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { PillTag(it) }
                    }
                }
            }
            Box {
                GlassIconButton(
                    icon = Icons.Filled.MoreHoriz,
                    contentDescription = "更多操作",
                    onClick = { menuOpen = true },
                    size = 36.dp,
                    iconSize = 18.dp,
                    tint = c.inkSoft
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = c.surfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("导出角色", color = c.ink) },
                        leadingIcon = { Icon(Icons.Filled.FileDownload, null, tint = c.inkSoft) },
                        onClick = { menuOpen = false; onExport() }
                    )
                    DropdownMenuItem(
                        text = { Text("删除角色", color = c.error) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = c.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}
