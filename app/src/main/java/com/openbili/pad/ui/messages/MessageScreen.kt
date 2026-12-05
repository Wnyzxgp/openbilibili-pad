package com.openbili.pad.ui.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.FeedMessage
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette

@Composable
fun MessageScreen(
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenChat: (talkerId: Long, name: String, face: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MessageViewModel = viewModel(factory = MessageViewModel.Factory),
    onOpenDanmaku: (bvid: String, startMs: Long, page: Int) -> Unit = { bvid, _, _ ->
        onOpenVideo(bvid)
    },
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tabs = listOf("回复我的", "@我的", "收到的赞", "私信")
    val list = when (state.tab) {
        0 -> state.replies
        1 -> state.ats
        2 -> state.likes
        else -> emptyList()
    }
    val imViewModel: ImSessionsViewModel = viewModel(factory = ImSessionsViewModel.Factory)
    val imState by imViewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = "消息",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            tabs.forEachIndexed { index, title ->
                val selected = index == state.tab
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val unreadCount = when (index) {
                        0 -> state.unread["reply"] ?: 0
                        1 -> state.unread["at"] ?: 0
                        2 -> state.unread["like"] ?: 0
                        else -> 0
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) palette.pink else palette.textSecondary,
                            modifier = Modifier.clickable { viewModel.selectTab(index) },
                        )
                        if (unreadCount > 0) {
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                fontSize = 10.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.pink)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(if (selected) 18.dp else 0.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(palette.pink),
                    )
                }
            }
        }

        if (state.tab == 3) {
            // 左右分栏：左边会话列表（人 + 消息缩略），右边聊天窗口
            val selected = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<com.openbili.pad.data.model.ImSession?>(null)
            }
            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Box(
                    modifier = Modifier
                        .weight(0.36f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceAlt.copy(alpha = 0.35f)),
                ) {
                    when {
                        imState.loading -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = palette.pink)
                        }

                        imState.sessions.isEmpty() -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = imState.error ?: "还没有私信",
                                fontSize = 13.sp,
                                color = palette.textSecondary,
                            )
                        }

                        else -> LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(imState.sessions, key = { it.talkerId }) { session ->
                                ImSessionRow(
                                    session = session,
                                    selected = selected.value?.talkerId == session.talkerId,
                                    onClick = {
                                        imViewModel.markRead(session.talkerId)
                                        selected.value = session
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                Box(modifier = Modifier.weight(0.64f).fillMaxHeight()) {
                    val current = selected.value
                    if (current == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "选择一个会话开始聊天",
                                fontSize = 13.sp,
                                color = palette.textSecondary,
                            )
                        }
                    } else {
                        ImChatScreen(
                            talkerId = current.talkerId,
                            title = current.name,
                            face = current.face,
                            myUid = com.openbili.pad.AppContainer.client.uid(),
                            onBack = { selected.value = null },
                            onOpenVideo = onOpenVideo,
                            embedded = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            return@Column
        }

        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = when (state.tab) {
                        0 -> "还没有收到回复"
                        1 -> "还没有人提到你"
                        else -> "还没有收到赞"
                    },
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(list, key = { it.id }) { message ->
                    MessageRow(
                        message = message,
                        onClick = { openUri(message.uri, onOpenVideo, onOpenDanmaku) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ImSessionRow(
    session: com.openbili.pad.data.model.ImSession,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) palette.pink.copy(alpha = 0.14f) else palette.surfaceAlt.copy(alpha = 0.5f),
            )
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = session.face,
            contentDescription = session.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.name.ifBlank { "用户${session.talkerId}" },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = session.lastText,
                fontSize = 12.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (session.unread > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (session.unread > 99) "99+" else session.unread.toString(),
                fontSize = 10.sp,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.pink)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

private fun openUri(
    uri: String,
    onOpenVideo: (String) -> Unit,
    onOpenDanmaku: (bvid: String, startMs: Long, page: Int) -> Unit,
) {
    val jump = parseDanmakuJump(uri)
    if (jump != null) {
        onOpenDanmaku(jump.bvid, jump.startMs, jump.page)
    } else {
        val bvid = Regex("video/(BV[0-9A-Za-z]+)").find(uri)?.groupValues?.getOrNull(1)
        if (bvid != null) onOpenVideo(bvid)
    }
}

@Composable
private fun MessageRow(message: FeedMessage, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt.copy(alpha = 0.5f))
            .clickable { onClick() }
            .padding(12.dp),
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = message.userFace,
            contentDescription = message.userName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message.userName,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.pink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.business.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = message.business,
                        fontSize = 10.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }
            if (message.content.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.content,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = palette.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (message.sourceTitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.sourceTitle,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
