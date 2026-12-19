package com.rpchat.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rpchat.app.util.AvatarStore
import kotlinx.coroutines.launch

/**
 * 头像选择：点击头像 → 打开图库 → 复制图片到私有目录 → 回调本地路径。
 * 这里只负责选图与保存，不写入系统相册。
 */
@Composable
fun AvatarPicker(
    currentPath: String?,
    name: String,
    size: Dp = 72.dp,
    onPicked: (String) -> Unit,
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AvatarStore(context) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                store.saveFromUri(uri).fold(
                    onSuccess = { path -> onPicked(path) },
                    onFailure = { e -> onError("保存头像失败：${e.message}") }
                )
            }
        }
    }

    Column(modifier = Modifier.clickable { launcher.launch("image/*") }) {
        Avatar(imagePath = currentPath, name = name, size = size)
    }
}
