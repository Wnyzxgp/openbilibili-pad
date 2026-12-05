package com.openbili.pad.ui.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.ImMessage
import com.openbili.pad.data.model.ImSession
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ImSessionsState(
    val loading: Boolean = true,
    val sessions: List<ImSession> = emptyList(),
    val error: String? = null,
)

/** 私信会话列表 */
class ImSessionsViewModel : ViewModel() {

    private val repo = AppContainer.repository

    private val _state = MutableStateFlow(ImSessionsState())
    val state: StateFlow<ImSessionsState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val base = runCatchingCancellable { repo.imSessions() }.getOrDefault(emptyList())
            if (base.isEmpty()) {
                _state.value = ImSessionsState(loading = false, error = "没有私信会话")
                return@launch
            }
            // 补昵称和头像
            val users = runCatchingCancellable { repo.imUsers(base.map { it.talkerId }) }
                .getOrDefault(emptyMap<Long, Pair<String, String>>())
            val merged = base.map { s ->
                val info = users[s.talkerId]
                s.copy(
                    name = info?.first?.ifBlank { "用户${s.talkerId}" } ?: "用户${s.talkerId}",
                    face = info?.second.orEmpty(),
                )
            }
            _state.value = ImSessionsState(loading = false, sessions = merged)
        }
    }

    /** 打开会话后清掉该会话的未读角标（先本地清零，再调 update_ack） */
    fun markRead(talkerId: Long) {
        _state.value = _state.value.copy(
            sessions = _state.value.sessions.map {
                if (it.talkerId == talkerId) it.copy(unread = 0) else it
            },
        )
        viewModelScope.launch { runCatchingCancellable { repo.imAck(talkerId) } }
    }

    companion object {
        val Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ImSessionsViewModel() as T
        }
    }
}

data class ImCardMeta(val bvid: String, val view: Long)

/**
 * 轮询刷新时合并服务端消息与本地乐观消息。
 *
 * 服务端回显的 timestamp 是秒级（已统一转毫秒），可能小于本地发送时间，
 * 不能只靠 timestamp 判断；同文本且时间接近的“我的”消息视为同一条，避免双气泡。
 */
internal fun imMergeRefresh(current: List<ImMessage>, remote: List<ImMessage>): List<ImMessage> {
    val lastRemote = remote.maxOfOrNull { it.timestamp } ?: 0L
    val currentKeys = current.map { it.key }.toSet()
    // 只拿“本次刷新新出现的”服务端回显去配对，避免旧回显误吞后来发送的同文本消息
    val echoed = remote.filter { it.mine && it.key !in currentKeys }.toMutableList()
    val pending = current.filter { local ->
        if (!local.mine || local.timestamp <= lastRemote) return@filter false
        val idx = echoed.indexOfFirst { srv ->
            srv.type == local.type &&
                srv.text == local.text &&
                kotlin.math.abs(srv.timestamp - local.timestamp) <= 120_000L
        }
        if (idx >= 0) {
            echoed.removeAt(idx)
            false
        } else {
            true
        }
    }
    return (remote + pending).distinctBy { it.key }
}

data class ImChatState(
    val loading: Boolean = true,
    val messages: List<ImMessage> = emptyList(),
    val sending: Boolean = false,
    val error: String? = null,
    /** aid -> 卡片视频信息（bvid/播放数） */
    val cardMeta: Map<Long, ImCardMeta> = emptyMap(),
)

/** 单个会话的聊天 */
class ImChatViewModel(private val talkerId: Long, private val myUid: Long) : ViewModel() {

    private val repo = AppContainer.repository

    private val _state = MutableStateFlow(ImChatState())
    val state: StateFlow<ImChatState> = _state.asStateFlow()

    /** 轮询刷新可能因补卡片信息变慢：取消旧任务并用令牌阻止旧结果回写 */
    private var refreshJob: Job? = null
    private val refreshGate = com.openbili.pad.util.RequestGate()

    /** 补卡片信息的任务独立于轮询：慢查询不再阻塞消息本身，也不会被下一次轮询取消 */
    private var metaJob: Job? = null

    init {
        load()
    }

    fun load() {
        // 显式重新加载：作废并取消在途刷新，避免旧列表晚到覆盖
        refreshGate.next()
        refreshJob?.cancel()
        metaJob?.cancel()
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val list = runCatchingCancellable { repo.imMessages(talkerId) }.getOrDefault(emptyList())
            _state.value = ImChatState(loading = false, messages = list)
            // 分享卡片补 bvid + 播放数（最多 12 张，去重）
            val meta = fillCardMeta(list, emptyMap())
            if (meta.isNotEmpty()) _state.value = _state.value.copy(cardMeta = meta)
        }
    }

    /** 静默刷新（轮询用）：不显示 loading，保留本地刚发出的消息 */
    fun refresh() {
        // 主消息请求慢于轮询周期时不能再取消它：本轮跳过，等当前请求结束
        if (!imRefreshAllowed(_state.value.loading, _state.value.sending, refreshJob?.isActive == true)) return
        val token = refreshGate.next()
        refreshJob = viewModelScope.launch {
            val list = runCatchingCancellable { repo.imMessages(talkerId) }.getOrNull() ?: return@launch
            if (list.isEmpty()) return@launch
            if (!refreshGate.isCurrent(token)) return@launch
            // 先展示消息，再异步补卡片；卡片查询再慢也不耽误新消息出现
            val merged = imMergeRefresh(_state.value.messages, list)
            _state.value = _state.value.copy(messages = merged)
            scheduleCardMeta()
        }
    }

    private fun scheduleCardMeta() {
        if (metaJob?.isActive == true) return
        metaJob = viewModelScope.launch {
            val meta = fillCardMeta(_state.value.messages, _state.value.cardMeta)
            if (meta.size > _state.value.cardMeta.size) {
                _state.value = _state.value.copy(cardMeta = meta)
            }
        }
    }

    /** 拉取消息中尚未缓存的分享卡元信息（bvid/播放数） */
    private suspend fun fillCardMeta(
        messages: List<ImMessage>,
        base: Map<Long, ImCardMeta>,
    ): Map<Long, ImCardMeta> {
        val aids = messages.filter { it.type == 7 && it.cardId > 0 }
            .map { it.cardId }
            .distinct()
            .takeLast(20)
        val missing = aids.filter { it !in base }
        if (missing.isEmpty()) return base
        val meta = base.toMutableMap()
        missing.forEach { aid ->
            runCatchingCancellable { repo.videoBrief(aid) }.getOrNull()?.let { (bvid, view) ->
                meta[aid] = ImCardMeta(bvid, view)
            }
        }
        android.util.Log.i("ImCard", "meta ${meta.size}/${aids.size}")
        return meta
    }

    fun send(text: String) {
        if (text.isBlank() || _state.value.sending) return
        _state.value = _state.value.copy(sending = true)
        viewModelScope.launch {
            val ok = runCatchingCancellable { repo.imSend(talkerId, text.trim()) }.getOrDefault(false)
            if (ok) {
                // 本地先追加一条，等服务端拉取再刷新
                val mine = ImMessage(
                    key = System.currentTimeMillis(),
                    senderUid = myUid,
                    timestamp = System.currentTimeMillis(),
                    type = 1,
                    text = text.trim(),
                    mine = true,
                )
                _state.value = _state.value.copy(
                    sending = false,
                    messages = _state.value.messages + mine,
                )
            } else {
                _state.value = _state.value.copy(sending = false, error = "发送失败")
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    companion object {
        fun factory(talkerId: Long, myUid: Long) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ImChatViewModel(talkerId, myUid) as T
        }
    }
}

/**
 * 自动轮询是否应发起新一轮主消息请求：
 * 加载中/发送中不刷新；已有一轮主请求在途时跳过，不能每 8 秒取消它。
 */
internal fun imRefreshAllowed(
    loading: Boolean,
    sending: Boolean,
    refreshActive: Boolean,
): Boolean = !loading && !sending && !refreshActive
