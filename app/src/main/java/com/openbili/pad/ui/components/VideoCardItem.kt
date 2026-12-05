package com.openbili.pad.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import com.openbili.pad.util.formatDuration

/** 首页视频卡片：封面 + 时长角标 + 两行标题 + UP 主/播放量 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCardItem(
    card: VideoCard,
    modifier: Modifier = Modifier,
    /** 非空时把标题里的该关键词高亮（搜索结果用） */
    highlight: String = "",
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val p = LocalBiliPalette.current
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable { onClick() }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .then(clickModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(6.dp))
                .background(p.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = card.cover,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (card.durationSec > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = formatDuration(card.durationSec),
                        color = Color.White,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        val titleText = remember(card.title, highlight) {
            com.openbili.pad.util.highlightKeyword(card.title, highlight, p.pink)
        }
        Text(
            text = titleText,
            color = p.textPrimary,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.upName,
                color = p.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${formatCount(card.viewCount)}播放",
                color = p.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

/** 顶部大图 banner */
@Composable
fun BannerCard(
    card: VideoCard,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val p = LocalBiliPalette.current
    Box(
        modifier = modifier
            .aspectRatio(2.4f)
            .clip(RoundedCornerShape(10.dp))
            .background(p.surfaceAlt)
            .clickable { onClick() },
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = card.cover,
            contentDescription = card.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${card.upName} · ${formatCount(card.viewCount)}播放",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
