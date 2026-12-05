package com.openbili.pad.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.FeedMessage
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MessageState(
    val loading: Boolean = true,
    /** 0 = 回复，1 = @我的，2 = 点赞 */
    val tab: Int = 0,
    val replies: List<FeedMessage> = emptyList(),
    val ats: List<FeedMessage> = emptyList(),
    val likes: List<FeedMessage> = emptyList(),
    /** 分类未读数：reply / at / like */
    val unread: Map<String, Int> = emptyMap(),
)

class MessageViewModel(private val repository: BiliRepository) : ViewModel() {

    private val _state = MutableStateFlow(MessageState())
    val state: StateFlow<MessageState> = _state.asStateFlow()

    init {
        load()
    }

    fun selectTab(index: Int) {
        _state.value = _state.value.copy(tab = index)
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            val unread = runCatchingCancellable { repository.msgUnreadDetail() }.getOrDefault(emptyMap())
            val replies = runCatchingCancellable { repository.msgReplies() }.getOrDefault(emptyList())
            val ats = runCatchingCancellable { repository.msgAt() }.getOrDefault(emptyList())
            val likes = runCatchingCancellable { repository.msgLikes() }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                unread = unread,
                loading = false,
                replies = replies,
                ats = ats,
                likes = likes,
            )
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { MessageViewModel(AppContainer.repository) }
        }
    }
}
