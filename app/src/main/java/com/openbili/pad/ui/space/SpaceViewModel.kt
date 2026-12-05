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
    val dynamicsPage: Int = 0,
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

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val user = runCatching { repository.spaceUser(mid) }.getOrDefault(SpaceUser(mid = mid))
            val attribute = runCatching { repository.relationAttribute(mid) }.getOrDefault(0)
            val order = _state.value.order
            val videos = runCatching { repository.spaceVideos(mid, 1, order = order) }
            _state.value = _state.value.copy(
                loading = false,
                user = user,
                videos = videos.getOrDefault(emptyList()),
                page = 1,
                end = videos.getOrDefault(emptyList()).isEmpty(),
                following = attribute == 2 || attribute == 6,
                error = com.openbili.pad.data.network.Errors.friendly(videos.exceptionOrNull()),
            )
        }
        loadSeasons()
        loadDynamics(1)
        loadFavFolders()
    }

    private fun loadDynamics(page: Int) {
        viewModelScope.launch {
            if (page == 1) _state.value = _state.value.copy(dynamicsLoading = true)
            val (list, hasMore) = runCatching { repository.spaceDynamics(mid, page) }
                .getOrDefault(emptyList<com.openbili.pad.data.model.DynamicItem>() to false)
            _state.value = _state.value.copy(
                dynamicsLoading = false,
                dynamics = if (page == 1) list else _state.value.dynamics + list,
                dynamicsPage = page,
                dynamicsEnd = !hasMore || list.isEmpty(),
            )
        }
    }

    fun loadMoreDynamics() {
        val current = _state.value
        if (current.dynamicsLoading || current.dynamicsEnd) return
        loadDynamics(current.dynamicsPage + 1)
    }

    private fun loadFavFolders() {
        viewModelScope.launch {
            val folders = runCatching { repository.spaceFavFolders(mid) }.getOrDefault(emptyList())
            _state.value = _state.value.copy(favFolders = folders, favLoading = false)
        }
    }

    private fun loadSeasons() {
        viewModelScope.launch {
            _state.value = _state.value.copy(seasonsLoading = true)
            val seasons = runCatching { repository.spaceSeasons(mid) }.getOrDefault(emptyList())
            val series = runCatching { repository.spaceSeries(mid) }.getOrDefault(emptyList())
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
            runCatching { repository.modifyRelation(mid, target) }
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
            val list = runCatching {
                repository.spaceVideos(mid, page, order = current.order)
            }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                loadingMore = false,
                videos = _state.value.videos + list,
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
