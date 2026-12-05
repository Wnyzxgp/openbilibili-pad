package com.openbili.pad.ui.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.live.LiveDanmaku
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.player.PlayerControls
import com.openbili.pad.ui.player.PlayerSurface
import com.openbili.pad.ui.player.rememberLivePlayer
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount

@Composable
fun LiveRoomScreen(
    roomId: Long,
    title: String,
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit = {},
    viewModel: LiveRoomViewModel = viewModel(
        key = "live-$roomId",
        factory = LiveRoomViewModel.factory(roomId),
    ),
) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val player = rememberLivePlayer(state.playUrl)
    var fullscreen by remember { mutableStateOf(false) }
    // 全屏时系统返回先退全屏
    androidx.activity.compose.BackHandler(enabled = fullscreen) { fullscreen = false }
    val scrollState = rememberScrollState()
    val displayTitleFallback = "直播间"

    val danmakuSettings by
        com.openbili.pad.data.local.DanmakuPrefsStore.state.collectAsStateWithLifecycle()
    var showDanmakuSettings by remember { mutableStateOf(false) }

    if (showDanmakuSettings) {
        com.openbili.pad.ui.player.DanmakuSettingsDialog(
            settings = danmakuSettings,
            onChange = { com.openbili.pad.data.local.DanmakuPrefsStore.save(it) },
            onDismiss = { showDanmakuSettings = false },
        )
    }

    if (fullscreen && player != null) {
        com.openbili.pad.ui.player.LivePlayerArea(
            player = player,
            settings = danmakuSettings,
            onToggleDanmaku = {
            com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings.copy(enabled = !danmakuSettings.enabled))
            com.openbili.pad.data.local.DanmakuPrefsStore.save(danmakuSettings)
        },
            onOpenDanmakuSettings = { showDanmakuSettings = true },
            onFullscreen = {},
            isFullscreen = true,
            onExitFullscreen = { fullscreen = false },
            title = state.info?.title ?: displayTitleFallback,
            danmakuOverlay = {
                LiveDanmakuOverlay(
                    messages = state.danmaku,
                    settings = danmakuSettings,
                    modifier = Modifier.fillMaxSize(),
                )
            },
        )
        return
    }

    val info = state.info
    val displayTitle = info?.title?.ifBlank { title } ?: title

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = displayTitle.ifBlank { "直播间" },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 820.dp)
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                state.loading -> CircularProgressIndicator(
                                    color = palette.pink,
                                    modifier = Modifier.size(26.dp),
                                )

                                player != null -> com.openbili.pad.ui.player.LivePlayerArea(
                                    player = player,
                                    settings = danmakuSettings,
                                    onToggleDanmaku = {
                                        com.openbili.pad.data.local.DanmakuPrefsStore.save(
                                            danmakuSettings.copy(enabled = !danmakuSettings.enabled),
                                        )
                                    },
                                    onOpenDanmakuSettings = { showDanmakuSettings = true },
                                    onFullscreen = { fullscreen = true },
                                    danmakuOverlay = {
                                        LiveDanmakuOverlay(
                                            messages = state.danmaku,
                                            settings = danmakuSettings,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    },
                                )

                                else -> Text(
                                    text = state.error ?: "直播间未开播",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 13.sp,
                                )
                            }


                        }
                    }

                    // 清晰度切换（原生：原画/蓝光/超清/高清/流畅）
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("清晰度", fontSize = 11.5.sp, color = palette.textSecondary)
                        listOf(
                            10000 to "原画",
                            400 to "蓝光",
                            250 to "超清",
                            150 to "高清",
                            80 to "流畅",
                        ).forEach { (qn, label) ->
                            val active = state.quality == qn
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                color = if (active) palette.pink else palette.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (active) palette.pink.copy(alpha = 0.12f) else Color.Transparent,
                                    )
                                    .clickable { viewModel.setQuality(qn) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = displayTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 23.sp,
                        color = palette.textPrimary,
                    )

                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.openbili.pad.ui.components.BiliAsyncImage(
                            model = info?.face.orEmpty(),
                            contentDescription = info?.uname,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(palette.surfaceAlt),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = info?.uname.orEmpty(),
                                fontSize = 13.5.sp,
                                color = palette.pink,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append(info?.area.orEmpty())
                                    if ((info?.online ?: 0) > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${formatCount(info?.online ?: 0)}人气")
                                    }
                                    if (isEmpty()) append("房间号 $roomId")
                                },
                                fontSize = 11.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }

                    val tags = info?.tags.orEmpty()
                    if (tags.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = tags.split(',').filter { it.isNotBlank() }
                                .joinToString("  ") { "#$it" },
                            fontSize = 12.sp,
                            color = palette.blue,
                        )
                    }

                    if (state.upVideos.isNotEmpty()) {
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "TA 的动态",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(state.upVideos, key = { it.bvid }) { card ->
                                Column(
                                    modifier = Modifier
                                        .width(180.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onOpenVideo(card.bvid) },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 10f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(palette.surfaceAlt),
                                    ) {
                                        com.openbili.pad.ui.components.BiliAsyncImage(
                                            model = card.cover,
                                            contentDescription = card.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(5.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color.Black.copy(alpha = 0.55f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = com.openbili.pad.util.formatDuration(card.durationSec),
                                                color = Color.White,
                                                fontSize = 10.sp,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = card.title,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = palette.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${formatCount(card.viewCount)}播放",
                                        fontSize = 10.5.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                }

                VerticalScrollIndicator(
                    scrollState = scrollState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp, horizontal = 3.dp),
                )
            }

            DanmakuPanel(
                danmaku = state.danmaku,
                connected = state.danmakuConnected,
                error = state.danmakuError,
                enabled = danmakuSettings.enabled,
                textSize = danmakuSettings.textSizeSp * 0.68f,
                alpha = danmakuSettings.opacity,
                giftNames = state.giftNames,
                onOpenSettings = { showDanmakuSettings = true },
                modifier = Modifier.width(300.dp).fillMaxHeight(),
            )
        }
    }
}

/** 右侧弹幕栏：滚筒式，新弹幕从底部推入并自动跟随 */
@Composable
private fun DanmakuPanel(
    danmaku: List<LiveDanmaku>,
    connected: Boolean,
    error: String?,
    enabled: Boolean,
    textSize: Float,
    alpha: Float,
    modifier: Modifier = Modifier,
    giftNames: Map<Int, String> = emptyMap(),
    onOpenSettings: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    val listState = rememberLazyListState()

    // 列表固定保留最近 120 条，size 到上限后不再变化；改用最后一条 id 触发自动跟随
    LaunchedEffect(danmaku.lastOrNull()?.id) {
        if (danmaku.isEmpty()) return@LaunchedEffect
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        val atBottom = lastVisible >= danmaku.size - 3
        if (atBottom) listState.animateScrollToItem(danmaku.size - 1)
    }

    Column(
        modifier = modifier
            .padding(end = 16.dp, top = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "弹幕",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            val statusText = when {
                !enabled -> "已关闭"
                connected -> "已连接"
                error != null && error.contains("重连") -> "重连中…"
                error != null -> "连接失败"
                else -> "连接中…"
            }
            val dotColor = when {
                !enabled -> palette.textSecondary
                connected -> palette.success
                error != null -> palette.danger
                else -> palette.textSecondary
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(dotColor),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = statusText,
                fontSize = 10.5.sp,
                color = palette.textSecondary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "设置",
                fontSize = 11.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { onOpenSettings() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        if (!enabled) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("弹幕已关闭", fontSize = 12.sp, color = palette.textSecondary)
            }
        } else if (danmaku.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = error ?: "暂无弹幕",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    bottom = 10.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(danmaku, key = { it.id }) { item ->
                    if (item.kind == com.openbili.pad.data.live.LiveMessageKind.SUPER_CHAT) {
                        Column(
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.pink.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "${item.user} · 醒目留言 ¥${item.price}",
                                fontSize = (textSize * 0.9f).sp,
                                color = palette.pink,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = item.text,
                                fontSize = textSize.sp,
                                lineHeight = (textSize * 1.35f).sp,
                                color = palette.textPrimary,
                            )
                        }
                        return@items
                    }
                    if (item.kind == com.openbili.pad.data.live.LiveMessageKind.GIFT) {
                        val giftName = item.giftName.ifBlank { giftNames[item.giftId].orEmpty() }
                            .ifBlank { "礼物" }
                        Text(
                            text = "${item.user.ifBlank { "有人" }} 投喂 $giftName ×${item.giftCount.coerceAtLeast(1)}",
                            fontSize = (textSize * 0.95f).sp,
                            color = palette.blue.copy(alpha = alpha),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.animateItem(),
                        )
                        return@items
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.animateItem(),
                    ) {
                        Text(
                            text = item.user,
                            fontSize = (textSize * 0.95f).sp,
                            color = palette.blue.copy(alpha = alpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 96.dp),
                        )
                        // 粉丝牌：名字 + 等级，官方渐变底 + 边框色
                        if (item.medalName.isNotBlank()) {
                            Spacer(Modifier.width(4.dp))
                            LiveMedalBadge(
                                name = item.medalName,
                                level = item.medalLevel,
                                colorStart = item.medalColorStart,
                                colorEnd = item.medalColorEnd,
                                colorBorder = item.medalColorBorder,
                                fontSize = textSize * 0.68f,
                            )
                        }
                        Text(
                            text = "：",
                            fontSize = (textSize * 0.95f).sp,
                            color = palette.blue.copy(alpha = alpha),
                        )
                        com.openbili.pad.ui.components.EmojiText(
                            text = item.text,
                            fontSizeSp = textSize,
                            lineHeightSp = textSize * 1.35f,
                            color = palette.textPrimary.copy(alpha = alpha),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}


/** 右侧滚动条：按内容高度比例画一个滑块 */
@Composable
private fun VerticalScrollIndicator(scrollState: ScrollState, modifier: Modifier = Modifier) {
    val palette = LocalBiliPalette.current
    val screenContext = androidx.compose.ui.platform.LocalContext.current
    BoxWithConstraints(modifier = modifier.width(4.dp)) {
        if (scrollState.maxValue <= 0) return@BoxWithConstraints
        val density = LocalDensity.current
        val viewportPx = with(density) { maxHeight.toPx() }
        val contentPx = viewportPx + scrollState.maxValue
        val thumbPx = (viewportPx * viewportPx / contentPx).coerceAtLeast(48f)
        val fraction = scrollState.value.toFloat() / scrollState.maxValue.toFloat()
        val offsetPx = (viewportPx - thumbPx) * fraction

        Box(
            modifier = Modifier
                .offset { IntOffset(0, offsetPx.toInt()) }
                .width(4.dp)
                .height(with(density) { thumbPx.toDp() })
                .clip(RoundedCornerShape(2.dp))
                .background(palette.textSecondary.copy(alpha = 0.45f)),
        )
    }
}

/** 直播粉丝牌：官方渐变底色 + 边框色，内容为「粉丝牌名 + 等级」 */
@Composable
private fun LiveMedalBadge(
    name: String,
    level: Int,
    colorStart: Int,
    colorEnd: Int,
    colorBorder: Int,
    fontSize: Float,
) {
    fun argb(value: Int, fallback: Long): Color {
        val v = if (value != 0) value.toLong() and 0xFFFFFF else fallback
        return Color((0xFF000000L or v).toInt())
    }
    val start = argb(colorStart, 0x8D8326)
    val end = argb(colorEnd, 0x8D8326)
    val border = argb(colorBorder, 0x8D8326)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Brush.horizontalGradient(listOf(start, end)))
            .border(0.5.dp, border, RoundedCornerShape(3.dp))
            .padding(horizontal = 2.dp, vertical = 0.dp),
    ) {
        Text(
            text = name,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.0f).sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 72.dp),
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = level.toString(),
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.0f).sp,
            color = Color.White,
        )
    }
}