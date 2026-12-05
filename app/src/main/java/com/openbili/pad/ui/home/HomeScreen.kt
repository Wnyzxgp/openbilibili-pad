@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.openbili.pad.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.ui.components.BannerCard
import com.openbili.pad.ui.components.ErrorView
import com.openbili.pad.ui.components.VideoCardItem
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatDuration
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onVideoClick: (String) -> Unit = {},
    onOpenRegion: (Int, String) -> Unit = { _, _ -> },
    onOpenRegions: () -> Unit = {},
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val menu by viewModel.menu.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    // 菜单内容快照：关闭时 ViewModel 会重置 menu，退场动画期间仍需旧内容
    var menuSnapshot by remember { mutableStateOf(menu) }
    val menuTransition = remember { MutableTransitionState(false) }
    val menuOpen = menu.card != null
    LaunchedEffect(menu) {
        if (menu.card != null) menuSnapshot = menu
    }
    LaunchedEffect(menuOpen) {
        menuTransition.targetState = menuOpen
    }
    LaunchedEffect(Unit) {
        viewModel.toast.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    // 每次进入首页（含从视频页返回）都拉一次最新历史
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refreshHistory() }
    // 从视频页返回/切回首页时，刷新「继续观看」，避免刚看完的视频不出现
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHistory()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // 用 saveable 版本：返回首页时保留滚动位置（原生同样不回到顶部）
    val gridState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver,
    ) { androidx.compose.foundation.lazy.grid.LazyGridState() }
    val palette = LocalBiliPalette.current

    // 滑到接近底部时自动加载下一页
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val current = viewModel.state.value
                if (lastVisible >= current.items.size - 4) viewModel.loadMore()
            }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.loading && state.items.isEmpty() -> CircularProgressIndicator(
                color = palette.pink,
                modifier = Modifier.align(Alignment.Center),
            )

            state.error != null && state.items.isEmpty() -> ErrorView(
                message = state.error ?: "加载失败",
                offline = state.offline,
                onRetry = viewModel::refresh,
                modifier = Modifier.align(Alignment.Center),
            )

            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = state.loading && state.items.isNotEmpty(),
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                FeedGrid(
                    state = state,
                    gridState = gridState,
                    onRefresh = viewModel::refresh,
                    onVideoClick = onVideoClick,
                    onOpenRegion = onOpenRegion,
                    onOpenRegions = onOpenRegions,
                    onCardLongPress = { card, anchor ->
                        menuAnchor = anchor
                        viewModel.openFeedMenu(card)
                    },
                )
            }
        }

        val menuCard = menu.card
        if (menuCard != null || menuTransition.currentState || menuTransition.targetState) {
            val density = LocalDensity.current
            val marginPx = with(density) { 8.dp.roundToPx() }
            val gapPx = with(density) { 4.dp.roundToPx() }
            Popup(
                popupPositionProvider = FeedMenuPositionProvider(menuAnchor, marginPx, gapPx),
                onDismissRequest = viewModel::dismissFeedMenu,
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = menuTransition,
                    enter = fadeIn(tween(160)) + scaleIn(
                        initialScale = 0.96f,
                        animationSpec = tween(160),
                    ),
                    exit = fadeOut(tween(100)) + scaleOut(
                        targetScale = 0.98f,
                        animationSpec = tween(100),
                    ),
                ) {
                    FeedCardMenu(
                        tagName = menuSnapshot.tagName,
                        tagLoading = menuSnapshot.tagLoading,
                        busy = menuSnapshot.busy,
                        pendingAction = menuSnapshot.pendingAction,
                        onAction = { action ->
                            if (menu.card != null) {
                                if (action == FeedMenuAction.ADD_LATER) {
                                    viewModel.addToWatchLater()
                                } else {
                                    viewModel.feedDislike(action)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedGrid(
    state: HomeUiState,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onRefresh: () -> Unit,
    onVideoClick: (String) -> Unit,
    onOpenRegion: (Int, String) -> Unit = { _, _ -> },
    onOpenRegions: () -> Unit = {},
    onCardLongPress: (VideoCard, Rect) -> Unit = { _, _ -> },
) {
    val palette = LocalBiliPalette.current

    // 「推荐」标题在网格里的下标（banner / 继续观看 / 分区行可能有）
    val headerIndex = (if (state.banners.size >= 3) 1 else 0) +
        (if (state.history.isNotEmpty()) 1 else 0) + 1
    val showRefreshFab = androidx.compose.runtime.remember(headerIndex) {
        androidx.compose.runtime.derivedStateOf {
            gridState.firstVisibleItemIndex > headerIndex
        }
    }
    val scrollToRecommend = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val doRefresh: () -> Unit = {
        scrollToRecommend.value = true
        onRefresh()
    }
    // 刷新完成后回到「推荐」栏目顶部（不是页面顶部）
    androidx.compose.runtime.LaunchedEffect(state.loading) {
        if (scrollToRecommend.value && !state.loading) {
            scrollToRecommend.value = false
            runCatching { gridState.animateScrollToItem(headerIndex) }
        }
    }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 232.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (state.banners.size >= 3) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "banner") {
                Row(
                    modifier = Modifier.padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    state.banners.take(3).forEach { card ->
                        BannerCard(
                            card = card,
                            modifier = Modifier.weight(1f),
                            onClick = { onVideoClick(card.bvid) },
                        )
                    }
                }
            }
        }

        if (state.history.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "history") {
                Column(modifier = Modifier.padding(bottom = 10.dp)) {
                    Text(
                        text = "继续观看",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(10.dp))
                    // 有新历史（含刚看完的视频）时自动回到最左，直接看到最新一条
                    val historyListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    // 刷新（含从视频页返回）后自动滚回最前，直接看到最新一条
                    androidx.compose.runtime.LaunchedEffect(state.historyVersion) {
                        historyListState.scrollToItem(0)
                    }
                    LazyRow(
                        state = historyListState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        lazyRowItems(state.history, key = { it.bvid }) { entry ->
                            androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                                HistoryCardItem(entry = entry, onClick = { onVideoClick(entry.bvid) })
                            }
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }, key = "regions") {
            RegionQuickRow(onOpenRegion = onOpenRegion, onOpenAll = onOpenRegions)
        }

        item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
            SectionHeader(
                title = "推荐",
                subtitle = if (com.openbili.pad.AppContainer.client.uid() > 0) null else "登录后按兴趣推荐",
                onRefresh = doRefresh,
            )
        }

        items(state.items, key = { it.bvid }) { card ->
            var bounds by remember(card.bvid) { mutableStateOf(Rect.Zero) }
            androidx.compose.foundation.layout.Box(
                Modifier
                    .animateItem()
                    .onGloballyPositioned { bounds = it.boundsInWindow() },
            ) {
                VideoCardItem(
                    card = card,
                    onClick = { onVideoClick(card.bvid) },
                    onLongClick = if (card.dislikeEnabled && card.goto == "av") {
                        { onCardLongPress(card, bounds) }
                    } else {
                        null
                    },
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }, key = "footer") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.loadingMore -> CircularProgressIndicator(
                        color = palette.pink,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )

                    state.endReached && state.items.isNotEmpty() -> Text(
                        text = "没有更多了",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }

    // 划过「换一换」后出现在右下偏中间：圆形刷新按钮（图标就是刷新动画的静态帧）
    if (showRefreshFab.value) {

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 200.dp)
                .size(46.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.background)
                .border(
                    width = 1.dp,
                    color = palette.pink.copy(alpha = 0.35f),
                    shape = androidx.compose.foundation.shape.CircleShape,
                )
                .clickable(enabled = !state.loading) { doRefresh() },
            contentAlignment = Alignment.Center,
        ) {
            // 鲸尾刷新动画（GIF 抽帧雪碧图）：静止显示第一帧，刷新时按 60ms 播放
            com.openbili.pad.ui.components.WhaleRefreshIcon(
                refreshing = state.loading,
                modifier = Modifier.size(24.dp),
            )
        }
    }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String?, onRefresh: () -> Unit) {
    val p = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
        Spacer(Modifier.width(10.dp))
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, fontSize = 12.sp, color = p.textSecondary)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "换一换",
            fontSize = 12.5.sp,
            color = p.pink,
            modifier = Modifier
                .clickable { onRefresh() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun HistoryCardItem(entry: HistoryEntry, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(
        modifier = Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = entry.cover,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (entry.durationSec > 0) {
                val fraction = (entry.progressSec.toFloat() / entry.durationSec).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(palette.pink),
                    )
                }
                Text(
                    text = formatDuration(entry.durationSec),
                    fontSize = 10.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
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
            text = entry.progressText.ifBlank { entry.upName },
            fontSize = 11.sp,
            color = palette.textSecondary,
            maxLines = 1,
        )
    }
}
/** 首页分区快捷入口 */
@Composable
private fun RegionQuickRow(
    onOpenRegion: (Int, String) -> Unit,
    onOpenAll: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val quick = com.openbili.pad.ui.regions.commonRegions.take(8)
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        quick.forEach { region ->
            Text(
                text = region.name,
                fontSize = 12.sp,
                color = palette.textPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.surfaceAlt)
                    .clickable { onOpenRegion(region.rid, region.name) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onOpenAll() }
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(text = "全部分区", fontSize = 12.sp, color = palette.pink)
            Spacer(Modifier.width(2.dp))
            com.openbili.pad.ui.icons.BiliIcon(
                icon = com.openbili.pad.ui.icons.BiliIcons.ChevronRight,
                size = 12.dp,
                tint = palette.pink,
            )
        }
    }
}

/**
 * 长按菜单定位：统一使用窗口坐标，避免 Popup 默认以父布局为原点再叠加
 * 一次顶部导航高度；同时用实际测量到的 popupContentSize 做边界避让。
 */
private class FeedMenuPositionProvider(
    private val anchor: Rect,
    private val marginPx: Int,
    private val gapPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = anchor.left.roundToInt().coerceIn(marginPx, maxX)

        val below = anchor.bottom.roundToInt() + gapPx
        val above = anchor.top.roundToInt() - gapPx - popupContentSize.height
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        val y = if (below <= maxY) below else above.coerceIn(marginPx, maxY)
        return IntOffset(x, y)
    }
}
