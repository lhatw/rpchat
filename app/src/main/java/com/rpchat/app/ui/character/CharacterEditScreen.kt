package com.rpchat.app.ui.character

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.ui.components.AvatarPicker
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.data.model.PresetScope
import kotlinx.coroutines.launch

/** 角色设定页（独立页面，非弹窗）。characterId=0 为新建 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterEditScreen(
    container: AppContainer,
    characterId: Long,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var avatarUri by remember { mutableStateOf<String?>(null) }
    var backgroundUri by remember { mutableStateOf<String?>(null) }
    var backgroundColor by remember { mutableStateOf<String?>(null) }
    var description by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf("") }
    var memoryDoc by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(characterId == 0L) }
    var createdAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var origAvatar by remember { mutableStateOf<String?>(null) }
    var origBackground by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(characterId) {
        if (characterId != 0L) {
            container.database.characterDao().getById(characterId)?.let { c ->
                name = c.name
                avatarUri = c.avatarUri
                backgroundUri = c.backgroundUri
                backgroundColor = c.backgroundColor
                description = c.description
                opening = c.opening
                memoryDoc = c.memoryDoc
                example = c.exampleDialogue
                prefix = c.customPrefix
                suffix = c.customSuffix
                createdAt = c.createdAt
                origAvatar = c.avatarUri
                origBackground = c.backgroundUri
            }
            loaded = true
        }
    }

    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (characterId == 0L) "新建角色" else "角色设定") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "返回") } },
                actions = {
                    TextButton(onClick = {
                        if (name.isBlank()) {
                            error = "角色名称必填"
                            return@TextButton
                        }
                        scope.launch {
                            val entity = CharacterEntity(
                                id = characterId,
                                name = name.trim(),
                                avatarUri = avatarUri,
                                backgroundUri = backgroundUri,
                                backgroundColor = backgroundColor,
                                description = description,
                                opening = opening,
                                memoryDoc = memoryDoc,
                                exampleDialogue = example,
                                customPrefix = prefix,
                                customSuffix = suffix,
                                createdAt = createdAt,
                                updatedAt = System.currentTimeMillis()
                            )
                            val id = container.database.characterDao().insert(entity)
                            // 保存成功后清理被替换掉的旧图片文件（取消编辑不会误删）
                            if (origAvatar != null && origAvatar != avatarUri) container.avatarStore.delete(origAvatar)
                            if (origBackground != null && origBackground != backgroundUri) container.avatarStore.delete(origBackground)
                            onSaved(id)
                        }
                    }) { Text("保存") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "可用占位符：{{char}} {{user}} {{memory}} {{description}} {{opening}} {{example}}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
            Row(
                Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarPicker(
                    currentPath = avatarUri,
                    name = name.ifBlank { "?" },
                    size = 80.dp,
                    onPicked = { avatarUri = it },
                    onError = { error = it }
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("点击头像更换", style = MaterialTheme.typography.bodyMedium)
                    Text("未上传时用名字末字作头像", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // 聊天背景配置
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("聊天背景", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarPicker(
                        currentPath = backgroundUri,
                        name = "背景",
                        size = 56.dp,
                        onPicked = { backgroundUri = it; backgroundColor = null },
                        onError = { error = it }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("点击上传背景图", style = MaterialTheme.typography.bodySmall)
                        Text("上传图片后下方颜色失效", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (backgroundUri != null || backgroundColor != null) {
                            TextButton(onClick = { backgroundUri = null; backgroundColor = null }) { Text("清除背景") }
                        }
                    }
                }
                Text("或选择预设颜色：", style = MaterialTheme.typography.labelSmall)
                val presets = listOf(
                    "默认" to null,
                    "暖米色" to "#FAF3E0", "浅蓝" to "#E3F2FD", "浅绿" to "#E8F5E9",
                    "暗夜" to "#263238", "淡紫" to "#F3E5F5", "樱粉" to "#FCE4EC"
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (label, color) ->
                        FilterChip(
                            selected = color == null && backgroundColor == null && backgroundUri == null ||
                                       color != null && color == backgroundColor,
                            onClick = { backgroundColor = color; backgroundUri = null },
                            label = { Text(label) }
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("角色名称 *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Field("角色描述（人设主体）", description, "你是……{{char}} 是……") { description = it }
                Field("开场白（首次消息）", opening, "{{char}}：你好，我是……") { opening = it }
                Field("记忆文档（长期设定）", memoryDoc, "世界观、人物关系、已发生的关键事件……") { memoryDoc = it }
                Field("示例对白（few-shot 风格锚定）", example, "{{user}}：你好\n{{char}}：……") { example = it }
                Field("自定义前缀（高级）", prefix, "追加在 system prompt 开头") { prefix = it }
                Field("自定义后缀（高级）", suffix, "追加在 system prompt 结尾") { suffix = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(24.dp))
            }

            // 角色级预设（仅已保存角色）
            if (characterId > 0) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    PresetManager(container, PresetScope.CHARACTER, characterId, "角色预设（酒馆格式）")
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp),
        maxLines = 8
    )
}
