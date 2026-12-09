package com.openbili.pad.ui.dynamics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.network.Errors
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.data.repo.mergeDynamicPage
import com.openbili.pad.util.RequestGate
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DynamicState(
    val loading: Boolean = true,
    /** 首屏或下拉刷新失败；有旧数据时只弹 Toast，没有旧数据时显示错误页 */
    val error: String? = null,
    val items: List<DynamicItem> = emptyList(),
    /** 下一页游标；空串表示没有下一页（feed/all 的 page 参数无效，2026-12-09 实测） */
    val offset: String = "",
    val loadingMore: Boolean = false,
    /** 加载更多失败：只在 footer 显示「重试」，不弹 Toast，也不自动重试 */
    val loadMoreError: String? = null,
    val end: Boolean = false,
    /** 点赞的乐观更新：id -> (是否已赞, 点赞数) */
    val likeOverrides: Map<String, Pair<Boolean, Int>> = emptyMap(),
)

/** 是否允许发起「加载更多」；抽成纯函数便于单测 */
internal fun canLoadMoreFeed(s: DynamicState): Boolean =
    !s.loading && !s.loadingMore && !s.end && s.loadMoreError == null && s.offset.isNotBlank()

class DynamicViewModel(private val repository: BiliRepository) : ViewModel() {

    private val _state = MutableStateFlow(DynamicState())
    val state: StateFlow<DynamicState> = _state.asStateFlow()

    /** 每次发起请求换一个令牌；回调前校验，旧请求的结果直接丢弃 */
    private val gate = RequestGate()
    private var loadJob: Job? = null

    /** 点赞在途的动态 id；只在主线程读写 */
    private val likeInFlight = InFlightSet()

    /** 纯转发状态机；成功后把目标动态的转发数 +1 */
    val repost = RepostController(viewModelScope, repository) { id ->
        _state.value = _state.value.copy(items = bumpForward(_state.value.items, id))
    }

    init {
        load(reset = true)
    }

    fun refresh() = load(reset = true)

    fun loadMore() {
        if (!canLoadMoreFeed(_state.value)) return
        load(reset = false)
    }

    /** footer 上的「重试」：清掉加载更多的错误后重新请求同一个 offset */
    fun retryMore() {
        if (_state.value.loadMoreError == null) return
        _state.value = _state.value.copy(loadMoreError = null)
        loadMore()
    }

    /** 动态点赞：先本地翻转，失败再回滚；同一条动态的请求未结束前忽略新的点击 */
    fun toggleLike(item: DynamicItem) {
        if (!likeInFlight.tryAcquire(item.id)) return
        val before = _state.value.likeOverrides[item.id] ?: (item.liked to item.likeCount)
        val after = nextLike(before)
        _state.value = _state.value.copy(likeOverrides = _state.value.likeOverrides + (item.id to after))
        viewModelScope.launch {
            try {
                runCatchingCancellable { repository.likeDynamic(item.id, after.first) }
                    .onFailure {
                        _state.value = _state.value.copy(
                            likeOverrides = _state.value.likeOverrides + (item.id to before),
                        )
                    }
            } finally {
                likeInFlight.release(item.id)
            }
        }
    }

    private fun load(reset: Boolean) {
        // 刷新会作废正在进行的加载更多，避免旧 offset 的结果拼到新列表后面（R14-07）
        if (reset) loadJob?.cancel()
        val token = gate.next()
        val offset = if (reset) "" else _state.value.offset
        _state.value = _state.value.copy(
            loading = reset,
            loadingMore = !reset,
            error = if (reset) null else _state.value.error,
            loadMoreError = null,
        )
        loadJob = viewModelScope.launch {
            val result = runCatchingCancellable { repository.feedDynamicPage(offset) }
            if (!gate.isCurrent(token)) return@launch
            result.onSuccess { page ->
                _state.value = _state.value.copy(
                    loading = false,
                    loadingMore = false,
                    // 第一页也去重，防止单页内服务端返回重复 id（Lazy key 必须唯一）
                    items = if (reset) page.items.distinctBy { it.id } else mergeDynamicPage(_state.value.items, page),
                    offset = page.offset,
                    end = !page.hasMore,
                )
            }.onFailure { e ->
                val msg = Errors.friendly(e, "动态加载失败")
                _state.value = if (reset) {
                    _state.value.copy(loading = false, loadingMore = false, error = msg)
                } else {
                    _state.value.copy(loading = false, loadingMore = false, loadMoreError = msg)
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { DynamicViewModel(AppContainer.repository) }
        }
    }
}
