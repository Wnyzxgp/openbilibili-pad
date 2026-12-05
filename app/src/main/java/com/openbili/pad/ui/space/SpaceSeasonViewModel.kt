package com.openbili.pad.ui.space

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.SpaceVideo
import com.openbili.pad.data.repo.BiliRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SpaceSeasonState(
    val loading: Boolean = true,
    val items: List<SpaceVideo> = emptyList(),
    val page: Int = 0,
    val loadingMore: Boolean = false,
    val end: Boolean = false,
    /** true = 倒序（最新在前） */
    val sortReverse: Boolean = false,
)

class SpaceSeasonViewModel(
    private val mid: Long,
    private val seasonId: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SpaceSeasonState())
    val state: StateFlow<SpaceSeasonState> = _state.asStateFlow()

    init {
        load(1)
    }

    /** 切换正序 / 倒序 */
    fun setSort(reverse: Boolean) {
        if (_state.value.sortReverse == reverse) return
        _state.value = _state.value.copy(
            sortReverse = reverse,
            items = emptyList(),
            page = 0,
            end = false,
        )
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
            val list = runCatchingCancellable { repository.spaceSeasonArchives(mid, seasonId, page, sortReverse = _state.value.sortReverse) }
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
        fun factory(mid: Long, seasonId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { SpaceSeasonViewModel(mid, seasonId, AppContainer.repository) }
        }
    }
}
