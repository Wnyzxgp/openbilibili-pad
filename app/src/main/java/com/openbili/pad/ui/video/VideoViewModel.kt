package com.openbili.pad.ui.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.Comment
import com.openbili.pad.data.model.CommentThread
import com.openbili.pad.data.model.DanmakuItem
import com.openbili.pad.data.model.PlayInfo
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.model.VideoDetail
import com.openbili.pad.data.repo.BiliRepository
import com.openbili.pad.util.runCatchingCancellable
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 三连实际结果：成功 / 部分完成 / 本来已完成 / 失败 */
enum class TripleOutcome { SUCCESS, PARTIAL, ALREADY, FAILED }

data class VideoUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val detail: VideoDetail? = null,
    val play: PlayInfo? = null,
    val related: List<VideoCard> = emptyList(),
    /** 相关推荐正在换一换 */
    val relatedRefreshing: Boolean = false,
    val danmaku: List<DanmakuItem> = emptyList(),
    val danmakuOn: Boolean = true,
    val comments: List<Comment> = emptyList(),
    val commentPage: Int = 0,
    val commentsEnd: Boolean = false,
    /** 服务端返回的评论总数（用于页数控制） */
    val commentTotal: Int = 0,
    val commentsLoading: Boolean = false,
    val threads: Map<Long, CommentThread> = emptyMap(),
    val likedIds: Set<Long> = emptySet(),
    /** 当前登录用户 mid（用于显示「删除」） */
    val myMid: Long = 0L,
    /** 楼中楼点赞过的回复 id */
    val likedReplyIds: Set<Long> = emptySet(),
    /** 评论排序：3 热度 / 2 最新 */
    val commentSort: Int = 3,
    val cid: Long = 0,
    val currentQn: Int = 0,
    /** gRPC PlayViewUnite 给的完整清晰度（含 4K / 1080P+，本地 REST 列表可能没有） */
    val grpcQualities: List<com.openbili.pad.data.model.QualityOption> = emptyList(),
    val switching: Boolean = false,
    /** 播放倍速 */
    val speed: Float = 1.0f,
    /** 播完是否自动播放下一个推荐 */
    val autoNext: Boolean = false,
    /** 服务端记住的续播点（毫秒） */
    val resumeMs: Long = 0L,
    /** 是否已点赞 */
    val liked: Boolean = false,
    val likeBusy: Boolean = false,
    val likeError: String? = null,
    /** 评论发送状态 */
    val commentPosting: Boolean = false,
    val commentError: String? = null,
    /** 投币状态 */
    val coinBusy: Boolean = false,
    val coinMessage: String? = null,
    /** 一键三连 */
    val tripleBusy: Boolean = false,
    val tripleMessage: String? = null,
    /** 点击反馈触发器：每次点击自增 */
    val tripleTap: Int = 0,
    /** 结果触发器与结果文案：请求结束后才自增 */
    val tripleResultSeq: Int = 0,
    val tripleTitle: String? = null,
    val tripleOutcome: TripleOutcome? = null,
    /** 已投币数（0 表示没投过） */
    val coins: Int = 0,
    /** 是否已收藏 */
    val favorited: Boolean = false,
    val favoriteBusy: Boolean = false,
    /** 稍后再看 */
    val inWatchLater: Boolean = false,
    val watchLaterBusy: Boolean = false,
    /** 收藏夹选择弹窗 */
    val showFavDialog: Boolean = false,
    val favLoading: Boolean = false,
    val favFolders: List<com.openbili.pad.data.model.FavFolder> = emptyList(),
    val favChecked: Set<Long> = emptySet(),
    /** 打开弹窗时的原始收藏状态，用于「确定」时 diff */
    val favOriginal: Set<Long> = emptySet(),
    /** 字幕（调试信息） */
    val subtitleDebug: String = "",
    /** 字幕 */
    val subtitleCues: List<com.openbili.pad.data.model.SubtitleCue> = emptyList(),
    /** 用户是否希望开启字幕（跨分 P 保留，不随过渡态清空） */
    val subtitleEnabled: Boolean = false,
    val subtitleOn: Boolean = false,
    val subtitleLabel: String = "",
    /** 字幕对应的 cid：与当前 cid 不一致时不显示，避免串台 */
    val subtitleCid: Long = 0L,
    /** 弹幕发送 */
    val danmakuSending: Boolean = false,
    val danmakuMessage: String? = null,
)

class VideoViewModel(
    private val bvid: String,
    private val repository: BiliRepository,
    /** 从下载列表进入时指定的分 P；0 = 按云端/本地记录自动选 */
    private val initialCid: Long = 0L,
    /** 被赞弹幕跳转：从 1 开始的分 P；0 = 不指定 */
    private val initialPage: Int = 0,
    /** 被赞弹幕跳转：起播位置（毫秒），优先于云/本地续播点 */
    private val initialStartMs: Long = 0L,
) : ViewModel() {

    private val _state = MutableStateFlow(VideoUiState())

    /** 加载任务与令牌：刷新/切P时取消上一次请求，避免旧结果（含旧字幕）覆盖新状态 */
    private var loadJob: kotlinx.coroutines.Job? = null
    private var myName: String = "我"
    private var myAvatar: String = ""
    private var loadToken = 0
    val state: StateFlow<VideoUiState> = _state.asStateFlow()

    /** 上次上报的位置，避免频繁写服务端 */
    private var lastReportedAtMs = 0L
    private var lastReportedPositionMs = -1L
    private var commentsJob: Job? = null
    private val commentsGate = com.openbili.pad.util.RequestGate()
    /** 每个楼中楼 root 的翻页令牌：旧页结果不能覆盖新页/新发言 */
    private val threadGates = mutableMapOf<Long, com.openbili.pad.util.RequestGate>()
    private fun threadGate(root: Long): com.openbili.pad.util.RequestGate =
        threadGates.getOrPut(root) { com.openbili.pad.util.RequestGate() }
    private var pageJob: Job? = null
    private val pageGate = com.openbili.pad.util.RequestGate()
    /** 清晰度切换与切 P 共用同一播放器，必须能取消并校验最新选择 */
    private var qualityJob: Job? = null
    private var tripleMessageJob: Job? = null
    private val qualityGate = com.openbili.pad.util.RequestGate()

    /** 最后一次“已经成功应用”的播放状态：连续切 P 失败时回到这里，而不是过渡态 */
    private data class CommittedPlayback(
        val cid: Long,
        val play: PlayInfo?,
        val currentQn: Int,
        val resumeMs: Long,
        val danmaku: List<DanmakuItem>,
        val subtitleCues: List<com.openbili.pad.data.model.SubtitleCue>,
        val subtitleLabel: String,
        val subtitleCid: Long,
        val subtitleEnabled: Boolean,
        val subtitleOn: Boolean,
    )

    private var committed: CommittedPlayback? = null

    private fun commitPlayback(state: VideoUiState) {
        committed = CommittedPlayback(
            cid = state.cid,
            play = state.play,
            currentQn = state.currentQn,
            resumeMs = state.resumeMs,
            danmaku = state.danmaku,
            subtitleCues = state.subtitleCues,
            subtitleLabel = state.subtitleLabel,
            subtitleCid = state.subtitleCid,
            subtitleEnabled = state.subtitleEnabled,
            subtitleOn = state.subtitleOn,
        )
    }

    private fun restoredPlayback(error: String?): VideoUiState? {
        val base = committed ?: return null
        return _state.value.copy(
            switching = false,
            cid = base.cid,
            play = base.play,
            currentQn = base.currentQn,
            resumeMs = base.resumeMs,
            danmaku = base.danmaku,
            subtitleCues = base.subtitleCues,
            subtitleLabel = base.subtitleLabel,
            subtitleCid = base.subtitleCid,
            // 回滚只恢复内容，用户当前的字幕偏好优先
            subtitleEnabled = _state.value.subtitleEnabled,
            subtitleOn = effectiveSubtitleOn(_state.value.subtitleEnabled, base.subtitleCues.size),
            error = error,
        )
    }

    init {
        android.util.Log.i("SubProbe", "vm init bvid=$bvid")
        // 恢复本地偏好：倍速 / 自动连播 / 上次清晰度
        _state.value = _state.value.copy(
            speed = com.openbili.pad.data.local.PlayerPrefsStore.speed(),
            autoNext = com.openbili.pad.data.local.PlayerPrefsStore.autoNext(),
        )

        // 默认清晰度：设置里固定了就用固定的，否则沿用上次选择
        val fixedQn = com.openbili.pad.data.local.PlayerPrefsStore.defaultQn()
        val savedQn = com.openbili.pad.data.local.PlayerPrefsStore.lastQn()
        load(
            when {
                fixedQn > 0 -> fixedQn
                savedQn > 0 -> savedQn
                else -> DEFAULT_QN
            },
        )
    }

    /** 本地下载 → 播放地址（file://） */
    private fun localPlayInfo(
        task: com.openbili.pad.data.download.DownloadTask,
    ): PlayInfo {
        val audio = task.audioFile
        return PlayInfo(
            videoUrl = "file://" + task.videoFile.absolutePath,
            audioUrl = if (audio.exists()) "file://" + audio.absolutePath else "",
            qualityLabel = "离线缓存",
            qualities = emptyList(),
            cid = task.cid,
        )
    }

    /**
     * 只采信官方字幕（上传者/CC）。
     *
     * B站 `x/player/v2` 的 `ai-zh` 轨道实测不可靠：同一 aid/cid 连续请求会随机返回
     * 别的视频的字幕文件（同一请求 6 次拿到 6 个不同 URL，内容与视频无关），
     * 因此直接丢弃 AI 轨道，宁可没有字幕也不串台。
     */
    private suspend fun stableSubtitleTracks(
        aid: Long,
        cid: Long,
        bvid: String,
    ): List<com.openbili.pad.data.model.SubtitleTrack> {
        val tracks = runCatchingCancellable { repository.subtitleTracks(aid, cid, bvid) }
            .getOrDefault(emptyList())
        val official = tracks.filter { !it.lan.startsWith("ai") }
        if (official.isNotEmpty()) return official
        val aiOn = com.openbili.pad.data.local.PlayerPrefsStore.aiSubtitle()
        if (tracks.isNotEmpty() && !aiOn) {
            android.util.Log.i("SubProbe", "ai-only tracks -> skip (aid=$aid cid=$cid)")
        }
        return if (aiOn) tracks.take(1) else emptyList()
    }
    fun load(qn: Int = DEFAULT_QN) {
        loadToken++
        val token = loadToken
        val firstLoad = _state.value.detail == null
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                loading = _state.value.detail == null,
                switching = _state.value.detail != null,
                error = null,
            )

            val detailResult = runCatchingCancellable { repository.videoDetail(bvid) }
            val detail = detailResult.getOrNull()
            if (detail == null) {
                // 离线兜底：有已完成的下载就直接用本地文件播，不去请求网络
                val localTask = if (initialCid > 0) {
                    com.openbili.pad.data.download.DownloadStore.find(bvid, initialCid)
                        ?: com.openbili.pad.data.download.DownloadStore.findByBvid(bvid)
                } else {
                    com.openbili.pad.data.download.DownloadStore.findByBvid(bvid)
                }
                if (localTask != null && localTask.videoFile.exists()) {
                    val page = com.openbili.pad.data.model.PageInfo(
                        cid = localTask.cid,
                        page = 1,
                        part = localTask.pageTitle,
                        duration = 0,
                    )
                    val fakeDetail = com.openbili.pad.data.model.VideoDetail(
                        bvid = bvid,
                        aid = 0L,
                        title = localTask.title,
                        cover = localTask.cover,
                        desc = "",
                        durationSec = 0,
                        pubdate = 0L,
                        upName = "",
                        upFace = "",
                        upMid = 0L,
                        viewCount = 0L,
                        danmakuCount = 0L,
                        likeCount = 0L,
                        coinCount = 0L,
                        favoriteCount = 0L,
                        pages = listOf(page),
                    )
                    _state.value = _state.value.copy(
                        loading = false,
                        switching = false,
                        detail = fakeDetail,
                        cid = localTask.cid,
                        play = localPlayInfo(localTask),
                        danmaku = com.openbili.pad.data.download.DownloadStore.localDanmaku(localTask),
                        error = null,
                    )
                    return@launch
                }
                _state.value = _state.value.copy(
                    loading = false,
                    switching = false,
                    error = com.openbili.pad.data.network.Errors.friendly(
                        detailResult.exceptionOrNull(),
                    ),
                )
                return@launch
            }

            // 多P合集：优先用 B 站云端观看历史里的分P（原生同款），本地记录兜底
            val cloud = runCatchingCancellable { repository.historyPlayback(bvid) }.getOrNull()
            val cloudCid = cloud?.first
            // 被赞弹幕跳转显式指定分 P 时优先于云端/本地记录
            val pageCid = PlaybackCidSelector.cidAtPage(initialPage, detail.pages.map { it.cid })
            val cid = PlaybackCidSelector.select(
                initialCid = if (initialCid > 0) initialCid else pageCid,
                cloudCid = cloudCid,
                localCid = com.openbili.pad.data.local.PlayerPrefsStore.lastCid(bvid),
                currentCid = _state.value.cid,
                pageCids = detail.pages.map { it.cid },
            )
            com.openbili.pad.data.local.PlayerPrefsStore.setLastCid(bvid, cid)
            var subtitleDebug = ""
            val relatedDeferred = async { runCatchingCancellable { repository.related(bvid) }.getOrDefault(emptyList()) }
            val playDeferred = async { runCatchingCancellable { repository.playInfo(bvid, cid, qn) } }
            val danmakuDeferred = async { runCatchingCancellable { repository.danmaku(cid) }.getOrDefault(emptyList()) }
            val grpcQualitiesDeferred = async {
                runCatchingCancellable { repository.playQualitiesGrpc(detail.aid, cid) }
                    .getOrDefault(emptyList())
            }
            val subtitleDeferred = async {
                runCatchingCancellable {
                    val tracks = stableSubtitleTracks(detail.aid, cid, bvid)
                    val track = tracks.firstOrNull { it.lan.startsWith("zh") } ?: tracks.firstOrNull()
                    if (track == null) {
                        subtitleDebug = "no-track"
                        emptyList<com.openbili.pad.data.model.SubtitleCue>() to ""
                    } else {
                        val cues = repository.subtitleCues(track.url)
                        subtitleDebug = "tracks=${tracks.size} cues=${cues.size} ${track.lan}"
                        cues to track.label
                    }
                }.onFailure { subtitleDebug = "err:${it.message}" }
                    .getOrDefault(emptyList<com.openbili.pad.data.model.SubtitleCue>() to "")
            }

            val play = playDeferred.await()
            // 有完成的离线下载就用本地文件播放
            val local = com.openbili.pad.data.download.DownloadStore.find(bvid, cid)
            val playValue = if (local != null && local.videoFile.exists()) {
                play.getOrNull()?.copy(
                    videoUrl = "file://" + local.videoFile.absolutePath,
                    audioUrl = if (local.audioFile.exists()) {
                        "file://" + local.audioFile.absolutePath
                    } else {
                        ""
                    },
                ) ?: play.getOrNull()
            } else {
                play.getOrNull()
            } ?: com.openbili.pad.data.download.DownloadStore.find(bvid, cid)
                ?.let { localPlayInfo(it) }
            val related = relatedDeferred.await()
            val danmakuFromNet = danmakuDeferred.await()
            val danmaku = if (danmakuFromNet.isEmpty()) {
                com.openbili.pad.data.download.DownloadStore.find(bvid, cid)
                    ?.let { com.openbili.pad.data.download.DownloadStore.localDanmaku(it) }
                    ?: danmakuFromNet
            } else {
                danmakuFromNet
            }
            val (subtitleCues, subtitleLabel) = subtitleDeferred.await()
            val grpcQualities = grpcQualitiesDeferred.await()

            if (token != loadToken) return@launch
            android.util.Log.i(
                "SubProbe",
                "apply bvid=$bvid cid=$cid label=$subtitleLabel cues=${subtitleCues.size} " +
                    "first=${subtitleCues.firstOrNull()?.text?.take(20)}",
            )
            _state.value = VideoUiState(

                loading = false,
                myMid = AppContainer.client.uid(),
                switching = false,
                detail = detail,
                play = playValue,
                related = related,
                danmaku = danmaku,
                danmakuOn = _state.value.danmakuOn,
                subtitleCues = subtitleCues,
                subtitleLabel = subtitleLabel,
                subtitleCid = cid,
                subtitleEnabled = subtitleCues.isNotEmpty(),
                subtitleOn = effectiveSubtitleOn(subtitleCues.isNotEmpty(), subtitleCues.size),
                cid = cid,
                currentQn = play.getOrNull()?.qualities?.firstOrNull { it.label == play.getOrNull()?.qualityLabel }?.qn ?: qn,
                grpcQualities = grpcQualities,
                error = play.exceptionOrNull()?.let { com.openbili.pad.data.network.Errors.friendly(it, "取流失败") },
            )

            // 首屏播放内容已应用，先建立一致的快照，避免续播查询晚到时把过渡态当成功状态
            commitPlayback(_state.value)

            // 被赞弹幕跳转：起播位置优先于云端/本地续播点，便于看到弹幕出现
            val explicitStartMs = if (firstLoad && initialStartMs > 0) initialStartMs else 0L
            val resumeMs = if (explicitStartMs > 0) {
                explicitStartMs
            } else if (cloud != null && cloud.first == cid && cloud.third > 0) {
                cloud.third * 1000L
            } else {
                runCatchingCancellable { repository.playbackProgress(detail.aid, cid) }.getOrDefault(0L)
            }
            // playbackProgress 会捕获取消异常；挂起结束后必须重新确认任务仍然有效，
            // 否则用户在等待期间切到别的分P时，这里会把「选中新P、仍在播旧P」的过渡态提交为快照
            if (token != loadToken) return@launch
            currentCoroutineContext().ensureActive()
            if (_state.value.cid != cid) return@launch
            if (resumeMs > 0) {
                _state.value = _state.value.copy(resumeMs = resumeMs)
            }
            // 续播点写回后再次提交，保持快照与界面一致
            commitPlayback(_state.value)

            // 点赞 / 投币 / 收藏状态：并行拉取，任一失败保持原值（首屏不因此报错）
            val likedDeferred = async { runCatchingCancellable { repository.hasLike(detail.aid) } }
            val coinsDeferred = async { runCatchingCancellable { repository.archiveCoins(detail.aid) } }
            val favIdsDeferred = async {
                runCatchingCancellable { repository.favoriteFolderIds(detail.aid) }
            }
            val inWatchLaterDeferred = async {
                val cached = videoWatchLaterCache.get()
                val aids = cached ?: runCatchingCancellable {
                    repository.watchLater().map { it.aid }.toSet()
                }.getOrDefault(emptySet()).also { videoWatchLaterCache.put(it) }
                detail.aid in aids
            }
            val liked = likedDeferred.await().getOrDefault(_state.value.liked)
            val coins = coinsDeferred.await().getOrDefault(_state.value.coins)
            val favIds = favIdsDeferred.await().getOrDefault(emptyList())
            _state.value = _state.value.copy(
                liked = liked,
                coins = coins,
                favorited = isFavorited(favIds),
                inWatchLater = inWatchLaterDeferred.await(),
            )

            loadComments()
        }
    }

    /** 上报播放进度（秒）到服务端，供其他客户端续播 */
    fun reportProgress(positionMs: Long, boundCid: Long = 0L) {
        val current = _state.value
        val detail = current.detail ?: return
        // 切 P 期间 player 里还是旧流：进度必须记到「播放器实际加载的 cid」；
        // boundCid 由续播钩子按 key 捕获，避免回调延迟时读到刚切过去的新 cid
        val playingCid = boundCid.takeIf { it > 0 }
            ?: current.play?.cid?.takeIf { it > 0 }
            ?: current.cid
        if (playingCid <= 0 || positionMs <= 0) return
        // 按时间节流；允许向后拖动（进度回退）立即上报，避免云端长期停留在旧位置
        val now = SystemClock.elapsedRealtime()
        val goingBack = lastReportedPositionMs >= 0 && positionMs + 5_000 < lastReportedPositionMs
        if (!goingBack && now - lastReportedAtMs < 10_000) return
        lastReportedAtMs = now
        lastReportedPositionMs = positionMs
        viewModelScope.launch {
            runCatchingCancellable {
                repository.reportProgress(detail.aid, playingCid, positionMs / 1000)
            }
        }
    }

    /** 点赞 / 取消点赞（先本地乐观更新，失败回滚） */
    fun toggleLike() {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.likeBusy) return
        val target = !current.liked
        _state.value = current.copy(
            liked = target,
            likeBusy = true,
            detail = detail.copy(
                likeCount = (detail.likeCount + if (target) 1 else -1).coerceAtLeast(0),
            ),
        )
        viewModelScope.launch {
            runCatchingCancellable { repository.setLike(detail.aid, target) }
                .onSuccess {
                    _state.value = _state.value.copy(likeBusy = false, likeError = null)
                }
                .onFailure { error ->
                    val back = _state.value.detail
                    _state.value = _state.value.copy(
                        liked = !target,
                        likeBusy = false,
                        likeError = com.openbili.pad.data.network.Errors.friendly(error, "点赞失败"),
                        detail = back?.copy(
                            likeCount = (back.likeCount + if (target) -1 else 1).coerceAtLeast(0),
                        ),
                    )
                }
        }
    }

    /** 投币（count 1 或 2，顺带点赞） */
    // 原生投币弹窗默认 2 枚（不足时自动降级）
    fun addCoin(count: Int = 2) {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.coinBusy) return
        val coins = count.coerceIn(1, 2 - current.coins).coerceAtLeast(1)
        _state.value = current.copy(coinBusy = true, coinMessage = null)
        viewModelScope.launch {
            runCatchingCancellable { repository.addCoin(detail.aid, coins, alsoLike = !current.liked) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        coinBusy = false,
                        coinMessage = if (coins == 2) "投币 2 枚成功" else "投币成功",
                        liked = true,
                        coins = (current.coins + coins).coerceAtMost(2),
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        coinBusy = false,
                        coinMessage = com.openbili.pad.data.network.Errors.friendly(error, "投币失败"),
                    )
                }
        }
    }

    /**
     * 一键三连：点赞 + 投币 + 收藏（缺哪项补哪项）。
     * 与原生 App 一样，三个动作走各自的官方接口，没有额外的「三连」API。
     */
    fun tripleAction() {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.tripleBusy) return
        _state.value = current.copy(
            tripleBusy = true,
            tripleMessage = null,
            tripleTitle = null,
            tripleOutcome = null,
            tripleTap = current.tripleTap + 1,
        )
        viewModelScope.launch {
            val done = mutableListOf<String>()
            val skipped = mutableListOf<String>()
            val failed = mutableListOf<String>()
            try {
                // 1) 点赞
                if (!_state.value.liked) {
                    runCatchingCancellable { repository.setLike(detail.aid, true) }
                        .onSuccess {
                            done += "点赞"
                            _state.value = _state.value.copy(liked = true)
                        }
                        .onFailure { failed += "点赞" }
                } else {
                    skipped += "点赞"
                }

                // 2) 投币（已投过就跳过；查不到投币状态时宁可不投，避免重复扣币）
                val coinsResult = runCatchingCancellable { repository.archiveCoins(detail.aid) }
                when {
                    coinsResult.isFailure -> failed += "投币"
                    coinsResult.getOrDefault(0) == 0 -> {
                        runCatchingCancellable { repository.addCoin(detail.aid, 1, alsoLike = false) }
                            .onSuccess {
                                done += "投币"
                                _state.value = _state.value.copy(coins = 1)
                            }
                            .onFailure { failed += "投币" }
                    }
                    else -> skipped += "投币"
                }

                // 3) 收藏到默认收藏夹（已在任意夹收藏则跳过）
                if (_state.value.favorited) {
                    skipped += "收藏"
                } else {
                    val uid = AppContainer.client.uid()
                    val folders = runCatchingCancellable { repository.favFolders(uid) }.getOrDefault(emptyList())
                    val folder = defaultFavFolder(folders)
                    if (folder == null) {
                        failed += "收藏"
                    } else {
                        runCatchingCancellable { repository.setFavorite(detail.aid, folder.id, true) }
                            .onSuccess {
                                done += "收藏"
                                _state.value = _state.value.copy(favorited = true)
                            }
                            .onFailure { failed += "收藏" }
                    }
                }

                val outcome = when {
                    failed.isNotEmpty() && done.isEmpty() -> TripleOutcome.FAILED
                    failed.isNotEmpty() -> TripleOutcome.PARTIAL
                    done.isEmpty() -> TripleOutcome.ALREADY
                    else -> TripleOutcome.SUCCESS
                }
                val title = when (outcome) {
                    TripleOutcome.SUCCESS -> "三连成功"
                    TripleOutcome.PARTIAL -> "部分完成"
                    TripleOutcome.ALREADY -> "已经三连过"
                    TripleOutcome.FAILED -> "三连失败"
                }
                val message = buildString {
                    if (done.isNotEmpty()) append("已${done.joinToString("+")}")
                    if (failed.isNotEmpty()) {
                        if (isNotEmpty()) append("；")
                        append("失败：${failed.joinToString("、")}")
                    }
                    if (skipped.isNotEmpty()) {
                        if (isNotEmpty()) append("；")
                        append("跳过：${skipped.joinToString("、")}")
                    }
                    if (isEmpty()) append("三连完成")
                }
                _state.value = _state.value.copy(
                    tripleBusy = false,
                    tripleMessage = message,
                    tripleTitle = title,
                    tripleOutcome = outcome,
                    tripleResultSeq = _state.value.tripleResultSeq + 1,
                )
                if (outcome == TripleOutcome.FAILED || failed.isNotEmpty()) {
                    scheduleTripleMessageClear(message)
                }
            } catch (error: Throwable) {
                val message = com.openbili.pad.data.network.Errors.friendly(error, "三连失败")
                _state.value = _state.value.copy(
                    tripleBusy = false,
                    tripleMessage = message,
                    tripleTitle = "三连失败",
                    tripleOutcome = TripleOutcome.FAILED,
                    tripleResultSeq = _state.value.tripleResultSeq + 1,
                )
                scheduleTripleMessageClear(message)
            }
        }
    }

    /** 失败/部分失败的行内文案只保留 3s，避免长期占据操作区；成功文案保留到下次操作。 */
    private fun scheduleTripleMessageClear(message: String) {
        tripleMessageJob?.cancel()
        tripleMessageJob = viewModelScope.launch {
            delay(3_000)
            if (_state.value.tripleMessage == message) {
                _state.value = _state.value.copy(tripleMessage = null)
            }
        }
    }

    /** 收藏 / 取消收藏（任意收藏夹都算已收藏；取消时清掉所有副本） */
    fun toggleFavorite() {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.favoriteBusy) return
        val target = !current.favorited
        val uid = AppContainer.client.uid()
        _state.value = current.copy(favoriteBusy = true)
        viewModelScope.launch {
            if (target) {
                val folders = runCatchingCancellable { repository.favFolders(uid) }
                    .getOrDefault(emptyList())
                val folder = defaultFavFolder(folders)
                if (folder == null) {
                    _state.value = _state.value.copy(
                        favoriteBusy = false,
                        coinMessage = "没有可用的收藏夹",
                    )
                    return@launch
                }
                runCatchingCancellable { repository.setFavorite(detail.aid, folder.id, true) }
                    .onSuccess {
                        _state.value = _state.value.copy(favoriteBusy = false, favorited = true)
                    }
                    .onFailure { error ->
                        _state.value = _state.value.copy(
                            favoriteBusy = false,
                            coinMessage = com.openbili.pad.data.network.Errors.friendly(error, "收藏失败"),
                        )
                    }
            } else {
                val folderIds = runCatchingCancellable { repository.favoriteFolderIds(detail.aid) }
                    .getOrDefault(emptyList())
                var error: Throwable? = null
                folderIds.forEach { folderId ->
                    runCatchingCancellable { repository.setFavorite(detail.aid, folderId, false) }
                        .onFailure { error = it }
                }
                _state.value = _state.value.copy(
                    favoriteBusy = false,
                    favorited = if (error == null) false else _state.value.favorited,
                    coinMessage = error?.let {
                        com.openbili.pad.data.network.Errors.friendly(it, "取消收藏失败")
                    },
                )
            }
        }
    }

    /** 稍后再看：已在列表则移除，否则加入 */
    fun toggleWatchLater() {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.watchLaterBusy) return
        val target = !current.inWatchLater
        _state.value = current.copy(watchLaterBusy = true, inWatchLater = target)
        viewModelScope.launch {
            runCatchingCancellable {
                if (target) repository.addWatchLater(detail.aid)
                else repository.removeWatchLater(detail.aid)
            }
                .onSuccess {
                    if (target) videoWatchLaterCache.add(detail.aid)
                    else videoWatchLaterCache.remove(detail.aid)
                    _state.value = _state.value.copy(
                        watchLaterBusy = false,
                        tripleMessage = if (target) "已加入稍后再看" else "已移出稍后再看",
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        watchLaterBusy = false,
                        inWatchLater = !target,
                        tripleMessage = com.openbili.pad.data.network.Errors.friendly(error, "操作失败"),
                    )
                }
        }
    }

    /** 打开收藏夹选择弹窗：拉收藏夹列表 + 当前视频所在收藏夹 */
    fun openFavoriteDialog() {
        val detail = _state.value.detail ?: return
        _state.value = _state.value.copy(showFavDialog = true, favLoading = true)
        viewModelScope.launch {
            val uid = AppContainer.client.uid()
            val folders = runCatchingCancellable { repository.favFolders(uid) }.getOrDefault(emptyList())
            val checked = runCatchingCancellable { repository.favoriteFolderIds(detail.aid) }
                .getOrDefault(emptyList())
                .toSet()
            // 原生：没收藏过时默认勾选「默认收藏夹」，由用户点「确定」才提交
            val preselect = if (checked.isEmpty()) {
                val def = folders.firstOrNull { it.title.contains("默认") } ?: folders.firstOrNull()
                def?.let { setOf(it.id) } ?: emptySet()
            } else {
                checked
            }
            _state.value = _state.value.copy(
                favFolders = folders,
                favChecked = preselect,
                favOriginal = checked,
                favLoading = false,
                favorited = favoritedAfterSelection(checked),
            )
        }
    }

    /** 新建收藏夹并刷新弹窗里的列表 */
    fun createFavFolder(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatchingCancellable { repository.createFavFolder(title) }
                .onSuccess {
                    val uid = AppContainer.client.uid()
                    val folders = runCatchingCancellable { repository.favFolders(uid) }
                        .getOrDefault(emptyList())
                    _state.value = _state.value.copy(
                        favFolders = folders,
                        coinMessage = "收藏夹「${title.trim()}」已创建",
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        coinMessage = com.openbili.pad.data.network.Errors.friendly(error, "新建收藏夹失败"),
                    )
                }
        }
    }

    /** 重命名收藏夹 */
    fun renameFavFolder(folderId: Long, title: String) {
        if (folderId <= 0 || title.isBlank()) return
        viewModelScope.launch {
            runCatchingCancellable { repository.renameFavFolder(folderId, title) }
                .onSuccess { refreshFavFolders("已重命名为「${title.trim()}」") }
                .onFailure { error ->
                    _state.value = _state.value.copy(coinMessage = com.openbili.pad.data.network.Errors.friendly(error, "重命名失败"))
                }
        }
    }

    /** 删除收藏夹 */
    fun deleteFavFolder(folderId: Long) {
        if (folderId <= 0) return
        viewModelScope.launch {
            runCatchingCancellable { repository.deleteFavFolder(folderId) }
                .onSuccess {
                    refreshFavFolders("收藏夹已删除")
                    val checked = _state.value.favChecked - folderId
                    _state.value = _state.value.copy(favChecked = checked, favorited = checked.isNotEmpty())
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(coinMessage = com.openbili.pad.data.network.Errors.friendly(error, "删除失败"))
                }
        }
    }

    private suspend fun refreshFavFolders(message: String) {
        val uid = AppContainer.client.uid()
        val folders = runCatchingCancellable { repository.favFolders(uid) }.getOrDefault(emptyList())
        _state.value = _state.value.copy(favFolders = folders, coinMessage = message)
    }

    fun closeFavoriteDialog() {
        _state.value = _state.value.copy(showFavDialog = false)
    }

    /** 弹窗里勾选/取消收藏夹：只改本地选择，点「确定」才提交（与原生一致） */
    fun toggleFavoriteFolder(folderId: Long) {
        if (folderId <= 0) return
        val checked = _state.value.favChecked
        val next = if (folderId in checked) checked - folderId else checked + folderId
        _state.value = _state.value.copy(favChecked = next)
    }

    /** 提交收藏选择：与打开时的原始状态做 diff */
    fun confirmFavoriteSelection() {
        val detail = _state.value.detail ?: return
        val current = _state.value
        if (current.favoriteBusy) return
        val added = current.favChecked - current.favOriginal
        val removed = current.favOriginal - current.favChecked
        _state.value = current.copy(favoriteBusy = true)
        viewModelScope.launch {
            var error: String? = null
            added.forEach { folderId ->
                runCatchingCancellable { repository.setFavorite(detail.aid, folderId, true) }
                    .onFailure { error = com.openbili.pad.data.network.Errors.friendly(it, "收藏失败") }
            }
            removed.forEach { folderId ->
                runCatchingCancellable { repository.setFavorite(detail.aid, folderId, false) }
                    .onFailure { error = com.openbili.pad.data.network.Errors.friendly(it, "取消收藏失败") }
            }
            _state.value = _state.value.copy(
                favoriteBusy = false,
                favorited = favoritedAfterSelection(_state.value.favChecked),
                showFavDialog = error != null,
                coinMessage = error ?: "已更新收藏",
            )
        }
    }

    /** 发评论；replyTo 非空表示回复该评论 */
    fun postComment(
        text: String,
        replyTo: com.openbili.pad.data.model.Comment? = null,
        rootId: Long = 0L,
    ) {
        val detail = _state.value.detail ?: return
        if (_state.value.commentPosting) return
        if (text.isBlank()) return
        _state.value = _state.value.copy(commentPosting = true, commentError = null)
        viewModelScope.launch {
            if (myAvatar.isBlank()) {
                runCatchingCancellable { repository.myInfo() }.getOrNull()?.let { (name, face) ->
                    if (name.isNotBlank()) myName = name
                    myAvatar = face
                }
            }
            runCatchingCancellable {
                if (replyTo == null) {
                    repository.postComment(detail.aid, text)
                } else {
                    repository.postComment(
                        detail.aid,
                        text,
                        root = if (rootId > 0) rootId else replyTo.id,
                        parent = replyTo.id,
                    )
                }
            }
                .onSuccess { rpid ->
                    // 乐观插入：自己的评论立即出现在列表里（不依赖服务端回读）
                    val local = Comment(
                        id = if (rpid > 0) rpid else System.currentTimeMillis(),
                        mid = AppContainer.client.uid(),
                        user = myName,
                        avatar = myAvatar,
                        level = 0,
                        text = text.trim(),
                        like = 0,
                        timeSec = System.currentTimeMillis() / 1000,
                        replyCount = 0,
                        previews = emptyList(),
                        local = true,
                    )
                    val current = _state.value
                    if (replyTo == null) {
                        _state.value = current.copy(
                            commentPosting = false,
                            commentError = null,
                            comments = insertSentRootComment(local, current.comments),
                            commentTotal = if (current.commentTotal > 0) current.commentTotal + 1 else 0,
                        )
                    } else {
                        val root = if (rootId > 0) rootId else replyTo.id
                        val thread = current.threads[root] ?: CommentThread()
                        _state.value = current.copy(
                            commentPosting = false,
                            commentError = null,
                            comments = current.comments.map {
                                if (it.id == root) it.copy(replyCount = it.replyCount + 1) else it
                            },
                            threads = current.threads + (
                                root to thread.copy(
                                    replies = mergeThreadReplies(thread.replies, thread.replies + local),
                                    expanded = true,
                                )
                                ),
                        )
                    }
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        commentPosting = false,
                        commentError = com.openbili.pad.data.network.Errors.friendly(error, "评论发送失败"),
                    )
                }
        }
    }

    /** 拉第一页评论 */
    fun loadComments() {
        val detail = _state.value.detail ?: return
        // 新请求作废旧请求：排序切换时不会因为 commentsLoading 而被直接吞掉
        val token = commentsGate.next()
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            _state.value = _state.value.copy(commentsLoading = true)
            runCatchingCancellable { repository.comments(detail.aid, 1, sort = _state.value.commentSort) }
                .onSuccess { (list, hasMore, total) ->
                    if (!commentsGate.isCurrent(token)) return@onSuccess
                    _state.value = _state.value.copy(
                        comments = mergeRootComments(list, _state.value.comments),
                        commentPage = 1,
                        commentTotal = total,
                        commentsEnd = !hasMore || list.isEmpty(),
                        commentsLoading = false,
                    )
                }
                .onFailure {
                    if (!commentsGate.isCurrent(token)) return@onFailure
                    _state.value = _state.value.copy(commentsLoading = false, commentsEnd = true)
                }
        }
    }

    /** 评论区滚动到底部 */
    /** 切换评论排序（热度/最新），清空后重新拉第一页 */
    fun setCommentSort(sort: Int) {
        if (_state.value.commentSort == sort) return
        _state.value = _state.value.copy(
            commentSort = sort,
            comments = emptyList(),
            commentPage = 0,
            commentTotal = 0,
            commentsEnd = false,
            threads = emptyMap(),
        )
        loadComments()
    }

    fun loadMoreComments() {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.commentsLoading || current.commentsEnd || current.commentPage == 0) return
        val token = commentsGate.currentToken()
        viewModelScope.launch {
            _state.value = current.copy(commentsLoading = true)
            runCatchingCancellable {
                repository.comments(
                    detail.aid,
                    current.commentPage + 1,
                    sort = current.commentSort,
                )
            }
                .onSuccess { (list, hasMore, total) ->
                    if (!commentsGate.isCurrent(token)) return@onSuccess
                    _state.value = _state.value.copy(
                        // 用最新列表合并，避免加载期间新发的评论被旧快照覆盖
                        comments = (_state.value.comments + list).distinctBy { it.id },
                        commentPage = current.commentPage + 1,
                        commentTotal = if (total > 0) total else current.commentTotal,
                        commentsEnd = !hasMore || list.isEmpty(),
                        commentsLoading = false,
                    )
                }
                .onFailure {
                    if (!commentsGate.isCurrent(token)) return@onFailure
                    _state.value = _state.value.copy(commentsLoading = false, commentsEnd = true)
                }
        }
    }

    fun toggleDanmaku() {
        _state.value = _state.value.copy(danmakuOn = !_state.value.danmakuOn)
    }

    /** 展开/收起楼中楼，首次展开时拉取回复 */
    fun toggleReplies(comment: Comment) {
        val current = _state.value
        val thread = current.threads[comment.id] ?: CommentThread()

        if (thread.expanded || thread.replies.isNotEmpty() || thread.loading) {
            _state.value = current.copy(
                threads = current.threads + (comment.id to thread.copy(expanded = !thread.expanded)),
            )
            return
        }
        loadThreadPage(comment, 1)
    }

    /** 楼中楼翻页（页数多时由分页器调用）；page 从 1 开始 */
    fun loadThreadPage(comment: Comment, page: Int) {
        val detail = _state.value.detail ?: return
        val thread = _state.value.threads[comment.id] ?: CommentThread()
        if (thread.loading) return
        val token = threadGate(comment.id).next()

        _state.value = _state.value.copy(
            threads = _state.value.threads + (
                comment.id to thread.copy(expanded = true, loading = true, page = page)
                ),
        )
        viewModelScope.launch {
            runCatchingCancellable { repository.replies(detail.aid, comment.id, page = page, pageSize = THREAD_PAGE_SIZE) }
                .onSuccess { (list, hasMore) ->
                    if (!threadGate(comment.id).isCurrent(token)) return@onSuccess
                    val latest = _state.value.threads[comment.id] ?: CommentThread()
                    _state.value = _state.value.copy(
                        threads = _state.value.threads + (
                            comment.id to latest.copy(
                                replies = mergeThreadReplies(list, latest.replies),
                                loading = false,
                                end = !hasMore,
                                page = page,
                            )
                            ),
                    )
                }
                .onFailure {
                    if (!threadGate(comment.id).isCurrent(token)) return@onFailure
                    val latest = _state.value.threads[comment.id] ?: CommentThread()
                    _state.value = _state.value.copy(
                        threads = _state.value.threads + (
                            comment.id to latest.copy(loading = false, end = true)
                            ),
                    )
                }
        }
    }



    /** 评论点赞（需要登录：csrf 在 Cookie 的 bili_jct 里） */
    fun likeComment(comment: Comment) {
        val current = _state.value
        val detail = current.detail ?: return
        val csrf = AppContainer.cookieStore.value("bili_jct").orEmpty()
        if (csrf.isBlank()) return

        val liked = current.likedIds.contains(comment.id)
        viewModelScope.launch {
            val ok = runCatchingCancellable { repository.likeComment(detail.aid, comment.id, !liked, csrf) }
                .getOrDefault(false)
            if (!ok) return@launch
            val delta = if (liked) -1 else 1
            _state.value = _state.value.copy(
                comments = _state.value.comments.map {
                    if (it.id == comment.id) it.copy(like = (it.like + delta).coerceAtLeast(0)) else it
                },
                likedIds = if (liked) _state.value.likedIds - comment.id
                else _state.value.likedIds + comment.id,
            )
        }
    }

    /** 删除自己的评论/楼中楼（原生同款接口） */
    fun deleteComment(comment: Comment) {
        val detail = _state.value.detail ?: return
        viewModelScope.launch {
            runCatchingCancellable { repository.deleteComment(detail.aid, comment.id) }
                .onSuccess {
                    android.util.Log.i("SubProbe", "deleted rpid=${comment.id}")
                    // 本地移除：主评论直接从列表删；楼中楼则从所属 thread 删，并同步楼数
                    val threads = _state.value.threads
                    val ownerId = threads.entries
                        .firstOrNull { (_, thread) -> thread.replies.any { it.id == comment.id } }
                        ?.key
                    val cleanedThreads = threads
                        .mapValues { (_, thread) ->
                            thread.copy(replies = thread.replies.filterNot { it.id == comment.id })
                        }
                        // 删空的楼中楼 thread 直接丢弃，避免出现「展开但没有回复」的空块
                        .filterValues { it.replies.isNotEmpty() || it.loading }
                        .minus(comment.id)
                    _state.value = _state.value.copy(
                        comments = _state.value.comments
                            .filterNot { it.id == comment.id }
                            .map {
                                if (ownerId != null && it.id == ownerId) {
                                    it.copy(replyCount = (it.replyCount - 1).coerceAtLeast(0))
                                } else {
                                    it
                                }
                            },
                        threads = cleanedThreads,
                    )
                }
                .onFailure {
                    android.util.Log.w("SubProbe", "delete fail rpid=${comment.id}: ${it.message}")
                    _state.value = _state.value.copy(
                        commentError = com.openbili.pad.data.network.Errors.friendly(it, "删除失败"),
                    )
                }
        }
    }

    /** 楼中楼点赞：接口与主评论相同，rpid 传回复 id */
    fun likeReply(reply: Comment) {
        val current = _state.value
        val detail = current.detail ?: return
        val csrf = AppContainer.cookieStore.value("bili_jct").orEmpty()
        if (csrf.isBlank()) return

        val liked = current.likedReplyIds.contains(reply.id)
        viewModelScope.launch {
            val ok = runCatchingCancellable { repository.likeComment(detail.aid, reply.id, !liked, csrf) }
                .getOrDefault(false)
            if (!ok) return@launch
            val delta = if (liked) -1 else 1
            _state.value = _state.value.copy(
                threads = _state.value.threads.mapValues { (_, thread) ->
                    thread.copy(
                        replies = thread.replies.map {
                            if (it.id == reply.id) {
                                it.copy(like = (it.like + delta).coerceAtLeast(0))
                            } else {
                                it
                            }
                        },
                    )
                },
                likedReplyIds = if (liked) _state.value.likedReplyIds - reply.id
                else _state.value.likedReplyIds + reply.id,
            )
        }
    }

    /** 设置播放倍速（本地记忆） */
    /** 发送弹幕：成功后本地追加一条，立刻能在画面上看到 */
    fun sendDanmaku(
        text: String,
        mode: Int,
        progressMs: Long,
        color: Int = 0xFFFFFF,
        fontSize: Int = 25,
    ) {
        val content = text.trim()
        if (content.isEmpty()) return
        val current = _state.value
        if (current.danmakuSending) return
        val cid = current.cid
        val bvid = current.detail?.bvid.orEmpty()
        if (cid <= 0L || bvid.isBlank()) {
            _state.value = current.copy(danmakuMessage = "视频还没加载好")
            return
        }
        _state.value = current.copy(danmakuSending = true, danmakuMessage = null)
        viewModelScope.launch {
            runCatchingCancellable {
                repository.sendDanmaku(cid, bvid, content, progressMs, mode, color, fontSize)
            }
                .onSuccess {
                    _state.value = _state.value.copy(
                        danmakuSending = false,
                        danmakuMessage = "弹幕已发送",
                        danmaku = _state.value.danmaku + DanmakuItem(
                            timeMs = progressMs,
                            mode = mode,
                            color = color,
                            text = content,
                        ),
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        danmakuSending = false,
                        danmakuMessage = com.openbili.pad.data.network.Errors.friendly(it, "弹幕发送失败"),
                    )
                }
        }
    }

    /** 开关字幕：只改用户偏好，是否有字幕内容由当前分 P 决定 */
    fun toggleSubtitle() {
        val enabled = !_state.value.subtitleEnabled
        _state.value = _state.value.copy(
            subtitleEnabled = enabled,
            subtitleOn = effectiveSubtitleOn(enabled, _state.value.subtitleCues.size),
        )
    }

    fun clearDanmakuMessage() {
        _state.value = _state.value.copy(danmakuMessage = null)
    }
    fun setSpeed(rate: Float) {
        _state.value = _state.value.copy(speed = rate)
        com.openbili.pad.data.local.PlayerPrefsStore.setSpeed(rate)
    }

    /** 自动连播开关（本地记忆） */
    fun setAutoNext(enabled: Boolean) {
        _state.value = _state.value.copy(autoNext = enabled)
        com.openbili.pad.data.local.PlayerPrefsStore.setAutoNext(enabled)
    }

    /** 相关推荐「换一换 / 下拉刷新」：重新拉一次；若服务端返回同一批就本地打乱顺序 */
    fun refreshRelated() {
        val bvid = _state.value.detail?.bvid ?: return
        if (_state.value.relatedRefreshing) return
        viewModelScope.launch {
            _state.value = _state.value.copy(relatedRefreshing = true)
            val fresh = runCatchingCancellable { repository.related(bvid) }.getOrDefault(emptyList())
            val currentOrder = _state.value.related.map { it.bvid }
            val next = if (fresh.isNotEmpty() && fresh.map { it.bvid } == currentOrder) {
                fresh.shuffled()
            } else {
                fresh
            }
            _state.value = _state.value.copy(
                related = if (next.isEmpty()) _state.value.related else next,
                relatedRefreshing = false,
            )
        }
    }

    /**
     * 离线下载：可指定清晰度，可整部（所有分P）批量入队。
     * [qn] <= 0 表示跟随当前清晰度；超过 1080P 的一律压到 80（4K 一集 8GB 太夸张）。
     */
    fun downloadPages(qn: Int, allPages: Boolean) {
        val current = _state.value
        val detail = current.detail ?: return
        val resolvedQn = when {
            qn in 1..80 -> qn
            qn > 80 -> 80
            current.currentQn in 1..80 -> current.currentQn
            current.currentQn > 80 -> 80
            else -> 80
        }
        val targets = if (allPages) {
            detail.pages.ifEmpty { emptyList() }
        } else {
            detail.pages.filter { it.cid == current.cid }.ifEmpty { detail.pages.take(1) }
        }
        targets.forEach { page ->
            com.openbili.pad.data.download.DownloadManager.enqueue(
                com.openbili.pad.data.download.DownloadTask(
                    id = "${detail.bvid}_${page.cid}_$resolvedQn",
                    bvid = detail.bvid,
                    cid = page.cid,
                    qn = resolvedQn,
                    title = detail.title,
                    pageTitle = page.part,
                    cover = detail.cover,
                ),
            )
        }
    }

    fun selectQuality(qn: Int) {
        val current = _state.value
        if (current.detail == null || qn == current.currentQn) return
        // 记录本次清晰度请求针对的分 P：切 P 或再次改清晰度后，旧结果不得覆盖新画面
        val targetCid = current.cid
        val token = qualityGate.next()
        qualityJob?.cancel()
        qualityJob = viewModelScope.launch {
            _state.value = _state.value.copy(switching = true)
            val play = runCatchingCancellable { repository.playInfo(bvid, targetCid, qn) }
            if (!qualityGate.isCurrent(token)) return@launch
            currentCoroutineContext().ensureActive()
            if (_state.value.cid != targetCid) return@launch
            _state.value = _state.value.copy(
                switching = false,
                play = play.getOrNull() ?: _state.value.play,
                currentQn = if (play.isSuccess) qn else _state.value.currentQn,
                error = play.exceptionOrNull()?.let { com.openbili.pad.data.network.Errors.friendly(it, "切换清晰度失败") },
            )
            if (play.isSuccess) {
                commitPlayback(_state.value)
                com.openbili.pad.data.local.PlayerPrefsStore.setLastQn(qn)
            }
        }
    }

    fun selectPage(cid: Long) {
        val current = _state.value
        if (current.detail == null || cid == current.cid) return
        val token = pageGate.next()
        pageJob?.cancel()
        // 切 P 后，之前在途的清晰度请求也不能再写播放器
        qualityGate.next()
        qualityJob?.cancel()
        loadToken++            // 让还在跑的整页加载作废，避免旧字幕回写
        loadJob?.cancel()
        _state.value = current.copy(
            switching = true,
            cid = cid,
            // 切 P 必须清掉上一集的续播点，否则会跳到旧位置
            resumeMs = 0L,
            danmaku = emptyList(),
            subtitleCues = emptyList(),
            subtitleLabel = "",
            // 只临时隐藏内容，不改用户偏好 subtitleEnabled
            subtitleOn = false,
        )
        pageJob = viewModelScope.launch {
            val play = runCatchingCancellable { repository.playInfo(bvid, cid, current.currentQn) }
            if (!pageGate.isCurrent(token)) return@launch
            val newQualityAlreadyApplied = pageFailureKeepsCommittedStream(
                playFailed = play.isFailure,
                committedCid = committed?.cid,
                cid = cid,
            )
            if (play.isFailure && !newQualityAlreadyApplied) {
                // 取流失败：恢复到“最后一次成功应用”的播放状态。
                // 连续切 P 时 current 可能是“新选中、旧画面”的过渡态，不能直接拿它回滚。
                val friendly = play.exceptionOrNull()
                    ?.let { com.openbili.pad.data.network.Errors.friendly(it, "切换分P失败") }
                _state.value = restoredPlayback(friendly) ?: _state.value.copy(
                    switching = false,
                    cid = current.cid,
                    play = current.play,
                    resumeMs = current.resumeMs,
                    danmaku = current.danmaku,
                    subtitleCues = current.subtitleCues,
                    subtitleLabel = current.subtitleLabel,
                    subtitleCid = current.subtitleCid,
                    subtitleEnabled = current.subtitleEnabled,
                    subtitleOn = effectiveSubtitleOn(
                        current.subtitleEnabled,
                        current.subtitleCues.size,
                    ),
                    error = friendly,
                )
                return@launch
            }
            // 新 cid 的清晰度请求已成功时，旧清晰度请求失败并不代表这个分P不可用：
            // 继续加载弹幕/字幕/续播点，只是不要用失败的 play 覆盖已经生效的新流。
            val playInfo = play.getOrNull()
            val danmaku = runCatchingCancellable { repository.danmaku(cid) }.getOrDefault(emptyList())
            if (!pageGate.isCurrent(token)) return@launch
            // 切P后按新 cid 重新拉字幕，避免显示上一集的字幕
            val tracks = stableSubtitleTracks(current.detail?.aid ?: 0L, cid, bvid)
            val track = tracks.firstOrNull { it.lan.startsWith("zh") } ?: tracks.firstOrNull()
            val newCues = track?.let {
                runCatchingCancellable { repository.subtitleCues(it.url) }.getOrDefault(emptyList())
            } ?: emptyList()
            if (!pageGate.isCurrent(token)) return@launch
            currentCoroutineContext().ensureActive()
            val resume = runCatchingCancellable {
                repository.playbackProgress(current.detail?.aid ?: 0L, cid)
            }.getOrDefault(0L)
            // 挂起期间用户可能又切了 P：旧请求不能再把 resumeMs/字幕写回新状态
            if (!pageGate.isCurrent(token)) return@launch
            currentCoroutineContext().ensureActive()
            com.openbili.pad.data.local.PlayerPrefsStore.setLastCid(bvid, cid)
            // 切 P 加载期间用户可能又改了清晰度且已成功：旧 pageJob 不能把清晰度覆盖回去
            val committedNow = committed
            val qualityWon = newQualityAlreadyApplied || (
                committedNow != null &&
                    committedNow.cid == cid &&
                    committedNow.currentQn != current.currentQn
                )
            _state.value = _state.value.copy(
                switching = false,
                play = if (qualityWon) _state.value.play else playInfo,
                currentQn = if (qualityWon) _state.value.currentQn else current.currentQn,
                danmaku = danmaku,
                resumeMs = resume,
                subtitleCues = newCues,
                subtitleLabel = track?.label.orEmpty(),
                subtitleCid = cid,
                // 用户偏好跨分 P 保留；当前分 P 没有字幕时不显示
                subtitleOn = effectiveSubtitleOn(_state.value.subtitleEnabled, newCues.size),
            )
            commitPlayback(_state.value)
        }
    }
    override fun onCleared() {
        android.util.Log.i("SubProbe", "vm cleared bvid=$bvid")
    }

    companion object {
        const val DEFAULT_QN = 80

        fun factory(
            bvid: String,
            initialCid: Long = 0L,
            startMs: Long = 0L,
            initialPage: Int = 0,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                VideoViewModel(
                    bvid = bvid,
                    repository = AppContainer.repository,
                    initialCid = initialCid,
                    initialPage = initialPage,
                    initialStartMs = startMs,
                )
            }
        }
    }
}

/**
 * 稍后再看 aid 集合的短缓存：列表接口较重，60s 内进多个视频页只请求一次；
 * 切 P / 重新进页面不再重复拉全量列表。空集合也算有效缓存。
 */
internal class WatchLaterCache(
    private val ttlMs: Long = 60_000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var loadedAt = 0L
    private var loaded = false
    private var aids: Set<Long> = emptySet()

    fun get(): Set<Long>? =
        if (loaded && now() - loadedAt < ttlMs) aids else null

    fun put(values: Set<Long>) {
        aids = values.toSet()
        loadedAt = now()
        loaded = true
    }

    fun add(aid: Long) {
        if (loaded) aids = aids + aid
    }

    fun remove(aid: Long) {
        if (loaded) aids = aids - aid
    }

    fun invalidate() {
        loaded = false
    }
}

/** 进程内共享，ViewModel 重建后仍能命中 60s 窗口。 */
internal val videoWatchLaterCache = WatchLaterCache()

private const val THREAD_PAGE_SIZE = 20

/**
 * 切 P 的旧清晰度请求失败时，若同一个新 cid 已有一段成功提交的流，
 * 不能回滚到上一个分P；应保留新流并继续补弹幕/字幕/续播点。
 */
internal fun pageFailureKeepsCommittedStream(
    playFailed: Boolean,
    committedCid: Long?,
    cid: Long,
): Boolean = playFailed && committedCid == cid

/**
 * 字幕是否真正显示 = 用户偏好开启，且当前分 P 已有字幕内容。
 * 切 P 过渡态清空的是内容，不是偏好。
 */
internal fun effectiveSubtitleOn(enabled: Boolean, cueCount: Int): Boolean =
    enabled && cueCount > 0
