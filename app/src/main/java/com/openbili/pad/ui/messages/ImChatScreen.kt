package com.openbili.pad.ui.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.ImMessage
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ImChatScreen(
    talkerId: Long,
    title: String,
    face: String,
    myUid: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenVideo: (String) -> Unit = {},
    /** 内嵌在左右分栏里：不显示返回箭头，只留小标题 */
    embedded: Boolean = false,
    viewModel: ImChatViewModel = viewModel(
        // 不同会话必须是不同的 VM，否则切人后仍显示第一个会话
        key = "im-chat-$talkerId",
        factory = ImChatViewModel.factory(talkerId, myUid),
    ),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf(ImDraftStore.drafts[talkerId].orEmpty()) }
    var showEmoji by remember { mutableStateOf(false) }
    // 切换联系人时换回各自的草稿，避免把 A 的草稿发到 B
    LaunchedEffect(talkerId) {
        input = ImDraftStore.drafts[talkerId].orEmpty()
        showEmoji = false
    }
    // 停留在会话页时轮询新消息
    LaunchedEffect(talkerId) {
        while (true) {
            kotlinx.coroutines.delay(8_000)
            viewModel.refresh()
        }
    }
    // 发送成功（服务端/本地消息出现）后再清空输入；失败保留原文
    LaunchedEffect(state.messages.lastOrNull()?.key) {
        val last = state.messages.lastOrNull()
        if (last != null && last.mine && last.text == input) {
            input = ""
            ImDraftStore.drafts[talkerId] = ""
        }
    }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (embedded) 40.dp else 52.dp)
                .padding(horizontal = if (embedded) 10.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!embedded) {
                BackArrow(onClick = onBack, tint = palette.textPrimary)
                Spacer(Modifier.width(10.dp))
            }
            if (face.isNotBlank()) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = face,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(if (embedded) 24.dp else 30.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = title.ifBlank { "用户$talkerId" },
                fontSize = if (embedded) 14.sp else 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }

        when {
            state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 20.dp,
                    vertical = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(state.messages) { index, msg ->
                    val prev = state.messages.getOrNull(index - 1)
                    val showTime = prev == null || msg.timestamp - prev.timestamp > 5 * 60 * 1000
                    Column(Modifier.fillMaxWidth()) {
                        if (showTime) {
                            Text(
                                text = formatTime(msg.timestamp),
                                fontSize = 10.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.mine) {
                                Arrangement.End
                            } else {
                                Arrangement.Start
                            },
                        ) {
                            Bubble(
                                msg = msg,
                                pink = palette.pink,
                                textColor = palette.textPrimary,
                                cardMeta = state.cardMeta[msg.cardId],
                                onOpenVideo = onOpenVideo,
                            )
                        }
                    }
                }
            }
        }

        state.error?.let { err ->
            Text(
                text = err,
                fontSize = 11.sp,
                color = palette.pink,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surface)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (input.isBlank()) {
                    Text("发个消息…", fontSize = 13.sp, color = palette.textSecondary)
                }
                BasicTextField(
                    value = input,
                    onValueChange = {
                input = it
                ImDraftStore.drafts[talkerId] = it
            },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(palette.pink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "表情",
                fontSize = 12.sp,
                color = if (showEmoji) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showEmoji = !showEmoji }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (input.isBlank()) palette.surface else palette.pink)
                    .clickable(enabled = input.isNotBlank() && !state.sending) {
                        val text = input
                        viewModel.send(text)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (state.sending) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        text = "发送",
                        fontSize = 12.sp,
                        color = if (input.isBlank()) palette.textSecondary else Color.White,
                        modifier = Modifier.padding(2.dp),
                    )
                }
            }

        }
        if (showEmoji) {
            com.openbili.pad.ui.components.EmojiPanel(
                onPick = { token -> input += token },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}


private fun formatTime(ms: Long): String {
    if (ms <= 0L) return ""
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}

@Composable
private fun Bubble(
    msg: ImMessage,
    pink: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    cardMeta: ImCardMeta? = null,
    onOpenVideo: (String) -> Unit = {},
) {
    val palette = com.openbili.pad.ui.theme.LocalBiliPalette.current
    Box(
        modifier = Modifier
            .widthIn(max = 520.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (msg.mine) palette.bubbleMine else palette.bubbleOther)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (msg.type == 7 && msg.cardTitle.isNotBlank()) {
            // 分享视频卡片：封面 + 标题 + 作者/时间
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(enabled = cardMeta != null) {
                    val bvid = cardMeta?.bvid
                    if (!bvid.isNullOrBlank()) onOpenVideo(bvid)
                },
            ) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = msg.cardCover,
                    contentDescription = msg.cardTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(116.dp)
                        .height(66.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.widthIn(max = 360.dp)) {
                    Text(
                        text = msg.cardTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (msg.mine) pink else textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(formatTime(msg.timestamp))
                            if (msg.cardAuthor.isNotBlank()) append(" · ").append(msg.cardAuthor)
                            if (cardMeta != null) {
                                append(" · ").append(com.openbili.pad.util.formatCount(cardMeta.view)).append("播放")
                            }
                        },
                        fontSize = 10.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        } else {
            Text(
                text = msg.text.ifBlank { "[消息]" },
                fontSize = 13.sp,
                color = if (msg.mine) pink else textColor,
                lineHeight = 19.sp,
            )
        }
    }
}

/** 私信草稿：按 talkerId 保存，切换联系人时各用各的 */
private object ImDraftStore {
    val drafts = mutableMapOf<Long, String>()
}
