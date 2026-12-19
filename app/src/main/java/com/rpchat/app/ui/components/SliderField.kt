package com.rpchat.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * 滑条 + 手动输入框组合。
 * @param valueText 当前输入框文本
 * @param sliderValue 滑条位置（实际数值）
 * @param range 滑条范围
 * @param onSliderChange 滑条变化 -> 更新实际值并同步输入框
 * @param onTextChange 输入框变化 -> 用户手动输入
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderField(
    label: String,
    valueText: String,
    sliderValue: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 20,
    onSliderChange: (Float) -> Unit,
    onTextChange: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Text("$label：${valueText.ifBlank { "默认" }}", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = sliderValue.coerceIn(range),
            onValueChange = onSliderChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = valueText,
            onValueChange = onTextChange,
            label = { Text("$label（手动输入）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
