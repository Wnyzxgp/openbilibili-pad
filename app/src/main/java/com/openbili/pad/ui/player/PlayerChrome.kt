package com.openbili.pad.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.ui.theme.LocalBiliPalette

/**
 * 播放器上的小型胶囊按钮（弹幕开关、设置等）。
 */
@Composable
internal fun PlayerChip(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Text(
        text = text,
        color = if (active) palette.pink else Color.White,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/**
 * 弹幕输入条（折叠态，仿原生）：左侧 A 样式入口、中间占位文案、右侧发送图标。
 * 点击整条 → 打开全屏输入面板（[DanmakuInputPanel]）。
 */
@Composable
internal fun DanmakuInputBar(
    modifier: Modifier = Modifier,
    placeholder: String = "发个友善的弹幕见证当下",
    /** true = 叠在播放器上（深色），false = 放在页面里（跟随主题） */
    onDark: Boolean = true,
    onOpen: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (onDark) Color.Black.copy(alpha = 0.55f) else palette.surfaceAlt,
            )
            .clickable { onOpen() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "A",
            color = palette.pink,
            fontSize = 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = placeholder,
            color = if (onDark) Color.White.copy(alpha = 0.55f) else palette.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        com.openbili.pad.ui.icons.BiliIcon(
            icon = com.openbili.pad.ui.icons.BiliIcons.Send,
            size = 16.dp,
            tint = palette.pink,
        )
    }
}

/**
 * 弹幕输入面板（展开态，仿原生）：
 * - 全屏半透明遮罩，点遮罩关闭（收键盘）
 * - 顶部：A 颜色入口 + 输入框（自动聚焦）+ 发送
 * - 底部：弹幕位置 / 弹幕颜色 / 字号
 * - 键盘弹出时整块内容上浮（imePadding）
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun DanmakuInputPanel(
    sending: Boolean,
    message: String?,
    onDismiss: () -> Unit,
    onSend: (String, Int, Int, Int) -> Unit,
) {
    val palette = LocalBiliPalette.current
    var text by remember { mutableStateOf("") }
    var mode by remember { mutableIntStateOf(1) }
    var color by remember { mutableIntStateOf(0xFFFFFF) }
    var fontSize by remember { mutableIntStateOf(25) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                    keyboard?.hide()
                    focusManager.clearFocus()
                    onDismiss()
                },
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                        // 吞掉面板内部的点击，避免误关
                    }
                    .background(Color(0xFF1A1A1A).copy(alpha = 0.96f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // 输入行
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "A",
                        color = palette.pink,
                        fontSize = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { }
                            .padding(4.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = text,
                            onValueChange = { if (it.length <= 100) text = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.pink),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester),
                            decorationBox = { inner ->
                                if (text.isEmpty()) {
                                    Text(
                                        text = "发个友善的弹幕见证当下",
                                        fontSize = 14.sp,
                                        color = Color.White.copy(alpha = 0.45f),
                                    )
                                }
                                inner()
                            },
                        )
                        if (text.isNotEmpty()) {
                            Text(
                                text = "${text.length}/100",
                                fontSize = 10.5.sp,
                                color = Color.White.copy(alpha = 0.45f),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (sending) "发送中…" else "发送",
                        fontSize = 14.sp,
                        color = if (text.isBlank() || sending) {
                            Color.White.copy(alpha = 0.35f)
                        } else {
                            palette.pink
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = text.isNotBlank() && !sending) {
                                onSend(text, mode, color, fontSize)
                                text = ""
                                keyboard?.hide()
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }

                Spacer(Modifier.height(10.dp))
                // 位置 / 颜色 / 字号
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕位置", fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.width(10.dp))
                    listOf(1 to "滚动", 5 to "顶部", 4 to "底部").forEach { (value, label) ->
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            color = if (mode == value) palette.pink else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { mode = value }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    listOf(18 to "小", 25 to "中", 36 to "大").forEach { (value, label) ->
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = if (fontSize == value) palette.pink else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { fontSize = value }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("弹幕颜色", fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.6f))
                    Spacer(Modifier.width(10.dp))
                    listOf(
                        0xFFFFFF, 0xFF6699, 0xFF0000,
                        0xFFCC00, 0x00CC66, 0x9966FF,
                    ).forEach { value ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(20.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF000000.toInt() or value))
                                .then(
                                    if (color == value) {
                                        Modifier.border(2.dp, palette.pink, RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { color = value },
                        )
                    }
                }

                val msg = message
                if (!msg.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 11.5.sp, color = palette.pink)
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        // 等对话框完成布局后再抢焦点，否则键盘弹不出来
        kotlinx.coroutines.delay(200)
        runCatching { focusRequester.requestFocus() }
        kotlinx.coroutines.delay(100)
        keyboard?.show()
    }
}
/** 键盘（IME）当前是否可见 */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun isImeVisibleNow(): Boolean =
    androidx.compose.foundation.layout.WindowInsets.isImeVisible

/** 键盘弹出时把组件顶上去（跟随键盘高度） */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun Modifier.imeLift(): Modifier = this.imePadding()