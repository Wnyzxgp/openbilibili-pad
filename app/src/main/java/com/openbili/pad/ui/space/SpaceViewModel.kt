package com.openbili.pad.ui.space

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.SpaceSeason
import com.openbili.pad.data.model.SpaceUser
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.data.repo.mergeDynamicPage
import com.openbili.pad.util.RequestGate
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SpaceState(
    val loading: Boolean = true,
    val error: String? = null,
    val user: SpaceUser = SpaceUser(),
    val videos: List<SpaceVideo> = emptyList(),
    val page: Int = 0,
    val loadingMore: Boolean = false,
    val end: Boolean = false,
    /** 是否已关注该 UP */
    val following: Boolean = false,
    /** 打开的是不是自己的空间（自己空间不显示关注按钮） */
    val isSelf: Boolean = false,
    val relationBusy: Boolean = false,
    /** 0 = 投稿，1 = 合集 */
    val tab: Int = 0,
    /** 投稿排序：pubdate / click / fav */
    val order: String = "pubdate",
    val seasons: List<SpaceSeason> = emptyList(),
    val seasonsLoading: Boolean = true,
    /** 合集标签下的子分类：0 合集，1 系列 */
    val collectionTab: Int = 0,
    val series: List<com.openbili.pad.data.model.SpaceSeries> = emptyList(),
    /** 2 = 动态，3 = 收藏 */
    val dynamics: List<com.openbili.pad.data.model.DynamicItem> = emptyList(),
    val dynamicsLoading: Boolean = true,
    /** 加载更多是否在途；首屏不算 */
    val dynamicsLoadingMore: Boolean = false,
    val dynamicsError: String? = null,
    /** 服务端分页游标（page 参数无效，必须用 offset） */
    val dynamicsOffset: String = "",
    val dynamicsEnd: Boolean = false,
    val favFolders: List<com.openbili.pad.data.model.FavFolder> = emptyList(),
    val favLoading: Boolean = true,
)

class SpaceViewModel(
    private val mid: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SpaceState())
    val state: StateFlow<SpaceState> = _state.asStateFlow()

    /** 动态清单的请求令牌：换排序 / 重试时把旧请求的结果丢掉 */
    private val dynamicsGate = RequestGate()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val user = runCatchingCancellable { repository.spaceUser(mid) }.getOrDefault(SpaceUser(mid = mid))
            val attribute = runCatchingCancellable { repository.relationAttribute(mid) }.getOrDefault(0)
            val order = _state.value.order
            val videos = runCatchingCancellable { repository.spaceVideos(mid, 1, order = order) }
            _state.value = _state.value.copy(
                loading = false,
                user = user,
                isSelf = isSelfSpace(mid, runCatchingCancellable { repository.myMid() }.getOrDefault(0L)),
                videos = videos.getOrDefault(emptyList()),
                page = 1,
                end = videos.getOrDefault(emptyList()).isEmpty(),
                following = attribute == 2 || attribute == 6,
                error = com.openbili.pad.data.network.Errors.friendly(videos.exceptionOrNull()),
            )
        }
        loadSeasons()
        loadDynamics(offset = "")
        loadFavFolders()
    }

    private fun loadDynamics(offset: String) {
        val first = offset.isBlank()
        val token = dynamicsGate.next()
        _state.value = _state.value.copy(
            dynamicsLoading = first,
            dynamicsLoadingMore = !first,
            dynamicsError = null,
        )
        viewModelScope.launch {
            val result = runCatchingCancellable { repository.spaceDynamicPage(mid, offset) }
            if (!dynamicsGate.isCurrent(token)) return@launch
            result.onSuccess { page ->
                _state.value = _state.value.copy(
                    dynamicsLoading = false,
                    dynamicsLoadingMore = false,
                    dynamics = if (first) page.items.distinctBy { it.id } else mergeDynamicPage(_state.value.dynamics, page),
                    dynamicsOffset = page.offset,
                    dynamicsEnd = !page.hasMore,
                )
            }.onFailure { e ->
                // 不再把失败当作到底：保留 offset，让「重试」接着请求同一页
                _state.value = _state.value.copy(
                    dynamicsLoading = false,
                    dynamicsLoadingMore = false,
                    dynamicsError = com.openbili.pad.data.network.Errors.friendly(e, "动态加载失败"),
                )
            }
        }
    }

    /** 底部或整块错误上的「重试」：一条都没有时重新加载第一页，否则接着请求下一页 */
    fun retryDynamics() {
        val c = _state.value
        _state.value = c.copy(dynamicsError = null)
        loadDynamics(if (c.dynamics.isEmpty()) "" else c.dynamicsOffset)
    }

    fun loadMoreDynamics() {
        val c = _state.value
        if (!canLoadMoreSpaceDynamics(c)) return
        loadDynamics(c.dynamicsOffset)
    }

    private fun loadFavFolders() {
        viewModelScope.launch {
            val folders = runCatchingCancellable { repository.spaceFavFolders(mid) }.getOrDefault(emptyList())
            _state.value = _state.value.copy(favFolders = folders, favLoading = false)
        }
    }

    private fun loadSeasons() {
        viewModelScope.launch {
            _state.value = _state.value.copy(seasonsLoading = true)
            val seasons = runCatchingCancellable { repository.spaceSeasons(mid) }.getOrDefault(emptyList())
            val series = runCatchingCancellable { repository.spaceSeries(mid) }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                seasons = seasons,
                series = series,
                seasonsLoading = false,
            )
        }
    }

    /** 合集 / 系列 子分类切换 */
    fun setCollectionTab(index: Int) {
        _state.value = _state.value.copy(collectionTab = index)
    }

    fun setTab(index: Int) {
        _state.value = _state.value.copy(tab = index)
    }

    /** 切换投稿排序 */
    fun setOrder(order: String) {
        if (_state.value.order == order) return
        _state.value = _state.value.copy(order = order, videos = emptyList(), page = 0, end = false)
        load()
    }

    /** 关注 / 取关 UP 主（乐观更新，失败回滚） */
    fun toggleFollow() {
        val current = _state.value
        if (current.relationBusy) return
        val target = !current.following
        _state.value = current.copy(following = target, relationBusy = true)
        viewModelScope.launch {
            runCatchingCancellable { repository.modifyRelation(mid, target) }
                .onSuccess { _state.value = _state.value.copy(relationBusy = false) }
                .onFailure {
                    _state.value = _state.value.copy(
                        following = !target,
                        relationBusy = false,
                    )
                }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.loadingMore || current.end || current.loading) return
        viewModelScope.launch {
            _state.value = current.copy(loadingMore = true)
            val page = current.page + 1
            val list = runCatchingCancellable {
                repository.spaceVideos(mid, page, order = current.order)
            }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                loadingMore = false,
                videos = (_state.value.videos + list).distinctBy { it.bvid },
                page = page,
                end = list.isEmpty(),
            )
        }
    }

    companion object {
        fun factory(mid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { SpaceViewModel(mid, AppContainer.repository) }
        }
    }
}

/** 动态清单是否该继续加载；抽成纯函数方便单测（R14-08） */
internal fun canLoadMoreSpaceDynamics(s: SpaceState): Boolean =
    !s.dynamicsLoading && !s.dynamicsLoadingMore && !s.dynamicsEnd &&
        s.dynamicsError == null && s.dynamicsOffset.isNotBlank()
