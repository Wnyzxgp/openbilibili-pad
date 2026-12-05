package com.openbili.pad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.ui.theme.LocalBiliPalette

/**
 * 统一的主数据加载失败占位：标题 + 可读错误 + 可选重试。
 * 各页面只传自己的错误文案与重试动作，避免每页各写一套。
 */
@Composable
fun ErrorView(
    message: String?,
    modifier: Modifier = Modifier,
    title: String? = null,
    offline: Boolean = false,
    onRetry: (() -> Unit)? = null,
) {
    val palette = LocalBiliPalette.current
    val heading = title ?: if (offline) "没有网络" else "加载失败"
    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = heading,
            fontSize = 15.sp,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "重试",
                fontSize = 13.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.pink.copy(alpha = 0.12f))
                    .clickable { onRetry() }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    }
}
