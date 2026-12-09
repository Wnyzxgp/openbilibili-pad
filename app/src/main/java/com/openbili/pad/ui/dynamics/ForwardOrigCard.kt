package com.openbili.pad.ui.dynamics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.data.model.DynamicOrig
import com.openbili.pad.ui.components.BiliAsyncImage
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 原动态卡片的跳转目标；None 时不加 clickable */
sealed interface OrigTarget {
    data class Dynamic(val id: String) : OrigTarget
    data class Bangumi(val seasonId: Long, val title: String) : OrigTarget
    data class LiveRoom(val roomId: Long, val title: String) : OrigTarget
    data object None : OrigTarget
}

fun origTarget(orig: DynamicOrig): OrigTarget = when {
    orig.unavailable -> OrigTarget.None
    // 付费内容只展示，不跳转
    orig.type == "DYNAMIC_TYPE_COURSES_SEASON" || orig.type == "DYNAMIC_TYPE_COURSES" -> OrigTarget.None
    orig.id.isNotBlank() -> OrigTarget.Dynamic(orig.id)
    orig.type == "DYNAMIC_TYPE_PGC" && orig.seasonId > 0 -> OrigTarget.Bangumi(orig.seasonId, orig.title)
    orig.type == "DYNAMIC_TYPE_LIVE_RCMD" && orig.roomId > 0 -> OrigTarget.LiveRoom(orig.roomId, orig.title)
    else -> OrigTarget.None
}

/** 动态本体的链接卡点击目标：直播推荐进直播间、番剧进番剧页；其余返回 None，交给整卡进详情 */
fun linkTarget(type: String, link: com.openbili.pad.data.model.DynamicLink): OrigTarget = when {
    type == "DYNAMIC_TYPE_LIVE_RCMD" && link.roomId > 0 -> OrigTarget.LiveRoom(link.roomId, link.title)
    (type == "DYNAMIC_TYPE_PGC" || type == "DYNAMIC_TYPE_PGC_UNION") && link.seasonId > 0 ->
        OrigTarget.Bangumi(link.seasonId, link.title)
    else -> OrigTarget.None
}

/**
 * 转发动态里的原动态卡片（参考原生 ForwardCard）。
 *
 * 整卡进原动态详情；原作者名进原作者主页；原视频单独进视频页；
 * 原动态已删除时只显示占位文案，不可点。
 */
@Composable
internal fun ForwardOrigCard(
    orig: DynamicOrig,
    onOpenOrig: (DynamicOrig) -> Unit,
    onOpenAuthor: (Long, String) -> Unit,
    onOpenVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
) {
    val palette = LocalBiliPalette.current
    if (orig.unavailable) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceAlt)
                .padding(12.dp)
                .semantics { contentDescription = "原动态不可见：${orig.unavailableTips}" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "⚠ ${orig.unavailableTips.ifBlank { "源动态已被删除" }}",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
        return
    }

    val target = origTarget(orig)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt)
            .then(
                if (target != OrigTarget.None) Modifier.clickable { onOpenOrig(orig) } else Modifier,
            )
            .padding(12.dp)
            .semantics {
                contentDescription = "转发自 @${orig.authorName}：${orig.text.take(40)}"
            },
    ) {
        Text(
            text = "@" + orig.authorName.ifBlank { "原作者" },
            fontSize = 13.sp,
            color = palette.pink,
            modifier = if (orig.authorMid > 0) {
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onOpenAuthor(orig.authorMid, orig.authorName) }
                    .padding(vertical = 2.dp)
            } else {
                Modifier.padding(vertical = 2.dp)
            },
        )
        if (orig.text.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = orig.text,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = palette.textPrimary,
                maxLines = if (compact) 4 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            orig.videoBvid.isNotBlank() -> {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.background)
                        .clickable { onOpenVideo(orig.videoBvid) }
                        .padding(8.dp),
                ) {
                    BiliAsyncImage(
                        model = orig.videoCover,
                        contentDescription = orig.videoTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(150.dp)
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = orig.videoTitle,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("点击播放", fontSize = 11.sp, color = palette.pink)
                    }
                }
            }

            orig.imageUrls.isNotEmpty() -> {
                Spacer(Modifier.height(8.dp))
                if (compact) {
                    OrigThumbRow(urls = orig.imageUrls)
                } else {
                    DynamicImageGrid(urls = orig.imageUrls)
                }
            }

            orig.title.isNotBlank() || orig.cover.isNotBlank() -> {
                Spacer(Modifier.height(8.dp))
                DynamicLinkRow(type = orig.type, title = orig.title, cover = orig.cover)
            }
        }
    }
}

private fun origTypeLabel(type: String): String = when (type) {
    "DYNAMIC_TYPE_ARTICLE" -> "专栏"
    "DYNAMIC_TYPE_PGC" -> "番剧"
    "DYNAMIC_TYPE_PGC_UNION" -> "番剧"
    "DYNAMIC_TYPE_COMMON_SQUARE" -> "分享"
    "DYNAMIC_TYPE_LIVE_RCMD" -> "直播"
    "DYNAMIC_TYPE_UGC_SEASON" -> "合集"
    else -> "链接"
}

/** 专栏 / 番剧 / 直播 / 合集 / 通用卡片：封面 + 类型角标 + 标题；动态本体和原卡片共用 */
@Composable
internal fun DynamicLinkRow(
    type: String,
    title: String,
    cover: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(palette.background)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (cover.isNotBlank()) {
            Box {
                BiliAsyncImage(
                    model = cover,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(120.dp)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Text(
                    text = origTypeLabel(type),
                    fontSize = 10.sp,
                    color = palette.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.pink.copy(alpha = 0.85f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title.ifBlank { origTypeLabel(type) },
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = palette.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 列表里收起时的一行缩略图：最多 3 张，第 3 张叠加 +N */
@Composable
private fun OrigThumbRow(urls: List<String>) {
    val palette = LocalBiliPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        urls.take(3).forEachIndexed { index, url ->
            Box {
                BiliAsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.background),
                )
                if (index == 2 && urls.size > 3) {
                    Text(
                        text = "+${urls.size - 2}",
                        fontSize = 12.sp,
                        color = palette.textPrimary,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.background.copy(alpha = 0.7f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** 1 张铺满，2 张并排，3 张以上三列 */
@Composable
internal fun DynamicImageGrid(urls: List<String>, modifier: Modifier = Modifier) {
    val palette = LocalBiliPalette.current
    val perRow = when {
        urls.size == 1 -> 1
        urls.size == 2 -> 2
        else -> 3
    }
    val rows = urls.chunked(perRow)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { url ->
                    BiliAsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(if (perRow == 1) 16f / 10f else 1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt),
                    )
                }
                repeat(perRow - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
