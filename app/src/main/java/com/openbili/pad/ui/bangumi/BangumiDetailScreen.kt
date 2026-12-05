package com.openbili.pad.ui.bangumi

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.openbili.pad.data.model.BangumiEpisode
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.player.DanmakuOverlay
import com.openbili.pad.ui.player.DanmakuSettings
import com.openbili.pad.ui.player.PlayerControls
import com.openbili.pad.ui.player.PlayerSurface
import com.openbili.pad.ui.player.rememberBiliPlayer
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatDuration

@Composable
fun BangumiDetailScreen(
    seasonId: Long,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSeason: (Long, String) -> Unit = { _, _ -> },
    viewModel: BangumiDetailViewModel = viewModel(
        key = "bangumi-$seasonId",
        factory = BangumiDetailViewModel.factory(seasonId),
    ),
) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val player = rememberBiliPlayer(state.play?.videoUrl, state.play?.audioUrl)
    var fullscreen by remember { mutableStateOf(false) }
    // 全屏时系统返回先退全屏
    androidx.activity.compose.BackHandler(enabled = fullscreen) { fullscreen = false }
    val danmakuSettings by
        com.openbili.pad.data.local.DanmakuPrefsStore.state.collectAsStateWithLifecycle()
    var showDanmakuSettings by remember { mutableStateOf(false) }
    if (showDanmakuSettings) {
        com.openbili.pad.ui.player.DanmakuSettingsDialog(
            settings = danmakuSettings,
            onChange = { com.openbili.pad.data.local.DanmakuPrefsStore.save(it) },
            onDismiss = { showDanmakuSettings = false },
        )
    }

    // 续播：本地 + 云端取较大值，播放中定期保存并上报
    val resumedAt = com.openbili.pad.ui.player.rememberPlaybackProgress(
        player = player,
        key = state.currentEpisode?.epId?.let { "bangumi:$it" },
        serverPositionMs = state.resumeMs,
        onReport = viewModel::reportProgress,
    )

    if (fullscreen && player != null) {
        com.openbili.pad.ui.player.BangumiPlayerArea(
            state = state,
            player = player,
            settings = danmakuSettings,
            onToggleDanmaku = {
            com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
            com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings)
        },
            onOpenDanmakuSettings = { showDanmakuSettings = true },
            onFullscreen = {},
            isFullscreen = true,
            onExitFullscreen = { fullscreen = false },
            title = state.detail?.title ?: title,
        )
        return
    }

    val detail = state.detail

    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(10.dp))
            Text(
                text = detail?.title ?: title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink, modifier = Modifier.size(28.dp))
            }

            detail == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = state.error ?: "番剧加载失败",
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )
            }

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                // 播放器收窄并居中：全宽 16:9 在平板上太高，往下滑时很容易误触播放器手势
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    if (player != null) {
                        com.openbili.pad.ui.player.BangumiPlayerArea(
                            state = state,
                            player = player,
                            settings = danmakuSettings,
                            onToggleDanmaku = {
                                com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
                            },
                            onOpenDanmakuSettings = { showDanmakuSettings = true },
                            onFullscreen = { fullscreen = true },
                            onListenWindow = {
                                com.openbili.pad.playback.launchListenWindow(screenContext)
                            },
                            isFullscreen = false,
                        )
                        resumedAt?.let { positionMs ->
                            Text(
                                text = "已续播 ${formatDuration((positionMs / 1000).toInt())}",
                                fontSize = 12.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color.Black.copy(alpha = 0.62f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (state.playing) {
                                CircularProgressIndicator(
                                    color = palette.pink,
                                    modifier = Modifier.size(26.dp),
                                )
                            } else {
                                Text(
                                    text = state.error ?: "选择剧集开始播放",
                                    fontSize = 13.sp,
                                    color = Color.White.copy(alpha = 0.75f),
                                )
                            }
                        }
                    }

                    // 会员集通常只能试看，给个提示避免用户以为播放器坏了
                    val badge = state.currentEpisode?.badge.orEmpty()
                    if (badge.contains("会员") && player != null) {
                        Text(
                            text = "该集需要大会员，可能无法完整播放",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                    Text(
                        text = detail.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (detail.score > 0) {
                            Text(
                                text = "%.1f 分".format(detail.score),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.pink,
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Text(
                            text = "共 ${detail.total} 话",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                        if (detail.areas.isNotBlank()) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = detail.areas,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }

                    // 追番 / 收藏 按钮
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (state.followed) "已追番" else "追番",
                            fontSize = 13.sp,
                            color = if (state.followed) Color.White else palette.pink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (state.followed) palette.pink else palette.pink.copy(alpha = 0.12f),
                                )
                                .clickable(enabled = !state.followBusy) { viewModel.toggleFollow() }
                                .padding(horizontal = 18.dp, vertical = 7.dp),
                        )
                        Text(
                            text = if (state.favorited) "已收藏" else "收藏",
                            fontSize = 13.sp,
                            color = if (state.favorited) palette.pink else palette.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (state.favorited) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt,
                                )
                                .clickable { viewModel.openFavoriteDialog() }
                                .padding(horizontal = 18.dp, vertical = 7.dp),
                        )
                    }
                    state.favMessage?.let { message ->
                        Spacer(Modifier.height(6.dp))
                        Text(text = message, fontSize = 11.sp, color = palette.pink)
                    }
                    if (state.showFavDialog) {
                        com.openbili.pad.ui.video.FavoriteDialog(
                            folders = state.favFolders,
                            checked = state.favChecked,
                            loading = state.favLoading,
                            busy = state.favBusy,
                            onToggle = viewModel::toggleFavoriteFolder,
                            onClose = viewModel::closeFavoriteDialog,
                            onConfirm = viewModel::confirmFavoriteSelection,
                            onCreate = viewModel::createFavFolder,
                            onRename = viewModel::renameFavFolder,
                            onDelete = viewModel::deleteFavFolder,
                        )
                    }
                    state.followError?.let { message ->
                        Spacer(Modifier.height(6.dp))
                        Text(text = message, fontSize = 11.sp, color = palette.pink)
                    }
                    if (detail.evaluate.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = detail.evaluate,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "选集",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(10.dp))

                val episodeHeight = (28 + 12) * ((detail.episodes.size + 7) / 8).coerceIn(1, 6) + 24
                LazyVerticalGrid(
                    columns = GridCells.Fixed(8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(episodeHeight.dp)
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(detail.episodes, key = { it.epId }) { episode ->
                        EpisodeChip(
                            episode = episode,
                            selected = episode.epId == state.currentEpisode?.epId,
                            onClick = { viewModel.play(episode) },
                        )
                    }
                }

                // 番剧推荐（与视频页「相关推荐」同一套卡片样式）
                if (detail.related.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "番剧推荐",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(items = detail.related, key = { it.seasonId }) { card ->
                            BangumiRelatedCard(card = card) {
                                onOpenSeason(card.seasonId, card.title)
                            }
                        }
                    }
                }

                // 评论（与视频页同一套评论组件）
                Spacer(Modifier.height(24.dp))
                Text(
                    text = if (state.comments.isEmpty()) "评论" else "评论 ${state.comments.size}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(6.dp))
                Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                    if (state.commentsLoading && state.comments.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = palette.pink,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else if (state.comments.isEmpty()) {
                        Text(
                            text = "还没有评论",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    } else {
                        state.comments.forEach { comment ->
                            com.openbili.pad.ui.video.CommentItem(
                                comment = comment,
                                liked = comment.id in state.likedComments,
                                onLike = { viewModel.toggleCommentLike(comment) },
                            )
                        }
                        if (!state.commentsEnd) {
                            Text(
                                text = if (state.commentsLoading) "加载中…" else "加载更多评论",
                                fontSize = 12.5.sp,
                                color = palette.pink,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.pink.copy(alpha = 0.08f))
                                    .clickable(enabled = !state.commentsLoading) {
                                        viewModel.loadComments()
                                    }
                                    .padding(vertical = 10.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

/** 番剧推荐卡片（封面 + 标题），与视频页相关推荐风格一致 */
@Composable
private fun BangumiRelatedCard(
    card: com.openbili.pad.data.model.BangumiCard,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = card.cover,
            contentDescription = card.title,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.title,
            fontSize = 12.5.sp,
            color = palette.textPrimary,
            maxLines = 2,
        )
        if (card.info.isNotBlank()) {
            Text(
                text = card.info,
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EpisodeChip(episode: BangumiEpisode, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) palette.pink else palette.surfaceAlt)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = episode.index.ifBlank { "-" },
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else palette.textPrimary,
            maxLines = 1,
        )
        if (episode.badge.isNotBlank()) {
            Text(
                text = episode.badge,
                fontSize = 9.sp,
                color = if (selected) Color.White.copy(alpha = 0.85f) else palette.pink,
                maxLines = 1,
            )
        }
    }
}
