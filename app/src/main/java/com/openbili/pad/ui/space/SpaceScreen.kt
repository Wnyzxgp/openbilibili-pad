package com.openbili.pad.ui.space

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.dynamics.fillsGridRow
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun SpaceScreen(
    mid: Long,
    name: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    dynamicNav: com.openbili.pad.ui.dynamics.DynamicNav = com.openbili.pad.ui.dynamics.DynamicNav.Noop,
    onOpenSeason: (Long, String) -> Unit = { _, _ -> },
    onOpenFolder: (Long, String) -> Unit = { _, _ -> },
    onOpenSeries: (Long, String) -> Unit = { _, _ -> },
    onOpenRelation: (String) -> Unit = {},
    viewModel: SpaceViewModel = viewModel(key = "space-$mid", factory = SpaceViewModel.factory(mid)),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    // 「动态」标签用双列瀑布流（与个人主页「我的动态」同一套规则），独立滚动状态
    val dynamicsGridState = rememberLazyStaggeredGridState()

    LaunchedEffect(gridState) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last to gridState.layoutInfo.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (total > 0 && last >= total - 4 && state.tab == 0) {
                    viewModel.loadMore()
                }
            }
    }

    // 瀑布流里 index 0 是整行头部，动态从 index 1 开始；触底前 2 条开始拉下一页
    LaunchedEffect(dynamicsGridState, state.tab, state.dynamics.size) {
        if (state.tab != 2) return@LaunchedEffect
        snapshotFlow {
            dynamicsGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }
            .distinctUntilChanged()
            .collect { last ->
                if (state.dynamics.isNotEmpty() && last >= state.dynamics.size - 2) {
                    viewModel.loadMoreDynamics()
                }
            }
    }

    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = state.user.name.ifBlank { name },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SpaceTabRow(
            current = state.tab,
            onSelect = viewModel::setTab,
        )

        if (state.tab == 0) {
            SortRow(current = state.order, onSelect = viewModel::setOrder)
        }
        if (state.tab == 1) {
            CollectionSubTabs(
                current = state.collectionTab,
                hasSeries = state.series.isNotEmpty(),
                onSelect = viewModel::setCollectionTab,
            )
        }

        when {
            // 动态标签：双列瀑布流，与个人主页「我的动态」同一套规则
            state.tab == 2 -> LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                state = dynamicsGridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalItemSpacing = 12.dp,
            ) {
                item(span = StaggeredGridItemSpan.FullLine, key = "space-header") {
                    SpaceHeader(
                        name = state.user.name.ifBlank { name },
                        face = state.user.face,
                        sign = state.user.sign,
                        follower = state.user.follower,
                        following = state.user.following,
                        archiveCount = state.user.archiveCount,
                        isFollowing = state.following,
                        isSelf = state.isSelf,
                        busy = state.relationBusy,
                        onToggleFollow = viewModel::toggleFollow,
                        onOpenRelation = onOpenRelation,
                    )
                }
                items(
                    items = state.dynamics,
                    key = { "d-${it.id}" },
                    span = { item ->
                        if (item.fillsGridRow()) {
                            StaggeredGridItemSpan.FullLine
                        } else {
                            StaggeredGridItemSpan.SingleLane
                        }
                    },
                ) { item ->
                    com.openbili.pad.ui.dynamics.DynamicCard(
                        item = item,
                        onOpenVideo = dynamicNav.openVideo,
                        onOpenTarget = dynamicNav::open,
                        onOpenAuthor = dynamicNav.openSpace,
                        onOpenDetail = { dynamicNav.openDynamic(item.id) },
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine, key = "d-footer") {
                    SpaceDynamicsFooter(state = state, onRetry = viewModel::retryDynamics)
                }
            }

            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            state.error != null && state.videos.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error.orEmpty(), fontSize = 13.sp, color = palette.textPrimary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "重试",
                        fontSize = 13.sp,
                        color = palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.pink.copy(alpha = 0.12f))
                            .clickable { viewModel.load() }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 240.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    SpaceHeader(
                        name = state.user.name.ifBlank { name },
                        face = state.user.face,
                        sign = state.user.sign,
                        follower = state.user.follower,
                        following = state.user.following,
                        archiveCount = state.user.archiveCount,
                        isFollowing = state.following,
                        isSelf = state.isSelf,
                        busy = state.relationBusy,
                        onToggleFollow = viewModel::toggleFollow,
                        onOpenRelation = onOpenRelation,
                    )
                }
                when (state.tab) {
                    1 -> if (state.collectionTab == 1) {
                        items(state.series, key = { "se-${it.seriesId}" }) { item ->
                            SpaceSeriesCard(
                                title = item.name,
                                count = item.count,
                                onClick = { onOpenSeries(item.seriesId, item.name) },
                            )
                        }
                    } else {
                        items(state.seasons, key = { "s-${it.seasonId}" }) { season ->
                            SpaceSeasonCard(
                                season = season,
                                onClick = { onOpenSeason(season.seasonId, season.name) },
                            )
                        }
                    }

                    3 -> if (state.favFolders.isEmpty() && !state.favLoading) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "暂无公开收藏夹",
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                    } else {
                        items(state.favFolders, key = { "f-${it.id}" }) { folder ->
                            SpaceFolderCard(
                                title = folder.title,
                                count = folder.media_count,
                                onClick = { onOpenFolder(folder.id, folder.title) },
                            )
                        }
                    }

                    else -> items(state.videos, key = { it.bvid }) { video ->
                        SpaceVideoCard(video = video, onClick = { onOpenVideo(video.bvid) })
                    }
                }
            }
        }
    }
}

/** 投稿 / 合集 切换 */
@Composable
private fun SpaceTabRow(current: Int, onSelect: (Int) -> Unit) {
    val palette = LocalBiliPalette.current
    val tabs = listOf("投稿", "合集", "动态", "收藏")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        tabs.forEachIndexed { index, title ->
            val selected = index == current
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) palette.pink else palette.textSecondary,
                    modifier = Modifier.clickable { onSelect(index) },
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(if (selected) 18.dp else 0.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(palette.pink),
                )
            }
        }
    }
}

/** 投稿排序（个人中心投稿 Tab 也复用） */
@Composable
internal fun SortRow(current: String, onSelect: (String) -> Unit) {
    val palette = LocalBiliPalette.current
    val options = listOf("pubdate" to "最新发布", "click" to "最多播放", "stow" to "最多收藏")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { (key, label) ->
            val selected = key == current
            Text(
                text = label,
                fontSize = 12.sp,
                color = if (selected) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                    .clickable { onSelect(key) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

/** 合集卡片 */
@Composable
private fun SpaceSeasonCard(season: com.openbili.pad.data.model.SpaceSeason, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = season.cover,
                contentDescription = season.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text("${season.count} 个视频", color = Color.White, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = season.name,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SpaceHeader(
    name: String,
    face: String,
    sign: String,
    follower: Long,
    following: Long,
    archiveCount: Int,
    isFollowing: Boolean,
    isSelf: Boolean = false,
    busy: Boolean,
    onToggleFollow: () -> Unit,
    onOpenRelation: (String) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = face,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Row {
                StatText("粉丝", formatCount(follower), onClick = { onOpenRelation("fans") })
                Spacer(Modifier.width(18.dp))
                StatText("关注", formatCount(following), onClick = { onOpenRelation("followings") })
                Spacer(Modifier.width(18.dp))
                StatText("投稿", "$archiveCount")
            }
            if (sign.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = sign,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        if (!isSelf) {
            Text(
                text = if (isFollowing) "已关注" else "关注",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isFollowing) palette.textSecondary else Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isFollowing) palette.surfaceAlt else palette.pink)
                    .clickable(enabled = !busy) { onToggleFollow() }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun StatText(label: String, value: String, onClick: (() -> Unit)? = null) {
    val palette = LocalBiliPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (onClick == null) {
            Modifier
        } else {
            Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable { onClick() }
                .padding(horizontal = 2.dp, vertical = 2.dp)
        },
    ) {
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
        Spacer(Modifier.width(4.dp))
        Text(text = label, fontSize = 11.sp, color = palette.textSecondary)
    }
}

@Composable
internal fun SpaceVideoCard(video: SpaceVideo, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = video.cover,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (video.duration.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(video.duration, color = Color.White, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = video.title,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val dateText = if (video.created > 0) {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                .format(java.util.Date(video.created * 1000L))
        } else {
            ""
        }
        val metaText = listOfNotNull(
            dateText.takeIf { it.isNotBlank() },
            if (video.play > 0) "${formatCount(video.play)}播放" else null,
        ).joinToString(" · ")
        if (metaText.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = metaText,
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }
    }
}
/** UP 公开收藏夹卡片 */
@Composable
private fun SpaceFolderCard(title: String, count: Int, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Text("★", color = palette.pink, fontSize = 16.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            fontSize = 13.5.sp,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("$count", fontSize = 11.5.sp, color = palette.textSecondary)
    }
}
/** 合集 / 系列 子切换 */
@Composable
private fun CollectionSubTabs(current: Int, hasSeries: Boolean, onSelect: (Int) -> Unit) {
    val palette = LocalBiliPalette.current
    if (!hasSeries) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        listOf("合集" to 0, "系列" to 1).forEach { (label, index) ->
            val selected = index == current
            Text(
                text = label,
                fontSize = 12.sp,
                color = if (selected) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

/** 系列卡片（系列没有独立封面，用占位块 + 数量） */
@Composable
private fun SpaceSeriesCard(title: String, count: Int, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onClick() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$count",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = palette.pink,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$count 个视频",
            fontSize = 11.sp,
            color = palette.textSecondary,
        )
    }
}

/** UP 主页「动态」标签的底部：错误 + 重试 / 加载中 / 暂无动态 / 到底 */
@Composable
private fun SpaceDynamicsFooter(state: SpaceState, onRetry: () -> Unit) {
    val palette = LocalBiliPalette.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.dynamicsError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.dynamicsError,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "重试",
                    fontSize = 12.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onRetry() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            state.dynamicsLoading || state.dynamicsLoadingMore -> CircularProgressIndicator(
                color = palette.pink,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )

            state.dynamics.isEmpty() -> Text("暂无动态", fontSize = 13.sp, color = palette.textSecondary)

            state.dynamicsEnd -> Text(
                "没有更多动态了",
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}