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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.Account
import com.openbili.pad.data.model.BangumiEntry
import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import com.openbili.pad.util.formatDuration

private val tabs = listOf("历史记录", "收藏夹", "追番", "稍后再看")

@Composable
fun ProfileScreen(
    account: Account?,
    onOpenVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMessages: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenFolder: (Long, String) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    // 以账号 mid 作为 key：切换账号后换新的 VM，避免沿用上一个账号的历史/收藏/追番
    viewModel: ProfileViewModel = viewModel(
        key = "profile-${account?.mid ?: 0}",
        factory = ProfileViewModel.Factory,
    ),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showTvLogin by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    // access_key 是否存在（扫码授权后写入 Cookie 存储）
    var hasAccessKey by remember { mutableStateOf(false) }
    LaunchedEffect(showTvLogin, account) {
        hasAccessKey = com.openbili.pad.AppContainer.client.accessKey().isNotBlank()
    }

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
            onLogout = onLogout,
            onOpenMessages = onOpenMessages,
            onOpenDownloads = onOpenDownloads,
            unread = state.unread,
        )

        // 直播弹幕需要 App 端授权（TV 扫码换 access_key）
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (hasAccessKey) "App 授权：已开启" else "App 授权（扫码）",
                fontSize = 12.sp,
                color = palette.blue,
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.blue.copy(alpha = 0.10f))
                    .clickable { showTvLogin = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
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

        if (showTvLogin) {
            com.openbili.pad.ui.login.TvLoginDialog(onDismiss = { showTvLogin = false })
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, title ->
                val selected = state.tab == index
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { viewModel.selectTab(index) },
                ) {
                    Text(
                        text = title,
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
            if (state.tab == 0 && state.history.isNotEmpty()) {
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
                    0 -> HistoryGrid(
                        items = state.history,
                        onOpenVideo = onOpenVideo,
                        onDelete = viewModel::removeHistory,
                    )
                    1 -> FavFolderList(state.favFolders, onOpenFolder)
                    2 -> BangumiGrid(state.bangumi)
                    else -> WatchLaterGrid(state.watchLater, onOpenVideo, viewModel::removeWatchLater)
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
    }
}

@Composable
private fun ProfileHeader(
    account: Account,
    following: Long,
    followers: Long,
    onLogout: () -> Unit,
    onOpenMessages: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    unread: Int = 0,
) {
    val palette = LocalBiliPalette.current
    var confirmLogout by remember { mutableStateOf(false) }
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
                StatText("关注", following)
                Spacer(Modifier.width(18.dp))
                StatText("粉丝", followers)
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
        Spacer(Modifier.width(10.dp))
        Text(
            text = "退出登录",
            fontSize = 12.sp,
            color = palette.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt)
                .clickable {
                    confirmLogout = true
                }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
        if (confirmLogout) {
            ConfirmDialog(
                title = "退出登录",
                message = "退出后需要重新扫码登录，确定退出吗？",
                confirmText = "退出",
                onConfirm = {
                    AppContainer.authRepository.logout()
                    onLogout()
                },
                onDismiss = { confirmLogout = false },
            )
        }
    }
}

@Composable
private fun StatText(label: String, value: Long) {
    val palette = LocalBiliPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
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