package com.openbili.pad.ui.space

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SpaceSeriesState(
    val loading: Boolean = true,
    val items: List<SpaceVideo> = emptyList(),
    val page: Int = 0,
    val loadingMore: Boolean = false,
    val end: Boolean = false,
)

class SpaceSeriesViewModel(
    private val mid: Long,
    private val seriesId: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SpaceSeriesState())
    val state: StateFlow<SpaceSeriesState> = _state.asStateFlow()

    init {
        load(1)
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
            )
            val list = runCatchingCancellable { repository.spaceSeriesArchives(mid, seriesId, page) }
                .getOrDefault(emptyList())
            _state.value = _state.value.copy(
                loading = false,
                loadingMore = false,
                items = if (page == 1) list else _state.value.items + list,
                page = page,
                end = list.isEmpty(),
            )
        }
    }

    companion object {
        fun factory(mid: Long, seriesId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { SpaceSeriesViewModel(mid, seriesId, AppContainer.repository) }
        }
    }
}
