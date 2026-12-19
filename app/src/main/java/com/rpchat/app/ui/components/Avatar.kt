package com.rpchat.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File

/**
 * 通用头像：优先显示本地图片；无图片时用名字最后一个字作为文字头像。
 * @param imagePath 应用私有目录下的头像路径（绝对路径），为空则显示文字头像
 * @param name 用于取末字
 */
@Composable
fun Avatar(
    imagePath: String?,
    name: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    // 按显示尺寸的 2 倍降采样解码，避免大头像反复全尺寸解码
    val reqPx = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 2).roundToPx() }
    val bitmap = remember(imagePath, reqPx) {
        if (imagePath.isNullOrBlank()) null
        else com.rpchat.app.util.ImageDecode.decodeSampled(imagePath, reqPx)?.asImageBitmap()
    }

    val shape = CircleShape
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "$name 的头像",
            modifier = modifier.size(size).clip(shape),
            contentScale = ContentScale.Crop
        )
    } else {
        val initial = name.trim().takeLast(1).ifEmpty { "?" }
        Box(
            modifier = modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
