package com.openbili.pad.ui.region

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.repo.BiliRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RegionUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val items: List<VideoCard> = emptyList(),
    val page: Int = 0,
    val end: Boolean = false,
    /** 当前是第几批（0 起）；排行榜一次给 100 条，前端分批展示 */
    val batchIndex: Int = 0,
    val batchCount: Int = 1,
)

class RegionViewModel(
    private val rid: Int,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(RegionUiState())
    val state: StateFlow<RegionUiState> = _state.asStateFlow()

    init {
        load()
    }

    private var all: List<VideoCard> = emptyList()

    /** 一批展示多少条 */
    private val batchSize = 24

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatchingCancellable { repository.rankFeed(rid) }
                .onSuccess { list ->
                    all = list
                    _state.value = RegionUiState(
                        loading = false,
                        items = list.take(batchSize),
                        page = 1,
                        end = true,
                        batchIndex = 0,
                        batchCount = ((list.size + batchSize - 1) / batchSize).coerceAtLeast(1),
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        loading = false,
                        error = com.openbili.pad.data.network.Errors.friendly(it, "加载失败"),
                    )
                }
        }
    }

    /** 排行榜接口一次返回全部，无分页 */
    fun loadMore() = Unit

    /** 下拉刷新 = 换一批：本地排行榜有更多批次时直接切下一批，否则重新拉数据 */
    fun refreshBatch() {
        if (all.size <= batchSize) {
            load()
            return
        }
        val current = _state.value
        val next = (current.batchIndex + 1) % current.batchCount.coerceAtLeast(1)
        _state.value = current.copy(
            batchIndex = next,
            items = all.drop(next * batchSize).take(batchSize),
            error = null,
        )
    }

    companion object {
        fun factory(rid: Int): ViewModelProvider.Factory = viewModelFactory {
            initializer { RegionViewModel(rid, AppContainer.repository) }
        }
    }
}
