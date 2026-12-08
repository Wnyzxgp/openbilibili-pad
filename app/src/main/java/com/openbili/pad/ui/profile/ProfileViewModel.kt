package com.openbili.pad.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.BangumiEntry
import com.openbili.pad.data.model.FavFolder
import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.RequestGate
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val following: Long = 0,
    val followers: Long = 0,
    val history: List<HistoryEntry> = emptyList(),
    val favFolders: List<FavFolder> = emptyList(),
    val bangumi: List<BangumiEntry> = emptyList(),
    val tab: ProfileTab = ProfileTab.Posts,
    /** 稍后再看 */
    val watchLater: List<com.openbili.pad.data.model.WatchLaterEntry> = emptyList(),
    /** 消息未读数 */
    val unread: Int = 0,
    /** 投稿 Tab */
    val posts: List<SpaceVideo> = emptyList(),
    val postsTotal: Int = 0,
    val postsOrder: ProfilePostOrder = ProfilePostOrder.Latest,
    val postsLoading: Boolean = false,
    val postsError: String? = null,
    val postsEnd: Boolean = false,
)

class ProfileViewModel(private val repository: BiliRepository) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private val postsGate = RequestGate()
    private var postsJob: Job? = null
    private var postsPage = 0

    init {
        load()
    }

    /** 从稍后再看移除（本地先移除，服务端失败再拉回） */
    fun removeWatchLater(aid: Long) {
        if (aid <= 0) return
        val before = _state.value.watchLater
        _state.value = _state.value.copy(watchLater = before.filterNot { it.aid == aid })
        viewModelScope.launch {
            runCatchingCancellable { repository.removeWatchLater(aid) }
                .onFailure {
                    _state.value = _state.value.copy(watchLater = before)
                }
        }
    }

    fun selectTab(tab: ProfileTab) {
        _state.value = _state.value.copy(tab = tab)
        if (tab == ProfileTab.Posts && _state.value.posts.isEmpty()) loadPosts(reset = true)
    }

    fun selectPostOrder(order: ProfilePostOrder) {
        if (order == _state.value.postsOrder) return
        _state.value = _state.value.copy(postsOrder = order)
        loadPosts(reset = true)
    }

    /** 投稿分页；[reset] 为 true 时从第一页重新拉，旧请求会被令牌作废 */
    fun loadPosts(reset: Boolean = false) {
        val mid = AppContainer.authRepository.account.value?.mid ?: return
        if (!reset && (_state.value.postsLoading || _state.value.postsEnd)) return
        postsJob?.cancel()
        val token = postsGate.next()
        val order = _state.value.postsOrder
        val page = if (reset) 1 else postsPage + 1
        _state.value = _state.value.copy(postsLoading = true, postsError = null)
        postsJob = viewModelScope.launch {
            val result = runCatchingCancellable {
                repository.spaceVideoPage(mid, page, pageSize = 20, order = order.api)
            }
            if (!postsGate.isCurrent(token)) return@launch
            result.onSuccess { data ->
                val merged = if (reset) {
                    data.items
                } else {
                    (_state.value.posts + data.items).distinctBy { it.bvid }
                }
                postsPage = page
                _state.value = _state.value.copy(
                    posts = merged,
                    postsTotal = data.total,
                    postsLoading = false,
                    postsError = null,
                    postsEnd = merged.size >= data.total || data.items.isEmpty(),
                )
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    postsLoading = false,
                    postsError = com.openbili.pad.data.network.Errors.friendly(e),
                )
            }
        }
    }

    fun load() {
        val mid = AppContainer.authRepository.account.value?.mid ?: run {
            _state.value = ProfileUiState(loading = false, error = "请先登录")
            return
        }

        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)

            val statDeferred = async { runCatchingCancellable { repository.relationStat(mid) }.getOrDefault(0L to 0L) }
            val historyDeferred = async { runCatchingCancellable { repository.history() } }
            val favDeferred = async { runCatchingCancellable { repository.favFolders(mid) } }
            val bangumiDeferred = async { runCatchingCancellable { repository.bangumiList(mid) } }
            val watchLaterDeferred = async { runCatchingCancellable { repository.watchLater() } }
            val unreadDeferred = async { runCatchingCancellable { repository.msgUnread() }.getOrDefault(0) }

            val stat = statDeferred.await()
            val historyResult = historyDeferred.await()
            val fav = favDeferred.await().getOrDefault(emptyList())
            val bangumi = bangumiDeferred.await().getOrDefault(emptyList())
            val watchLater = watchLaterDeferred.await().getOrDefault(emptyList())

            _state.value = _state.value.copy(
                loading = false,
                following = stat.first,
                followers = stat.second,
                history = historyResult.getOrDefault(emptyList()),
                favFolders = fav,
                bangumi = bangumi,
                watchLater = watchLater,
                unread = unreadDeferred.await(),
                error = com.openbili.pad.data.network.Errors.friendly(historyResult.exceptionOrNull()),
            )
            // 默认 Tab 是投稿：首次进入时按需加载，不额外增加首屏并发请求
            if (_state.value.tab == ProfileTab.Posts && _state.value.posts.isEmpty()) {
                loadPosts(reset = true)
            }
        }
    }

    /** 删除单条历史：先调接口，成功再从列表移除 */
    fun removeHistory(entry: com.openbili.pad.data.model.HistoryEntry) {
        viewModelScope.launch {
            val ok = runCatchingCancellable { repository.deleteHistory(entry.aid) }.getOrDefault(false)
            if (ok) {
                _state.value = _state.value.copy(
                    history = _state.value.history.filterNot { it.aid == entry.aid },
                )
            } else {
                _state.value = _state.value.copy(error = "删除失败，请稍后重试")
            }
        }
    }

    /** 清空历史 */
    fun clearHistory() {
        viewModelScope.launch {
            val ok = runCatchingCancellable { repository.clearHistory() }.getOrDefault(false)
            if (ok) {
                _state.value = _state.value.copy(history = emptyList())
            } else {
                _state.value = _state.value.copy(error = "清空失败，请稍后重试")
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { ProfileViewModel(AppContainer.repository) }
        }
    }
}
