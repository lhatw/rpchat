package com.rpchat.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rpchat.app.ui.theme.LocalAesthetic

/**
 * 滑条 + 手动输入框组合（唯美样式：标签行右侧为紧凑胶囊输入框，下方为柔色滑轨）。
 * @param valueText 当前输入框文本
 * @param sliderValue 滑条位置（实际数值）
 * @param range 滑条范围
 * @param onSliderChange 滑条变化 -> 更新实际值并同步输入框
 * @param onTextChange 输入框变化 -> 用户手动输入
 */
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
    val c = LocalAesthetic.current
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = c.inkSoft,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            val shape = RoundedCornerShape(12.dp)
            BasicTextField(
                value = valueText,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = c.ink, textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier
                    .width(88.dp)
                    .height(34.dp)
                    .clip(shape)
                    .background(c.surfaceElevated)
                    .border(1.dp, c.outline, shape),
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (valueText.isEmpty()) {
                            Text(
                                "默认",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.inkFaint
                            )
                        }
                        inner()
                    }
                }
            )
        }
        PeachSlider(
            value = sliderValue,
            onValueChange = onSliderChange,
            range = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
