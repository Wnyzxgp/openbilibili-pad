package com.openbili.pad.ui.home

import com.openbili.pad.ui.theme.LocalBiliPalette
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class FeedMenuAction { ADD_LATER, DISLIKE_VIDEO, DISLIKE_UP, DISLIKE_TAG }

data class FeedMenuEntry(
    val action: FeedMenuAction,
    val label: String,
    val enabled: Boolean = true,
)

/**
 * 长按菜单内容（纯函数，便于单测）：
 * 添加至稍后再看 / 不感兴趣：当前视频 / 不感兴趣：UP / 不感兴趣：{tag 名}
 */
internal fun feedMenuEntries(
    tagName: String?,
    tagLoading: Boolean,
    busy: Boolean = false,
): List<FeedMenuEntry> {
    val enabled = !busy
    val entries = mutableListOf(
        FeedMenuEntry(FeedMenuAction.ADD_LATER, "添加至稍后再看", enabled),
        FeedMenuEntry(FeedMenuAction.DISLIKE_VIDEO, "不感兴趣：当前视频", enabled),
        FeedMenuEntry(FeedMenuAction.DISLIKE_UP, "不感兴趣：UP", enabled),
    )
    when {
        tagLoading -> entries += FeedMenuEntry(
            FeedMenuAction.DISLIKE_TAG,
            "不感兴趣：加载中…",
            enabled = false,
        )
        !tagName.isNullOrBlank() -> entries += FeedMenuEntry(
            FeedMenuAction.DISLIKE_TAG,
            "不感兴趣：$tagName",
            enabled,
        )
    }
    return entries
}

/** 参照官方卡片长按菜单：白色圆角气泡、两段分组、行间细分割线 */
@Composable
fun FeedCardMenu(
    tagName: String?,
    tagLoading: Boolean,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    pendingAction: FeedMenuAction? = null,
    onAction: (FeedMenuAction) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val entries = feedMenuEntries(tagName, tagLoading, busy)
    Column(modifier = modifier.width(286.dp).padding(8.dp)) {
        MenuCard(background = palette.surfaceElevated) {
            MenuRow(
                entry = entries.first { it.action == FeedMenuAction.ADD_LATER },
                busy = busy,
                pending = pendingAction == FeedMenuAction.ADD_LATER,
                textColor = palette.textPrimary,
                iconColor = palette.textSecondary,
                onAction = onAction,
            )
        }
        Spacer(Modifier.height(8.dp))
        MenuCard(background = palette.surfaceElevated) {
            val rest = entries.filter { it.action != FeedMenuAction.ADD_LATER }
            rest.forEachIndexed { index, entry ->
                MenuRow(
                    entry = entry,
                    busy = busy,
                    pending = pendingAction == entry.action,
                    textColor = palette.textPrimary,
                    iconColor = palette.textSecondary,
                    onAction = onAction,
                )
                if (index != rest.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                        thickness = 1.dp,
                        color = palette.divider,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MenuCard(
    background: Color,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(background),
    ) {
        content()
    }
}

@Composable
private fun MenuRow(
    entry: FeedMenuEntry,
    busy: Boolean,
    pending: Boolean,
    textColor: Color,
    iconColor: Color,
    onAction: (FeedMenuAction) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (pending) {
                    Modifier.semantics { stateDescription = "处理中" }
                } else {
                    Modifier
                },
            )
            .clickable(enabled = entry.enabled) { onAction(entry.action) }
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeedMenuIcon(entry.action, Modifier.size(22.dp), iconColor)
        Spacer(Modifier.width(14.dp))
        Text(
            text = entry.label,
            color = if (entry.enabled || pending) textColor else textColor.copy(alpha = 0.4f),
            fontSize = 14.sp,
            maxLines = 1,
        )
        if (busy && pending) {
            Spacer(Modifier.weight(1f))
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.6.dp,
                color = iconColor,
            )
        }
    }
}

@Composable
private fun FeedMenuIcon(action: FeedMenuAction, modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.075f, cap = StrokeCap.Round)
        when (action) {
            FeedMenuAction.ADD_LATER -> {
                drawCircle(color, radius = w * 0.38f, center = Offset(w * 0.5f, h * 0.55f), style = stroke)
                val tri = Path().apply {
                    moveTo(w * 0.44f, h * 0.42f)
                    lineTo(w * 0.44f, h * 0.68f)
                    lineTo(w * 0.66f, h * 0.55f)
                    close()
                }
                drawPath(tri, color)
                drawLine(color, Offset(w * 0.5f, h * 0.17f), Offset(w * 0.5f, h * 0.05f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.5f, h * 0.05f), Offset(w * 0.62f, h * 0.12f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
            }

            FeedMenuAction.DISLIKE_VIDEO -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.18f),
                    size = Size(w * 0.76f, h * 0.58f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f),
                    style = stroke,
                )
                val tri = Path().apply {
                    moveTo(w * 0.44f, h * 0.36f)
                    lineTo(w * 0.44f, h * 0.58f)
                    lineTo(w * 0.6f, h * 0.47f)
                    close()
                }
                drawPath(tri, color)
                drawLine(color, Offset(w * 0.22f, h * 0.82f), Offset(w * 0.8f, h * 0.14f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
            }

            FeedMenuAction.DISLIKE_UP -> {
                drawCircle(color, radius = w * 0.19f, center = Offset(w * 0.5f, h * 0.32f), style = stroke)
                drawArc(
                    color = color,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.2f, h * 0.46f),
                    size = Size(w * 0.6f, h * 0.46f),
                    style = stroke,
                )
                drawLine(color, Offset(w * 0.24f, h * 0.8f), Offset(w * 0.78f, h * 0.16f), strokeWidth = w * 0.075f, cap = StrokeCap.Round)
            }

            FeedMenuAction.DISLIKE_TAG -> {
                val tag = Path().apply {
                    moveTo(w * 0.16f, h * 0.2f)
                    lineTo(w * 0.5f, h * 0.2f)
                    lineTo(w * 0.84f, h * 0.54f)
                    lineTo(w * 0.54f, h * 0.84f)
                    lineTo(w * 0.16f, h * 0.46f)
                    close()
                }
                drawPath(tag, color, style = stroke)
                drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.34f, h * 0.38f))
            }
        }
    }
}
