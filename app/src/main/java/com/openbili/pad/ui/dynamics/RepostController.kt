package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 纯转发面板状态；不支持附言（风控 token 拿不到） */
data class RepostState(
    val target: DynamicItem? = null,
    val sending: Boolean = false,
    val message: String? = null,
)

/** 纯转发的状态机；成功后回调 [onSuccess]（被转发的动态 id），由调用方更新自己的列表 */
class RepostController(
    private val scope: CoroutineScope,
    private val repository: BiliRepository,
    private val onSuccess: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(RepostState())
    val state: StateFlow<RepostState> = _state.asStateFlow()

    fun open(item: DynamicItem) {
        _state.value = RepostState(target = item)
    }

    fun cancel() {
        if (_state.value.sending) return
        _state.value = _state.value.copy(target = null)
    }

    fun submit(content: String) {
        val target = _state.value.target ?: return
        if (_state.value.sending) return
        _state.value = _state.value.copy(sending = true, message = null)
        scope.launch {
            val result = runCatchingCancellable { repository.repostDynamic(target.id, content) }
            val message = result.fold(
                onSuccess = { "转发成功" },
                onFailure = { com.openbili.pad.data.network.Errors.friendly(it, "转发失败") },
            )
            if (result.isSuccess) onSuccess(target.id)
            _state.value = RepostState(message = message)
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }
}

/** 转发成功后把目标动态的转发数 +1（纯函数，便于单测） */
fun bumpForward(items: List<DynamicItem>, id: String): List<DynamicItem> =
    items.map { if (it.id == id) it.copy(forwardCount = it.forwardCount + 1) else it }
