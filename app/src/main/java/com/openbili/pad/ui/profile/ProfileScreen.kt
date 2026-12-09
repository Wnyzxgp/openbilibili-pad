package com.openbili.pad.ui.profile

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.ui.dynamics.DynamicCard
import com.openbili.pad.ui.dynamics.RepostDialog
import com.openbili.pad.ui.dynamics.fillsGridRow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.openbili.pad.ui.components.ConfirmDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.Account
import com.openbili.pad.data.model.BangumiEntry
import com.openbili.pad.data.model.HistoryEntry
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.derivedStateOf
import com.openbili.pad.ui.components.ErrorView
import com.openbili.pad.ui.relation.RELATION_TYPE_FANS
import com.openbili.pad.ui.relation.RELATION_TYPE_FOLLOWINGS
import com.openbili.pad.ui.space.SortRow
import com.openbili.pad.ui.space.SpaceVideoCard
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import com.openbili.pad.util.formatDuration

@Composable
fun ProfileScreen(
    account: Account?,
    onOpenVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMessages: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenFolder: (Long, String) -> Unit,
    onOpenRelation: (String) -> Unit = {},
    dynamicNav: com.openbili.pad.ui.dynamics.DynamicNav,
    onLogin: () -> Unit,
    // 以账号 mid 作为 key：切换账号后换新的 VM，避免沿用上一个账号的历史/收藏/追番
    viewModel: ProfileViewModel = viewModel(
        key = "profile-${account?.mid ?: 0}",
        factory = ProfileViewModel.Factory,
    ),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmClearHistory by remember { mutableStateOf(false) }
    // 与 Tab 切换解耦：切走再切回「我的动态」时保留滚动位置（之前每次重建都回到顶部）
    val dynamicsGridState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = LazyStaggeredGridState.Saver,
    ) { LazyStaggeredGridState() }

    if (account == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有登录", fontSize = 15.sp, color = palette.textPrimary)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "去登录",
                    fontSize = 13.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.pink.copy(alpha = 0.12f))
                        .clickable { onLogin() }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        ProfileHeader(
            account = account,
            following = state.following,
            followers = state.followers,
            onOpenRelation = onOpenRelation,
            onOpenMessages = onOpenMessages,
            onOpenDownloads = onOpenDownloads,
            unread = state.unread,
        )

        // 设置入口保留；App 授权（TV 扫码）入口已按文档 P7 移除
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.surfaceAlt)
                    .clickable { onOpenSettings() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = com.openbili.pad.ui.icons.BiliIcons.Settings,
                    size = 12.dp,
                    tint = palette.textSecondary,
                )
                Spacer(Modifier.width(5.dp))
                Text("设置", fontSize = 12.sp, color = palette.textSecondary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileTab.entries.forEachIndexed { index, tab ->
                val selected = state.tab == tab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { viewModel.selectTab(tab) },
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) palette.pink else palette.textSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) palette.pink else Color.Transparent),
                    )
                }
            }
            if (state.tab == ProfileTab.History && state.history.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = "清空历史",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.surfaceAlt)
                        .clickable { confirmClearHistory = true }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.loading -> CircularProgressIndicator(
                    color = palette.pink,
                    modifier = Modifier.align(Alignment.Center),
                )

                state.error != null && state.history.isEmpty() && state.bangumi.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = state.error.orEmpty(),
                            fontSize = 14.sp,
                            color = palette.textPrimary,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "重新登录",
                            fontSize = 13.sp,
                            color = palette.pink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.pink.copy(alpha = 0.12f))
                                .clickable { onLogin() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }

                else -> when (state.tab) {
                    ProfileTab.History -> HistoryGrid(
                        items = state.history,
                        onOpenVideo = onOpenVideo,
                        onDelete = viewModel::removeHistory,
                    )
                    ProfileTab.Favorite -> FavFolderList(state.favFolders, onOpenFolder)
                    ProfileTab.Bangumi -> BangumiGrid(state.bangumi)
                    ProfileTab.WatchLater -> WatchLaterGrid(state.watchLater, onOpenVideo, viewModel::removeWatchLater)
                    ProfileTab.Dynamic -> DynamicsTab(
                        state = state,
                        onLoadMore = { viewModel.loadDynamics() },
                        onRetry = { viewModel.loadDynamics(reset = true) },
                        onLike = viewModel::toggleDynamicLike,
                        onRepost = { viewModel.repost.open(it) },
                        nav = dynamicNav,
                        gridState = dynamicsGridState,
                    )
                    ProfileTab.Posts -> PostsTab(
                        state = state,
                        onOpenVideo = onOpenVideo,
                        onSelectOrder = viewModel::selectPostOrder,
                        onLoadMore = { viewModel.loadPosts() },
                        onRetry = { viewModel.loadPosts(reset = true) },
                    )
                }
            }
        }

        if (confirmClearHistory) {
            ConfirmDialog(
                title = "清空历史",
                message = "将清空云端观看历史，且不可恢复，确定吗？",
                confirmText = "清空",
                onConfirm = {
                    confirmClearHistory = false
                    viewModel.clearHistory()
                },
                onDismiss = { confirmClearHistory = false },
            )
        }

        val repost by viewModel.repost.state.collectAsStateWithLifecycle()
        if (repost.target != null) {
            RepostDialog(
                sending = repost.sending,
                onDismiss = viewModel.repost::cancel,
                onSubmit = viewModel.repost::submit,
            )
        }
        val repostMessage = repost.message
        if (repostMessage != null) {
            val context = LocalContext.current
            LaunchedEffect(repostMessage) {
                Toast.makeText(context, repostMessage, Toast.LENGTH_SHORT).show()
                viewModel.repost.consumeMessage()
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    account: Account,
    following: Long,
    followers: Long,
    onOpenRelation: (String) -> Unit = {},
    onOpenMessages: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    unread: Int = 0,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = account.face,
            contentDescription = account.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = account.name,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "LV${account.level}",
                    fontSize = 10.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.pink.copy(alpha = 0.12f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row {
                StatText("关注", following, onClick = { onOpenRelation(RELATION_TYPE_FOLLOWINGS) })
                Spacer(Modifier.width(18.dp))
                StatText("粉丝", followers, onClick = { onOpenRelation(RELATION_TYPE_FANS) })
                Spacer(Modifier.width(18.dp))
                Text(
                    text = "UID ${account.mid}",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Box {
            Text(
                text = "消息",
                fontSize = 12.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.pink.copy(alpha = 0.12f))
                    .clickable { onOpenMessages() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            if (unread > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-6).dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.danger)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = if (unread > 99) "99+" else "$unread",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "下载",
            fontSize = 12.sp,
            color = palette.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt)
                .clickable { onOpenDownloads() }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun StatText(
    label: String,
    value: Long,
    onClick: (() -> Unit)? = null,
) {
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
        Text(text = formatCount(value), fontSize = 13.sp, color = palette.textPrimary)
        Spacer(Modifier.width(4.dp))
        Text(text = label, fontSize = 11.5.sp, color = palette.textSecondary)
    }
}

@Composable
private fun HistoryGrid(
    items: List<HistoryEntry>,
    onOpenVideo: (String) -> Unit,
    onDelete: (HistoryEntry) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    if (items.isEmpty()) {
        EmptyHint("还没有观看记录")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 220.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(items, key = { "${it.bvid}-${it.title}" }) { entry ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = entry.bvid.isNotBlank()) { onOpenVideo(entry.bvid) },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.surfaceAlt),
                ) {
                    com.openbili.pad.ui.components.BiliAsyncImage(
                        model = entry.cover,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (entry.progressText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(entry.progressText, color = Color.White, fontSize = 10.5.sp)
                        }
                    }
                    // 删除单条历史
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .clickable { onDelete(entry) },
                        contentAlignment = Alignment.Center,
                    ) {
                        com.openbili.pad.ui.icons.BiliIcon(
                            icon = com.openbili.pad.ui.icons.BiliIcons.Close,
                            size = 11.dp,
                            tint = Color.White,
                        )
                    }
                    if (entry.durationSec > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                formatDuration(entry.durationSec),
                                color = Color.White,
                                fontSize = 10.5.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = entry.title,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = entry.upName,
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FavFolderList(
    folders: List<com.openbili.pad.data.model.FavFolder>,
    onOpenFolder: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    if (folders.isEmpty()) {
        EmptyHint("还没有收藏夹")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(folders, key = { it.id }) { folder ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surface)
                    .clickable { onOpenFolder(folder.id, folder.title) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surfaceAlt),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("★", color = palette.pink, fontSize = 16.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.title,
                        fontSize = 14.sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${folder.media_count} 个内容",
                        fontSize = 11.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BangumiGrid(items: List<BangumiEntry>) {
    val palette = LocalBiliPalette.current
    if (items.isEmpty()) {
        EmptyHint("还没有追番")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items, key = { it.seasonId }) { entry ->
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.surfaceAlt),
                ) {
                    com.openbili.pad.ui.components.BiliAsyncImage(
                        model = entry.cover,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (entry.newEp.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Text(entry.newEp, color = Color.White, fontSize = 10.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.title,
                    fontSize = 12.5.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = LocalBiliPalette.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, fontSize = 13.sp, color = palette.textSecondary)
    }
}

@Composable
private fun WatchLaterGrid(
    items: List<com.openbili.pad.data.model.WatchLaterEntry>,
    onOpenVideo: (String) -> Unit,
    onRemove: (Long) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("稍后再看是空的", fontSize = 13.sp, color = palette.textSecondary)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 240.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(items, key = { "${it.bvid}-${it.aid}" }) { entry ->
            Column(modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onOpenVideo(entry.bvid) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.surfaceAlt),
                ) {
                    com.openbili.pad.ui.components.BiliAsyncImage(
                        model = entry.cover,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { onRemove(entry.aid) }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        com.openbili.pad.ui.icons.BiliIcon(
                            icon = com.openbili.pad.ui.icons.BiliIcons.Close,
                            size = 11.dp,
                            tint = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.title,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = entry.upName,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 动态 Tab：两列卡片 + 触底加载；转发确认面板由 ProfileScreen 统一托管 */
@Composable
private fun DynamicsTab(
    state: ProfileUiState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onLike: (DynamicItem) -> Unit,
    onRepost: (DynamicItem) -> Unit,
    nav: com.openbili.pad.ui.dynamics.DynamicNav,
    gridState: LazyStaggeredGridState,
) {
    val palette = LocalBiliPalette.current
    val nearEnd by remember(state.dynamics.size) {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            state.dynamics.isNotEmpty() && last >= state.dynamics.size - 3
        }
    }
    LaunchedEffect(nearEnd, state.dynamicsEnd, state.dynamicsLoading, state.dynamicsError) {
        if (shouldAutoLoadMore(nearEnd, state.dynamicsEnd, state.dynamicsLoading, state.dynamicsError)) {
            onLoadMore()
        }
    }

    when {
        state.dynamicsLoading && state.dynamics.isEmpty() -> Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = palette.pink)
        }

        state.dynamicsError != null && state.dynamics.isEmpty() -> ErrorView(
            message = state.dynamicsError,
            title = "动态加载失败",
            onRetry = onRetry,
            modifier = Modifier.fillMaxSize(),
        )

        state.dynamics.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("还没有动态", fontSize = 14.sp, color = palette.textSecondary)
        }

        else -> LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalItemSpacing = 12.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            // 双列瀑布流：卡片各自按内容高度排，无图/无视频的纯文字动态铺满整行
            items(
                items = state.dynamics,
                key = { it.id },
                span = { item ->
                    if (item.fillsGridRow()) {
                        StaggeredGridItemSpan.FullLine
                    } else {
                        StaggeredGridItemSpan.SingleLane
                    }
                },
            ) { item ->
                val override = state.dynamicLikes[item.id]
                DynamicCard(
                    item = item,
                    liked = override?.first ?: item.liked,
                    likeCount = override?.second ?: item.likeCount,
                    onLike = { onLike(item) },
                    onRepost = { onRepost(item) },
                    onOpenVideo = nav.openVideo,
                    onOpenTarget = nav::open,
                    onOpenAuthor = nav.openSpace,
                    onOpenDetail = { nav.openDynamic(item.id) },
                )
            }
            item(span = StaggeredGridItemSpan.FullLine, key = "dynamics-footer") {
                when (listFooter(state.dynamicsError, state.dynamicsEnd)) {
                    ListFooter.Error -> Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.dynamicsError.orEmpty(),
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
                                .clickable { onLoadMore() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }

                    ListFooter.Loading -> Box(
                        Modifier.fillMaxWidth().padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = palette.pink,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    ListFooter.End -> Box(
                        Modifier.fillMaxWidth().padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("没有更多动态了", fontSize = 12.sp, color = palette.textSecondary)
                    }
                }
            }
        }
    }
}

/** 投稿 Tab：排序 + 网格 + 触底加载 */
@Composable
private fun PostsTab(
    state: ProfileUiState,
    onOpenVideo: (String) -> Unit,
    onSelectOrder: (ProfilePostOrder) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val gridState = rememberLazyGridState()

    val nearEnd by remember(state.posts.size) {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            state.posts.isNotEmpty() && last >= state.posts.size - 4
        }
    }
    LaunchedEffect(nearEnd, state.postsEnd, state.postsLoading, state.postsError) {
        if (shouldAutoLoadMore(nearEnd, state.postsEnd, state.postsLoading, state.postsError)) {
            onLoadMore()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SortRow(
            current = state.postsOrder.api,
            onSelect = { key ->
                ProfilePostOrder.entries.firstOrNull { it.api == key }?.let(onSelectOrder)
            },
        )
        when {
            state.postsLoading && state.posts.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.pink)
            }

            state.postsError != null && state.posts.isEmpty() -> ErrorView(
                message = state.postsError,
                title = "投稿加载失败",
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )

            state.posts.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有投稿", fontSize = 14.sp, color = palette.textSecondary)
            }

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(220.dp),
                state = gridState,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.posts, key = { it.bvid }) { video ->
                    SpaceVideoCard(video = video, onClick = { onOpenVideo(video.bvid) })
                }
                when {
                    state.postsError != null && state.posts.isNotEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.postsError,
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
                                    .clickable { onLoadMore() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }

                    !state.postsEnd -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            Modifier.fillMaxWidth().padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = palette.pink,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    state.postsTotal > 0 -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "共 ${formatCount(state.postsTotal.toLong())} 个投稿",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}