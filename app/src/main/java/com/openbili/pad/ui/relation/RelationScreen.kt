package com.openbili.pad.ui.relation

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationUser
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.components.ConfirmDialog
import com.openbili.pad.ui.components.ErrorView
import com.openbili.pad.ui.components.SearchGlyph
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.util.formatCount
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 关注 / 粉丝列表页。
 *
 * - 自己：关注页左侧（窄屏顶部）有分组栏，顶部有搜索；粉丝页只有「全部粉丝」。
 * - 他人：只读列表，没有搜索和分组，关系按钮仍可用（关注 / 回关）。
 *
 * @param mid 列表所属用户
 * @param type followings / fans，决定默认 tab
 * @param isSelf 是否自己的主页（入口传入，决定搜索和分组）
 * @param accountName 他人主页的昵称，用于标题
 */
@Composable
fun RelationScreen(
    mid: Long,
    type: String,
    isSelf: Boolean,
    accountName: String,
    onBack: () -> Unit,
    onOpenSpace: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val context = LocalContext.current
    val viewModel: RelationViewModel = viewModel(
        key = "relation-$mid-$type-$isSelf",
        factory = RelationViewModel.factory(mid, type, isSelf),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingUnfollow by remember { mutableStateOf<RelationUser?>(null) }
    var groupNameTarget by remember { mutableStateOf<GroupNameTarget?>(null) }
    var groupActionTarget by remember { mutableStateOf<RelationGroup?>(null) }
    var groupDeleteTarget by remember { mutableStateOf<RelationGroup?>(null) }

    val toastText = state.toast
    LaunchedEffect(toastText) {
        val message = toastText ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.consumeToast()
    }

    val isFansPage = state.tab == RelationTab.FANS
    val owner = accountName.ifBlank { "TA" }
    val title = when {
        isSelf && isFansPage -> "我的粉丝"
        isSelf -> "我的关注"
        isFansPage -> "${owner}的粉丝"
        else -> "${owner}的关注"
    }

    Box(Modifier.fillMaxSize().background(palette.background)) {
        Column(Modifier.fillMaxSize()) {
            RelationTopBar(
                title = title,
                tab = state.tab,
                onBack = onBack,
                onSelectTab = viewModel::selectTab,
            )

            if (isSelf) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                ) {
                    RelationSearchField(
                        query = state.query,
                        placeholder = if (isFansPage) {
                            "在已加载的粉丝中搜索"
                        } else {
                            "搜索我的全部关注"
                        },
                        onQueryChanged = viewModel::onQueryChanged,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                    )
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.divider),
            )

            val groupsError = state.groupsError
            if (isSelf && groupsError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surfaceAlt)
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = groupsError,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                    )
                    Text(
                        text = "重试",
                        fontSize = 12.sp,
                        color = palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = viewModel::retryGroups)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            RelationBody(
                state = state,
                isSelf = isSelf,
                modifier = Modifier.weight(1f),
                onSelectGroup = viewModel::selectGroup,
                onCreateGroup = {
                    groupNameTarget = GroupNameTarget(tagId = null, initial = "", title = "新建分组")
                },
                onGroupAction = { groupActionTarget = it },
                groupBusy = state.groupBusy,
                onRetry = viewModel::retry,
                onRetryMore = viewModel::retryMore,
                onLoadMore = viewModel::loadMore,
                onFollow = { targetMid ->
                    viewModel.follow(targetMid)
                },
                onUnfollowClick = { pendingUnfollow = it },
                onToggleSpecial = { viewModel.toggleSpecial(it) },
                onSetGroups = { viewModel.openGroupPicker(it) },
                onOpenSpace = onOpenSpace,
            )
        }

        pendingUnfollow?.let { target ->
            ConfirmDialog(
                title = "取消关注",
                message = "确定不再关注「${target.name}」吗？",
                confirmText = "取消关注",
                onConfirm = { viewModel.unfollow(target.mid) },
                onDismiss = { pendingUnfollow = null },
            )
        }

        state.groupPicker?.takeIf { !it.loading }?.let { picker ->
            SetGroupsDialog(
                groups = state.groups.filter { it.tagId != -10L },
                initial = picker.selected,
                onDismiss = viewModel::dismissGroupPicker,
                onConfirm = { viewModel.saveGroupPicker(it) },
            )
        }

        groupActionTarget?.let { group ->
            GroupActionDialog(
                group = group,
                onRename = {
                    groupNameTarget = GroupNameTarget(group.tagId, group.name, "重命名分组")
                    groupActionTarget = null
                },
                onDelete = {
                    groupDeleteTarget = group
                    groupActionTarget = null
                },
                onDismiss = { groupActionTarget = null },
            )
        }

        groupNameTarget?.let { target ->
            GroupNameDialog(
                title = target.title,
                initial = target.initial,
                existing = state.groups
                    .filter { it.tagId != target.tagId }
                    .map { it.name },
                onDismiss = { groupNameTarget = null },
                onConfirm = { name ->
                    if (target.tagId == null) {
                        viewModel.createGroup(name)
                    } else {
                        viewModel.renameGroup(target.tagId, name)
                    }
                },
            )
        }

        groupDeleteTarget?.let { group ->
            ConfirmDialog(
                title = "删除分组「${group.name}」？",
                message = "组内 ${group.count} 位 UP 主将移回默认分组，不会取消关注。",
                confirmText = "删除",
                onConfirm = { viewModel.deleteGroup(group.tagId) },
                onDismiss = { groupDeleteTarget = null },
            )
        }
    }
}

private data class GroupNameTarget(
    val tagId: Long?,
    val initial: String,
    val title: String,
)

@Composable
private fun GroupActionDialog(
    group: RelationGroup,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(group.name, color = palette.textPrimary) },
        text = {
            Column {
                Text(
                    text = "重命名",
                    color = palette.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRename)
                        .padding(vertical = 12.dp),
                )
                Text(
                    text = "删除该分组",
                    color = palette.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDelete)
                        .padding(vertical = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        },
        containerColor = palette.surface,
        tonalElevation = 0.dp,
    )
}

@Composable
private fun RelationTopBar(
    title: String,
    tab: RelationTab,
    onBack: () -> Unit,
    onSelectTab: (RelationTab) -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(palette.surface)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrow(onClick = onBack, tint = palette.textPrimary)
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        RelationTabSwitch(tab = tab, onSelect = onSelectTab)
    }
}

@Composable
private fun RelationTabSwitch(tab: RelationTab, onSelect: (RelationTab) -> Unit) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(palette.surfaceAlt)
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(RelationTab.FOLLOWINGS, RelationTab.FANS).forEach { item ->
            val selected = item == tab
            Text(
                text = item.label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) palette.onAccent else palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) palette.pink else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 18.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun RelationSearchField(
    query: String,
    placeholder: String,
    onQueryChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchGlyph(modifier = Modifier.size(15.dp), color = palette.textSecondary)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChanged,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = TextStyle(fontSize = 13.sp, color = palette.textPrimary),
                cursorBrush = SolidColor(palette.pink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                text = "清除",
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        onQueryChanged("")
                        keyboard?.hide()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun RelationBody(
    state: RelationUiState,
    isSelf: Boolean,
    modifier: Modifier = Modifier,
    onSelectGroup: (RelationGroupSelection) -> Unit,
    onCreateGroup: () -> Unit,
    onGroupAction: (RelationGroup) -> Unit,
    groupBusy: Boolean,
    onRetry: () -> Unit,
    onRetryMore: () -> Unit,
    onLoadMore: () -> Unit,
    onFollow: (Long) -> Unit,
    onUnfollowClick: (RelationUser) -> Unit,
    onToggleSpecial: (Long) -> Unit,
    onSetGroups: (RelationUser) -> Unit,
    onOpenSpace: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val isFansPage = state.tab == RelationTab.FANS
    val grouped = isSelf && !isFansPage && state.selectedGroup.filter != RelationGroupFilter.ALL

    val followingsScroll = rememberLazyListState()
    val fansScroll = rememberLazyListState()
    val groupScroll = rememberLazyListState()
    val searchScroll = rememberLazyListState()

    val list = when {
        state.searching -> state.search
        grouped -> state.groupList
        isFansPage -> state.fans
        else -> state.followings
    }
    val scroll = when {
        state.searching -> searchScroll
        grouped -> groupScroll
        isFansPage -> fansScroll
        else -> followingsScroll
    }

    val entries: List<RelationGroupEntry> = if (isSelf && !isFansPage) {
        buildGroupEntries(
            groups = state.groups,
            followingsTotal = state.followings.total,
            whisperCount = state.whisperCount,
            whisperAvailable = state.whisperAvailable,
        )
    } else {
        emptyList()
    }

    val scopeHint: String? = when {
        !state.searching -> null
        isFansPage && state.fans.items.isEmpty() -> "粉丝列表尚未加载，暂时无法搜索"
        isFansPage -> "在已加载的 ${state.fans.items.size} 位粉丝中搜索，结果可能不完整"
        else -> "在全部关注中搜索"
    }
    val emptyText: String = when {
        state.searching -> "没有找到相关用户"
        state.selectedGroup.filter == RelationGroupFilter.WHISPER -> "还没有悄悄关注"
        grouped -> "该分组暂无成员"
        isFansPage -> if (isSelf) "还没有粉丝" else "暂无粉丝"
        else -> if (isSelf) "还没有关注任何人" else "暂无关注"
    }

    // 滚到接近底部加载下一页：搜索、分组、关注、粉丝各用各的列表状态
    LaunchedEffect(scroll, state.query, state.tab, state.selectedGroup, state.searchLocal) {
        snapshotFlow {
            val info = scroll.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, count) ->
                if (count > 0 && last >= count - 4) onLoadMore()
            }
    }

    // 切换分组 / 输入搜索词后回到列表顶部
    LaunchedEffect(state.selectedGroup) {
        if (grouped) groupScroll.scrollToItem(0)
    }
    LaunchedEffect(state.query) {
        if (state.query.isNotBlank()) searchScroll.scrollToItem(0)
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        when {
            wide && entries.isNotEmpty() -> {
                Row(Modifier.fillMaxSize()) {
                    GroupSidebar(
                        entries = entries,
                        selected = state.selectedGroup,
                        onSelect = onSelectGroup,
                        onCreateGroup = onCreateGroup,
                        onGroupAction = onGroupAction,
                        groupBusy = groupBusy,
                    )
                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(palette.divider),
                    )
                    RelationListArea(
                        state = state,
                        isSelf = isSelf,
                        isFansPage = isFansPage,
                        list = list,
                        scroll = scroll,
                        scopeHint = scopeHint,
                        emptyText = emptyText,
                        modifier = Modifier.weight(1f),
                        onRetry = onRetry,
                        onRetryMore = onRetryMore,
                        onFollow = onFollow,
                        onUnfollowClick = onUnfollowClick,
                        onToggleSpecial = onToggleSpecial,
                        onSetGroups = onSetGroups,
                        onOpenSpace = onOpenSpace,
                    )
                }
            }

            !wide && entries.isNotEmpty() -> {
                Column(Modifier.fillMaxSize()) {
                    GroupChips(
                        entries = entries,
                        selected = state.selectedGroup,
                        onSelect = onSelectGroup,
                        onCreateGroup = onCreateGroup,
                        onGroupAction = onGroupAction,
                        groupBusy = groupBusy,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.divider),
                    )
                    RelationListArea(
                        state = state,
                        isSelf = isSelf,
                        isFansPage = isFansPage,
                        list = list,
                        scroll = scroll,
                        scopeHint = scopeHint,
                        emptyText = emptyText,
                        modifier = Modifier.weight(1f),
                        onRetry = onRetry,
                        onRetryMore = onRetryMore,
                        onFollow = onFollow,
                        onUnfollowClick = onUnfollowClick,
                        onToggleSpecial = onToggleSpecial,
                        onSetGroups = onSetGroups,
                        onOpenSpace = onOpenSpace,
                    )
                }
            }

            else -> {
                RelationListArea(
                    state = state,
                    isSelf = isSelf,
                    isFansPage = isFansPage,
                    list = list,
                    scroll = scroll,
                    scopeHint = scopeHint,
                    emptyText = emptyText,
                    modifier = Modifier.fillMaxSize(),
                    onRetry = onRetry,
                    onRetryMore = onRetryMore,
                    onFollow = onFollow,
                    onUnfollowClick = onUnfollowClick,
                    onToggleSpecial = onToggleSpecial,
                    onSetGroups = onSetGroups,
                    onOpenSpace = onOpenSpace,
                )
            }
        }
    }
}

@Composable
private fun GroupSidebar(
    entries: List<RelationGroupEntry>,
    selected: RelationGroupSelection,
    onSelect: (RelationGroupSelection) -> Unit,
    onCreateGroup: () -> Unit,
    onGroupAction: (RelationGroup) -> Unit,
    groupBusy: Boolean,
) {
    val palette = LocalBiliPalette.current
    LazyColumn(
        modifier = Modifier
            .width(240.dp)
            .fillMaxHeight()
            .background(palette.surface)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "group-header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "关注分组",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (groupBusy) "处理中…" else "＋ 新建",
                    fontSize = 12.sp,
                    color = if (groupBusy) palette.textSecondary else palette.pink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = !groupBusy, onClick = onCreateGroup)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        items(entries) { entry ->
            val custom = entry.selection.filter == RelationGroupFilter.TAG &&
                entry.selection.tagId > 0
            GroupSidebarRow(
                entry = entry,
                selected = entry.selection == selected,
                onClick = { onSelect(entry.selection) },
                onManage = if (custom) {
                    {
                        onGroupAction(
                            RelationGroup(
                                tagId = entry.selection.tagId,
                                name = entry.name,
                                count = entry.count.toInt(),
                            ),
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun GroupSidebarRow(
    entry: RelationGroupEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onManage: (() -> Unit)?,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) palette.pink.copy(alpha = 0.10f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.name,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.pink else palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = entry.count.toString(),
            fontSize = 11.sp,
            color = if (selected) palette.pink else palette.textSecondary,
        )
        if (onManage != null) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = "⋯",
                fontSize = 14.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onManage)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupChips(
    entries: List<RelationGroupEntry>,
    selected: RelationGroupSelection,
    onSelect: (RelationGroupSelection) -> Unit,
    onCreateGroup: () -> Unit,
    onGroupAction: (RelationGroup) -> Unit,
    groupBusy: Boolean,
) {
    val palette = LocalBiliPalette.current
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface)
            .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries) { entry ->
            val active = entry.selection == selected
            val custom = entry.selection.filter == RelationGroupFilter.TAG && entry.selection.tagId > 0
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) palette.pink.copy(alpha = 0.12f) else palette.surfaceAlt)
                    .combinedClickable(
                        onClick = { onSelect(entry.selection) },
                        onLongClick = if (custom) {
                            {
                                onGroupAction(
                                    RelationGroup(
                                        tagId = entry.selection.tagId,
                                        name = entry.name,
                                        count = entry.count.toInt(),
                                    ),
                                )
                            }
                        } else {
                            null
                        },
                    )
                    .semantics {
                        contentDescription = buildString {
                            append(entry.name)
                            append("，")
                            append(entry.count)
                            append(" 人")
                            if (custom) append("，长按管理")
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = entry.name,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.pink else palette.textPrimary,
                    maxLines = 1,
                )
                if (active && custom) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "⋯",
                        fontSize = 12.sp,
                        color = palette.pink,
                        modifier = Modifier.clickable {
                            onGroupAction(
                                RelationGroup(
                                    tagId = entry.selection.tagId,
                                    name = entry.name,
                                    count = entry.count.toInt(),
                                ),
                            )
                        },
                    )
                }
            }
        }
        item(key = "group-create") {
            Text(
                text = if (groupBusy) "处理中…" else "＋ 新建",
                fontSize = 12.sp,
                color = if (groupBusy) palette.textSecondary else palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = !groupBusy, onClick = onCreateGroup)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun RelationListArea(
    state: RelationUiState,
    isSelf: Boolean,
    isFansPage: Boolean,
    list: RelationListState,
    scroll: LazyListState,
    scopeHint: String?,
    emptyText: String,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
    onRetryMore: () -> Unit,
    onFollow: (Long) -> Unit,
    onUnfollowClick: (RelationUser) -> Unit,
    onToggleSpecial: (Long) -> Unit,
    onSetGroups: (RelationUser) -> Unit,
    onOpenSpace: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    Column(modifier.fillMaxSize()) {
        if (isSelf && isFansPage) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "全部粉丝",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatCount(state.fans.total),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
        }
        RelationList(
            list = list,
            isSelf = isSelf,
            isFansPage = isFansPage,
            viewerMid = state.viewerMid,
            viewerRelation = state.viewerRelation,
            busyMids = state.busyMids,
            specialMids = state.specialMids,
            specialBusy = state.specialBusy,
            scroll = scroll,
            scopeHint = scopeHint,
            emptyText = emptyText,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onRetry = onRetry,
            onRetryMore = onRetryMore,
            onFollow = onFollow,
            onUnfollowClick = onUnfollowClick,
            onToggleSpecial = onToggleSpecial,
            onSetGroups = onSetGroups,
            onOpenSpace = onOpenSpace,
        )
    }
}

@Composable
private fun RelationList(
    list: RelationListState,
    isSelf: Boolean,
    isFansPage: Boolean,
    viewerMid: Long,
    viewerRelation: Map<Long, Int>,
    busyMids: Set<Long>,
    specialMids: Set<Long>,
    specialBusy: Long?,
    scroll: LazyListState,
    scopeHint: String?,
    emptyText: String,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
    onRetryMore: () -> Unit,
    onFollow: (Long) -> Unit,
    onUnfollowClick: (RelationUser) -> Unit,
    onToggleSpecial: (Long) -> Unit,
    onSetGroups: (RelationUser) -> Unit,
    onOpenSpace: (Long, String) -> Unit,
) {
    val palette = LocalBiliPalette.current
    val type = if (isFansPage) RELATION_TYPE_FANS else RELATION_TYPE_FOLLOWINGS

    Box(modifier.background(palette.surface)) {
        when {
            list.items.isEmpty() && list.loading -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.pink, strokeWidth = 2.5.dp)
            }

            list.items.isEmpty() && list.error != null -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ErrorView(
                    message = list.error,
                    onRetry = if (list.errorRetryable) onRetry else null,
                )
            }

            list.items.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emptyText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            else -> LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (scopeHint != null) {
                    item(key = "search-scope") {
                        Text(
                            text = scopeHint,
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        )
                    }
                }
                items(list.items, key = { user -> "user-${user.mid}" }) { user ->
                    RelationRow(
                        user = user,
                        attribute = displayedAttribute(user, isSelf, viewerMid, viewerRelation),
                        isOwnFansPage = isSelf && isFansPage,
                        busy = user.mid in busyMids,
                        onOpen = { onOpenSpace(user.mid, user.name) },
                        onFollow = { onFollow(user.mid) },
                        onUnfollowClick = { onUnfollowClick(user) },
                        isSpecial = user.mid in specialMids,
                        specialBusy = specialBusy == user.mid,
                        showSpecial = isSelf && !isFansPage,
                        onToggleSpecial = { onToggleSpecial(user.mid) },
                        onSetGroups = { onSetGroups(user) },
                    )
                }
                item(key = "footer") {
                    RelationListFooter(
                        list = list,
                        type = type,
                        onRetry = onRetryMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun RelationListFooter(
    list: RelationListState,
    type: String,
    onRetry: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            list.loadingMore -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = palette.pink,
                strokeWidth = 2.dp,
            )

            list.error != null && list.items.isNotEmpty() -> Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = list.error.orEmpty(),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                if (list.errorRetryable) {
                    Text(
                        text = "重试",
                        fontSize = 12.sp,
                        color = palette.pink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onRetry() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            list.limitAt != null -> Text(
                text = pageLimitText(type, list.limitAt ?: 0),
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun RelationRow(
    user: RelationUser,
    attribute: Int?,
    isOwnFansPage: Boolean,
    busy: Boolean,
    onOpen: () -> Unit,
    onFollow: () -> Unit,
    onUnfollowClick: () -> Unit,
    isSpecial: Boolean,
    specialBusy: Boolean,
    showSpecial: Boolean,
    onToggleSpecial: () -> Unit,
    onSetGroups: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val action = relationAction(attribute)
    val label = relationActionLabel(action, isOwnFansPage)
    var menuOpen by remember(user.mid) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = user.face,
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(palette.surfaceAlt),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = user.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (user.vip) palette.pink else palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (user.official.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "认证",
                        fontSize = 10.sp,
                        color = palette.blue,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.blue.copy(alpha = 0.12f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            if (user.sign.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = user.sign,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (label != null) {
            Box {
                RelationActionButton(
                    label = label,
                    filled = action == RelationAction.FOLLOW,
                    busy = busy,
                    onClick = {
                        if (action == RelationAction.FOLLOW) {
                            onFollow()
                        } else {
                            menuOpen = true
                        }
                    },
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    if (showSpecial) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (specialBusy) "处理中…" else specialActionLabel(isSpecial),
                                    fontSize = 13.sp,
                                    color = palette.textPrimary,
                                )
                            },
                            enabled = !specialBusy,
                            onClick = {
                                menuOpen = false
                                onToggleSpecial()
                            },
                        )
                    }
                    if (showSpecial) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "设置分组",
                                    fontSize = 13.sp,
                                    color = palette.textPrimary,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onSetGroups()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "取消关注",
                                fontSize = 13.sp,
                                color = palette.danger,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onUnfollowClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RelationActionButton(
    label: String,
    filled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Box(
        modifier = Modifier
            .height(30.dp)
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) palette.pink else palette.surfaceAlt)
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = if (filled) palette.onAccent else palette.textSecondary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = label,
                fontSize = 12.sp,
                color = if (filled) palette.onAccent else palette.textSecondary,
                maxLines = 1,
            )
        }
    }
}
