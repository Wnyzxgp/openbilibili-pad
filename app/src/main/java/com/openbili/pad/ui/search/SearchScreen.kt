package com.openbili.pad.ui.search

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import coil3.compose.AsyncImage
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.components.SearchGlyph
import com.openbili.pad.ui.components.VideoCardItem
import com.openbili.pad.ui.theme.LocalBiliPalette
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenSeason: (Long, String) -> Unit = { _, _ -> },
    onOpenSpace: (Long, String) -> Unit = { _, _ -> },
    initialKeyword: String = "",
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalBiliPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    var keyword by rememberSaveable { mutableStateOf(initialKeyword) }
    var showSuggest by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) {
        if (initialKeyword.isNotBlank()) viewModel.search(initialKeyword)
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                val current = viewModel.state.value
                if (current.searchType == "video" && last >= current.results.size - 4) viewModel.loadMore()
            }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.surfaceAlt)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchGlyph(modifier = Modifier.size(15.dp), color = palette.textSecondary)
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (keyword.isEmpty()) {
                        Text(
                            text = "搜索视频、番剧、UP主",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                    BasicTextField(
                        value = keyword,
                        onValueChange = {
                            keyword = it
                            showSuggest = true
                            viewModel.onQueryChanged(it)
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.pink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            showSuggest = false
                            viewModel.search(keyword)
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (keyword.isNotEmpty()) {
                    Text(
                        text = "清除",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clickable {
                                keyword = ""
                                showSuggest = false
                                viewModel.clearSuggestions()
                            }
                            .padding(start = 8.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "搜索",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        keyboard?.hide()
                        showSuggest = false
                        viewModel.search(keyword)
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }

        // 搜索类型：视频 / 番剧 / 用户（专栏暂不做，没有阅读页）
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            listOf(
                "video" to "视频",
                "media" to "番剧",
                "user" to "用户",
            ).forEach { (key, label) ->
                val selected = state.searchType == key
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { viewModel.setSearchType(key) }
                        .padding(vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) palette.pink else palette.textSecondary,
                    )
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

        if (showSuggest && keyword.isNotBlank() && state.suggestions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceAlt),
            ) {
                state.suggestions.forEach { suggestion ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyword = suggestion
                                showSuggest = false
                                keyboard?.hide()
                                viewModel.search(suggestion)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        com.openbili.pad.ui.icons.BiliIcon(
                            icon = com.openbili.pad.ui.icons.BiliIcons.Search,
                            size = 13.dp,
                            tint = palette.textSecondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = suggestion,
                            fontSize = 13.5.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.loading -> CircularProgressIndicator(
                    color = palette.pink,
                    modifier = Modifier.align(Alignment.Center),
                )

                state.searchType == "media" && state.media.isNotEmpty() -> MediaResultGrid(
                    media = state.media,
                    keyword = state.keyword,
                    endReached = state.mediaEnd,
                    onLoadMore = viewModel::loadMore,
                    onOpenSeason = onOpenSeason,
                )

                state.searchType == "user" && state.users.isNotEmpty() -> UserResultList(
                    users = state.users,
                    keyword = state.keyword,
                    endReached = state.userEnd,
                    onLoadMore = viewModel::loadMore,
                    onOpenSpace = onOpenSpace,
                )

                state.results.isEmpty() && state.searched &&
                    state.searchType == "video" -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (state.error != null) "搜索失败" else "没有找到相关视频",
                        fontSize = 15.sp,
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.error ?: "换个关键词试试",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }

                state.searched && state.searchType == "media" && state.media.isEmpty() -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("没有找到相关番剧", fontSize = 15.sp, color = palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.error ?: "换个关键词试试",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }

                state.searched && state.searchType == "user" && state.users.isEmpty() -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("没有找到相关用户", fontSize = 15.sp, color = palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = state.error ?: "换个关键词试试",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }

                state.results.isEmpty() -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                ) {
                    if (state.history.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("搜索历史", fontSize = 13.sp, color = palette.textPrimary)
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "清空",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { viewModel.clearHistory() }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        state.history.chunked(4).forEach { rowWords ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowWords.forEach { word ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(palette.surfaceAlt)
                                            .clickable {
                                                keyword = word
                                                viewModel.search(word)
                                            }
                                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    ) {
                                        Text(
                                            text = word,
                                            fontSize = 12.5.sp,
                                            color = palette.textPrimary,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        com.openbili.pad.ui.icons.BiliIcon(
                                            icon = com.openbili.pad.ui.icons.BiliIcons.Close,
                                            size = 9.dp,
                                            tint = palette.textSecondary,
                                            modifier = Modifier
                                                .clickable { viewModel.removeHistory(word) }
                                                .padding(2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    if (state.hotLoading) {
                        Text("热搜", fontSize = 13.sp, color = palette.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text("热搜加载中…", fontSize = 12.sp, color = palette.textSecondary)
                    } else if (state.hotWords.isNotEmpty()) {
                        Text("热搜", fontSize = 13.sp, color = palette.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        state.hotWords.take(10).forEachIndexed { index, word ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        keyword = word
                                        viewModel.search(word)
                                    }
                                    .padding(vertical = 7.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    fontSize = 12.sp,
                                    color = if (index < 3) palette.pink else palette.textSecondary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(word, fontSize = 13.sp, color = palette.textPrimary)
                            }
                        }
                    }
                }

                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 232.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "「${state.keyword}」的搜索结果",
                                fontSize = 12.5.sp,
                                color = palette.textSecondary,
                            )
                            Spacer(Modifier.weight(1f))
                            listOf(
                                "totalrank" to "综合",
                                "click" to "最多播放",
                                "pubdate" to "最新",
                            ).forEach { (value, label) ->
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = if (state.order == value) palette.pink else palette.textSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (state.order == value) {
                                                palette.pink.copy(alpha = 0.12f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .clickable { viewModel.setOrder(value) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
                        Column(modifier = Modifier.padding(bottom = 6.dp)) {
                            FilterChipRow(
                                label = "时长",
                                options = listOf(
                                    "" to "全部",
                                    "1" to "10 分钟以下",
                                    "2" to "10~30 分钟",
                                    "3" to "30~60 分钟",
                                    "4" to "60 分钟以上",
                                ),
                                selected = state.duration,
                                onSelect = viewModel::setDuration,
                            )
                            Spacer(Modifier.height(6.dp))
                            FilterChipRow(
                                label = "分区",
                                options = listOf(
                                    "" to "全部",
                                    "1" to "动画",
                                    "4" to "游戏",
                                    "36" to "知识",
                                    "188" to "科技",
                                    "160" to "生活",
                                ),
                                selected = state.tids,
                                onSelect = viewModel::setTids,
                            )
                        }
                    }
                    items(state.results, key = { it.bvid }) { card ->
                        VideoCardItem(card = card, highlight = state.keyword, onClick = { onOpenVideo(card.bvid) })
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

                                state.endReached -> Text(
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

/** 筛选行：标签 + 一排可点胶囊（搜索页时长/分区用） */
@Composable
private fun FilterChipRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.5.sp, color = palette.textSecondary)
        Spacer(Modifier.width(8.dp))
        options.forEach { (value, text) ->
            val active = value == selected
            Text(
                text = text,
                fontSize = 12.sp,
                color = if (active) palette.pink else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) palette.pink.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** 番剧搜索结果：竖向封面卡片（3:4） */
@Composable
private fun MediaResultGrid(
    media: List<com.openbili.pad.data.model.SearchMediaCard>,
    keyword: String,
    endReached: Boolean,
    onLoadMore: () -> Unit,
    onOpenSeason: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (!endReached && media.isNotEmpty() && last >= media.size - 4) onLoadMore()
            }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 168.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(media, key = { it.seasonId }) { card ->
            Column(modifier = Modifier.clickable { onOpenSeason(card.seasonId, card.title) }) {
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
                    if (card.score > 0) {
                        Text(
                            text = "%.1f".format(card.score),
                            fontSize = 11.sp,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.pink)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = com.openbili.pad.util.highlightKeyword(card.title, keyword, palette.pink),
                    fontSize = 13.sp,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                if (card.info.isNotBlank()) {
                    Text(
                        text = card.info,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 用户搜索结果：头像 + 昵称 + 粉丝/投稿 + 签名 */
@Composable
private fun UserResultList(
    users: List<com.openbili.pad.data.model.SearchUserCard>,
    keyword: String,
    endReached: Boolean,
    onLoadMore: () -> Unit,
    onOpenSpace: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { last ->
                if (!endReached && users.isNotEmpty() && last >= users.size - 4) onLoadMore()
            }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(users, key = { it.mid }) { user ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenSpace(user.mid, user.name) }
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.openbili.pad.ui.components.BiliAsyncImage(
                    model = user.face,
                    contentDescription = user.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(palette.surfaceAlt),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = com.openbili.pad.util.highlightKeyword(user.name, keyword, palette.pink),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${com.openbili.pad.util.formatCount(user.fans)}粉丝 · ${user.videos} 投稿",
                        fontSize = 11.5.sp,
                        color = palette.textSecondary,
                    )
                    if (user.sign.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = user.sign,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}