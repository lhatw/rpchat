package com.rpchat.app.ui.character

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.ui.components.AvatarPicker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterEditorDialog(
    initial: CharacterEntity?,
    onDismiss: () -> Unit,
    onSave: (CharacterEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var avatarUri by remember { mutableStateOf(initial?.avatarUri) }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var opening by remember { mutableStateOf(initial?.opening ?: "") }
    var memoryDoc by remember { mutableStateOf(initial?.memoryDoc ?: "") }
    var example by remember { mutableStateOf(initial?.exampleDialogue ?: "") }
    var prefix by remember { mutableStateOf(initial?.customPrefix ?: "") }
    var suffix by remember { mutableStateOf(initial?.customSuffix ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        title = { Text(if (initial == null) "新建角色模板" else "编辑角色模板") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "可用占位符：{{char}} {{user}} {{memory}} {{description}} {{opening}} {{example}}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    AvatarPicker(
                        currentPath = avatarUri,
                        name = name.ifBlank { "?" },
                        size = 72.dp,
                        onPicked = { avatarUri = it },
                        onError = { error = it }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("点击头像更换", style = MaterialTheme.typography.bodySmall)
                        Text("未上传时用名字末字作头像", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("角色名称 *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                TemplateField("角色描述（人设主体）", description, "你是……{{char}} 是……") { description = it }
                TemplateField("开场白（首次消息）", opening, "{{char}}：你好，我是……") { opening = it }
                TemplateField("记忆文档（长期设定）", memoryDoc, "世界观、人物关系、已发生的关键事件……") { memoryDoc = it }
                TemplateField("示例对白（few-shot 风格锚定）", example, "{{user}}：你好\n{{char}}：……") { example = it }
                TemplateField("自定义前缀（高级）", prefix, "追加在 system prompt 开头") { prefix = it }
                TemplateField("自定义后缀（高级）", suffix, "追加在 system prompt 结尾") { suffix = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) {
                    error = "角色名称必填"
                    return@TextButton
                }
                onSave(
                    CharacterEntity(
                        id = initial?.id ?: 0,
                        name = name.trim(),
                        avatarUri = avatarUri,
                        description = description,
                        opening = opening,
                        memoryDoc = memoryDoc,
                        exampleDialogue = example,
                        customPrefix = prefix,
                        customSuffix = suffix,
                        createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun TemplateField(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
        maxLines = 6
    )
}
