package com.openbili.pad.ui.region

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.components.VideoCardItem
import com.openbili.pad.ui.theme.LocalBiliPalette
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RegionScreen(
    rid: Int,
    title: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    /** true = 作为首页 tab 内嵌（不显示自带的返回标题栏） */
    inline: Boolean = false,
    viewModel: RegionViewModel = viewModel(
        key = "region-$rid",
        factory = RegionViewModel.factory(rid),
    ),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gridState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.grid.LazyGridState.Saver,
    ) { androidx.compose.foundation.lazy.grid.LazyGridState() }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= state.items.size - 4) viewModel.loadMore()
            }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        if (!inline) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackArrow(onClick = onBack, tint = palette.textPrimary)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(10.dp))
                Text("排行榜", fontSize = 11.5.sp, color = palette.textSecondary)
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
        androidx.compose.runtime.LaunchedEffect(state.loading, state.batchIndex) {
            if (pulledToRefresh.value && !state.loading) {
                pulledToRefresh.value = false
                runCatching { gridState.scrollToItem(0) }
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
                    onRetry = { viewModel.load() },
                )
            }

            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = safeRefreshing.value,
                onRefresh = { safeRefreshing.value = true; pulledToRefresh.value = true; viewModel.refreshBatch() },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 232.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(state.items, key = { it.bvid }) { card ->
                    VideoCardItem(card = card, onClick = { onOpenVideo(card.bvid) })
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "footer") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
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
        when {
                            state.loadingMore -> CircularProgressIndicator(
                                color = palette.pink,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )

                            state.end -> Text(
                                "— 没有更多了 —",
                                fontSize = 12.sp,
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
