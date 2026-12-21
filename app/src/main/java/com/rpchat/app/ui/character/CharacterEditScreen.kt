package com.rpchat.app.ui.character

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpchat.app.AppContainer
import com.rpchat.app.data.db.CharacterEntity
import com.rpchat.app.data.model.PresetScope
import com.rpchat.app.ui.components.*
import com.rpchat.app.ui.preset.PresetManager
import com.rpchat.app.ui.theme.LocalAesthetic
import kotlinx.coroutines.launch

/** 角色设定页（独立页面，非弹窗）。characterId=0 为新建 */
@OptIn(ExperimentalLayoutApi::class)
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

    val c = LocalAesthetic.current
    if (!loaded) {
        AestheticPage {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        }
        return
    }

    fun save() {
        if (name.isBlank()) {
            error = "角色名称必填"
            return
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
    }

    val backgroundPresets = listOf(
        "默认" to null,
        "暖米" to "#FAF3E0", "浅蓝" to "#E3F2FD", "浅绿" to "#E8F5E9",
        "暗夜" to "#263238", "淡紫" to "#F3E5F5", "樱粉" to "#FCE4EC"
    )

    AestheticPage {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(Icons.Filled.ArrowBack, "返回", onBack)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (characterId == 0L) "新建角色" else "角色设定",
                        style = TextStyle(
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                            fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = 0.4.sp
                        ),
                        color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "为「${name.ifBlank { "新角色" }}」写下设定",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionMarker("01", "基本信息")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    PeachTextField(
                        value = name, onValueChange = { name = it },
                        label = "角色名称 *", singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                SectionMarker("02", "肖像与氛围")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(c.primary, c.secondary)))
                                .padding(3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AvatarPicker(
                                currentPath = avatarUri,
                                name = name.ifBlank { "?" },
                                size = 82.dp,
                                onPicked = { avatarUri = it },
                                onError = { error = it }
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("点击头像更换", style = MaterialTheme.typography.bodyMedium, color = c.ink)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "未上传时用名字末字作为头像",
                                style = MaterialTheme.typography.bodySmall, color = c.inkSoft
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HairDivider()
                    Spacer(Modifier.height(12.dp))

                    Text("聊天背景", style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(1.dp, c.outline, RoundedCornerShape(20.dp))
                                .padding(2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AvatarPicker(
                                currentPath = backgroundUri,
                                name = "背景",
                                size = 54.dp,
                                onPicked = { backgroundUri = it; backgroundColor = null },
                                onError = { error = it }
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("点击上传背景图", style = MaterialTheme.typography.bodySmall, color = c.ink)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "上传图片后下方颜色失效",
                                style = MaterialTheme.typography.labelSmall, color = c.inkFaint
                            )
                        }
                        if (backgroundUri != null || backgroundColor != null) {
                            PeachGhostButton(
                                text = "清除",
                                onClick = { backgroundUri = null; backgroundColor = null },
                                height = 36.dp
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("或选择氛围色", style = MaterialTheme.typography.labelSmall, color = c.inkSoft)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        backgroundPresets.forEach { (label, color) ->
                            val selected = (color == null && backgroundColor == null && backgroundUri == null) ||
                                (color != null && color == backgroundColor)
                            Column(
                                modifier = Modifier.width(46.dp).clickable {
                                    backgroundColor = color
                                    backgroundUri = null
                                },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (color == null) c.surfaceElevated
                                            else Color(android.graphics.Color.parseColor(color))
                                        )
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) c.primary else c.outline,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (color == null) {
                                        Icon(
                                            Icons.Filled.FormatColorReset, "默认背景",
                                            tint = c.inkSoft, modifier = Modifier.size(17.dp)
                                        )
                                    } else if (selected) {
                                        Icon(
                                            Icons.Filled.Check, "已选",
                                            tint = if (color == "#263238") Color.White else c.ink,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) c.primaryDeep else c.inkSoft,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                SectionMarker("03", "人格与开场")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    PeachTextField(
                        value = description, onValueChange = { description = it },
                        label = "角色描述（人设主体）",
                        placeholder = "你是……{{char}} 是……",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = opening, onValueChange = { opening = it },
                        label = "开场白（首次消息）",
                        placeholder = "{{char}}：你好，我是……",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                SectionMarker("04", "记忆与对白")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    PeachTextField(
                        value = memoryDoc, onValueChange = { memoryDoc = it },
                        label = "记忆文档（长期设定）",
                        placeholder = "世界观、人物关系、已发生的关键事件……",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = example, onValueChange = { example = it },
                        label = "示例对白（few-shot 风格锚定）",
                        placeholder = "{{user}}：你好\n{{char}}：……",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                SectionMarker("05", "提示词调校")
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        "可用占位符：{{char}} {{user}} {{memory}} {{description}} {{opening}} {{example}}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.inkFaint,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = prefix, onValueChange = { prefix = it },
                        label = "自定义前缀（高级）",
                        placeholder = "追加在 system prompt 开头",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    PeachTextField(
                        value = suffix, onValueChange = { suffix = it },
                        label = "自定义后缀（高级）",
                        placeholder = "追加在 system prompt 结尾",
                        maxLines = Int.MAX_VALUE, showCount = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                error?.let {
                    PillTag(
                        text = it,
                        color = c.error,
                        bg = c.error.copy(alpha = 0.12f),
                        icon = Icons.Filled.ErrorOutline,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                // 角色级预设（仅已保存角色）
                if (characterId > 0) {
                    SectionMarker(null, "角色预设", "酒馆格式 · 对这个角色的所有会话生效")
                    GlassCard(contentPadding = PaddingValues(16.dp)) {
                        PresetManager(container, PresetScope.CHARACTER, characterId, "角色预设（酒馆格式）")
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // 吸底保存栏：随键盘/导航栏上移
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(c.canvas.copy(alpha = 0.94f))
                    .windowInsetsPadding(
                        WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
                    )
            ) {
                HairDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PeachGhostButton(
                        text = "取消",
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        height = 48.dp
                    )
                    PeachButton(
                        text = "保存",
                        onClick = { save() },
                        icon = Icons.Filled.Check,
                        modifier = Modifier.weight(2f),
                        height = 48.dp
                    )
                }
            }
        }
    }
}
