package com.openbili.pad.ui.dynamics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.components.BiliAsyncImage
import com.openbili.pad.ui.theme.LocalBiliPalette
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DynamicScreen(
    onBack: () -> Unit,
    nav: DynamicNav,
    modifier: Modifier = Modifier,
    /** true = 作为首页 tab 内嵌（不显示自带的返回标题栏） */
    inline: Boolean = false,
    viewModel: DynamicViewModel = viewModel(factory = DynamicViewModel.Factory),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState.Saver,
    ) { androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState() }

    LaunchedEffect(listState, state.items.size) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= state.items.size - 4) viewModel.loadMore()
            }
    }

    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
        if (!inline) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackArrow(onClick = onBack, tint = palette.textPrimary)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "动态",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
        }

        // 刷新失败但还有旧数据时用 Toast 提示，不把列表换成错误页
        val refreshContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(state.error, state.items.isEmpty()) {
            if (state.error != null && !state.items.isEmpty()) {
                android.widget.Toast.makeText(
                    refreshContext,
                    state.error,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        // 下拉刷新：完成后 Toast 提示 + 回到顶部（数据没变化时也能感知到）
        val safeRefreshing = com.openbili.pad.ui.components.rememberSafeRefreshing(state.loading)
        val pulledToRefresh = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        androidx.compose.runtime.LaunchedEffect(state.loading) {
            if (pulledToRefresh.value && !state.loading) {
                pulledToRefresh.value = false
                runCatching { listState.scrollToItem(0) }
            }
        }
        when {
            state.loading && state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            state.error != null && state.items.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                com.openbili.pad.ui.components.ErrorView(
                    message = state.error,
                    onRetry = { viewModel.refresh() },
                )
            }

            else -> {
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
                    val context = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.runtime.LaunchedEffect(repostMessage) {
                        android.widget.Toast.makeText(context, repostMessage, android.widget.Toast.LENGTH_SHORT).show()
                        viewModel.repost.consumeMessage()
                    }
                }
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                    isRefreshing = safeRefreshing.value,
                    onRefresh = { safeRefreshing.value = true; pulledToRefresh.value = true; viewModel.refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalItemSpacing = 10.dp,
            ) {
                items(items = state.items, key = { it.id }) { item ->
                    val override = state.likeOverrides[item.id]
                    DynamicCard(
                        item = item,
                        liked = override?.first ?: item.liked,
                        likeCount = override?.second ?: item.likeCount,
                        onLike = { viewModel.toggleLike(item) },
                        onRepost = { viewModel.repost.open(item) },
                        onOpenVideo = nav.openVideo,
                        onOpenTarget = nav::open,
                        onOpenAuthor = nav.openSpace,
                        onOpenDetail = { nav.openDynamic(item.id) },
                    )
                }
                item(key = "footer", span = StaggeredGridItemSpan.FullLine) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadingMore -> CircularProgressIndicator(
                                color = palette.pink,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )

                            state.loadMoreError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = state.loadMoreError.orEmpty(),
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
                                        .clickable { viewModel.retryMore() }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }

                            state.end -> Text(
                                "— 没有更多动态 —",
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }
            }
                }
                }
        }
    }
}

@Composable
internal fun DynamicCard(
    item: DynamicItem,
    liked: Boolean = false,
    likeCount: Int = 0,
    onRepost: (() -> Unit)? = null,
    onLike: () -> Unit = {},
    onOpenVideo: (String) -> Unit,
    onOpenTarget: (OrigTarget) -> Unit = {},
    onOpenAuthor: (Long, String) -> Unit = { _, _ -> },
    onOpenDetail: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt.copy(alpha = 0.45f))
            .clickable { onOpenDetail() }
            .padding(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = item.authorMid > 0L,
            ) {
                onOpenAuthor(item.authorMid, item.authorName)
            },
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = item.authorFace,
                contentDescription = item.authorName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceAlt),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = item.authorName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.pink,
                )
                Text(text = item.pubTime, fontSize = 11.sp, color = palette.textSecondary)
            }
        }

        if (item.text.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = item.text,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = palette.textPrimary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (item.videoBvid.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.surfaceAlt)
                    .clickable { onOpenVideo(item.videoBvid) }
                    .padding(8.dp),
            ) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = item.videoCover,
                    contentDescription = item.videoTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(150.dp)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = item.videoTitle,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = palette.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (item.imageUrls.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val imgs = item.imageUrls.take(9)
            if (imgs.size == 1) {
                BiliAsyncImage(
                    model = imgs.first(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                DynamicImageGrid(urls = imgs)
            }
        } else if (!item.link.isEmpty) {
            Spacer(Modifier.height(10.dp))
            val target = linkTarget(item.type, item.link)
            DynamicLinkRow(
                type = item.type,
                title = item.link.title,
                cover = item.link.cover,
                onClick = if (target != OrigTarget.None) ({ onOpenTarget(target) }) else null,
            )
        }

        val orig = item.orig
        if (orig != null) {
            Spacer(Modifier.height(10.dp))
            ForwardOrigCard(
                orig = orig,
                onOpenOrig = { onOpenTarget(origTarget(it)) },
                onOpenAuthor = onOpenAuthor,
                onOpenVideo = onOpenVideo,
            )
        }

        // 底部统计：转发 / 评论 / 点赞（点赞可点）
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = onRepost != null) { onRepost?.invoke() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = com.openbili.pad.ui.icons.BiliIcons.Forward,
                    size = 14.dp,
                    tint = palette.textSecondary,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = com.openbili.pad.util.formatCount(item.forwardCount.toLong()),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = com.openbili.pad.ui.icons.BiliIcons.Comment,
                    size = 14.dp,
                    tint = palette.textSecondary,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = com.openbili.pad.util.formatCount(item.commentCount.toLong()),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onLike() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = if (liked) {
                        com.openbili.pad.ui.icons.BiliIcons.LikeFilled
                    } else {
                        com.openbili.pad.ui.icons.BiliIcons.Like
                    },
                    size = 14.dp,
                    tint = if (liked) palette.pink else palette.textSecondary,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = com.openbili.pad.util.formatCount(likeCount.toLong()),
                    fontSize = 12.sp,
                    color = if (liked) palette.pink else palette.textSecondary,
                )
            }
        }
    }
}

/**
 * 转发确认框：只做「纯转发」，不提供附言输入。
 * 附言需要对 dyn_req 做 WBI + payload 签名，客户端拿不到，服务端会丢掉附言（已实测，见 AGENTS.md「已否决」）。
 */
@Composable
internal fun RepostDialog(
    sending: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!sending) onDismiss() }) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                text = "转发动态",
                fontSize = 16.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "确定转发这条动态到你的主页吗？",
                fontSize = 13.5.sp,
                color = palette.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "附言转发暂不可用，本次只转发原动态。",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = "取消",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !sending) { onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
                Text(
                    text = if (sending) "转发中…" else "转发",
                    fontSize = 13.sp,
                    color = if (sending) palette.textSecondary else palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.pink.copy(alpha = 0.12f))
                        .clickable(enabled = !sending) { onSubmit("") }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}