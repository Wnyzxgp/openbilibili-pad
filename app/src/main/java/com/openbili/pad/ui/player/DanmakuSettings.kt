package com.openbili.pad.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 弹幕显示设置，视频页与直播页共用 */
data class DanmakuSettings(
    val enabled: Boolean = true,
    val opacity: Float = 0.9f,
    val textSizeSp: Float = 18f,
    /** 显示区域占画面高度的比例：1/4、1/2、3/4、满屏 */
    val areaFraction: Float = 1f,
    /** 滚动速度倍率：慢 0.7 / 中 1.0 / 快 1.4 */
    val speedFactor: Float = 1f,
    val showScroll: Boolean = true,
    val showTop: Boolean = true,
    val showBottom: Boolean = true,
) {
    /** 把一条弹幕的 mode 映射成是否显示 */
    fun accepts(mode: Int): Boolean = when {
        mode in 1..3 -> showScroll
        mode == 5 -> showTop
        mode == 4 -> showBottom
        else -> showScroll
    }
}

private val sizePresets = listOf(
    "特小" to 12f,
    "小" to 15f,
    "中" to 18f,
    "大" to 21f,
    "特大" to 24f,
)

private val areaPresets = listOf(
    "1/4" to 0.25f,
    "1/2" to 0.5f,
    "3/4" to 0.75f,
    "满屏" to 1f,
)

private val speedPresets = listOf(
    "慢" to 0.7f,
    "中" to 1f,
    "快" to 1.4f,
)

@Composable
fun DanmakuSettingsDialog(
    settings: DanmakuSettings,
    onChange: (DanmakuSettings) -> Unit,
    onDismiss: () -> Unit,
    /** 长按临时倍速（原生默认 3.0x） */
    longPressSpeed: Float = 3.0f,
    onLongPressSpeedChange: (Float) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface)
                .padding(horizontal = 22.dp, vertical = 18.dp),
        ) {
            Text(
                text = "弹幕设置",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("显示弹幕", fontSize = 13.sp, color = palette.textPrimary)
                Spacer(Modifier.weight(1f))
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { onChange(settings.copy(enabled = it)) },
                )
            }


            Spacer(Modifier.height(6.dp))
            Text(
                text = "不透明度 ${(settings.opacity * 100).toInt()}%",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
            Slider(
                value = settings.opacity,
                onValueChange = { onChange(settings.copy(opacity = it)) },
                valueRange = 0.1f..1f,
            )

            Text("字号", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sizePresets.forEach { (label, value) ->
                    PresetChip(
                        text = label,
                        selected = settings.textSizeSp == value,
                        onClick = { onChange(settings.copy(textSizeSp = value)) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("显示区域", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                areaPresets.forEach { (label, value) ->
                    PresetChip(
                        text = label,
                        selected = settings.areaFraction == value,
                        onClick = { onChange(settings.copy(areaFraction = value)) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("长按倍速（画面按住时）", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.5f, 2.0f, 3.0f).forEach { value ->
                    PresetChip(
                        text = if (value % 1f == 0f) "${value.toInt()}.0x" else "${value}x",
                        selected = longPressSpeed == value,
                        onClick = { onLongPressSpeedChange(value) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("弹幕速度", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                speedPresets.forEach { (label, value) ->
                    PresetChip(
                        text = label,
                        selected = settings.speedFactor == value,
                        onClick = { onChange(settings.copy(speedFactor = value)) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("弹幕类型", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PresetChip("滚动", settings.showScroll) {
                    onChange(settings.copy(showScroll = !settings.showScroll))
                }
                PresetChip("顶部", settings.showTop) {
                    onChange(settings.copy(showTop = !settings.showTop))
                }
                PresetChip("底部", settings.showBottom) {
                    onChange(settings.copy(showBottom = !settings.showBottom))
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = "完成",
                    fontSize = 13.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.pink.copy(alpha = 0.12f))
                        .clickable { onDismiss() }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }
    }
}

@Composable
private fun PresetChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Text(
        text = text,
        fontSize = 12.sp,
        color = if (selected) Color.White else palette.textPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) palette.pink else palette.surfaceAlt)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * 播放器右下角的放大/收回图标。
 * 位置按「控制条里设置按钮的左边」来摆，父容器负责传入偏移。
 */
@Composable
fun ExpandIcon(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        com.openbili.pad.ui.icons.BiliIcon(
            icon = if (expanded) {
                com.openbili.pad.ui.icons.BiliIcons.ExitFullscreen
            } else {
                com.openbili.pad.ui.icons.BiliIcons.Fullscreen
            },
            size = 15.dp,
            tint = Color.White,
        )
    }
}
