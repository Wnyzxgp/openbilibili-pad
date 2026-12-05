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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import com.openbili.pad.data.model.BangumiCard
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BangumiScreen(
    onOpenSeason: (Long) -> Unit,
    onBack: () -> Unit,
    /** true = 作为首页 tab 内嵌（不显示自带的返回标题栏） */
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    viewModel: BangumiViewModel = viewModel(factory = BangumiViewModel.Factory),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gridState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver,
    ) { androidx.compose.foundation.lazy.grid.LazyGridState() }

    LaunchedEffect(gridState) {
        snapshotFlow {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last to gridState.layoutInfo.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (total > 0 && last >= total - 4) viewModel.loadMore()
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (!inline) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackArrow(onClick = onBack, tint = palette.textPrimary)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "番剧",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
        }


        if (state.filters.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterBar(
                    state = state,
                    onSelect = viewModel::selectFilter,
                    modifier = Modifier.weight(1f),
                )
                // 两种排法：随机（默认）/ 热门
                listOf(true to "随机", false to "热门").forEach { (random, label) ->
                    val active = state.randomOrder == random
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        color = if (active) Color.White else palette.textSecondary,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) palette.pink else palette.surfaceAlt)
                            .clickable { viewModel.setRandomOrder(random) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Spacer(Modifier.height(4.dp))
        }

        Box(modifier = Modifier.fillMaxSize()) {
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
        // 下拉刷新完成后给个明确反馈（数据没变化时也能感知到）
        val safeRefreshing = com.openbili.pad.ui.components.rememberSafeRefreshing(state.loading)
        val pulledToRefresh = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        androidx.compose.runtime.LaunchedEffect(state.loading) {
            if (pulledToRefresh.value && !state.loading) {
                pulledToRefresh.value = false
                // 刷新后回到顶部，保证看到的是最新内容
                runCatching { gridState.scrollToItem(0) }
            }
        }

        when {
            state.loading && state.items.isEmpty() -> CircularProgressIndicator(
                color = palette.pink,
                modifier = Modifier.align(Alignment.Center),
            )

            state.error != null && state.items.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                com.openbili.pad.ui.components.ErrorView(
                    message = state.error,
                    onRetry = { viewModel.refresh() },
                )
            }

            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = safeRefreshing.value,
                onRefresh = { safeRefreshing.value = true; pulledToRefresh.value = true; viewModel.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(state.items, key = { it.seasonId }) { card ->
                    BangumiCardItem(card = card, onClick = { onOpenSeason(card.seasonId) })
                }
            }
            }
        }
    }
    }
}

/** 筛选条：每个分组一个下拉胶囊 */
@Composable
private fun FilterBar(
    state: com.openbili.pad.ui.bangumi.BangumiState,
    onSelect: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lazyRowItems(state.filters, key = { it.field }) { group ->
            var open by remember { mutableStateOf(false) }
            val selectedKeyword = state.selected[group.field]
            val selectedName = group.options
                .firstOrNull { it.keyword == selectedKeyword }
                ?.name
            Box {
                Text(
                    text = if (selectedName == null) group.name else "${group.name} · $selectedName",
                    fontSize = 12.sp,
                    color = if (selectedName == null) palette.textPrimary else palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selectedName == null) {
                                palette.surfaceAlt
                            } else {
                                palette.pink.copy(alpha = 0.12f)
                            },
                        )
                        .clickable { open = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                ) {
                    group.options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.name, fontSize = 13.sp) },
                            onClick = {
                                open = false
                                onSelect(group.field, option.keyword)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BangumiCardItem(card: BangumiCard, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceAlt),
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = card.cover,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (card.badge.isNotBlank()) {
                Text(
                    text = card.badge,
                    fontSize = 10.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.pink.copy(alpha = 0.9f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        if (card.info.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = card.info,
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
