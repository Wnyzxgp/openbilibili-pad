package com.openbili.pad.ui.fav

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

data class FavUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val items: List<VideoCard> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val end: Boolean = false,
)

class FavViewModel(
    private val mediaId: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(FavUiState())
    val state: StateFlow<FavUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatchingCancellable { repository.favItems(mediaId, page = 1) }
                .onSuccess { pageData ->
                    _state.value = FavUiState(
                        loading = false,
                        items = pageData.items,
                        total = pageData.total,
                        page = 1,
                        end = !pageData.hasMore || pageData.items.isEmpty(),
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

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.end) return
        viewModelScope.launch {
            _state.value = current.copy(loadingMore = true)
            runCatchingCancellable { repository.favItems(mediaId, page = current.page + 1) }
                .onSuccess { pageData ->
                    _state.value = _state.value.copy(
                        items = (current.items + pageData.items).distinctBy { it.bvid },
                        loadingMore = false,
                        total = pageData.total,
                        page = current.page + 1,
                        end = !pageData.hasMore || pageData.items.isEmpty(),
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(loadingMore = false, end = true)
                }
        }
    }

    companion object {
        fun factory(mediaId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { FavViewModel(mediaId, AppContainer.repository) }
        }
    }
}
