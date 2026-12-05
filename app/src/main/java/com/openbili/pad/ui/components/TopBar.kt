package com.openbili.pad.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.Account
import com.openbili.pad.ui.theme.LocalBiliPalette

// 项目约束：不做任何支付/购买系统，因此不提供「会员购」入口
private val navItems = listOf("首页", "番剧", "影视", "直播", "动态", "游戏中心")

@Composable
fun BiliTopBar(
    modifier: Modifier = Modifier,
    selected: String = "首页",
    account: Account? = null,
    onSelect: (String) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onAccountClick: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
) {
    val p = LocalBiliPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(p.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(56.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoMark()
        Spacer(Modifier.width(24.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navItems.forEach { item ->
                val active = item == selected
                // 选中态颜色渐变，点导航时有个过渡而不是硬切
                val colorState = androidx.compose.animation.animateColorAsState(
                    targetValue = if (active) p.pink else p.textPrimary,
                    animationSpec = androidx.compose.animation.core.tween(150),
                    label = "navColor",
                )
                val color = colorState.value
                Text(
                    text = item,
                    fontSize = 15.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = color,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onSelect(item) }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(Modifier.weight(1f))
        SearchBox(onClick = onSearchClick)
        Spacer(Modifier.width(14.dp))
        Text(
            text = "下载",
            fontSize = 12.sp,
            color = p.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(p.surfaceAlt)
                .clickable { onOpenDownloads() }
                .padding(horizontal = 10.dp, vertical = 5.dp),
        )
        Spacer(Modifier.width(14.dp))
        Avatar(account = account, onClick = onAccountClick)
    }
}

@Composable
private fun LogoMark() {
    val p = LocalBiliPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(p.pink),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "b",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = "bilibili",
            color = p.blue,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SearchBox(onClick: () -> Unit) {
    val p = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .width(260.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(p.surfaceAlt)
            .border(1.dp, p.divider, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.openbili.pad.ui.icons.BiliIcon(
            icon = com.openbili.pad.ui.icons.BiliIcons.Search,
            size = 15.dp,
            tint = p.textSecondary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "搜索视频、番剧、UP主",
            fontSize = 12.5.sp,
            color = p.textSecondary,
        )
    }
}

@Composable
private fun Avatar(account: Account?, onClick: () -> Unit) {
    val p = LocalBiliPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(p.surfaceAlt)
            .border(1.dp, p.divider, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (account != null && account.face.isNotBlank()) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = account.face,
                contentDescription = account.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            PersonGlyph(modifier = Modifier.size(19.dp), color = p.textSecondary)
        }
    }
}

/** 用 Canvas 画图标，避免额外引入 material-icons 依赖 */
@Composable
fun SearchGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        val radius = size.minDimension * 0.31f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color, radius = radius, center = center, style = Stroke(width = stroke))
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.86f, size.height * 0.86f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun PersonGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        drawCircle(
            color = color,
            radius = size.minDimension * 0.18f,
            center = Offset(size.width / 2f, size.height * 0.32f),
            style = Stroke(width = stroke),
        )
        drawArc(
            color = color,
            startAngle = 195f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(size.width * 0.18f, size.height * 0.52f),
            size = Size(size.width * 0.64f, size.height * 0.56f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
