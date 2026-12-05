package com.openbili.pad.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.live.LiveDanmaku
import com.openbili.pad.data.live.LiveDanmakuClient
import com.openbili.pad.data.model.LiveRoom
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LiveListState(
    val loading: Boolean = true,
    val error: String? = null,
    val rooms: List<LiveRoom> = emptyList(),
    /** 我关注的主播（含未开播） */
    val following: List<LiveRoom> = emptyList(),
)

class LiveListViewModel(private val repository: BiliRepository) : ViewModel() {

    private val _state = MutableStateFlow(LiveListState())
    val state: StateFlow<LiveListState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val followingDeferred = async { runCatchingCancellable { repository.liveFollowing() }.getOrDefault(emptyList()) }
            runCatchingCancellable { repository.liveRooms() }
                .onSuccess {
                    _state.value = LiveListState(
                        loading = false,
                        rooms = it,
                        following = followingDeferred.await(),
                    )
                }
                .onFailure {
                    _state.value = LiveListState(
                        loading = false,
                        error = com.openbili.pad.data.network.Errors.friendly(it, "直播列表加载失败"),
                        following = followingDeferred.await(),
                    )
                }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { LiveListViewModel(AppContainer.repository) }
        }
    }
}

data class LiveRoomState(
    val loading: Boolean = true,
    val error: String? = null,
    val playUrl: String? = null,
    val info: com.openbili.pad.data.model.LiveRoomInfo? = null,
    val danmaku: List<LiveDanmaku> = emptyList(),
    /** 礼物 id -> 名称（官方礼物表） */
    val giftNames: Map<Int, String> = emptyMap(),
    val danmakuConnected: Boolean = false,
    val danmakuError: String? = null,
    val danmakuToken: String? = null,
    val danmakuHost: String? = null,
    val upVideos: List<com.openbili.pad.data.model.VideoCard> = emptyList(),
    /** 直播清晰度（qn）：10000 原画 / 400 蓝光 / 250 超清 / 150 高清 / 80 流畅 */
    val quality: Int = 10000,
)

class LiveRoomViewModel(
    private val roomId: Long,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LiveRoomState())
    val state: StateFlow<LiveRoomState> = _state.asStateFlow()

    init {
        load()
        prepareDanmaku()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)

            val infoDeferred = async { runCatchingCancellable { repository.liveRoomInfo(roomId) }.getOrNull() }
            val playDeferred = async { runCatchingCancellable { repository.livePlayUrl(roomId, _state.value.quality) } }

            val info = infoDeferred.await()
            val play = playDeferred.await()
            // 先发布播放结果：礼物配置/投稿等可选接口不能阻塞起播
            _state.value = _state.value.copy(
                loading = false,
                playUrl = play.getOrNull(),
                info = info,
                error = if (play.isFailure) com.openbili.pad.data.network.Errors.friendly(play.exceptionOrNull(), "直播取流失败") else null,
            )

            launch {
                val giftNames = runCatchingCancellable { repository.liveGiftNames(roomId) }
                    .getOrDefault(emptyMap())
                _state.value = _state.value.copy(giftNames = giftNames)
            }

            // 主播投稿，作为「TA 的动态」
            val mid = info?.mid ?: 0L
            if (mid > 0) {
                launch {
                    val videos = runCatchingCancellable { repository.upVideos(mid) }.getOrDefault(emptyList())
                    _state.value = _state.value.copy(upVideos = videos)
                }
            }
        }
    }

    /** 切换直播清晰度（原生：原画/蓝光/超清/高清/流畅） */
    fun setQuality(qn: Int) {
        if (_state.value.quality == qn) return
        _state.value = _state.value.copy(quality = qn)
        load()
    }

    /** 弹幕连接任务：保证同一时刻只有一条连接 */
    private var danmakuJob: kotlinx.coroutines.Job? = null

    /** 弹幕获取：原生 WebSocket 直连（带登录 uid），失败才退回中间件轮询 */
    private fun prepareDanmaku() {
        danmakuJob?.cancel()
        danmakuJob = viewModelScope.launch {
            // 把底层连接状态映射到 UI（连接中 / 已连接 / 失败）
            launch {
                AppContainer.liveDanmakuClient.status.collect { s ->
                    when (s) {
                        com.openbili.pad.data.live.LiveDanmakuStatus.CONNECTED ->
                            _state.value = _state.value.copy(danmakuConnected = true, danmakuError = null)

                        com.openbili.pad.data.live.LiveDanmakuStatus.FAILED ->
                            _state.value = _state.value.copy(danmakuConnected = false)

                        else -> Unit
                    }
                }
            }
            runCatchingCancellable { AppContainer.authRepository.exchangeAccessKeyFromCookie() }

            val endpoint = runCatchingCancellable { repository.liveDanmuInfo(roomId) }.getOrNull()
            if (endpoint != null) {
                _state.value = _state.value.copy(
                    danmakuToken = endpoint.token,
                    danmakuHost = endpoint.host,
                )
                // 直连：认证包带登录 uid，服务端才会下发聊天弹幕；断线自动重连（最多 5 次）
                val client = AppContainer.liveDanmakuClient
                for (attempt in 1..5) {
                    var received = false
                    runCatchingCancellable {
                        client.connect(
                            roomId,
                            endpoint.token,
                            "wss://${endpoint.host}/sub",
                        ).collect { message ->
                            received = true
                            addMessage(message)
                        }
                    }
                    if (client.status.value == com.openbili.pad.data.live.LiveDanmakuStatus.CONNECTED) {
                        return@launch
                    }
                    // 连上过又被断开：标记并短暂等待后重连
                    if (received) {
                        _state.value = _state.value.copy(danmakuError = "弹幕连接已断开，重连中…")
                    }
                    kotlinx.coroutines.delay(3_000L * attempt)
                }
                _state.value = _state.value.copy(danmakuError = "弹幕连接失败")
                return@launch

                val tcpOk = runCatchingCancellable {
                    AppContainer.liveDanmakuTcp.connect(
                        roomId,
                        endpoint.token,
                        endpoint.host,
                        uid = AppContainer.client.uid(),
                    ).collect { message -> addMessage(message) }
                    true
                }.getOrDefault(false)
                if (tcpOk) return@launch
            }

            // 兜底：PC 中间件（需要 adb reverse tcp:8899）
            val relayOk = runCatchingCancellable {
                AppContainer.liveDanmakuRelay.stream(roomId).collect { message ->
                    _state.value = _state.value.copy(danmakuError = null)
                    addDanmaku(message.user, message.text)
                }
                true
            }.getOrDefault(false)

            if (!relayOk) {
                _state.value = _state.value.copy(danmakuError = "弹幕连接失败")
            }
        }
    }

    /** 由 WebView 桥接层回传的弹幕 */
    fun addDanmaku(user: String, text: String) {
        if (text.isBlank()) return
        addMessage(LiveDanmaku(id = System.nanoTime(), user = user, text = text))
    }

    /** 追加一条完整消息（聊天 / 礼物 / SC） */
    fun addMessage(message: LiveDanmaku) {
        if (message.text.isBlank() && message.kind == com.openbili.pad.data.live.LiveMessageKind.CHAT) {
            return
        }
        if (message.emotes.isNotEmpty()) {
            com.openbili.pad.ui.components.EmojiStore.register(message.emotes)
        }
        _state.value = _state.value.copy(
            danmaku = (_state.value.danmaku + message).takeLast(MAX_DANMAKU),
            danmakuConnected = true,
        )
    }

    fun onDanmakuStatus(status: String) {
        when {
            status.startsWith("open") || status.startsWith("auth:{\"code\":0}") ->
                _state.value = _state.value.copy(danmakuConnected = true)

            status.startsWith("close") || status == "error" ->
                _state.value = _state.value.copy(danmakuError = "弹幕连接已断开")
        }
    }

    override fun onCleared() {
        // 离开直播间时立刻断开，避免旧房间的 socket 继续把弹幕喂给旧实例
        danmakuJob?.cancel()
        danmakuJob = null
        AppContainer.liveDanmakuClient.status.value =
            com.openbili.pad.data.live.LiveDanmakuStatus.IDLE
        super.onCleared()
    }

    companion object {
        private const val MAX_DANMAKU = 120

        fun factory(roomId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LiveRoomViewModel(
                    roomId = roomId,
                    repository = AppContainer.repository,
                )
            }
        }
    }
}
