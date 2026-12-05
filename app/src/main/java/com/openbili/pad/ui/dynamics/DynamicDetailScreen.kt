package com.openbili.pad.ui.dynamics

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount

@Composable
fun DynamicDetailScreen(
    id: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    viewModel: DynamicDetailViewModel = viewModel(
        key = "dynamic-$id",
        factory = DynamicDetailViewModel.factory(id),
    ),
) {
    val palette = LocalBiliPalette.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().background(palette.background)) {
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

        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.pink)
            }

            state.item == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("动态加载失败", fontSize = 13.sp, color = palette.textSecondary)
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "body") {
                    DynamicBody(item = state.item!!, onOpenVideo = onOpenVideo)
                }

                item(key = "comments-title") {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "评论 ${state.comments.size}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }

                item(key = "composer") {
                    CommentComposer(
                        posting = state.posting,
                        error = state.postError,
                        replyTo = state.replyTarget?.user,
                        onCancelReply = { viewModel.setReplyTarget(null) },
                        onPost = viewModel::postComment,
                    )
                }

                items(state.comments, key = { it.id }) { comment ->
                    Column {
                        CommentRow(
                            comment = comment,
                            isOwn = state.myMid != 0L && comment.mid == state.myMid,
                            busy = state.busyCommentId == comment.id,
                            liked = comment.id in state.likedIds,
                            onDelete = { viewModel.deleteComment(comment.id) },
                            onLike = { like, done -> viewModel.likeComment(comment.id, like, done) },
                            onReply = { viewModel.setReplyTarget(comment) },
                            onOpenSpace = onOpenSpace,
                        )
                        if (comment.replyCount > 0) {
                            Text(
                                text = if (comment.id in state.expandedIds) {
                                    "收起回复"
                                } else {
                                    "展开 ${comment.replyCount} 条回复"
                                },
                                fontSize = 11.5.sp,
                                color = palette.pink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(enabled = state.threadBusyId != comment.id) {
                                        viewModel.toggleThread(comment)
                                    }
                                    .padding(start = 40.dp, top = 2.dp, bottom = 4.dp, end = 6.dp),
                            )
                        }
                        if (comment.id in state.expandedIds) {
                            val replies = state.threads[comment.id].orEmpty()
                            if (replies.isEmpty() && state.threadBusyId == comment.id) {
                                Text(
                                    text = "加载中…",
                                    fontSize = 11.5.sp,
                                    color = palette.textSecondary,
                                    modifier = Modifier.padding(start = 40.dp, bottom = 6.dp),
                                )
                            }
                            replies.forEach { reply ->
                                key(reply.id) {
                                    ReplyRow(
                                        comment = reply,
                                        isOwn = state.myMid != 0L && reply.mid == state.myMid,
                                        busy = state.busyCommentId == reply.id,
                                        liked = reply.id in state.likedIds,
                                        onDelete = { viewModel.deleteComment(reply.id) },
                                        onReply = { viewModel.setReplyTarget(reply, comment.id) },
                                        onLike = { like, done -> viewModel.likeComment(reply.id, like, done) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.hasMoreComments) {
                    item(key = "load-more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (state.commentsLoading) "加载中…" else "加载更多评论",
                                fontSize = 12.5.sp,
                                color = palette.pink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.pink.copy(alpha = 0.10f))
                                    .clickable(enabled = !state.commentsLoading) {
                                        viewModel.loadComments(state.page + 1)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DynamicBody(item: DynamicItem, onOpenVideo: (String) -> Unit) {
    val palette = LocalBiliPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = item.authorFace,
                contentDescription = item.authorName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceAlt),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = item.authorName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.pink,
                )
                Text(text = item.pubTime, fontSize = 11.5.sp, color = palette.textSecondary)
            }
        }

        if (item.text.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = item.text,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = palette.textPrimary,
            )
        }

        if (item.imageUrls.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            DynamicImageGrid(urls = item.imageUrls)
        }

        if (item.videoBvid.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .clip(RoundedCornerShape(8.dp))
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
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.background),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.videoTitle,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.textPrimary,
                        maxLines = 3,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("点击播放", fontSize = 11.sp, color = palette.pink)
                }
            }
        }

        if (item.origText.isNotBlank() || item.origImageUrls.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surfaceAlt.copy(alpha = 0.55f))
                    .padding(12.dp),
            ) {
                Text(
                    text = "@" + item.origAuthorName.ifBlank { "原作者" },
                    fontSize = 12.5.sp,
                    color = palette.pink,
                )
                if (item.origText.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.origText,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = palette.textPrimary,
                    )
                }
                if (item.origImageUrls.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    DynamicImageGrid(urls = item.origImageUrls)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text("转发 ${formatCount(item.forwardCount.toLong())}", fontSize = 12.sp, color = palette.textSecondary)
            Text("评论 ${formatCount(item.commentCount.toLong())}", fontSize = 12.sp, color = palette.textSecondary)
            Text("点赞 ${formatCount(item.likeCount.toLong())}", fontSize = 12.sp, color = palette.textSecondary)
        }
    }
}

/** 1 张铺满，2 张并排，3 张以上三列 */
@Composable
private fun DynamicImageGrid(urls: List<String>) {
    val palette = LocalBiliPalette.current
    val perRow = when {
        urls.size == 1 -> 1
        urls.size == 2 -> 2
        else -> 3
    }
    val rows = urls.chunked(perRow)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { url ->
                    com.openbili.pad.ui.components.BiliAsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(if (perRow == 1) 16f / 10f else 1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt),
                    )
                }
                repeat(perRow - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
@Composable
private fun CommentComposer(
    posting: Boolean,
    error: String?,
    replyTo: String? = null,
    onCancelReply: () -> Unit = {},
    onPost: (String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    var text by remember { mutableStateOf("") }
    var showEmoji by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (replyTo != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "回复 @$replyTo",
                    fontSize = 11.5.sp,
                    color = palette.pink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "取消",
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onCancelReply() }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surfaceAlt)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (text.isBlank()) {
                Text("发一条友善的评论", fontSize = 12.5.sp, color = palette.textSecondary)
            }
            BasicTextField(
                value = text,
                onValueChange = { if (it.length <= 500) text = it },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 12.5.sp,
                    color = palette.textPrimary,
                ),
                cursorBrush = SolidColor(palette.pink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (error != null) {
                Text(error, fontSize = 11.sp, color = palette.pink, modifier = Modifier.weight(1f))
            }
            Text(
                text = "表情",
                fontSize = 12.5.sp,
                color = if (showEmoji) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showEmoji = !showEmoji }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Text(
                text = if (posting) "发送中…" else "发送",
                fontSize = 12.5.sp,
                color = if (posting || text.isBlank()) palette.textSecondary else palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.pink.copy(alpha = 0.12f))
                    .clickable(enabled = !posting && text.isNotBlank()) {
                        onPost(text.trim())
                        text = ""
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        if (showEmoji) {
            Spacer(Modifier.height(6.dp))
            com.openbili.pad.ui.components.EmojiPanel(onPick = { token -> text += token })
        }
    }
}

@Composable
private fun CommentRow(
    comment: com.openbili.pad.data.model.Comment,
    isOwn: Boolean,
    busy: Boolean,
    liked: Boolean,
    onDelete: () -> Unit,
    onLike: (Boolean, (Boolean) -> Unit) -> Unit,
    onReply: () -> Unit = {},
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
) {
    val palette = LocalBiliPalette.current
    // 乐观态只做当前会话的即时反馈；已赞状态由 ViewModel 按 id 保存，收起/回收后仍能恢复
    var optimistic by remember(comment.id) { mutableStateOf<Boolean?>(null) }
    val shownLiked = optimistic ?: liked
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = comment.avatar,
            contentDescription = comment.user,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt)
                .clickable(enabled = comment.mid > 0) {
                    onOpenSpace(comment.mid, comment.user)
                },
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(comment.user, fontSize = 12.sp, color = palette.pink)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = com.openbili.pad.util.formatRelativeTime(comment.timeSec),
                    fontSize = 10.5.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "回复",
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onReply() }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(4.dp))
                if (isOwn) {
                    Text(
                        text = if (busy) "删除中…" else "删除",
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = !busy) { onDelete() }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = (if (shownLiked) "♥ " else "♡ ") + comment.like,
                    fontSize = 11.sp,
                    color = if (shownLiked) palette.pink else palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = !busy) {
                            val next = !shownLiked
                            optimistic = next
                            onLike(next) { ok -> if (!ok) optimistic = null }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = comment.text,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = palette.textPrimary,
            )
        }
    }
}

/** 楼中楼里的一条回复（缩进显示） */
@Composable
private fun ReplyRow(
    comment: com.openbili.pad.data.model.Comment,
    isOwn: Boolean,
    busy: Boolean,
    liked: Boolean,
    onDelete: () -> Unit,
    onReply: () -> Unit,
    onLike: (Boolean, (Boolean) -> Unit) -> Unit = { _, _ -> },
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
) {
    val palette = LocalBiliPalette.current
    // 乐观态只做即时反馈；跨收起/展开的已赞状态由 ViewModel.likedIds 保存
    var optimistic by remember(comment.id) { mutableStateOf<Boolean?>(null) }
    val shownLiked = optimistic ?: liked
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 40.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = comment.avatar,
            contentDescription = comment.user,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt)
                .clickable(enabled = comment.mid > 0) {
                    onOpenSpace(comment.mid, comment.user)
                },
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.user,
                    fontSize = 11.5.sp,
                    color = palette.pink,
                    modifier = Modifier.clickable(enabled = comment.mid > 0) {
                        onOpenSpace(comment.mid, comment.user)
                    },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = com.openbili.pad.util.formatRelativeTime(comment.timeSec),
                    fontSize = 10.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "回复",
                    fontSize = 10.5.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onReply() }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = (if (shownLiked) "♥ " else "♡ ") + comment.like,
                    fontSize = 10.5.sp,
                    color = if (shownLiked) palette.pink else palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = !busy) {
                            val next = !shownLiked
                            optimistic = next
                            onLike(next) { ok -> if (!ok) optimistic = null }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                if (isOwn) {
                    Text(
                        text = if (busy) "删除中…" else "删除",
                        fontSize = 10.5.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = !busy) { onDelete() }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            com.openbili.pad.ui.components.EmojiText(
                text = comment.text,
                fontSizeSp = 12.5f,
                lineHeightSp = 18f,
                color = palette.textPrimary,
            )
        }
    }
}