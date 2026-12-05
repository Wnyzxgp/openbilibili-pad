package com.openbili.pad.ui.video

import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.Comment
import com.openbili.pad.data.model.CommentThread
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import com.openbili.pad.util.formatRelativeTime
import kotlinx.coroutines.flow.distinctUntilChanged

/** 评论列表：两栏 / 单栏两种布局共用同一个组件，只是外部容器宽度不同 */
@Composable
fun CommentList(
    comments: List<Comment>,
    loading: Boolean,
    end: Boolean,
    onLoadMore: () -> Unit,
    /** 服务端返回的评论总数与当前页（页数控制器用） */
    modifier: Modifier = Modifier,
    total: Int = 0,
    page: Int = 1,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    threadOf: (Long) -> CommentThread? = { null },
    likedIds: Set<Long> = emptySet(),
    onToggleReplies: (Comment) -> Unit = {},
    onLike: (Comment) -> Unit = {},
    posting: Boolean = false,
    postError: String? = null,
    replyTo: Comment? = null,
    onReplyTarget: (Comment?) -> Unit = {},
    onPost: (String, Comment?) -> Unit = { _, _ -> },
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    likedReplyIds: Set<Long> = emptySet(),
    onLikeReply: (Comment) -> Unit = {},
    onReplyReply: (rootId: Long, reply: Comment) -> Unit = { _, _ -> },
    onThreadPage: (Comment, Int) -> Unit = { _, _ -> },
    mentionOnReply: Boolean = false,
    composerFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    myMid: Long = 0L,
    onDelete: (Comment) -> Unit = {},
    onDeleteReply: (Comment) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    val listState = rememberLazyListState()

    // 回复弹输入框：先把列表滚到顶部（composer 是第 0 项）；取消/发送后回到原位置
    var returnIndex by remember { mutableIntStateOf(-1) }
    var returnOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(replyTo?.id) {
        if (replyTo != null) {
            if (returnIndex < 0) {
                returnIndex = listState.firstVisibleItemIndex
                returnOffset = listState.firstVisibleItemScrollOffset
            }
            runCatching { listState.animateScrollToItem(0) }
        } else if (returnIndex >= 0) {
            runCatching { listState.animateScrollToItem(returnIndex, returnOffset) }
            returnIndex = -1
            returnOffset = 0
        }
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    LaunchedEffect(listState, comments.size) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (last >= comments.size - 3) onLoadMore()
            }
    }

    if (comments.isEmpty() && !loading) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "还没有评论",
                fontSize = 13.sp,
                color = palette.textSecondary,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.pointerInput(Unit) {
            // 点评论列表空白处 = 取消输入（收起键盘）
            detectTapGestures {
                focusManager.clearFocus()
            }
        },
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "composer") {
            CommentComposer(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                posting = posting,
                postError = postError,
                replyTo = replyTo,
                onCancelReply = { onReplyTarget(null) },
                onPost = onPost,
                mentionOnReply = mentionOnReply,
                externalFocusRequester = composerFocusRequester,
            )
        }
        item(key = "top-space") { Spacer(Modifier.height(4.dp)) }
        items(comments, key = { it.id }) { comment ->
            CommentItem(
                comment = comment,
                thread = threadOf(comment.id),
                liked = likedIds.contains(comment.id),
                onToggleReplies = { onToggleReplies(comment) },
                onLike = { onLike(comment) },
                onReply = { onReplyTarget(comment) },
                onOpenSpace = onOpenSpace,
                likedReplyIds = likedReplyIds,
                onLikeReply = onLikeReply,
                onReplyReply = onReplyReply,
                onThreadPage = onThreadPage,
                myMid = myMid,
                onDelete = onDelete,
                onDeleteReply = onDeleteReply,
            )
        }
        item(key = "footer") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (total > 0) {
                    Text(
                        text = "第 $page 页 · 已加载 ${comments.size} / 共 $total 条",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                when {
                    loading -> CircularProgressIndicator(
                        color = palette.pink,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )

                    end -> Text(
                        text = "— 没有更多评论 —",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )

                    else -> Text(
                        text = "加载下一页（第 ${page + 1} 页）",
                        fontSize = 13.sp,
                        color = palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onLoadMore() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** 评论输入框：两栏 / 单栏共用，草稿状态内部持有 */
@Composable
fun CommentComposer(
    modifier: Modifier = Modifier,
    posting: Boolean = false,
    postError: String? = null,
    replyTo: Comment? = null,
    onCancelReply: () -> Unit = {},
    onPost: (String, Comment?) -> Unit = { _, _ -> },
    mentionOnReply: Boolean = false,
    externalFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    myMid: Long = 0L,
    onDelete: (Comment) -> Unit = {},
    onDeleteReply: (Comment) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    var draft by rememberSaveable { mutableStateOf("") }
    var showEmoji by rememberSaveable { mutableStateOf(false) }
    val internalFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusRequester = externalFocusRequester ?: internalFocus
    val bringRequester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    // 点「回复」后：滚到输入框 + 聚焦 + 弹键盘
    LaunchedEffect(replyTo?.id) {
        if (replyTo != null) {
            kotlinx.coroutines.delay(80)
            runCatching { focusRequester.requestFocus() }
            kotlinx.coroutines.delay(80)
            keyboard?.show()
        } else {
            keyboard?.hide()
        }
    }


    Column(modifier = modifier.bringIntoViewRequester(bringRequester)) {
        if (replyTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "回复 @${replyTo.user}",
                    fontSize = 13.sp,
                    color = palette.pink,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "取消",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.clickable { onCancelReply() },
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.surfaceAlt)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                if (draft.isBlank()) {
                    Text(
                        text = "发一条友善的评论",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 1000) draft = it },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 12.5.sp,
                        color = palette.textPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "表情",
                fontSize = 12.5.sp,
                color = if (showEmoji) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { showEmoji = !showEmoji }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = if (posting) "发送中…" else "发送",
                fontSize = 12.5.sp,
                color = if (draft.isBlank() || posting) palette.textSecondary else palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.pink.copy(alpha = if (draft.isBlank()) 0.05f else 0.12f))
                    .clickable(enabled = draft.isNotBlank() && !posting) {
                        onPost(draft.trim(), replyTo)
                        draft = ""
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        if (showEmoji) {
            Spacer(Modifier.height(8.dp))
            com.openbili.pad.ui.components.EmojiPanel(
                onPick = { token -> draft += token },
            )
        }
        if (postError != null) {
            Spacer(Modifier.height(6.dp))
            Text(text = postError, fontSize = 11.sp, color = palette.pink)
        }
    }
}

@Composable
fun CommentItem(
    comment: Comment,
    modifier: Modifier = Modifier,
    thread: CommentThread? = null,
    liked: Boolean = false,
    onToggleReplies: () -> Unit = {},
    onLike: () -> Unit = {},
    onReply: () -> Unit = {},
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    likedReplyIds: Set<Long> = emptySet(),
    onLikeReply: (Comment) -> Unit = {},
    onReplyReply: (rootId: Long, reply: Comment) -> Unit = { _, _ -> },
    onThreadPage: (Comment, Int) -> Unit = { _, _ -> },
    mentionOnReply: Boolean = false,
    externalFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    myMid: Long = 0L,
    onDelete: (Comment) -> Unit = {},
    onDeleteReply: (Comment) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        // 头像 + 挂件同心：外层固定 44dp，头像 34dp 居中，挂件铺满外层
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.size(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            com.openbili.pad.ui.components.BiliAsyncImage(
                model = comment.avatar,
                contentDescription = comment.user,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceAlt)
                    .clickable(enabled = comment.mid > 0) {
                        onOpenSpace(comment.mid, comment.user)
                    },
            )
            // 装扮/大航海头像挂件（整框铺满 44dp，与头像同心）
            if (comment.pendant.isNotBlank()) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = comment.pendant,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.user,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .clickable(enabled = comment.mid > 0) {
                            onOpenSpace(comment.mid, comment.user)
                        },
                )
                Spacer(Modifier.width(6.dp))
                com.openbili.pad.ui.components.LevelBadge(level = comment.level)
                Spacer(Modifier.weight(1f))
                // 数字装扮卡：角色图 + 官方渐变编号（数据来自 user_sailing_v2.card_bg）
                if (comment.cardNumber.isNotBlank()) {
                    val gradient = comment.cardColors.mapNotNull { raw ->
                        runCatching {
                            val hex = raw.removePrefix("#")
                            val rgb = hex.take(6).toLong(16)
                            val alpha = if (hex.length == 8) hex.substring(6).toLong(16) else 0xFFL
                            androidx.compose.ui.graphics.Color((alpha shl 24) or rgb)
                        }.getOrNull()
                    }.ifEmpty {
                        listOf(
                            runCatching {
                                androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(comment.cardColor))
                            }.getOrDefault(palette.pink),
                        )
                    }
                    val brush = androidx.compose.ui.graphics.Brush.linearGradient(gradient)
                    // 图标 + 编号：Row 内顺序排布，无 offset/无重叠，宽度固定
                    Row(
                        modifier = Modifier.height(40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (comment.cardImage.isNotBlank()) {
                            com.openbili.pad.ui.components.BiliAsyncImage(
                                model = comment.cardImage,
                                contentDescription = null,
                                // 装扮卡原图是 972x162 的横幅，角色在右端：裁切右侧、限定宽度，避免大片透明留白
                                contentScale = ContentScale.Crop,
                                alignment = androidx.compose.ui.BiasAlignment(0.60f, 0f),
                                modifier = Modifier.size(width = 34.dp, height = 40.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Column(modifier = Modifier.width(58.dp)) {
                            if (comment.cardPrefix.isNotBlank()) {
                                Text(
                                    text = comment.cardPrefix,
                                    style = androidx.compose.ui.text.TextStyle(
                                        brush = brush,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                            Text(
                                text = comment.cardNumber,
                                style = androidx.compose.ui.text.TextStyle(
                                    brush = brush,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }

                // 右侧操作区：固定宽度、统一从左侧起排，位置不随内容变化
                Row(
                    modifier = Modifier
                        .width(150.dp)
                        .height(40.dp),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "回复",
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onReply() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )

                    if (myMid > 0 && comment.mid == myMid) {
                        Text(
                            text = "删除",
                            fontSize = 11.sp,
                            color = palette.pink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onDelete(comment) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onLike() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        com.openbili.pad.ui.icons.BiliIcon(
                            icon = if (liked) com.openbili.pad.ui.icons.BiliIcons.LikeFilled
                            else com.openbili.pad.ui.icons.BiliIcons.Like,
                            size = 13.dp,
                            tint = if (liked) palette.pink else palette.textSecondary,
                        )
                        if (comment.like > 0) {
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = formatCount(comment.like),
                                fontSize = 11.sp,
                                color = if (liked) palette.pink else palette.textSecondary,
                                // 固定宽度：点赞数长短不一时，点赞图标的位置保持一致
                                modifier = Modifier.width(42.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            com.openbili.pad.ui.components.EmojiText(
                text = comment.text,
                fontSizeSp = 13.5f,
                lineHeightSp = 20f,
                color = palette.textPrimary,
                maxLines = 8,
            )

            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatRelativeTime(comment.timeSec),
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                )
                if (comment.replyCount > 0) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (thread?.expanded == true) {
                            "收起回复"
                        } else {
                            "${formatCount(comment.replyCount)} 条回复"
                        },
                        fontSize = 11.sp,
                        color = palette.blue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onToggleReplies() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }

            // 展开/收起：内容立即切到最终高度，只对透明度做 140ms 过渡，避免逐帧长高挤动阅读位置
            val expandedNow = thread?.expanded == true
            val expandFade = remember { androidx.compose.animation.core.Animatable(1f) }
            LaunchedEffect(expandedNow) {
                expandFade.snapTo(0f)
                expandFade.animateTo(1f, tween(140))
            }
            Column(
                modifier = Modifier.graphicsLayer { alpha = expandFade.value },
            ) {
                if (expandedNow) {
                    Spacer(Modifier.height(6.dp))
                    ThreadBox(
                        thread = thread!!,
                        rootId = comment.id,
                        total = comment.replyCount,
                        onPage = { page -> onThreadPage(comment, page) },
                        onOpenSpace = onOpenSpace,
                        likedReplyIds = likedReplyIds,
                        onLikeReply = onLikeReply,
                        onReplyReply = onReplyReply,
                        myMid = myMid,
                        onDeleteReply = onDeleteReply,
                    )
                } else if (comment.previews.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.surfaceAlt)
                            // 点整块折叠对话区也能展开楼中楼
                            .clickable { onToggleReplies() }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        comment.previews.forEach { preview ->
                            // 用户名与正文放进同一个 TextView：同一字号、同一基线，避免 Row 里两段文本上下错位
                            com.openbili.pad.ui.components.EmojiText(
                                text = preview.text,
                                prefix = "${preview.user}：",
                                prefixColor = palette.blue,
                                fontSizeSp = 11.5f,
                                lineHeightSp = 15f,
                                color = palette.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 楼中楼：展开后显示完整回复列表 */
@Composable
private fun ThreadBox(
    thread: CommentThread,
    rootId: Long = 0L,
    total: Long = 0L,
    onPage: (Int) -> Unit = {},
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    likedReplyIds: Set<Long> = emptySet(),
    onLikeReply: (Comment) -> Unit = {},
    onReplyReply: (rootId: Long, reply: Comment) -> Unit = { _, _ -> },
    onThreadPage: (Comment, Int) -> Unit = { _, _ -> },
    mentionOnReply: Boolean = false,
    externalFocusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    myMid: Long = 0L,
    onDelete: (Comment) -> Unit = {},
    onDeleteReply: (Comment) -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(palette.surfaceAlt)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (thread.loading) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = palette.pink,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        thread.replies.forEach { reply ->
            Row {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = reply.avatar,
                    contentDescription = reply.user,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .clickable(enabled = reply.mid > 0) {
                            onOpenSpace(reply.mid, reply.user)
                        },
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = reply.user,
                            fontSize = 13.sp,
                            color = palette.blue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = reply.mid > 0) {
                                onOpenSpace(reply.mid, reply.user)
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        val replyLiked = likedReplyIds.contains(reply.id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onLikeReply(reply) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            com.openbili.pad.ui.icons.BiliIcon(
                                icon = if (replyLiked) com.openbili.pad.ui.icons.BiliIcons.LikeFilled
                                else com.openbili.pad.ui.icons.BiliIcons.Like,
                                size = 11.dp,
                                tint = if (replyLiked) palette.pink else palette.textSecondary,
                            )
                            if (reply.like > 0 || replyLiked) {
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = formatCount(reply.like),
                                    fontSize = 10.5.sp,
                                    color = if (replyLiked) palette.pink else palette.textSecondary,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "回复",
                            fontSize = 10.5.sp,
                            color = palette.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onReplyReply(rootId, reply) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                        if (myMid > 0 && reply.mid == myMid) {
                            Text(
                                text = "删除",
                                fontSize = 10.5.sp,
                                color = palette.pink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onDeleteReply(reply) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    com.openbili.pad.ui.components.EmojiText(
                        text = reply.text,
                        fontSizeSp = 12.5f,
                        lineHeightSp = 18f,
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = formatRelativeTime(reply.timeSec),
                        fontSize = 10.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }

        if (!thread.loading && thread.replies.isEmpty()) {
            Text(
                text = "暂时没有更多回复",
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }

        // 楼中楼分页器：回复数超过一页时显示
        val pages = ((total + 19) / 20).toInt().coerceAtLeast(1)
        if (pages > 1) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "‹ 上一页",
                    fontSize = 11.sp,
                    color = if (thread.page > 1) palette.blue else palette.textSecondary.copy(alpha = 0.4f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = thread.page > 1) { onPage(thread.page - 1) }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
                val start = (thread.page - 2).coerceAtLeast(1)
                val end = (start + 4).coerceAtMost(pages)
                for (page in start..end) {
                    Text(
                        text = page.toString(),
                        fontSize = 11.sp,
                        fontWeight = if (page == thread.page) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (page == thread.page) palette.pink else palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (page == thread.page) palette.pink.copy(alpha = 0.10f)
                                else androidx.compose.ui.graphics.Color.Transparent,
                            )
                            .clickable(enabled = page != thread.page) { onPage(page) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = "下一页 ›",
                    fontSize = 11.sp,
                    color = if (thread.page < pages) palette.blue else palette.textSecondary.copy(alpha = 0.4f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = thread.page < pages) { onPage(thread.page + 1) }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
    }
}
