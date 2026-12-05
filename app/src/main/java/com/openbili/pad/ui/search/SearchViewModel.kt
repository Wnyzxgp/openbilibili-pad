package com.openbili.pad.ui.search



import androidx.lifecycle.ViewModel

import androidx.lifecycle.ViewModelProvider

import androidx.lifecycle.viewModelScope

import androidx.lifecycle.viewmodel.initializer

import androidx.lifecycle.viewmodel.viewModelFactory

import com.openbili.pad.AppContainer

import com.openbili.pad.data.model.VideoCard

import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable

import kotlinx.coroutines.flow.MutableStateFlow

import kotlinx.coroutines.flow.StateFlow

import kotlinx.coroutines.flow.asStateFlow

import kotlinx.coroutines.launch



data class SearchUiState(

    val hotWords: List<String> = emptyList(),
    /** 热搜还在加载（断网失败后置 false，避免「加载中…」一直转） */
    val hotLoading: Boolean = true,

    val history: List<String> = emptyList(),

    val order: String = "totalrank",

    /** 时长筛选（"" 全部 / 1 / 2 / 3 / 4） */

    val duration: String = "",

    /** 分区筛选（"" 全部 / tids） */

    val tids: String = "",

    val keyword: String = "",

    val results: List<VideoCard> = emptyList(),

    val loading: Boolean = false,

    val loadingMore: Boolean = false,

    val searched: Boolean = false,

    val error: String? = null,

    val page: Int = 0,

    val endReached: Boolean = false,

    /** 输入框联想词 */

    val suggestions: List<String> = emptyList(),

    /** 搜索类型：video / media / user */

    val searchType: String = "video",

    val media: List<com.openbili.pad.data.model.SearchMediaCard> = emptyList(),

    val users: List<com.openbili.pad.data.model.SearchUserCard> = emptyList(),

    /** 番剧/用户搜索的分页状态 */
    val mediaPage: Int = 0,
    val mediaEnd: Boolean = true,
    val userPage: Int = 0,
    val userEnd: Boolean = true,
)



class SearchViewModel(private val repository: BiliRepository) : ViewModel() {



    private val _state = MutableStateFlow(SearchUiState())

    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    /** 搜索任务与令牌：切换关键词/筛选时取消旧请求，晚到的旧响应不覆盖新结果 */
    private var searchJob: kotlinx.coroutines.Job? = null
    private val searchGate = com.openbili.pad.util.RequestGate()



    init {

        _state.value = _state.value.copy(

            history = com.openbili.pad.data.local.SearchHistoryStore.items(),

        )

        viewModelScope.launch {

            // 断网时请求可能卡很久（阻塞式 HTTP，withTimeout 拦不住）：
            // 4 秒后先把「加载中」收掉，请求回来再补数据
            val hideLoading = launch {
                kotlinx.coroutines.delay(4000L)
                _state.value = _state.value.copy(hotLoading = false)
            }
            val hot = runCatchingCancellable { repository.searchHotWords() }.getOrDefault(emptyList())
            hideLoading.cancel()
            _state.value = _state.value.copy(hotWords = hot, hotLoading = false)

        }

    }



    /** 输入联想：300ms 防抖，空输入直接清空 */

    fun onQueryChanged(text: String) {

        _state.value = _state.value.copy(keyword = text)

        suggestJob?.cancel()

        if (text.isBlank()) {

            _state.value = _state.value.copy(suggestions = emptyList())

            return

        }

        suggestJob = viewModelScope.launch {

            kotlinx.coroutines.delay(300)

            val list = runCatchingCancellable { repository.searchSuggest(text) }.getOrDefault(emptyList())

            if (_state.value.keyword == text) {

                _state.value = _state.value.copy(suggestions = list)

            }

        }

    }



    fun clearSuggestions() {

        suggestJob?.cancel()

        _state.value = _state.value.copy(suggestions = emptyList())

    }



    private var suggestJob: kotlinx.coroutines.Job? = null



    /** 删除单条搜索历史 */

    fun removeHistory(word: String) {

        com.openbili.pad.data.local.SearchHistoryStore.remove(word)

        _state.value = _state.value.copy(

            history = _state.value.history.filterNot { it == word },

        )

    }



    fun setSearchType(type: String) {

        if (_state.value.searchType == type) return

        _state.value = _state.value.copy(searchType = type, suggestions = emptyList())

        val keyword = _state.value.keyword.trim()

        if (keyword.isEmpty()) return

        when (type) {

            "media" -> loadMedia(keyword)

            "user" -> loadUsers(keyword)

            else -> search(keyword)

        }

    }



    private fun loadMedia(keyword: String) {
        val token = searchGate.next()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                loading = true, loadingMore = false, error = null, media = emptyList(), mediaPage = 0, mediaEnd = false,
            )
            runCatchingCancellable { repository.searchMedia(keyword, page = 1) }
                .onSuccess { list ->
                    if (!searchGate.isCurrent(token)) return@onSuccess
                    _state.value = _state.value.copy(
                        loading = false,
                        media = list,
                        searched = true,
                        mediaPage = 1,
                        mediaEnd = list.isEmpty(),
                    )
                }
                .onFailure { error ->
                    if (!searchGate.isCurrent(token)) return@onFailure
                    _state.value = _state.value.copy(
                        loading = false,
                        media = emptyList(),
                        searched = true,
                        error = com.openbili.pad.data.network.Errors.friendly(error, "搜索失败"),
                    )
                }
        }
    }

    private fun loadUsers(keyword: String) {
        val token = searchGate.next()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                loading = true, loadingMore = false, error = null, users = emptyList(), userPage = 0, userEnd = false,
            )
            runCatchingCancellable { repository.searchUsers(keyword, page = 1) }
                .onSuccess { list ->
                    if (!searchGate.isCurrent(token)) return@onSuccess
                    _state.value = _state.value.copy(
                        loading = false,
                        users = list,
                        searched = true,
                        userPage = 1,
                        userEnd = list.isEmpty(),
                    )
                }
                .onFailure { error ->
                    if (!searchGate.isCurrent(token)) return@onFailure
                    _state.value = _state.value.copy(
                        loading = false,
                        users = emptyList(),
                        searched = true,
                        error = com.openbili.pad.data.network.Errors.friendly(error, "搜索失败"),
                    )
                }
        }
    }
    fun setOrder(order: String) {

        val current = _state.value

        if (current.order == order) return

        _state.value = current.copy(order = order)

        if (current.keyword.isNotBlank() && current.searched) {

            search(current.keyword)

        }

    }



    /** 时长筛选（切换后重搜） */

    fun setDuration(duration: String) {

        val current = _state.value

        if (current.duration == duration) return

        _state.value = current.copy(duration = duration)

        if (current.keyword.isNotBlank() && current.searched) search(current.keyword)

    }



    /** 分区筛选（切换后重搜） */

    fun setTids(tids: String) {

        val current = _state.value

        if (current.tids == tids) return

        _state.value = current.copy(tids = tids)

        if (current.keyword.isNotBlank() && current.searched) search(current.keyword)

    }



    fun clearHistory() {

        com.openbili.pad.data.local.SearchHistoryStore.clear()

        _state.value = _state.value.copy(history = emptyList())

    }



    fun search(keyword: String) {

        clearSuggestions()

        if (_state.value.searchType == "media") {

            _state.value = _state.value.copy(keyword = keyword)

            loadMedia(keyword)

            return

        }

        if (_state.value.searchType == "user") {

            _state.value = _state.value.copy(keyword = keyword)

            loadUsers(keyword)

            return

        }

        val query = keyword.trim()

        if (query.isEmpty()) return

        val token = searchGate.next()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {

            com.openbili.pad.data.local.SearchHistoryStore.add(query)

            val previous = _state.value

            _state.value = previous.copy(

                keyword = query,

                loading = true,

                loadingMore = false,

                searched = true,

                error = null,

                results = emptyList(),

                page = 0,

                endReached = false,

                history = com.openbili.pad.data.local.SearchHistoryStore.items(),

            )

            runCatchingCancellable { repository.search(query, page = 1, order = previous.order, duration = previous.duration, tids = previous.tids) }

                .onSuccess {

                    if (!searchGate.isCurrent(token)) return@onSuccess

                    _state.value = _state.value.copy(

                        loading = false,

                        results = it,

                        page = 1,

                        endReached = it.isEmpty(),

                    )

                }

                .onFailure {

                    if (!searchGate.isCurrent(token)) return@onFailure

                    _state.value = _state.value.copy(

                        loading = false,

                        error = com.openbili.pad.data.network.Errors.friendly(it, "搜索失败"),

                    )

                }

        }

    }



    fun loadMore() {
        when (_state.value.searchType) {
            "media" -> loadMoreMedia()
            "user" -> loadMoreUsers()
            else -> loadMoreVideos()
        }
    }

    private fun loadMoreMedia() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.mediaEnd || current.keyword.isBlank()) return
        val token = searchGate.currentToken()
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingMore = true)
            runCatchingCancellable { repository.searchMedia(current.keyword, page = current.mediaPage + 1) }
                .onSuccess { more ->
                    if (!searchGate.isCurrent(token)) return@onSuccess
                    val merged = (current.media + more).distinctBy { it.seasonId }
                    _state.value = _state.value.copy(
                        media = merged,
                        loadingMore = false,
                        mediaPage = current.mediaPage + 1,
                        mediaEnd = more.isEmpty() || merged.size == current.media.size,
                    )
                }
                .onFailure {
                    if (searchGate.isCurrent(token)) _state.value = _state.value.copy(loadingMore = false)
                }
        }
    }

    private fun loadMoreUsers() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.userEnd || current.keyword.isBlank()) return
        val token = searchGate.currentToken()
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingMore = true)
            runCatchingCancellable { repository.searchUsers(current.keyword, page = current.userPage + 1) }
                .onSuccess { more ->
                    if (!searchGate.isCurrent(token)) return@onSuccess
                    val merged = (current.users + more).distinctBy { it.mid }
                    _state.value = _state.value.copy(
                        users = merged,
                        loadingMore = false,
                        userPage = current.userPage + 1,
                        userEnd = more.isEmpty() || merged.size == current.users.size,
                    )
                }
                .onFailure {
                    if (searchGate.isCurrent(token)) _state.value = _state.value.copy(loadingMore = false)
                }
        }
    }

    private fun loadMoreVideos() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.endReached || !current.searched) return
        if (current.keyword.isBlank()) return
        val token = searchGate.currentToken()
        viewModelScope.launch {
            _state.value = current.copy(loadingMore = true)
            runCatchingCancellable {
                repository.search(
                    current.keyword,
                    page = current.page + 1,
                    order = current.order,
                    duration = current.duration,
                    tids = current.tids,
                )
            }
                .onSuccess { more ->
                    if (!searchGate.isCurrent(token)) return@onSuccess
                    val merged = (current.results + more).distinctBy { it.bvid }
                    _state.value = _state.value.copy(
                        results = merged,
                        loadingMore = false,
                        page = current.page + 1,
                        endReached = more.isEmpty() || merged.size == current.results.size,
                    )
                }
                .onFailure {
                    if (searchGate.isCurrent(token)) {
                        _state.value = _state.value.copy(loadingMore = false)
                    }
                }
        }
    }
    companion object {
        val Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SearchViewModel(AppContainer.repository) as T
        }
    }
}