package com.openbili.pad.ui.live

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.openbili.pad.data.model.LiveRoom
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.player.PlayerSurface
import com.openbili.pad.ui.player.rememberLivePlayer
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LiveListScreen(
    onBack: () -> Unit,
    onOpenRoom: (Long, String) -> Unit,
    /** true = 作为首页 tab 内嵌（不显示自带的返回标题栏） */
    inline: Boolean = false,
    viewModel: LiveListViewModel = viewModel(factory = LiveListViewModel.Factory),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        if (!inline) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackArrow(onClick = onBack, tint = palette.textPrimary)
                Spacer(Modifier.width(12.dp))
                Text("直播", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Spacer(Modifier.width(10.dp))
                Text("正在直播", fontSize = 11.5.sp, color = palette.textSecondary)
            }
        }


        // 刷新失败但还有旧数据时用 Toast 提示，不把列表换成错误页
        val refreshContext = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(state.error, (state.rooms.isEmpty() && state.following.isEmpty())) {
            if (state.error != null && !(state.rooms.isEmpty() && state.following.isEmpty())) {
                android.widget.Toast.makeText(
                    refreshContext,
                    state.error,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        val safeRefreshing = com.openbili.pad.ui.components.rememberSafeRefreshing(state.loading)
        val pulledToRefresh = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        androidx.compose.runtime.LaunchedEffect(state.loading) {
            if (pulledToRefresh.value && !state.loading) {
                pulledToRefresh.value = false
            }
        }
        when {
            state.loading && state.rooms.isEmpty() && state.following.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error.orEmpty(), fontSize = 13.sp, color = palette.textPrimary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "重试",
                        fontSize = 13.sp,
                        color = palette.pink,
                        modifier = Modifier.clickable { viewModel.load() }.padding(8.dp),
                    )
                }
            }

            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = safeRefreshing.value,
                onRefresh = { safeRefreshing.value = true; pulledToRefresh.value = true; viewModel.load() },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 260.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (state.following.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "following") {
                        Column(modifier = Modifier.padding(bottom = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "我的关注",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                                val liveCount = state.following.count { it.isLive }
                                Text(
                                    text = if (liveCount > 0) "$liveCount 人正在直播" else "都没开播",
                                    fontSize = 11.5.sp,
                                    color = if (liveCount > 0) palette.pink else palette.textSecondary,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                lazyRowItems(state.following, key = { "f-${it.roomId}" }) { room ->
                                    FollowingCard(room = room) {
                                        onOpenRoom(room.roomId, room.title)
                                    }
                                }
                            }
                        }
                    }
                }

                items(state.rooms, key = { it.roomId }) { room ->
                    LiveRoomCard(room = room, onClick = { onOpenRoom(room.roomId, room.title) })
                }
            }
            }
        }
    }
}

@Composable
private fun FollowingCard(room: LiveRoom, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(96.dp).clip(RoundedCornerShape(8.dp)).clickable { onClick() },
    ) {
        Box {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = room.cover,
                contentDescription = room.uname,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (room.isLive) 2.dp else 1.dp,
                        color = if (room.isLive) palette.pink else palette.surfaceAlt,
                        shape = CircleShape,
                    )
                    .background(palette.surfaceAlt),
            )
            if (room.isLive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(50))
                        .background(palette.pink)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text("直播中", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = room.uname.ifBlank { room.title },
            fontSize = 11.5.sp,
            color = if (room.isLive) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun LiveRoomCard(room: LiveRoom, onClick: () -> Unit) {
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
                model = room.cover,
                contentDescription = room.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.pink)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text("LIVE", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "${formatCount(room.online)}人 · ${room.area}",
                    color = Color.White,
                    fontSize = 10.sp,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = room.title,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = room.uname,
            fontSize = 11.5.sp,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

