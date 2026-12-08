package com.openbili.pad.ui.relation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.RelationGroup
import com.openbili.pad.data.model.RelationPage
import com.openbili.pad.data.model.RelationUser
import com.openbili.pad.data.network.Errors
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.data.repo.RelationException
import com.openbili.pad.util.RequestGate
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 关注 / 粉丝列表的一页状态 */
data class RelationListState(
    val items: List<RelationUser> = emptyList(),
    val total: Long = 0L,
    /** 第一页未加载时为 0；加载后记录最后一页页码 */
    val page: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** 隐私错误为 false，ErrorView 不显示重试 */
    val errorRetryable: Boolean = true,
    val listEnd: Boolean = false,
    /** 服务端只开放前 N 位时记录 N，用于底部文案 */
    val limitAt: Int? = null,
)

/** 设置分组对话框：selected 只含自定义分组，空集表示仅默认分组 */
data class GroupPickerState(
    val user: RelationUser,
    val selected: Set<Long> = emptySet(),
    val loading: Boolean = true,
    val busy: Boolean = false,
)

data class RelationUiState(    val tab: RelationTab,
    val followings: RelationListState = RelationListState(),
    val fans: RelationListState = RelationListState(),
    val groups: List<RelationGroup> = emptyList(),
    val groupsLoading: Boolean = false,
    val groupsLoaded: Boolean = false,
    val whisperAvailable: Boolean = false,
    val whisperCount: Long = 0L,
    val selectedGroup: RelationGroupSelection = RelationGroupSelection(),
    val groupList: RelationListState = RelationListState(),
    val query: String = "",
    val search: RelationListState = RelationListState(),
    /** 粉丝页没有服务端搜索，标记当前结果来自本地过滤 */
    val searchLocal: Boolean = false,
    val busyMids: Set<Long> = emptySet(),
    val toast: String? = null,
    /** P8 分组写操作进行中：新建 / 重命名 / 删除 */
    val groupBusy: Boolean = false,
    /** 分组接口首次加载失败 */
    val groupsError: String? = null,
    /** 他人列表：当前登录用户与列表里各用户的关系；自己的列表不用 */
    val viewerRelation: Map<Long, Int> = emptyMap(),
    /** 当前登录用户 mid；列表中出现自己时不显示按钮 */
    val viewerMid: Long = 0L,
    /** 自己的特别关注 mid 集合；只在关注页用于切换菜单文案 */
    val specialMids: Set<Long> = emptySet(),
    /** 正在切换特别关注的 mid */
    val specialBusy: Long? = null,
    /** 正在编辑某人的分组 */
    val groupPicker: GroupPickerState? = null,
) {
    val searching: Boolean get() = query.isNotBlank()
    val isFansTab: Boolean get() = tab == RelationTab.FANS
}

/**
 * 关注 / 粉丝列表。
 *
 * 两个列表各自持有分页状态，切 tab 不重建、不重拉；自己的关注页额外有分组栏。
 * 他人列表复用同一套接口，但只读（没有分组、没有搜索、不能管理分组）。
 */
class RelationViewModel(
    private val mid: Long,
    private val type: String,
    private val isSelf: Boolean,
    private val viewerMid: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val api = repository.relationApi

    private val _state = MutableStateFlow(
        RelationUiState(tab = RelationTab.fromType(type), viewerMid = viewerMid),
    )
    val state: StateFlow<RelationUiState> = _state.asStateFlow()

    private val followingsGate = RequestGate()
    private val fansGate = RequestGate()
    private val groupsGate = RequestGate()
    private val groupListGate = RequestGate()
    private val searchGate = RequestGate()

    private var searchJob: Job? = null

    /** groups 接口只在进入自己的关注页时请求一次，失败也不反复重试 */
    private var groupsRequested = false
    private val pendingOps = mutableListOf<PendingGroupOp>()

    /** 确定关注了我的人：自己列表里属性 6 的用户 + 粉丝页整页 */
    private val knownFans = HashSet<Long>()

    /** x/relation/whispers 第一页；选中「悄悄关注」时直接复用，省一次请求 */
    private var whisperFirstPage: RelationPage? = null

    /** 特别关注列表只拉一次 */
    private var specialRequested = false

    init {
        val initialTab = RelationTab.fromType(type)
        loadList(initialTab, reset = true)
        if (isSelf && initialTab == RelationTab.FOLLOWINGS) loadGroups()
        if (isSelf) loadSpecial()
    }

    // ---------------------------------------------------------------- tab / 分组

    fun selectTab(tab: RelationTab) {
        val current = _state.value
        if (current.tab == tab) return
        // 切 tab 时搜索词作废，但两个列表的分页状态原样保留
        searchJob?.cancel()
        searchGate.invalidate()
        _state.value = current.copy(
            tab = tab,
            query = "",
            search = RelationListState(),
            searchLocal = false,
            selectedGroup = RelationGroupSelection(),
            groupList = RelationListState(),
        )
        val list = if (tab == RelationTab.FOLLOWINGS) _state.value.followings else _state.value.fans
        if (list.page == 0 && !list.loading && list.error == null) loadList(tab, reset = true)
        if (isSelf && tab == RelationTab.FOLLOWINGS && !_state.value.groupsLoaded) loadGroups()
    }

    fun selectGroup(selection: RelationGroupSelection) {
        if (!isSelf) return
        val current = _state.value
        if (current.tab != RelationTab.FOLLOWINGS || current.selectedGroup == selection) return
        searchJob?.cancel()
        searchGate.invalidate()
        _state.value = current.copy(
            selectedGroup = selection,
            query = "",
            search = RelationListState(),
            searchLocal = false,
        )
        when (selection.filter) {
            RelationGroupFilter.ALL -> {
                groupListGate.invalidate()
                _state.value = _state.value.copy(groupList = RelationListState())
                if (_state.value.followings.page == 0 &&
                    !_state.value.followings.loading &&
                    _state.value.followings.error == null
                ) {
                    loadList(RelationTab.FOLLOWINGS, reset = true)
                }
            }
            RelationGroupFilter.WHISPER -> openGroup(selection, whisperFirstPage)
            RelationGroupFilter.TAG -> openGroup(selection, null)
        }
    }

    private fun openGroup(selection: RelationGroupSelection, cached: RelationPage?) {
        // 旧分组的响应一律作废，避免切组后闪回上一组的人
        groupListGate.invalidate()
        val page = if (selection.filter == RelationGroupFilter.WHISPER) cached else null
        if (page != null) {
            whisperFirstPage = null
            _state.value = _state.value.copy(
                groupList = mergePage(
                    current = RelationListState(),
                    page = page,
                    pageNo = 1,
                    pageSize = GROUP_PAGE_SIZE,
                    reset = true,
                ),
            )
        } else {
            _state.value = _state.value.copy(groupList = RelationListState())
            loadGroupPage(selection, 1, reset = true)
        }
    }

    // ---------------------------------------------------------------- P8 分组写操作

    fun createGroup(name: String) {
        val trimmed = name.trim()
        if (!isSelf || _state.value.groupBusy) return
        _state.value = _state.value.copy(groupBusy = true)
        viewModelScope.launch {
            val result = runCatchingCancellable { api.createGroup(trimmed) }
            _state.value = _state.value.copy(groupBusy = false)
            val tagId = result.getOrNull()
            val error = result.exceptionOrNull()
            if (tagId == null || error != null) {
                toast(Errors.friendly(error ?: RelationException(-1, "新建分组失败")))
            } else {
                // tags 接口有缓存延迟，先本地插入再静默重拉
                _state.value = _state.value.copy(
                    groups = _state.value.groups + RelationGroup(tagId, trimmed, 0),
                )
                pendingOps += PendingGroupOp.Create(tagId, trimmed)
                refreshGroups()
            }
        }
    }

    fun renameGroup(tagId: Long, name: String) {
        val trimmed = name.trim()
        if (!isSelf || _state.value.groupBusy) return
        _state.value = _state.value.copy(groupBusy = true)
        viewModelScope.launch {
            val result = runCatchingCancellable { api.renameGroup(tagId, trimmed) }
            _state.value = _state.value.copy(groupBusy = false)
            val error = result.exceptionOrNull()
            if (error != null) {
                toast(Errors.friendly(error))
            } else {
                _state.value = _state.value.copy(
                    groups = _state.value.groups.map {
                        if (it.tagId == tagId) it.copy(name = trimmed) else it
                    },
                )
                pendingOps += PendingGroupOp.Rename(tagId, trimmed)
                refreshGroups()
            }
        }
    }

    fun deleteGroup(tagId: Long) {
        if (!isSelf || _state.value.groupBusy) return
        _state.value = _state.value.copy(groupBusy = true)
        viewModelScope.launch {
            val result = runCatchingCancellable { api.deleteGroup(tagId) }
            _state.value = _state.value.copy(groupBusy = false)
            val error = result.exceptionOrNull()
            if (error != null) {
                toast(Errors.friendly(error))
            } else {
                _state.value = _state.value.copy(
                    groups = _state.value.groups.filterNot { it.tagId == tagId },
                )
                if (_state.value.selectedGroup.tagId == tagId) {
                    selectGroup(RelationGroupSelection())
                }
                pendingOps += PendingGroupOp.Delete(tagId)
                refreshGroups()
            }
        }
    }

    /** 写操作成功后静默重拉分组数量，以服务端为准；未确认的乐观变更最多再重拉一次 */
    private fun refreshGroups(attempt: Int = 0) {
        // tags 接口有缓存延迟：立刻重拉会拿到旧列表，把本地乐观变更覆盖回去
        viewModelScope.launch {
            delay(if (attempt == 0) 1500 else 3000)
            groupsRequested = false
            loadGroups(onLoaded = { stillPending ->
                if (stillPending && attempt == 0) refreshGroups(1)
            })
        }
    }

    fun retryGroups() {
        if (!isSelf || _state.value.groupsLoading) return
        groupsRequested = false
        _state.value = _state.value.copy(groupsError = null)
        loadGroups()
    }

    private fun loadGroups(onLoaded: (Boolean) -> Unit = {}) {
        if (!isSelf || groupsRequested) return
        groupsRequested = true
        val token = groupsGate.next()
        _state.value = _state.value.copy(groupsLoading = true, groupsError = null)
        viewModelScope.launch {
            val groupsResult = runCatchingCancellable { api.groups() }
            if (!groupsGate.isCurrent(token)) return@launch
            val whisperResult = runCatchingCancellable { api.whispers(1, GROUP_PAGE_SIZE) }
            if (!groupsGate.isCurrent(token)) return@launch

            val serverGroups = groupsResult.getOrNull()
            val (mergedGroups, stillPending) = if (serverGroups == null) {
                _state.value.groups to pendingOps.toList()
            } else {
                applyPending(serverGroups, pendingOps.toList())
            }
            if (serverGroups != null) {
                pendingOps.clear()
                pendingOps += stillPending
            }
            val whisper = whisperResult.getOrNull()
            val whisperCount = whisper?.let { maxOf(it.total, it.items.size.toLong()) } ?: 0L
            whisperFirstPage = whisper?.takeIf { it.items.isNotEmpty() }
            _state.value = _state.value.copy(
                groups = mergedGroups,
                groupsLoading = false,
                groupsLoaded = serverGroups != null,
                // 接口不可用（或没有悄悄关注）时隐藏入口，避免出现永远为空的分组
                whisperAvailable = whisper != null && whisperCount > 0,
                whisperCount = whisperCount,
            )
            groupsResult.exceptionOrNull()?.let { error ->
                groupsRequested = false
                _state.value = _state.value.copy(
                    groupsLoading = false,
                    groupsError = Errors.friendly(error),
                )
            }
            if (serverGroups != null) onLoaded(stillPending.isNotEmpty())
        }
    }

    // ---------------------------------------------------------------- 列表分页

    private fun loadList(tab: RelationTab, reset: Boolean) {
        val current = if (tab == RelationTab.FOLLOWINGS) _state.value.followings else _state.value.fans
        if (reset) {
            if (current.loading) return
        } else if (current.loading || current.loadingMore || current.listEnd || current.page == 0) {
            return
        }
        val pageNo = if (reset) 1 else current.page + 1
        val pageSize = if (tab == RelationTab.FOLLOWINGS) FOLLOWINGS_PAGE_SIZE else FANS_PAGE_SIZE
        val gate = if (tab == RelationTab.FOLLOWINGS) followingsGate else fansGate
        val token = gate.next()
        updateList(tab) {
            it.copy(
                loading = reset,
                loadingMore = !reset,
                error = null,
                errorRetryable = true,
            )
        }
        viewModelScope.launch {
            val result = runCatchingCancellable {
                if (tab == RelationTab.FOLLOWINGS) {
                    api.followings(mid, pageNo, FOLLOWINGS_PAGE_SIZE)
                } else {
                    api.fans(mid, pageNo, FANS_PAGE_SIZE)
                }
            }
            if (!gate.isCurrent(token)) return@launch
            result.fold(
                onSuccess = { page ->
                    updateList(tab) { list -> mergePage(list, page, pageNo, pageSize, reset) }
                    if (tab == RelationTab.FANS) {
                        if (isSelf) knownFans += page.items.map { it.mid }
                        if (isSelf && _state.value.searchLocal && _state.value.query.isNotBlank()) {
                            refilterFans()
                        }
                    } else {
                        page.items.filter { it.attribute == 6 }.forEach { knownFans += it.mid }
                    }
                    fetchViewerRelations(page.items)
                },
                onFailure = { error -> failList(tab, error) },
            )
        }
    }

    private fun loadGroupPage(selection: RelationGroupSelection, pageNo: Int, reset: Boolean) {
        val current = _state.value.groupList
        if (reset) {
            if (current.loading) return
        } else if (current.loading || current.loadingMore || current.listEnd || current.page == 0) {
            return
        }
        val token = groupListGate.next()
        val tagId = selection.tagId
        val tagTotal = _state.value.groups.firstOrNull { it.tagId == tagId }?.count?.toLong() ?: 0L
        _state.value = _state.value.copy(
            groupList = if (reset) {
                RelationListState(loading = true)
            } else {
                current.copy(loadingMore = true, error = null, errorRetryable = true)
            },
        )
        viewModelScope.launch {
            val result = runCatchingCancellable {
                if (selection.filter == RelationGroupFilter.WHISPER) {
                    api.whispers(pageNo, GROUP_PAGE_SIZE)
                } else {
                    RelationPage(
                        items = api.groupMembers(mid, tagId, pageNo, GROUP_PAGE_SIZE),
                        total = tagTotal,
                    )
                }
            }
            if (!groupListGate.isCurrent(token)) return@launch
            result.fold(
                onSuccess = { page ->
                    _state.value = _state.value.copy(
                        groupList = mergePage(_state.value.groupList, page, pageNo, GROUP_PAGE_SIZE, reset),
                    )
                },
                onFailure = { error ->
                    val code = (error as? RelationException)?.code
                    val message = if (code != null) {
                        relationErrorMessage(code, error.message, fansPage = false)
                    } else {
                        Errors.friendly(error)
                    }
                    val retryable = code == null || isPrivacyRetryable(code)
                    _state.value = _state.value.copy(
                        groupList = _state.value.groupList.copy(
                            loading = false,
                            loadingMore = false,
                            error = message,
                            errorRetryable = retryable,
                        ),
                    )
                },
            )
        }
    }

    /** 加载更多：同一时间只允许一个在途请求，搜索 / 分组 / 两个列表各自判断 */
    fun loadMore() {
        val s = _state.value
        if (s.searching) {
            if (!isSelf || s.tab != RelationTab.FOLLOWINGS || s.searchLocal) return
            val list = s.search
            if (!canLoadMore(list)) return
            val token = searchGate.next()
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                requestSearch(s.query.trim(), list.page + 1, reset = false, token = token)
            }
            return
        }
        val grouped = isSelf &&
            s.tab == RelationTab.FOLLOWINGS &&
            s.selectedGroup.filter != RelationGroupFilter.ALL
        val list = when {
            grouped -> s.groupList
            s.tab == RelationTab.FANS -> s.fans
            else -> s.followings
        }
        if (!canLoadMore(list)) return
        if (grouped) {
            loadGroupPage(s.selectedGroup, list.page + 1, reset = false)
        } else {
            loadList(s.tab, reset = false)
        }
    }

    fun retry() {
        val s = _state.value
        if (s.searching) {
            if (!isSelf || s.tab != RelationTab.FOLLOWINGS) return
            val token = searchGate.next()
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                requestSearch(s.query.trim(), 1, reset = true, token = token)
            }
            return
        }
        val grouped = isSelf &&
            s.tab == RelationTab.FOLLOWINGS &&
            s.selectedGroup.filter != RelationGroupFilter.ALL
        if (grouped) {
            loadGroupPage(s.selectedGroup, 1, reset = true)
        } else {
            loadList(s.tab, reset = true)
        }
    }

    /** 底部「重试」：只清掉当前列表的错误再拉下一页，不回到第一页 */
    fun retryMore() {
        val s = _state.value
        val grouped = isSelf && s.tab == RelationTab.FOLLOWINGS &&
            s.selectedGroup.filter != RelationGroupFilter.ALL
        when {
            s.searching -> _state.value = s.copy(search = s.search.copy(error = null))
            grouped -> _state.value = s.copy(groupList = s.groupList.copy(error = null))
            else -> updateList(s.tab) { it.copy(error = null) }
        }
        loadMore()
    }

    // ---------------------------------------------------------------- 搜索

    fun onQueryChanged(text: String) {
        if (!isSelf) return
        val query = text
        val trimmed = query.trim()
        searchJob?.cancel()
        if (trimmed.isBlank()) {
            searchGate.invalidate()
            _state.value = _state.value.copy(
                query = "",
                search = RelationListState(),
                searchLocal = false,
            )
            return
        }
        if (_state.value.tab == RelationTab.FANS) {
            // 粉丝接口没有服务端搜索：只在已经加载出来的粉丝里过滤，范围如实写在顶部
            searchGate.invalidate()
            val filtered = _state.value.fans.items.filter {
                it.name.contains(trimmed, ignoreCase = true)
            }
            _state.value = _state.value.copy(
                query = query,
                searchLocal = true,
                search = RelationListState(
                    items = filtered,
                    total = filtered.size.toLong(),
                    page = 1,
                    listEnd = true,
                ),
            )
            return
        }
        _state.value = _state.value.copy(
            query = query,
            searchLocal = false,
            search = RelationListState(loading = true),
        )
        val token = searchGate.next()
        searchJob = viewModelScope.launch {
            delay(searchDebounceMs)
            requestSearch(trimmed, 1, reset = true, token = token)
        }
    }

    private suspend fun requestSearch(query: String, pageNo: Int, reset: Boolean, token: Int) {
        if (!searchGate.isCurrent(token)) return
        _state.value = _state.value.copy(
            search = _state.value.search.copy(
                loading = reset,
                loadingMore = !reset,
                error = null,
                errorRetryable = true,
            ),
        )
        val result = runCatchingCancellable {
            api.searchFollowings(mid, query, pageNo, SEARCH_PAGE_SIZE)
        }
        if (!searchGate.isCurrent(token)) return
        if (_state.value.query.trim() != query) return
        result.fold(
            onSuccess = { page ->
                _state.value = _state.value.copy(
                    search = mergePage(
                        current = _state.value.search,
                        page = page,
                        pageNo = pageNo,
                        pageSize = SEARCH_PAGE_SIZE,
                        reset = reset,
                    ),
                )
            },
            onFailure = { error ->
                val code = (error as? RelationException)?.code
                val message = if (code != null) {
                    relationErrorMessage(code, error.message, fansPage = false)
                } else {
                    Errors.friendly(error)
                }
                val retryable = code == null || isPrivacyRetryable(code)
                _state.value = _state.value.copy(
                    search = _state.value.search.copy(
                        loading = false,
                        loadingMore = false,
                        error = message,
                        errorRetryable = retryable,
                    ),
                )
            },
        )
    }

    // ---------------------------------------------------------------- 关注 / 取消关注

    /** 关注：先乐观更新，失败回滚。互粉用户取关后再关注仍显示「互相关注」 */
    fun follow(targetMid: Long) {
        if (targetMid <= 0 || targetMid in _state.value.busyMids) return
        val previousAttribute = attributeOf(targetMid)
        val nextAttribute = attributeAfterFollow(targetMid in knownFans || previousAttribute == 6)
        if (nextAttribute == 6) knownFans += targetMid
        setBusy(targetMid, true)
        applyAttribute(targetMid, nextAttribute)
        viewModelScope.launch {
            val result = runCatchingCancellable { repository.modifyRelation(targetMid, true) }
            setBusy(targetMid, false)
            result.onFailure { error ->
                applyAttribute(targetMid, previousAttribute)
                toast("关注失败：${Errors.friendly(error)}")
            }
        }
    }

    /**
     * 取消关注：乐观改成「未关注」，但不立刻从列表移除（重新关注的操作位还在），失败回滚。
     */
    fun unfollow(targetMid: Long) {
        if (targetMid <= 0 || targetMid in _state.value.busyMids) return
        val previousAttribute = attributeOf(targetMid)
        setBusy(targetMid, true)
        applyAttribute(targetMid, 0)
        viewModelScope.launch {
            val result = runCatchingCancellable { repository.modifyRelation(targetMid, false) }
            setBusy(targetMid, false)
            result.onFailure { error ->
                applyAttribute(targetMid, previousAttribute)
                toast("取消关注失败：${Errors.friendly(error)}")
            }
        }
    }

    /**
     * 自己的关注页：点到某个 UP 的「取消关注」菜单时，尝试设置/取消特别关注。
     */
    fun toggleSpecial(targetMid: Long) {
        if (!isSelf || targetMid <= 0 || _state.value.specialBusy != null) return
        val wasSpecial = targetMid in _state.value.specialMids
        val next = !wasSpecial
        _state.value = _state.value.copy(
            specialBusy = targetMid,
            specialMids = if (next) _state.value.specialMids + targetMid else _state.value.specialMids - targetMid,
        )
        viewModelScope.launch {
            val result = runCatchingCancellable { api.setSpecial(targetMid, next) }
            result.onFailure { error ->
                _state.value = _state.value.copy(
                    specialMids = if (wasSpecial) {
                        _state.value.specialMids + targetMid
                    } else {
                        _state.value.specialMids - targetMid
                    },
                    specialBusy = null,
                    toast = "设置特别关注失败：${Errors.friendly(error)}",
                )
            }.onSuccess {
                _state.value = _state.value.copy(
                    specialBusy = null,
                    toast = if (next) "已设为特别关注" else "已取消特别关注",
                )
            }
        }
    }

    private fun loadSpecial() {
        if (specialRequested) return
        specialRequested = true
        viewModelScope.launch {
            runCatchingCancellable { api.specialMids() }
                .onSuccess { mids -> _state.value = _state.value.copy(specialMids = mids) }
                .onFailure { specialRequested = false }
        }
    }

    /** 自己的关注页：打开「设置分组」，预选该 UP 当前所在的自定义分组 */
    fun openGroupPicker(user: RelationUser) {
        if (!isSelf) return
        _state.value = _state.value.copy(groupPicker = GroupPickerState(user = user, loading = true))
        viewModelScope.launch {
            val result = runCatchingCancellable { api.userTags(user.mid) }
            val picker = _state.value.groupPicker ?: return@launch
            if (picker.user.mid != user.mid) return@launch
            result.onSuccess { tags ->
                _state.value = _state.value.copy(
                    groupPicker = picker.copy(
                        selected = tags.keys.filter { it > 0 }.toSet(),
                        loading = false,
                    ),
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    groupPicker = null,
                    toast = "读取分组失败：${Errors.friendly(error)}",
                )
            }
        }
    }

    fun dismissGroupPicker() {
        if (_state.value.groupPicker?.busy == true) return
        _state.value = _state.value.copy(groupPicker = null)
    }

    fun saveGroupPicker(selected: Set<Long>) {
        val picker = _state.value.groupPicker ?: return
        if (picker.busy) return
        _state.value = _state.value.copy(groupPicker = picker.copy(busy = true))
        viewModelScope.launch {
            val result = runCatchingCancellable { api.setUserGroups(picker.user.mid, selected.toList()) }
            result.onSuccess {
                _state.value = _state.value.copy(groupPicker = null, toast = "分组已更新")
                groupsRequested = false
                loadGroups()
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    groupPicker = _state.value.groupPicker?.copy(busy = false),
                    toast = "设置分组失败：${Errors.friendly(error)}",
                )
            }
        }
    }

    fun consumeToast() {
        if (_state.value.toast != null) _state.value = _state.value.copy(toast = null)
    }

    // ---------------------------------------------------------------- 内部工具

    private fun updateList(tab: RelationTab, transform: (RelationListState) -> RelationListState) {
        val s = _state.value
        _state.value = when (tab) {
            RelationTab.FOLLOWINGS -> s.copy(followings = transform(s.followings))
            RelationTab.FANS -> s.copy(fans = transform(s.fans))
        }
    }

    private fun failList(tab: RelationTab, error: Throwable) {
        val code = (error as? RelationException)?.code
        val message = if (code != null) {
            relationErrorMessage(code, error.message, fansPage = tab == RelationTab.FANS)
        } else {
            Errors.friendly(error)
        }
        val retryable = code == null || isPrivacyRetryable(code)
        updateList(tab) { list ->
            list.copy(
                loading = false,
                loadingMore = false,
                error = message,
                errorRetryable = retryable,
            )
        }
    }

    private fun applyAttribute(targetMid: Long, attribute: Int) {
        if (!isSelf) {
            // 他人列表：只改「我」与对方的关系，不动列表主人维护的 attribute
            _state.value = _state.value.copy(
                viewerRelation = _state.value.viewerRelation + (targetMid to attribute),
            )
            return
        }
        val s = _state.value
        _state.value = s.copy(
            followings = s.followings.copy(items = s.followings.items.withAttribute(targetMid, attribute)),
            fans = s.fans.copy(items = s.fans.items.withAttribute(targetMid, attribute)),
            groupList = s.groupList.copy(items = s.groupList.items.withAttribute(targetMid, attribute)),
            search = s.search.copy(items = s.search.items.withAttribute(targetMid, attribute)),
        )
    }

    private fun attributeOf(targetMid: Long): Int {
        if (!isSelf) return _state.value.viewerRelation[targetMid] ?: 0
        val s = _state.value
        return sequenceOf(s.followings.items, s.fans.items, s.groupList.items, s.search.items)
            .flatten()
            .firstOrNull { it.mid == targetMid }
            ?.attribute ?: 0
    }

    /** 他人列表：批量查当前登录用户与这一页用户的关系；查不到记 -1，避免反复请求 */
    private fun fetchViewerRelations(users: List<RelationUser>) {
        if (isSelf || viewerMid <= 0) return
        val known = _state.value.viewerRelation.keys
        val fids = users.map { it.mid }.filter { it > 0 && it !in known }
        if (fids.isEmpty()) return
        viewModelScope.launch {
            val map = api.viewerRelations(fids)
            // relations 只返回有关联的 mid；缺失表示未关注（0），不能当作未知隐藏按钮
            val filled = fids.associateWith { map[it] ?: 0 }
            _state.value = _state.value.copy(
                viewerRelation = _state.value.viewerRelation + filled,
            )
        }
    }

    /** 粉丝本地搜索：加载更多粉丝后按当前关键词重新过滤 */
    private fun refilterFans() {
        val s = _state.value
        val trimmed = s.query.trim()
        if (trimmed.isBlank()) return
        val filtered = s.fans.items.filter { it.name.contains(trimmed, ignoreCase = true) }
        _state.value = s.copy(
            searchLocal = true,
            search = RelationListState(
                items = filtered,
                total = filtered.size.toLong(),
                page = 1,
                listEnd = true,
            ),
        )
    }

    private fun setBusy(targetMid: Long, busy: Boolean) {
        val busyMids = _state.value.busyMids
        _state.value = _state.value.copy(
            busyMids = if (busy) busyMids + targetMid else busyMids - targetMid,
        )
    }

    private fun toast(message: String) {
        _state.value = _state.value.copy(toast = message)
    }

    companion object {
        private const val FOLLOWINGS_PAGE_SIZE = 50
        private const val FANS_PAGE_SIZE = 20
        private const val GROUP_PAGE_SIZE = 20
        private const val SEARCH_PAGE_SIZE = 20

        fun factory(mid: Long, type: String, isSelf: Boolean): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    RelationViewModel(
                        mid = mid,
                        type = type,
                        isSelf = isSelf,
                        viewerMid = AppContainer.authRepository.account.value?.mid ?: 0L,
                        repository = AppContainer.repository,
                    )
                }
            }
    }
}

/** 合并一页数据：按 mid 去重、保留顺序，并算出是否到底 / 是否被可见页数截断 */
private fun mergePage(
    current: RelationListState,
    page: RelationPage,
    pageNo: Int,
    pageSize: Int,
    reset: Boolean,
): RelationListState {
    val items = if (reset) page.items else mergeRelationUsers(current.items, page.items)
    val declaredTotal = page.total
    val total = if (declaredTotal > 0) maxOf(declaredTotal, items.size.toLong()) else items.size.toLong()
    val rawCount = page.items.size
    val shortPage = rawCount in 1 until pageSize
    val end = rawCount == 0 || shortPage || (declaredTotal > 0 && items.size.toLong() >= total)
    val limit = items.size.takeIf {
        items.isNotEmpty() && declaredTotal > items.size && (rawCount == 0 || shortPage)
    }
    return current.copy(
        items = items,
        total = total,
        page = pageNo,
        loading = false,
        loadingMore = false,
        error = null,
        errorRetryable = true,
        listEnd = end,
        limitAt = limit,
    )
}

private fun List<RelationUser>.withAttribute(targetMid: Long, attribute: Int): List<RelationUser> =
    map { if (it.mid == targetMid) it.copy(attribute = attribute) else it }
