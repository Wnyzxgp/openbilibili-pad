@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.openbili.pad.ui.video

import androidx.compose.runtime.mutableFloatStateOf

import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.runtime.mutableLongStateOf

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Checkbox
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.PageInfo
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.model.VideoDetail
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.player.DanmakuOverlay
import com.openbili.pad.ui.player.DanmakuSettings
import com.openbili.pad.ui.player.DanmakuSettingsDialog
import com.openbili.pad.ui.player.PlayerControls
import com.openbili.pad.ui.player.PlayerSurface
import com.openbili.pad.ui.player.TexturePlayerSurface
import com.openbili.pad.ui.player.rememberBiliPlayer
import com.openbili.pad.ui.player.DanmakuInputBar
import com.openbili.pad.ui.player.DanmakuInputPanel
import com.openbili.pad.ui.player.DanmakuInputBar
import com.openbili.pad.ui.player.DanmakuInputPanel
import com.openbili.pad.ui.player.PlayerArea
import com.openbili.pad.ui.player.PlayerChip
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import com.openbili.pad.util.formatDuration
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun VideoScreen(
    bvid: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    initialCid: Long = 0L,
    startMs: Long = 0L,
    initialPage: Int = 0,
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    viewModel: VideoViewModel = viewModel(
        key = "$bvid-$initialCid-$startMs-$initialPage",
        factory = VideoViewModel.factory(bvid, initialCid, startMs, initialPage),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    var fullscreen by remember { mutableStateOf(false) }
    // 返回时先卸载播放器（SurfaceView 是独立图层，不卸载会在页面上滞留一会儿）
    var closing by remember { mutableStateOf(false) }
    if (closing) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            // 让这一帧先把 SurfaceView 从窗口移除，再真正 popBackStack
            kotlinx.coroutines.yield()
            onBack()
        }
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .fillMaxSize()
                .background(palette.background),
        )
        return
    }
    // 全屏时系统返回键先退出全屏，而不是退出页面
    androidx.activity.compose.BackHandler(enabled = fullscreen) { fullscreen = false }
    androidx.activity.compose.BackHandler(enabled = !fullscreen) { closing = true }
    var singleColumn by rememberSaveable { mutableStateOf(true) }
    val danmakuSettings by
        com.openbili.pad.data.local.DanmakuPrefsStore.state.collectAsStateWithLifecycle()
    var showDanmakuSettings by remember { mutableStateOf(false) }
    var longPressSpeed by remember {
        mutableFloatStateOf(com.openbili.pad.data.local.PlayerPrefsStore.longPressSpeed())
    }
    var celebrateTriple by remember { mutableStateOf(false) }
    // 弹幕发送提示 2.5 秒后自动消失
    LaunchedEffect(state.danmakuMessage) {
        if (state.danmakuMessage != null) {
            kotlinx.coroutines.delay(2500)
            viewModel.clearDanmakuMessage()
        }
    }
    LaunchedEffect(celebrateTriple) {
        if (celebrateTriple) {
            delay(1200)
            celebrateTriple = false
        }
    }

    val player = rememberBiliPlayer(state.play?.videoUrl, state.play?.audioUrl)

    // 应用并记住倍速
    LaunchedEffect(player, state.speed) {
        player?.setPlaybackSpeed(state.speed)
    }

    // 自动连播：播完跳到第一个相关推荐
    DisposableEffect(player, state.related) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == androidx.media3.common.Player.STATE_ENDED &&
                    com.openbili.pad.data.local.PlayerPrefsStore.autoNext()
                ) {
                    state.related.firstOrNull()?.let { onOpenVideo(it.bvid) }
                }
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    // 续播：本地 + 云端取较大值，播放中定期保存并上报
    // key 必须用「播放器里实际这条流」的 cid：切 P 时新 cid 先落到 state，播放器随后才切
    val playingCid = state.play?.cid?.takeIf { it > 0 } ?: state.cid
    val resumedAt = com.openbili.pad.ui.player.rememberPlaybackProgress(
        player = player,
        key = playingCid.takeIf { it > 0 }?.let { "video:${state.detail?.bvid}:$it" },
        serverPositionMs = state.resumeMs,
        onReport = { pos -> viewModel.reportProgress(pos, playingCid) },
    )

    // 单栏滚动时：播放器滚出屏幕 -> 右下角悬浮小窗
    val singleListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var miniDismissed by remember { mutableStateOf(false) }
    // 手动「小窗」：原生是自绘悬浮窗，我们复用页面内可拖动小窗
    var manualMinimized by remember { mutableStateOf(false) }
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val playerOnScreen by remember {
        derivedStateOf {
            val info = singleListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "player" }
            info != null && info.offset + info.size > 0
        }
    }
    LaunchedEffect(playerOnScreen) {
        if (playerOnScreen) miniDismissed = false
    }
    val wantMini = ((singleColumn && !playerOnScreen) || manualMinimized) &&
        player != null && state.detail != null && !miniDismissed
    // 加一点迟滞：滚动过程中不要在临界点反复挂载/卸载 SurfaceView（会卡顿）
    var showMini by remember { mutableStateOf(false) }
    LaunchedEffect(wantMini, manualMinimized) {
        if (wantMini) {
            if (!manualMinimized) kotlinx.coroutines.delay(150L)
            showMini = true
        } else {
            kotlinx.coroutines.delay(150L)
            showMini = false
        }
    }

    if (showDanmakuSettings) {
        DanmakuSettingsDialog(
            settings = danmakuSettings,
            onChange = { com.openbili.pad.data.local.DanmakuPrefsStore.save(it) },
            onDismiss = { showDanmakuSettings = false },
            longPressSpeed = longPressSpeed,
            onLongPressSpeedChange = {
                longPressSpeed = it
                com.openbili.pad.data.local.PlayerPrefsStore.setLongPressSpeed(it)
            },
        )
    }

    if (fullscreen && player != null) {
        PlayerArea(
            state = state,
            player = player,
            settings = danmakuSettings,
            onToggleDanmaku = {
                com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
            },
            onOpenDanmakuSettings = { showDanmakuSettings = true },
            onFullscreen = { fullscreen = true },
            onSelectSpeed = viewModel::setSpeed,
            onSendDanmaku = { text, mode, progress, color, fontSize ->
                viewModel.sendDanmaku(text, mode, progress, color, fontSize)
            },
            onToggleSubtitle = viewModel::toggleSubtitle,
            onListenWindow = {
                                // 交给悬浮窗播放：页面内播放器先停下，避免两处同时出声/抢画面
                                player?.pause()
                                com.openbili.pad.playback.launchListenWindow(screenContext)
                            },
            isFullscreen = true,
            onExitFullscreen = { fullscreen = false },
            title = state.detail?.title.orEmpty(),
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
            DetailHeader(
                // 标题只在播放器下方的大标题处显示，避免顶栏与正文重复
                title = null,
                singleColumn = singleColumn,
                onBack = { closing = true },
                onToggleLayout = { singleColumn = !singleColumn },
            )

            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.pink)
                }

                state.detail == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.openbili.pad.ui.components.ErrorView(
                        message = state.error,
                        onRetry = { viewModel.load() },
                    )
                }

                singleColumn -> Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged { contentSize = it },
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        SingleColumnBody(
                            state = state,
                            player = player,
                            viewModel = viewModel,
                            onOpenVideo = onOpenVideo,
                            onOpenSpace = onOpenSpace,
                            onFullscreen = { fullscreen = true },
                            listState = singleListState,
                            renderSurface = true, // 页面画面常驻，避免小窗出现时卸载 SurfaceView 造成掉帧
                            danmakuSettings = danmakuSettings,
                            onToggleDanmaku = {
                                com.openbili.pad.data.local.DanmakuPrefsStore.save(
                                    danmakuSettings.copy(enabled = !danmakuSettings.enabled),
                                )
                            },
                            onOpenDanmakuSettings = { showDanmakuSettings = true },
                            onTripleSweepDone = { celebrateTriple = true },
                            onMinimize = { manualMinimized = true },
                            onListenWindow = {
                                // 交给悬浮窗播放：页面内播放器先停下，避免两处同时出声/抢画面
                                player?.pause()
                                com.openbili.pad.playback.launchListenWindow(screenContext)
                            },
                        )


                    }

                    RelatedRail(
                        related = state.related,
                        onOpenVideo = onOpenVideo,
                        refreshing = state.relatedRefreshing,
                        onRefresh = viewModel::refreshRelated,
                    )
                }

                else -> TwoColumnBody(
                    state = state,
                    player = player,
                    viewModel = viewModel,
                    onOpenVideo = onOpenVideo,
                    onOpenSpace = onOpenSpace,
                    onFullscreen = { fullscreen = true },
                    danmakuSettings = danmakuSettings,
                    onToggleDanmaku = {
                        com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
                    },
                    onOpenDanmakuSettings = { showDanmakuSettings = true },
                    onTripleSweepDone = { celebrateTriple = true },
                )
            }
        }
        // 仅在需要小窗时组合；隐藏时若保留组合，TextureView 会继续拦截操作区的触摸。
        if (player != null && state.detail != null && showMini) {
            MiniPlayer(
                player = player,
                visible = showMini,
                parentSize = contentSize,
                modifier = Modifier.align(Alignment.TopStart).zIndex(10f),
                onExpand = {
                    manualMinimized = false
                    scope.launch { singleListState.animateScrollToItem(0) }
                },
                onClose = {
                    manualMinimized = false
                    miniDismissed = true
                },
            )
        }
        if (state.showFavDialog) {
            FavoriteDialog(
                folders = state.favFolders,
                checked = state.favChecked,
                loading = state.favLoading,
                onToggle = viewModel::toggleFavoriteFolder,
                onClose = viewModel::closeFavoriteDialog,
            onConfirm = viewModel::confirmFavoriteSelection,
            busy = state.favoriteBusy,
                onCreate = viewModel::createFavFolder,
                onRename = viewModel::renameFavFolder,
                onDelete = viewModel::deleteFavFolder,
            )
        }

        if (celebrateTriple) {
            TripleCelebration(
                title = state.tripleTitle ?: "三连成功",
                detail = state.tripleMessage,
                outcome = state.tripleOutcome ?: TripleOutcome.SUCCESS,
                modifier = Modifier.align(Alignment.Center),
            )
        }


        // 续播提示
        resumedAt?.let { positionMs ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "已续播 ${formatDuration((positionMs / 1000).toInt())}",
                    color = Color.White,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun DetailHeader(
    title: String?,
    singleColumn: Boolean,
    onBack: () -> Unit,
    onToggleLayout: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrow(onClick = onBack, tint = palette.textPrimary)
        Spacer(Modifier.width(12.dp))
        if (title != null) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp,
                color = palette.textPrimary,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        Text(
            text = if (singleColumn) "单栏" else "两栏",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt)
                .clickable { onToggleLayout() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun TwoColumnBody(
    state: VideoUiState,
    player: ExoPlayer?,
    viewModel: VideoViewModel,
    onOpenVideo: (String) -> Unit,
    onFullscreen: () -> Unit,
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    danmakuSettings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onTripleSweepDone: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    var showInputPanel by remember { mutableStateOf(false) }
    var commentsTab by rememberSaveable { mutableStateOf(true) }
    var replyTarget by remember { mutableStateOf<com.openbili.pad.data.model.Comment?>(null) }
    var replyRootId by remember { mutableLongStateOf(0L) }
    var replyIsSub by remember { mutableStateOf(false) }
    val composerFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var showDownloadDialog by remember { mutableStateOf(false) }

    if (showDownloadDialog) {
        DownloadDialog(
            state = state,
            onDismiss = { showDownloadDialog = false },
            onConfirm = { qn, allPages ->
                viewModel.downloadPages(qn, allPages)
                showDownloadDialog = false
            },
        )
    }

    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 12.dp),
        ) {
            PlayerArea(
                state = state,
                player = player,
                settings = danmakuSettings,
                onToggleDanmaku = onToggleDanmaku,
                onOpenDanmakuSettings = onOpenDanmakuSettings,
                onFullscreen = onFullscreen,
                onSelectSpeed = viewModel::setSpeed,
                onSendDanmaku = { text, mode, progress, color, fontSize ->
                    viewModel.sendDanmaku(text, mode, progress, color, fontSize)
                },
                onToggleSubtitle = viewModel::toggleSubtitle,
            )
            Spacer(Modifier.height(12.dp))
            ActionRow(
                state = state,
                onSelectQuality = viewModel::selectQuality,
                onToggleLike = viewModel::toggleLike,
                onAddCoin = viewModel::addCoin,
                onFavorite = viewModel::openFavoriteDialog,
                onWatchLater = viewModel::toggleWatchLater,
                onTriple = viewModel::tripleAction,
                onTripleSweepDone = onTripleSweepDone,
                onDownload = { showDownloadDialog = true },
                onToggleAutoNext = { viewModel.setAutoNext(!state.autoNext) },
            )
            // 弹幕输入条：外置在功能模块下方、标题模块上方（非全屏）
            Spacer(Modifier.height(10.dp))
            DanmakuInputBar(
                modifier = Modifier.fillMaxWidth(),
                onDark = false,
                onOpen = { showInputPanel = true },
            )
            if (showInputPanel) {
                DanmakuInputPanel(
                    sending = state.danmakuSending,
                    message = state.danmakuMessage,
                    onDismiss = { showInputPanel = false },
                    onSend = { text, mode, color, fontSize ->
                        viewModel.sendDanmaku(text, mode, player?.currentPosition ?: 0L, color, fontSize)
                        showInputPanel = false
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            VideoInfo(
                detail = state.detail!!,
                currentCid = state.cid,
                onSelectPage = viewModel::selectPage,
                onOpenVideo = onOpenVideo,
            )
            Spacer(Modifier.height(20.dp))
        }

        Column(modifier = Modifier.weight(0.38f).fillMaxHeight().padding(end = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PanelTab(
                        text = buildString {
                            append("评论 ").append(state.comments.size)
                            if (state.commentTotal > 0) append("/").append(state.commentTotal)
                        },
                        selected = commentsTab,
                    ) { commentsTab = true }
                PanelTab("推荐", !commentsTab) { commentsTab = false }
                if (commentsTab) {
                    Spacer(Modifier.weight(1f))
                    CommentSortChips(
                        sort = state.commentSort,
                        onChange = viewModel::setCommentSort,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (state.relatedRefreshing) "换一换…" else "换一换",
                        fontSize = 12.sp,
                        color = palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.pink.copy(alpha = 0.10f))
                            .clickable(enabled = !state.relatedRefreshing) {
                                viewModel.refreshRelated()
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }

            if (commentsTab) {
                CommentList(
                    comments = state.comments,
                    loading = state.commentsLoading,
                    end = state.commentsEnd,
                    onLoadMore = viewModel::loadMoreComments,
                    total = state.commentTotal,
                    page = state.commentPage,
                    modifier = Modifier.fillMaxSize(),
                    threadOf = { id -> state.threads[id] },
                    likedIds = state.likedIds,
                    onToggleReplies = viewModel::toggleReplies,
                    onLike = viewModel::likeComment,
                    posting = state.commentPosting,
                    postError = state.commentError,
                    onOpenSpace = onOpenSpace,
                    likedReplyIds = state.likedReplyIds,
                    onLikeReply = { reply -> viewModel.likeReply(reply) },
                    onThreadPage = { comment, page -> viewModel.loadThreadPage(comment, page) },
                    myMid = state.myMid,
                    onDelete = { comment -> viewModel.deleteComment(comment) },
                    onDeleteReply = { reply -> viewModel.deleteComment(reply) },
                    replyTo = replyTarget,
                    mentionOnReply = replyIsSub,
                    composerFocusRequester = composerFocus,
                    onReplyTarget = { target ->
                        replyTarget = target
                        replyRootId = target?.id ?: 0L
                        replyIsSub = false
                    },
                    onReplyReply = { root, reply ->
                        replyTarget = reply
                        replyRootId = root
                        replyIsSub = true
                    },
                    onPost = { text, target ->
                        viewModel.postComment(text, target, replyRootId)
                        replyTarget = null
                        replyRootId = 0L
                        replyIsSub = false
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    items(state.related, key = { it.bvid }) { card ->
                        androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                            RelatedRow(card = card, onClick = { onOpenVideo(card.bvid) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelTab(text: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onClick() }) {
        Text(
            text = text,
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

@Composable
private fun SingleColumnBody(
    state: VideoUiState,
    player: ExoPlayer?,
    viewModel: VideoViewModel,
    onOpenVideo: (String) -> Unit,
    onFullscreen: () -> Unit,
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    listState: androidx.compose.foundation.lazy.LazyListState,
    renderSurface: Boolean,
    danmakuSettings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onMinimize: () -> Unit = {},
    onListenWindow: (() -> Unit)? = null,
    onTripleSweepDone: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var showSingleInputPanel by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<com.openbili.pad.data.model.Comment?>(null) }
    // 回复楼中楼时：rootId = 主评论 id，replyIsSub 用于自动带 @
    var replyRootId by remember { mutableLongStateOf(0L) }
    var replyIsSub by remember { mutableStateOf(false) }
    val composerFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // 回复前的位置：取消/发送后回到原处
    var replyReturnIndex by remember { mutableIntStateOf(-1) }
    var replyReturnOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(replyTarget?.id) {
        if (replyTarget != null) {
            if (replyReturnIndex < 0) {
                replyReturnIndex = listState.firstVisibleItemIndex
                replyReturnOffset = listState.firstVisibleItemScrollOffset
            }
            // composer 在 LazyColumn 第 4 项（player/info/标题/composer），先滚过去再聚焦
            runCatching { listState.animateScrollToItem(3) }
        } else if (replyReturnIndex >= 0) {
            runCatching {
                listState.animateScrollToItem(replyReturnIndex, replyReturnOffset)
            }
            replyReturnIndex = -1
            replyReturnOffset = 0
        }
    }
    // 手指按住播放器时暂停列表滚动，否则纵向手势会被列表吃掉
    var playerGestureHold by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= 2 + state.comments.size - 3) viewModel.loadMoreComments()
            }
    }

    if (showDownloadDialog) {
        DownloadDialog(
            state = state,
            onDismiss = { showDownloadDialog = false },
            onConfirm = { qn, allPages ->
                viewModel.downloadPages(qn, allPages)
                showDownloadDialog = false
            },
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 920.dp)
            .pointerInput(Unit) {
                detectTapGestures {
                    focusManager.clearFocus()
                }
            },
        contentPadding = PaddingValues(bottom = 28.dp),
        userScrollEnabled = !playerGestureHold,
    ) {
        item(key = "player") {
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(
                                    androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                )
                                when (event.type) {
                                    androidx.compose.ui.input.pointer.PointerEventType.Press ->
                                        playerGestureHold = true

                                    androidx.compose.ui.input.pointer.PointerEventType.Release ->
                                        playerGestureHold = false

                                    else -> Unit
                                }
                            }
                        }
                    },
            ) {
                PlayerArea(
                    state = state,
                    player = player,
                    settings = danmakuSettings,
                    onToggleDanmaku = onToggleDanmaku,
                    onOpenDanmakuSettings = onOpenDanmakuSettings,
                    onFullscreen = onFullscreen,
                    renderSurface = renderSurface,
                    onSelectSpeed = viewModel::setSpeed,
                    onSendDanmaku = { text, mode, progress, color, fontSize ->
                        viewModel.sendDanmaku(text, mode, progress, color, fontSize)
                    },
                    onToggleSubtitle = viewModel::toggleSubtitle,
                    onMinimize = onMinimize,
                    onListenWindow = onListenWindow,
                )
            }
        }

        item(key = "info") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))
                ActionRow(
                state = state,
                onSelectQuality = viewModel::selectQuality,
                onToggleLike = viewModel::toggleLike,
                onAddCoin = viewModel::addCoin,
                onFavorite = viewModel::openFavoriteDialog,
                onWatchLater = viewModel::toggleWatchLater,
                onTriple = viewModel::tripleAction,
                onTripleSweepDone = onTripleSweepDone,
                onDownload = { showDownloadDialog = true },
                onToggleAutoNext = { viewModel.setAutoNext(!state.autoNext) },
            )
                // 弹幕输入条：功能模块下方、标题模块上方
                Spacer(Modifier.height(10.dp))
                DanmakuInputBar(
                    modifier = Modifier.fillMaxWidth(),
                    onDark = false,
                    onOpen = { showSingleInputPanel = true },
                )
                if (showSingleInputPanel) {
                    DanmakuInputPanel(
                        sending = state.danmakuSending,
                        message = state.danmakuMessage,
                        onDismiss = { showSingleInputPanel = false },
                        onSend = { text, mode, color, fontSize ->
                            viewModel.sendDanmaku(text, mode, player?.currentPosition ?: 0L, color, fontSize)
                            showSingleInputPanel = false
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                VideoInfo(
                    detail = state.detail!!,
                    currentCid = state.cid,
                    onSelectPage = viewModel::selectPage,
                    onOpenVideo = onOpenVideo,
                )
            }
        }

        item(key = "comments-title") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(
                    title = "评论",
                    subtitle = when {
                    state.comments.isEmpty() -> ""
                    state.commentTotal > 0 -> "${state.comments.size}/${state.commentTotal} 条"
                    else -> "${state.comments.size} 条"
                },
                )
                Spacer(Modifier.weight(1f))
                CommentSortChips(
                    sort = state.commentSort,
                    onChange = viewModel::setCommentSort,
                )
            }
        }

        item(key = "comments-composer") {
            CommentComposer(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 6.dp),
                posting = state.commentPosting,
                postError = state.commentError,
                replyTo = replyTarget,
                onCancelReply = {
                    replyTarget = null
                    replyRootId = 0L
                    replyIsSub = false
                },
                onPost = { text, target ->
                    viewModel.postComment(text, target, replyRootId)
                    replyTarget = null
                    replyRootId = 0L
                    replyIsSub = false
                },
                mentionOnReply = replyIsSub,
                externalFocusRequester = composerFocus,
            )
        }

        items(state.comments, key = { it.id }) { comment ->
            CommentItem(
                comment = comment,
                modifier = Modifier.animateItem().padding(horizontal = 20.dp),
                thread = state.threads[comment.id],
                liked = state.likedIds.contains(comment.id),
                onToggleReplies = { viewModel.toggleReplies(comment) },
                onLike = { viewModel.likeComment(comment) },
                onReply = {
                    replyTarget = comment
                    replyRootId = comment.id
                    replyIsSub = false
                },
                onReplyReply = { root, reply ->
                    replyTarget = reply
                    replyRootId = root
                    replyIsSub = true
                },
                onOpenSpace = onOpenSpace,
                likedReplyIds = state.likedReplyIds,
                onLikeReply = { reply -> viewModel.likeReply(reply) },
                onThreadPage = { comment, page -> viewModel.loadThreadPage(comment, page) },
                myMid = state.myMid,
                onDelete = { comment -> viewModel.deleteComment(comment) },
                onDeleteReply = { reply -> viewModel.deleteComment(reply) },
            )
        }

        item(key = "comments-footer") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.commentsLoading -> CircularProgressIndicator(
                        color = palette.pink,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )

                    state.commentsEnd && state.comments.isNotEmpty() -> Text(
                        "— 没有更多评论 —",
                        fontSize = 11.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }
}

/** 单栏模式右侧常驻推荐栏：独立滚动，不随正文移动 */
@Composable
private fun RelatedRail(
    related: List<VideoCard>,
    onOpenVideo: (String) -> Unit,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Column(
        modifier = Modifier
            .width(320.dp)
            .fillMaxHeight()
            .padding(start = 12.dp, end = 16.dp, top = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "相关推荐",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = if (refreshing) "换一换…" else "换一换",
                fontSize = 12.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.pink.copy(alpha = 0.10f))
                    .clickable(enabled = !refreshing) { onRefresh() }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(related, key = { it.bvid }) { card ->
                RelatedRow(card = card, onClick = { onOpenVideo(card.bvid) })
            }
        }
    }
}

/** 评论排序切换：热度 / 最新（原生默认热度） */
@Composable
private fun CommentSortChips(sort: Int, onChange: (Int) -> Unit) {
    val palette = LocalBiliPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(3 to "按热度", 2 to "按时间").forEach { (value, label) ->
            val selected = sort == value
            Text(
                text = label,
                fontSize = 11.5.sp,
                color = if (selected) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt,
                    )
                    .clickable { onChange(value) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 11.5.sp, color = palette.textSecondary)
        }
    }
}



@Composable
private fun ActionRow(
    state: VideoUiState,
    onSelectQuality: (Int) -> Unit,
    onToggleLike: () -> Unit,
    onAddCoin: (Int) -> Unit,
    onFavorite: () -> Unit,
    onWatchLater: () -> Unit,
    onTriple: () -> Unit,
    onTripleSweepDone: () -> Unit = {},
    onShare: () -> Unit = {},
    onDownload: () -> Unit = {},
    onToggleAutoNext: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var cacheText by remember {
        mutableStateOf(com.openbili.pad.ui.player.PlayerCache.sizeText(appContext))
    }
    // 每次打开菜单时刷新缓存大小
    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            cacheText = com.openbili.pad.ui.player.PlayerCache.sizeText(appContext)
        }
    }
    // 自动连播：直接读写本地偏好（VM 层的状态在部分场景刷新不及时）
    var autoNextOn by remember {
        mutableStateOf(com.openbili.pad.data.local.PlayerPrefsStore.autoNext())
    }
    val qualities = state.play?.qualities.orEmpty()
    val detail = state.detail

    // 分享：复制链接 + 调起系统分享
    val shareContext = androidx.compose.ui.platform.LocalContext.current
    val shareClipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val shareAction: () -> Unit = {
        val target = state.detail
        if (target != null) {
            val url = "https://www.bilibili.com/video/${target.bvid}"
            shareClipboard.setText(androidx.compose.ui.text.AnnotatedString(url))
            android.widget.Toast.makeText(shareContext, "链接已复制", android.widget.Toast.LENGTH_SHORT).show()
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, "${target.title}\n$url")
            }
            runCatching {
                shareContext.startActivity(android.content.Intent.createChooser(send, "分享视频"))
            }
        }
    }

    Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.surfaceAlt)
                    .clickable(enabled = qualities.isNotEmpty()) { menuOpen = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = com.openbili.pad.ui.icons.BiliIcons.Quality,
                    size = 14.dp,
                    tint = palette.textPrimary,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (qualities.isEmpty()) "清晰度" else "${state.play?.qualityLabel}",
                    fontSize = 12.5.sp,
                    color = palette.textPrimary,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                qualities.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label, fontSize = 13.sp) },
                        onClick = {
                            menuOpen = false
                            onSelectQuality(option.qn)
                        },
                    )
                }
                // gRPC 给的额外清晰度（4K / 1080P+ 等），本地 REST 列表拿不到 → 置灰提示需大会员
                val localQn = qualities.map { it.qn }.toSet()
                state.grpcQualities
                    .filter { it.qn !in localQn }
                    .forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${option.label}（需大会员）",
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                )
                            },
                            enabled = false,
                            onClick = {},
                        )
                    }
                androidx.compose.material3.HorizontalDivider()

                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (autoNextOn) "自动连播：开" else "自动连播：关",
                            fontSize = 13.sp,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        autoNextOn = !autoNextOn
                        com.openbili.pad.data.local.PlayerPrefsStore.setAutoNext(autoNextOn)
                    },
                )
                androidx.compose.material3.HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "清除播放缓存（${cacheText}）",
                            fontSize = 13.sp,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        com.openbili.pad.ui.player.PlayerCache.clear(appContext)
                        cacheText = com.openbili.pad.ui.player.PlayerCache.sizeText(appContext)
                    },
                )
            }
        }
        if (state.switching) {
            Spacer(Modifier.width(12.dp))
            CircularProgressIndicator(
                color = palette.pink,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
        }

        Spacer(Modifier.weight(1f))

        if (detail != null) {
            ActionPill(
                icon = { LikeIcon(active = state.liked) },
                label = if (state.liked) "已赞" else "点赞",
                count = formatCount(detail.likeCount),
                active = state.liked,
                enabled = !state.likeBusy,
                onClick = onToggleLike,
            )
            Spacer(Modifier.width(8.dp))
            var coinMenuOpen by remember { mutableStateOf(false) }
            Box {
                ActionPill(
                    icon = { CoinIcon(active = state.coins > 0) },
                    label = when {
                        state.coinBusy -> "投币中…"
                        state.coins >= 2 -> "已投满"
                        state.coins == 1 -> "再投 1 枚"
                        else -> "投币"
                    },
                    count = if (state.coins > 0) "${state.coins}/2" else null,
                    active = state.coins > 0,
                    enabled = !state.coinBusy && state.coins < 2,
                    onClick = { coinMenuOpen = true },
                )
                DropdownMenu(expanded = coinMenuOpen, onDismissRequest = { coinMenuOpen = false }) {
                    val remaining = (2 - state.coins).coerceAtLeast(0)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = when {
                                    state.coins >= 2 -> "已投满 2 枚，无法再投"
                                    state.coins == 1 -> "已投 1 枚，还可投 1 枚"
                                    else -> "本视频最多投 2 枚（还可投 2 枚）"
                                },
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                            )
                        },
                        enabled = false,
                        onClick = {},
                    )
                    DropdownMenuItem(
                        text = { Text("投 1 个硬币", fontSize = 13.sp) },
                        enabled = remaining >= 1,
                        onClick = {
                            coinMenuOpen = false
                            onAddCoin(1)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("投 2 个硬币", fontSize = 13.sp) },
                        enabled = remaining >= 2,
                        onClick = {
                            coinMenuOpen = false
                            onAddCoin(2)
                        },
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            ActionPill(
                icon = { FavoriteIcon(active = state.favorited) },
                label = if (state.favorited) "已收藏" else "收藏",
                count = null,
                active = state.favorited,
                enabled = !state.favoriteBusy,
                onClick = onFavorite,
            )
            Spacer(Modifier.width(10.dp))
            TripleButton(
                busy = state.tripleBusy,
                tap = state.tripleTap,
                resultSeq = state.tripleResultSeq,
                outcome = state.tripleOutcome,
                onClick = onTriple,
                onSweepDone = onTripleSweepDone,
            )
        }
        }
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
            ActionPill(
                icon = { WatchLaterIcon(active = state.inWatchLater) },
                label = if (state.inWatchLater) "已加入稍后再看" else "稍后再看",
                count = null,
                active = state.inWatchLater,
                enabled = !state.watchLaterBusy,
                onClick = onWatchLater,
            )
            Spacer(Modifier.width(8.dp))
            ActionPill(
                icon = {
                    com.openbili.pad.ui.icons.BiliIcon(
                        icon = com.openbili.pad.ui.icons.BiliIcons.Forward,
                        size = 15.dp,
                        tint = palette.textSecondary,
                    )
                },
                label = "下载",
                count = null,
                active = false,
                enabled = true,
                onClick = onDownload,
            )
            Spacer(Modifier.width(8.dp))
            ActionPill(
                icon = {
                    com.openbili.pad.ui.icons.BiliIcon(
                        icon = com.openbili.pad.ui.icons.BiliIcons.Share,
                        size = 15.dp,
                        tint = palette.textSecondary,
                    )
                },
                label = "分享",
                count = null,
                active = false,
                enabled = true,
                onClick = shareAction,
            )
            Spacer(Modifier.width(12.dp))
            val message = state.tripleMessage ?: state.error
            if (message != null) {
                Text(text = message, fontSize = 11.5.sp, color = palette.pink, maxLines = 1)
            }
            }
        }
    }
}

/** B 站风格的胶囊操作按钮：图标 + 文案 + 数字 */
@Composable
private fun ActionPill(
    icon: @Composable () -> Unit,
    label: String,
    count: String?,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) palette.pink.copy(alpha = 0.14f) else palette.surfaceAlt)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        icon()
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = if (active) palette.pink else palette.textPrimary,
        )
        if (count != null) {
            Spacer(Modifier.width(5.dp))
            Text(
                text = count,
                fontSize = 11.5.sp,
                color = if (active) palette.pink.copy(alpha = 0.85f) else palette.textSecondary,
            )
        }
    }
}

/** 一键三连：点击立即反馈，结果返回后才点亮图标并通知中央庆祝。 */
@Composable
private fun TripleButton(
    busy: Boolean,
    tap: Int,
    resultSeq: Int,
    outcome: TripleOutcome?,
    onClick: () -> Unit,
    onSweepDone: () -> Unit,
) {
    var progress by remember { mutableFloatStateOf(0f) }
    val scale = remember { androidx.compose.animation.core.Animatable(1f) }

    // 点击反馈：只做短促按压，不再提前播放 900ms 图标动画
    LaunchedEffect(tap) {
        if (tap <= 0) return@LaunchedEffect
        scale.snapTo(1f)
        scale.animateTo(0.93f, androidx.compose.animation.core.tween(70))
        scale.animateTo(
            1f,
            androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 520f),
        )
    }

    // 结果反馈：请求结束才按实际结果播放，并在结束后通知中央庆祝
    LaunchedEffect(resultSeq) {
        if (resultSeq <= 0) return@LaunchedEffect
        val target = outcome
        if (target == null || target == TripleOutcome.FAILED) {
            progress = 0f
            onSweepDone()
            return@LaunchedEffect
        }
        val durationMs = when (target) {
            TripleOutcome.SUCCESS -> 900f
            TripleOutcome.PARTIAL -> 650f
            TripleOutcome.ALREADY -> 420f
            TripleOutcome.FAILED -> 0f
        }
        progress = 0f
        var startNs = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (startNs == 0L) startNs = now
            val p = ((now - startNs) / 1_000_000f / durationMs).coerceIn(0f, 1f)
            progress = p
            if (p >= 1f) break
        }
        delay(160)
        progress = 0f
        onSweepDone()
    }

    val gradient = androidx.compose.ui.graphics.Brush.horizontalGradient(
        if (busy) {
            listOf(Color(0x99FF8FBA), Color(0x99FB7299))
        } else {
            listOf(Color(0xFFFF8FBA), Color(0xFFFB7299))
        },
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(RoundedCornerShape(50))
            .background(gradient)
            .clickable(enabled = !busy) { onClick() }
            .padding(horizontal = 15.dp, vertical = 7.dp),
    ) {
        if (progress > 0f) {
            // 三个小图标依次点亮
            listOf(0, 1, 2).forEach { index ->
                val stage = ((progress * 3.2f) - index).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            alpha = stage
                            scaleX = 0.4f + 0.6f * stage
                            scaleY = 0.4f + 0.6f * stage
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when (index) {
                        0 -> androidx.compose.material3.Icon(
                            imageVector = androidx.compose.material.icons.Icons.Filled.ThumbUp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )

                        1 -> Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .border(1.2.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("B", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }

                        else -> androidx.compose.material3.Icon(
                            imageVector = androidx.compose.material.icons.Icons.Filled.Star,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
            }
            Spacer(Modifier.width(3.dp))
        } else {
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.Filled.Star,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = if (busy) "三连中…" else "一键三连",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 点赞图标：实心/描边用颜色区分 */
@Composable
private fun LikeIcon(active: Boolean) {
    val palette = LocalBiliPalette.current
    com.openbili.pad.ui.icons.BiliIcon(
        icon = if (active) {
            com.openbili.pad.ui.icons.BiliIcons.LikeFilled
        } else {
            com.openbili.pad.ui.icons.BiliIcons.Like
        },
        size = 16.dp,
        tint = if (active) palette.pink else palette.textSecondary,
    )
}

/** 收藏图标 */
@Composable
private fun FavoriteIcon(active: Boolean) {
    val palette = LocalBiliPalette.current
    com.openbili.pad.ui.icons.BiliIcon(
        icon = if (active) {
            com.openbili.pad.ui.icons.BiliIcons.StarFilled
        } else {
            com.openbili.pad.ui.icons.BiliIcons.Star
        },
        size = 16.dp,
        tint = if (active) palette.pink else palette.textSecondary,
    )
}

/** 投币图标：圆形硬币 + B 字 */
@Composable
private fun CoinIcon(active: Boolean) {
    val palette = LocalBiliPalette.current
    val tint = if (active) palette.pink else palette.textSecondary
    // 原生投币图标是「圆形 + 币」，iconfont 里没有对应字形（eb6a 是微博的），这里按原生样式绘制。
    // 用 Canvas 的 font metrics 居中，避免 Text 行高导致「币」偏上/偏下。
    androidx.compose.foundation.Canvas(modifier = Modifier.size(16.dp)) {
        drawCircle(color = tint)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = size.minDimension * 0.66f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val metrics = paint.fontMetrics
        val baseline = size.height / 2f - (metrics.ascent + metrics.descent) / 2f
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawText("币", size.width / 2f, baseline, paint)
        }
    }
}

@Composable
private fun VideoInfo(
    detail: VideoDetail,
    currentCid: Long,
    onSelectPage: (Long) -> Unit,
    onOpenVideo: (String) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Text(
        text = detail.title,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
        color = palette.textPrimary,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "${formatCount(detail.viewCount)}播放 · " +
            "${formatCount(detail.danmakuCount)}弹幕 · " +
            "${formatCount(detail.likeCount)}点赞",
        fontSize = 12.sp,
        color = palette.textSecondary,
    )
    Spacer(Modifier.height(14.dp))
    UpRow(detail = detail)
    Spacer(Modifier.height(14.dp))
    if (detail.desc.isNotBlank()) {
        Text(
            text = detail.desc,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(14.dp))
    }
    // AV/BV 号（方便定位问题和核对接口）
    Text(
        text = "BV号：${detail.bvid}    AV号：${detail.aid}",
        fontSize = 11.5.sp,
        color = palette.textSecondary,
    )
    Spacer(Modifier.height(14.dp))
    if (detail.pages.size > 1) {
        PageList(pages = detail.pages, currentCid = currentCid, onSelect = onSelectPage)
    }
    detail.ugcSeason?.let { season ->
        if (season.episodes.size > 1) {
            Spacer(Modifier.height(16.dp))
            UgcSeasonRow(season = season, currentBvid = detail.bvid, onOpenVideo = onOpenVideo)
        }
    }
}

/** 合集：横向剧集卡片，当前集高亮 */
@Composable
private fun UgcSeasonRow(
    season: com.openbili.pad.data.model.UgcSeason,
    currentBvid: String,
    onOpenVideo: (String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = season.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "共 ${season.episodes.size} 集",
                fontSize = 11.5.sp,
                color = palette.textSecondary,
            )
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 8.dp),
        ) {
            items(season.episodes, key = { it.bvid }) { episode ->
                val active = episode.bvid == currentBvid
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                        .clickable { onOpenVideo(episode.bvid) }
                        .padding(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt),
                    ) {
                        com.openbili.pad.ui.components.BiliAsyncImage(
                            model = episode.cover,
                            contentDescription = episode.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (episode.durationSec > 0) {
                            Text(
                                text = formatDuration(episode.durationSec),
                                fontSize = 10.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${episode.index}. ${episode.title}",
                        fontSize = 11.5.sp,
                        color = if (active) palette.pink else palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpRow(detail: VideoDetail) {
    val palette = LocalBiliPalette.current
    val openSpace = com.openbili.pad.ui.LocalOpenSpace.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { openSpace(detail.upMid, detail.upName) },
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = detail.upFace,
            contentDescription = detail.upName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(text = detail.upName, fontSize = 13.5.sp, color = palette.pink)
            Text(text = "UID ${detail.upMid}", fontSize = 11.sp, color = palette.textSecondary)
        }
    }
}

@Composable
private fun PageList(pages: List<PageInfo>, currentCid: Long, onSelect: (Long) -> Unit) {
    val palette = LocalBiliPalette.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "选集",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "共 ${pages.size}P",
                fontSize = 11.5.sp,
                color = palette.textSecondary,
            )
        }
        Spacer(Modifier.height(8.dp))
        // 原生是横向滚动的分P卡片，纵向长列表在几十 P 的视频里会撑爆页面
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp),
        ) {
            items(pages, key = { it.cid }) { page ->
                val active = page.cid == currentCid
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                        .clickable { onSelect(page.cid) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "P${page.page}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) palette.pink else palette.textSecondary,
                        )
                        Spacer(Modifier.weight(1f))
                        if (page.duration > 0) {
                            Text(
                                text = formatDuration(page.duration),
                                fontSize = 10.5.sp,
                                color = if (active) palette.pink else palette.textSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = page.part.ifBlank { "第 ${page.page} P" },
                        fontSize = 12.5.sp,
                        color = if (active) palette.pink else palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RelatedRow(card: VideoCard, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .width(132.dp)
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = card.cover,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = card.title,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = card.upName,
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


/** 右下角悬浮小窗：视频滚出屏幕后继续播放 */
@Composable
private fun MiniPlayer(
    player: ExoPlayer,
    parentSize: IntSize,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    onExpand: () -> Unit,
    onClose: () -> Unit,
) {
    // 显示时把输出切到小窗 TextureView，隐藏时还给页面 SurfaceView（避免反复创建 View）
    LaunchedEffect(visible) {
        if (visible) {
            com.openbili.pad.playback.PlaybackController.miniTexture?.let { player.setVideoTextureView(it) }
        } else {
            com.openbili.pad.playback.PlaybackController.activitySurface?.let { player.setVideoSurfaceView(it) }
        }
    }
    val density = LocalDensity.current
    val marginPx = with(density) { 16.dp.toPx() }

    // 小窗出现/收起：缩放 + 淡入淡出（以右下角为锚点）
    val miniAlpha = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(180),
        label = "miniAlpha",
    ).value
    val miniScale = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0.82f,
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "miniScale",
    ).value
    var miniSize by remember { mutableStateOf(IntSize.Zero) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableStateOf(false) }
    var playing by remember(player) { mutableStateOf(player.isPlaying) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // 首次布局完成后停在右下角，之后跟随拖拽位置
    LaunchedEffect(parentSize, miniSize) {
        if (!moved && parentSize != IntSize.Zero && miniSize != IntSize.Zero) {
            offset = Offset(
                (parentSize.width - miniSize.width - marginPx).coerceAtLeast(0f),
                (parentSize.height - miniSize.height - marginPx).coerceAtLeast(0f),
            )
        }
    }

    Column(
        modifier = modifier
            .onSizeChanged { miniSize = it }
            .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .graphicsLayer {
                alpha = miniAlpha
                scaleX = miniScale
                scaleY = miniScale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
            }
            .pointerInput(parentSize, miniSize, visible) {
                if (!visible) return@pointerInput
                detectDragGestures { change, drag ->
                    change.consume()
                    moved = true
                    val maxX = (parentSize.width - miniSize.width).toFloat().coerceAtLeast(0f)
                    val maxY = (parentSize.height - miniSize.height).toFloat().coerceAtLeast(0f)
                    offset = Offset(
                        (offset.x + drag.x).coerceIn(0f, maxX),
                        (offset.y + drag.y).coerceIn(0f, maxY),
                    )
                }
            },
        horizontalAlignment = Alignment.End,
    ) {
        Box(
            modifier = Modifier
                .width(300.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
                .clickable(enabled = visible) {
                    // 点小窗只切换播放/暂停，返回播放器交给下面的按钮
                    if (player.isPlaying) player.pause() else player.play()
                },
        ) {
            TexturePlayerSurface(player = player, modifier = Modifier.fillMaxSize())

            if (!playing) {
                Canvas(modifier = Modifier.align(Alignment.Center).size(44.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.28f, size.height * 0.14f)
                        lineTo(size.width * 0.86f, size.height * 0.5f)
                        lineTo(size.width * 0.28f, size.height * 0.86f)
                        close()
                    }
                    drawPath(path, Color.White.copy(alpha = 0.9f))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerChip(text = "回到播放器", active = false, onClick = onExpand)
            PlayerChip(text = "关闭", active = false, onClick = onClose)
        }
    }
}

/** 三连庆祝：屏幕中央依次弹出三个大图标 + 「三连成功」，1.2 秒后淡出 */
@Composable
private fun TripleCelebration(
    title: String,
    detail: String?,
    outcome: TripleOutcome,
    modifier: Modifier = Modifier,
) {
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var startNs = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (startNs == 0L) startNs = now
            val p = ((now - startNs) / 1_000_000f / 1200f).coerceIn(0f, 1f)
            progress = p
            if (p >= 1f) break
        }
    }

    // 前 8% 淡入，最后 28% 淡出
    val fade = when {
        progress < 0.08f -> (progress / 0.08f).coerceIn(0f, 1f)
        progress < 0.72f -> 1f
        else -> (1f - (progress - 0.72f) / 0.28f).coerceIn(0f, 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade }
            .background(Color.Black.copy(alpha = 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(0, 1, 2).forEach { index ->
                val raw = (progress * 2.6f - index * 0.55f).coerceIn(0f, 1f)
                val scale = triplePopScale(raw)
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = if (raw > 0f) 1f else 0f
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                if (outcome == TripleOutcome.FAILED) {
                                    listOf(Color(0xFF9AA0A6), Color(0xFF6B7075))
                                } else {
                                    listOf(Color(0xFFFFA3C7), Color(0xFFFB7299))
                                },
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BigTripleIcon(index)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            style = androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = Color.Black.copy(alpha = 0.45f),
                    offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                    blurRadius = 8f,
                ),
            ),
        )
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = detail,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.8f),
            )
        }
    }
    }
}

/** 0 → 1.28 → 1 的弹出曲线 */
private fun triplePopScale(raw: Float): Float = when {
    raw <= 0f -> 0f
    raw < 0.55f -> (raw / 0.55f) * 1.28f
    else -> 1.28f - 0.28f * ((raw - 0.55f) / 0.45f)
}

@Composable
private fun BigTripleIcon(index: Int) {
    when (index) {
        0 -> androidx.compose.material3.Icon(
            imageVector = androidx.compose.material.icons.Icons.Filled.ThumbUp,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(34.dp),
        )

        1 -> Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("B", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }

        else -> androidx.compose.material3.Icon(
            imageVector = androidx.compose.material.icons.Icons.Filled.Star,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(34.dp),
        )
    }
}

/** 收藏夹选择弹窗：可同时勾选多个收藏夹，支持新建 / 重命名 / 删除 */
@Composable
internal fun FavoriteDialog(
    folders: List<com.openbili.pad.data.model.FavFolder>,
    checked: Set<Long>,
    loading: Boolean,
    onToggle: (Long) -> Unit,
    onClose: () -> Unit,
    onConfirm: () -> Unit = {},
    busy: Boolean = false,
    onCreate: (String) -> Unit = {},
    onRename: (Long, String) -> Unit = { _, _ -> },
    onDelete: (Long) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    var mode by remember { mutableIntStateOf(0) } // 0 无 1 新建 2 重命名 3 删除确认
    var draft by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<com.openbili.pad.data.model.FavFolder?>(null) }
    var menuOpenId by remember { mutableStateOf<Long?>(null) }

    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.background)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Text(
                text = "收藏到",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(10.dp))

            when {
                loading -> Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.pink, strokeWidth = 2.dp)
                }

                folders.isEmpty() -> Text(
                    text = "还没有收藏夹",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )

                else -> LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(folders, key = { it.id }) { folder ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onToggle(folder.id) }
                                .padding(vertical = 4.dp),
                        ) {
                            Checkbox(
                                checked = folder.id in checked,
                                onCheckedChange = { onToggle(folder.id) },
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = folder.title,
                                fontSize = 13.sp,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${folder.media_count}",
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                            )
                            Box {
                                Text(
                                    text = "⋯",
                                    fontSize = 15.sp,
                                    color = palette.textSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { menuOpenId = folder.id }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                DropdownMenu(
                                    expanded = menuOpenId == folder.id,
                                    onDismissRequest = { menuOpenId = null },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("重命名", fontSize = 13.sp) },
                                        onClick = {
                                            menuOpenId = null
                                            mode = 2
                                            target = folder
                                            draft = folder.title
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("删除", fontSize = 13.sp, color = LocalBiliPalette.current.danger) },
                                        onClick = {
                                            menuOpenId = null
                                            mode = 3
                                            target = folder
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (mode == 0 && !loading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "取消",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !busy) { onClose() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (busy) "保存中…" else "确定",
                        fontSize = 13.sp,
                        color = if (busy) palette.textSecondary else palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.pink.copy(alpha = 0.12f))
                            .clickable(enabled = !busy) { onConfirm() }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
            }

            when (mode) {
                3 -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "删除「${target?.title}」？",
                        fontSize = 12.5.sp,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "删除",
                        fontSize = 12.5.sp,
                        color = LocalBiliPalette.current.danger,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                target?.let { onDelete(it.id) }
                                mode = 0
                                target = null
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Text(
                        text = "取消",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                mode = 0
                                target = null
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                1, 2 -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (draft.isBlank() && mode == 1) {
                            Text("输入收藏夹名称", fontSize = 12.5.sp, color = palette.textSecondary)
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = draft,
                            onValueChange = { if (it.length <= 40) draft = it },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontSize = 12.5.sp,
                                color = palette.textPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (mode == 2) "保存" else "创建",
                        fontSize = 12.5.sp,
                        color = if (draft.isBlank()) palette.textSecondary else palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = draft.isNotBlank()) {
                                val text = draft.trim()
                                if (mode == 2) {
                                    target?.let { onRename(it.id, text) }
                                } else {
                                    onCreate(text)
                                }
                                draft = ""
                                target = null
                                mode = 0
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Text(
                        text = "取消",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                draft = ""
                                target = null
                                mode = 0
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                else -> Text(
                    text = "新建收藏夹",
                    fontSize = 12.5.sp,
                    color = palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            mode = 1
                            draft = ""
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }

        }
    }
}

/** 稍后再看图标：时钟 */
@Composable
private fun WatchLaterIcon(active: Boolean) {
    val palette = LocalBiliPalette.current
    val tint = if (active) palette.pink else palette.textSecondary
    com.openbili.pad.ui.icons.BiliIcon(
        icon = com.openbili.pad.ui.icons.BiliIcons.History,
        size = 16.dp,
        tint = tint,
    )
    return
    androidx.compose.foundation.Canvas(modifier = Modifier.size(16.dp)) {
        val r = size.minDimension / 2f
        val stroke = 1.4.dp.toPx()
        drawCircle(
            color = tint,
            radius = r * 0.82f,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        drawLine(
            color = tint,
            start = center,
            end = androidx.compose.ui.geometry.Offset(center.x, center.y - r * 0.5f),
            strokeWidth = stroke,
        )
        drawLine(
            color = tint,
            start = center,
            end = androidx.compose.ui.geometry.Offset(center.x + r * 0.38f, center.y),
            strokeWidth = stroke,
        )
    }
}


/** 下载弹窗：选清晰度 + 选范围（当前分P / 全部分P） */
@Composable
private fun DownloadDialog(
    state: VideoUiState,
    onDismiss: () -> Unit,
    onConfirm: (qn: Int, allPages: Boolean) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val qualities = state.play?.qualities.orEmpty()
    var selectedQn by remember { mutableIntStateOf(qualities.firstOrNull()?.qn ?: 0) }
    var allPages by remember { mutableStateOf(false) }
    val pages = state.detail?.pages.orEmpty()

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            color = palette.background,
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(Modifier.width(420.dp).padding(20.dp)) {
                Text("下载", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Spacer(Modifier.height(14.dp))

                Text("清晰度", fontSize = 12.sp, color = palette.textSecondary)
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (qualities.isEmpty()) {
                        Text("跟随当前清晰度", fontSize = 12.sp, color = palette.textPrimary)
                    } else {
                        qualities.take(8).forEach { q ->
                            val active = q.qn == selectedQn
                            Text(
                                text = q.label,
                                fontSize = 12.sp,
                                color = if (active) palette.pink else palette.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                                    .clickable { selectedQn = q.qn }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("范围", fontSize = 12.sp, color = palette.textSecondary)
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(false to "当前分P", true to "全部分P（${pages.size}）").forEach { (all, label) ->
                        val active = all == allPages
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            color = if (active) palette.pink else palette.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                                .clickable { allPages = all }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = "取消",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "开始下载",
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.pink)
                            .clickable { onConfirm(selectedQn, allPages) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}