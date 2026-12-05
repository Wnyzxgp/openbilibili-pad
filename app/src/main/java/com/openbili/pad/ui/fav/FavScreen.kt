package com.openbili.pad.ui.fav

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

@Composable
fun FavScreen(
    mediaId: Long,
    title: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    viewModel: FavViewModel = viewModel(
        key = "fav-$mediaId",
        factory = FavViewModel.factory(mediaId),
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
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (state.total > 0) "${state.total} 个内容" else "",
                fontSize = 11.5.sp,
                color = palette.textSecondary,
            )
        }

        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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

            state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("这个收藏夹还是空的", fontSize = 13.sp, color = palette.textSecondary)
            }

            else -> LazyVerticalGrid(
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
