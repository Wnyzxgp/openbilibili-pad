package com.openbili.pad.ui.dynamics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DynamicState(
    val loading: Boolean = true,
    val error: String? = null,
    val items: List<DynamicItem> = emptyList(),
    val page: Int = 0,
    val loadingMore: Boolean = false,
    val end: Boolean = false,
    /** 点赞的乐观更新：id -> (是否已赞, 点赞数) */
    val likeOverrides: Map<String, Pair<Boolean, Int>> = emptyMap(),
    /** 正在转发的原动态（null 表示关闭转发面板） */
    val repostTarget: DynamicItem? = null,
    val repostSending: Boolean = false,
    val repostMessage: String? = null,
)

class DynamicViewModel(private val repository: BiliRepository) : ViewModel() {

    private val _state = MutableStateFlow(DynamicState())
    val state: StateFlow<DynamicState> = _state.asStateFlow()

    init {
        load(1)
    }

    fun refresh() = load(1)

    /** 动态点赞：先本地翻转，失败再回滚 */
    fun toggleLike(item: DynamicItem) {
        val current = _state.value.likeOverrides[item.id]
        val liked = current?.first ?: item.liked
        val count = current?.second ?: item.likeCount
        val next = !liked
        val nextCount = (count + if (next) 1 else -1).coerceAtLeast(0)
        _state.value = _state.value.copy(
            likeOverrides = _state.value.likeOverrides + (item.id to (next to nextCount)),
        )
        viewModelScope.launch {
            runCatchingCancellable { repository.likeDynamic(item.id, next) }
                .onFailure {
                    _state.value = _state.value.copy(
                        likeOverrides = _state.value.likeOverrides + (item.id to (liked to count)),
                    )
                }
        }
    }

    /** 打开转发面板 */
    fun openRepost(item: DynamicItem) {
        _state.value = _state.value.copy(repostTarget = item, repostMessage = null)
    }

    /** 关闭转发面板 */
    fun cancelRepost() {
        if (_state.value.repostSending) return
        _state.value = _state.value.copy(repostTarget = null)
    }

    /** 提交转发（内容可为空，纯转发） */
    fun submitRepost(content: String) {
        val target = _state.value.repostTarget ?: return
        if (_state.value.repostSending) return
        _state.value = _state.value.copy(repostSending = true, repostMessage = null)
        viewModelScope.launch {
            val result = runCatchingCancellable { repository.repostDynamic(target.id, content) }
            val message = result.fold(
                onSuccess = { "转发成功" },
                onFailure = { com.openbili.pad.data.network.Errors.friendly(it, "转发失败") },
            )
            val bump = _state.value.items.map { item ->
                if (item.id == target.id) item.copy(forwardCount = item.forwardCount + 1) else item
            }
            _state.value = _state.value.copy(
                repostSending = false,
                repostTarget = null,
                repostMessage = message,
                items = if (result.isSuccess) bump else _state.value.items,
            )
        }
    }

    /** 清掉转发结果提示 */
    fun clearRepostMessage() {
        _state.value = _state.value.copy(repostMessage = null)
    }

    fun loadMore() {
        val current = _state.value
        if (current.loadingMore || current.end || current.loading) return
        load(current.page + 1)
    }

    private fun load(page: Int) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                loading = page == 1,
                loadingMore = page > 1,
                error = null,
            )
            runCatchingCancellable { repository.feedDynamics(page) }
                .onSuccess { (list, hasMore) ->
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        items = if (page == 1) list else _state.value.items + list,
                        page = page,
                        end = !hasMore || list.isEmpty(),
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        error = com.openbili.pad.data.network.Errors.friendly(it, "动态加载失败"),
                    )
                }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { DynamicViewModel(AppContainer.repository) }
        }
    }
}
