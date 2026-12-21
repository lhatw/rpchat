package com.rpchat.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rpchat.app.ui.theme.AestheticShapes
import com.rpchat.app.ui.theme.AestheticTypography
import com.rpchat.app.ui.theme.CardRadius
import com.rpchat.app.ui.theme.LocalAesthetic
import com.rpchat.app.ui.theme.toColorScheme

/** 唯美页面主题：把 Material 控件（下拉、开关、滑条、对话框）也切换为桃色晨雾配色 */
@Composable
fun AestheticTheme(content: @Composable () -> Unit) {
    val c = LocalAesthetic.current
    val scheme = remember(c) { c.toColorScheme() }
    MaterialTheme(colorScheme = scheme, typography = AestheticTypography, shapes = AestheticShapes, content = content)
}

/** 页面底层：宣纸底 + 桃粉/藕荷两团柔光 */
@Composable
fun AestheticBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalAesthetic.current
    Box(
        modifier = modifier.drawBehind {
            drawRect(Brush.verticalGradient(listOf(c.canvas, c.canvasAlt)))
            val r1 = size.width * 1.0f
            val c1 = Offset(size.width * 0.12f, size.height * 0.02f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(c.glowA.copy(alpha = if (c.isDark) 0.55f else 0.7f), Color.Transparent),
                    center = c1, radius = r1
                ),
                radius = r1, center = c1
            )
            val r2 = size.width * 0.95f
            val c2 = Offset(size.width * 0.95f, size.height * 0.78f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(c.glowB.copy(alpha = if (c.isDark) 0.5f else 0.55f), Color.Transparent),
                    center = c2, radius = r2
                ),
                radius = r2, center = c2
            )
        },
        content = content
    )
}

/** 唯美页面外壳：主题 + 柔光背景 + 可选胶囊 Snackbar 浮层 */
@Composable
fun AestheticPage(
    snackbarHostState: SnackbarHostState? = null,
    snackbarBottomOffset: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit
) {
    AestheticTheme {
        AestheticBackground(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                content()
                if (snackbarHostState != null) {
                    AestheticSnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 20.dp, end = 20.dp, bottom = snackbarBottomOffset)
                    )
                }
            }
        }
    }
}

/** 底部悬浮导航栏占位高度（页面滚动内容底部留白用） */
@Composable
fun bottomBarSpacer(): Dp {
    val density = LocalDensity.current
    val nav = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    return nav + 100.dp
}

@Composable
fun PageHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val c = LocalAesthetic.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            GlassIconButton(Icons.Filled.ArrowBack, "返回", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = TextStyle(
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp, lineHeight = 34.sp, letterSpacing = 0.4.sp
                ),
                color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle, style = MaterialTheme.typography.labelSmall, color = c.inkSoft,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions
        )
    }
}

/** 玻璃卡片：半透明底 + 高光描边 + 暖色轻投影；可点击时按压缩放 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardRadius,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalAesthetic.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "glassCardScale")
    val base = Modifier
        .fillMaxWidth()
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(
            if (!c.isDark) Modifier.shadow(
                elevation = 10.dp, shape = shape, clip = false,
                ambientColor = c.primary.copy(alpha = 0.12f),
                spotColor = c.primary.copy(alpha = 0.18f)
            ) else Modifier
        )
        .clip(shape)
        .background(c.surface.copy(alpha = if (c.isDark) 0.72f else 0.86f))
        .border(
            1.dp,
            if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.78f),
            shape
        )
    val clickMod = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else Modifier
    Column(modifier = modifier.then(base).then(clickMod).padding(contentPadding), content = content)
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    filled: Boolean = false
) {
    val c = LocalAesthetic.current
    val bg = if (filled) c.primary else c.surface.copy(alpha = if (c.isDark) 0.7f else 0.8f)
    val fg = tint ?: if (filled) c.onPrimary else c.ink
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (filled) Color.Transparent else c.outline, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription, Modifier.size(iconSize),
            tint = if (enabled) fg else fg.copy(alpha = 0.35f)
        )
    }
}

@Composable
fun PeachButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    loading: Boolean = false,
    height: Dp = 48.dp
) {
    val c = LocalAesthetic.current
    val active = enabled && !loading
    val shape = RoundedCornerShape(height / 2f)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .then(
                if (active) Modifier.shadow(
                    8.dp, shape, clip = false,
                    ambientColor = c.primary.copy(alpha = 0.32f),
                    spotColor = c.primary.copy(alpha = 0.32f)
                ) else Modifier
            )
            .background(
                if (active) Brush.horizontalGradient(listOf(c.primary, c.primaryDeep))
                else Brush.horizontalGradient(listOf(c.outlineStrong, c.outlineStrong))
            )
            .clickable(enabled = active, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp), color = c.onPrimary, strokeWidth = 2.dp
                )
            } else if (icon != null) {
                Icon(icon, null, Modifier.size(18.dp), tint = c.onPrimary)
            }
            Text(
                text, color = c.onPrimary,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PeachGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tint: Color? = null,
    height: Dp = 44.dp
) {
    val c = LocalAesthetic.current
    val fg = tint ?: c.ink
    val shape = RoundedCornerShape(height / 2f)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(c.surface.copy(alpha = if (c.isDark) 0.6f else 0.72f))
            .border(1.dp, c.outlineStrong, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(17.dp), tint = if (enabled) fg else fg.copy(alpha = 0.35f))
            }
            Text(
                text, color = if (enabled) fg else fg.copy(alpha = 0.35f),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PillTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    bg: Color? = null,
    icon: ImageVector? = null
) {
    val c = LocalAesthetic.current
    val fg = color ?: c.primaryDeep
    val back = bg ?: c.primarySoft
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(back)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(12.dp), tint = fg)
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

@Composable
fun SectionMarker(
    index: String? = null,
    title: String,
    hint: String? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalAesthetic.current
    Column(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (index != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.primarySoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        index,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = c.primaryDeep
                    )
                }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.ink)
        }
        if (!hint.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = c.inkFaint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeachTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else 6,
    minHeight: Dp = 0.dp,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    /** 是否在输入框左下角显示一行半透明字数统计（支持多行输入时使用） */
    showCount: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle? = null
) {
    val c = LocalAesthetic.current
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.ink,
        unfocusedTextColor = c.ink,
        disabledTextColor = c.inkFaint,
        focusedContainerColor = c.surfaceElevated,
        unfocusedContainerColor = c.surfaceElevated.copy(alpha = if (c.isDark) 0.55f else 0.78f),
        disabledContainerColor = c.surfaceSoft.copy(alpha = 0.5f),
        cursorColor = c.primary,
        focusedBorderColor = c.primary,
        unfocusedBorderColor = c.outline,
        disabledBorderColor = c.outline,
        focusedLabelColor = c.primary,
        unfocusedLabelColor = c.inkSoft,
        disabledLabelColor = c.inkFaint,
        focusedPlaceholderColor = c.inkFaint,
        unfocusedPlaceholderColor = c.inkFaint,
        focusedLeadingIconColor = c.inkSoft,
        unfocusedLeadingIconColor = c.inkSoft,
        focusedTrailingIconColor = c.inkSoft,
        unfocusedTrailingIconColor = c.inkSoft,
        errorCursorColor = c.error,
        errorBorderColor = c.error,
        errorLabelColor = c.error
    )
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.then(if (minHeight > 0.dp) Modifier.heightIn(min = minHeight) else Modifier),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = (textStyle ?: MaterialTheme.typography.bodyMedium).copy(color = c.ink),
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let {
            {
                Text(
                    it, maxLines = if (singleLine) 1 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        singleLine = singleLine,
        maxLines = maxLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        leadingIcon = leadingIcon?.let { { Icon(it, null, Modifier.size(18.dp)) } },
        trailingIcon = trailingIcon,
        supportingText = if (showCount) {
            {
                Text(
                    "${value.length} 字",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.inkFaint.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Start
                )
            }
        } else null,
        shape = RoundedCornerShape(16.dp),
        colors = colors
    )
}

@Composable
fun PillTabs(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalAesthetic.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(c.surface.copy(alpha = if (c.isDark) 0.6f else 0.7f))
            .border(1.dp, c.outline, RoundedCornerShape(50))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            val bg by animateColorAsState(if (sel) c.primary else Color.Transparent, label = "pillTabBg")
            val fg by animateColorAsState(if (sel) c.onPrimary else c.inkSoft, label = "pillTabFg")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, color = fg,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PetalSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val c = LocalAesthetic.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = c.onPrimary,
            checkedTrackColor = c.primary,
            checkedBorderColor = c.primary,
            checkedIconColor = c.primary,
            uncheckedThumbColor = c.surfaceElevated,
            uncheckedTrackColor = c.surfaceSoft,
            uncheckedBorderColor = c.outlineStrong,
            uncheckedIconColor = Color.Transparent,
            disabledCheckedThumbColor = c.onPrimary.copy(alpha = 0.5f),
            disabledCheckedTrackColor = c.primary.copy(alpha = 0.4f),
            disabledCheckedBorderColor = Color.Transparent,
            disabledCheckedIconColor = Color.Transparent,
            disabledUncheckedThumbColor = c.surfaceElevated,
            disabledUncheckedTrackColor = c.surfaceSoft,
            disabledUncheckedBorderColor = c.outline,
            disabledUncheckedIconColor = Color.Transparent
        )
    )
}

@Composable
fun PeachSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    modifier: Modifier = Modifier
) {
    val c = LocalAesthetic.current
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = onValueChange,
        valueRange = range,
        steps = steps,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = c.primary,
            activeTrackColor = c.primary,
            inactiveTrackColor = c.outline,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = c.inkFaint,
            disabledActiveTrackColor = c.outlineStrong,
            disabledInactiveTrackColor = c.outline
        )
    )
}

@Composable
fun AestheticDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismissText: String? = "取消",
    onDismiss: (() -> Unit)? = null,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val c = LocalAesthetic.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        containerColor = c.surfaceElevated,
        titleContentColor = c.ink,
        textContentColor = c.inkSoft,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 0.dp,
        title = {
            Text(
                title,
                style = TextStyle(
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = 0.3.sp
                ),
                color = c.ink
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                Text(
                    confirmText,
                    color = if (!confirmEnabled) c.inkFaint else if (destructive) c.error else c.primaryDeep,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = if (dismissText != null) {
            {
                TextButton(onClick = { (onDismiss ?: onDismissRequest).invoke() }) {
                    Text(dismissText, color = c.inkSoft)
                }
            }
        } else null
    )
}

@Composable
fun AestheticConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "删除",
    dismissText: String = "取消",
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalAesthetic.current
    AestheticDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmText = confirmText,
        onConfirm = onConfirm,
        dismissText = dismissText,
        destructive = destructive,
        content = {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = c.inkSoft
            )
        }
    )
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = LocalAesthetic.current
    Column(
        modifier = modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(c.primarySoft.copy(alpha = if (c.isDark) 0.5f else 0.75f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(36.dp), tint = c.primary)
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle, style = MaterialTheme.typography.bodyMedium, color = c.inkSoft,
            textAlign = TextAlign.Center
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PeachButton(actionText, onAction, icon = Icons.Filled.Add)
        }
    }
}

@Composable
fun AestheticSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val c = LocalAesthetic.current
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (c.isDark) c.surfaceElevated else c.ink,
            contentColor = if (c.isDark) c.ink else c.canvas,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = if (c.isDark) BorderStroke(1.dp, c.outlineStrong) else null
        ) {
            Text(
                data.visuals.message,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** 唯美页面里的细分隔线 */
@Composable
fun HairDivider(modifier: Modifier = Modifier) {
    val c = LocalAesthetic.current
    Box(modifier.fillMaxWidth().height(1.dp).background(c.outline.copy(alpha = 0.8f)))
}

/** 设置/表单里的一行开关 */
@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val c = LocalAesthetic.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = c.ink)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.inkFaint)
            }
        }
        Spacer(Modifier.width(10.dp))
        PetalSwitch(checked = checked, onCheckedChange = onChange)
    }
}
