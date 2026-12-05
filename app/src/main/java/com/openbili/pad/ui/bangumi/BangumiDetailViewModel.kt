package com.openbili.pad.ui.bangumi

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.BangumiDetail
import com.openbili.pad.data.model.BangumiEpisode
import com.openbili.pad.data.model.DanmakuItem
import com.openbili.pad.data.model.PlayInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BangumiDetailState(
    val loading: Boolean = true,
    val error: String? = null,
    val detail: BangumiDetail? = null,
    val currentEpisode: BangumiEpisode? = null,
    val play: PlayInfo? = null,
    val playing: Boolean = false,
    val danmaku: List<DanmakuItem> = emptyList(),
    /** 服务端记住的续播点（毫秒） */
    val resumeMs: Long = 0L,
    /** 是否已追番 */
    val followed: Boolean = false,
    val followBusy: Boolean = false,
    val followError: String? = null,
    /** 当前剧集评论 */
    val comments: List<com.openbili.pad.data.model.Comment> = emptyList(),
    val commentsLoading: Boolean = false,
    val commentsEnd: Boolean = false,
    val commentPage: Int = 0,
    /** 点赞的乐观更新 */
    val likedComments: Set<Long> = emptySet(),
    /** 收藏夹弹窗（收藏番剧到收藏夹，type=24） */
    val favFolders: List<com.openbili.pad.data.model.FavFolder> = emptyList(),
    val favChecked: Set<Long> = emptySet(),
    val favOriginal: Set<Long> = emptySet(),
    val showFavDialog: Boolean = false,
    val favLoading: Boolean = false,
    val favBusy: Boolean = false,
    val favorited: Boolean = false,
    val favMessage: String? = null,
)

class BangumiDetailViewModel(private val seasonId: Long) : ViewModel() {

    private val _state = MutableStateFlow(BangumiDetailState())
    val state: StateFlow<BangumiDetailState> = _state.asStateFlow()

    /** 上次上报的位置，避免频繁写服务端 */
    private var lastReportedMs = 0L

    init {
        // 先恢复本地缓存的收藏状态（ids 接口查不到番剧）
        _state.value = _state.value.copy(
            favorited = com.openbili.pad.data.local.BangumiFavStore.contains(seasonId),
        )
        loadDetail()
    }

    fun loadDetail() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatchingCancellable { AppContainer.repository.bangumiSeason(seasonId) }
                .onSuccess { detail ->
                    _state.value = _state.value.copy(loading = false, detail = detail)
                    detail.episodes.firstOrNull()?.let { play(it) }
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        loading = false,
                        error = com.openbili.pad.data.network.Errors.friendly(it, "番剧详情加载失败"),
                    )
                }

            // 追番状态：查关注列表
            val uid = AppContainer.client.uid()
            if (uid > 0) {
                val followed = runCatchingCancellable {
                    AppContainer.repository.isBangumiFollowed(seasonId, uid)
                }.getOrDefault(false)
                _state.value = _state.value.copy(followed = followed)
            }
        }
    }

    /** 追番 / 取消追番（先本地乐观更新，失败回滚） */
    fun toggleFollow() {
        val current = _state.value
        if (current.followBusy) return
        val target = !current.followed
        _state.value = current.copy(followed = target, followBusy = true, followError = null)
        viewModelScope.launch {
            runCatchingCancellable { AppContainer.repository.setBangumiFollow(seasonId, target) }
                .onSuccess { _state.value = _state.value.copy(followBusy = false) }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        followed = !target,
                        followBusy = false,
                        followError = com.openbili.pad.data.network.Errors.friendly(error, "追番失败"),
                    )
                }
        }
    }

    /** 打开收藏夹选择弹窗：拉收藏夹 + 当前番剧所在收藏夹（typo: type=24 为番剧） */
    fun openFavoriteDialog() {
        _state.value = _state.value.copy(showFavDialog = true, favLoading = true)
        viewModelScope.launch {
            val uid = AppContainer.client.uid()
            val folders = runCatchingCancellable { AppContainer.repository.favFolders(uid) }
                .getOrDefault(emptyList())
            val checked = runCatchingCancellable {
                AppContainer.repository.favoriteFolderIds(seasonId, type = 24)
            }.getOrDefault(emptyList()).toSet()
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
                // ids 接口对番剧(type=24)可能查不到，保留已有的「已收藏」状态
                favorited = checked.isNotEmpty() || _state.value.favorited ||
                    com.openbili.pad.data.local.BangumiFavStore.contains(seasonId),
            )
        }
    }

    fun closeFavoriteDialog() {
        _state.value = _state.value.copy(showFavDialog = false)
    }

    fun toggleFavoriteFolder(folderId: Long) {
        if (folderId <= 0) return
        val checked = _state.value.favChecked
        _state.value = _state.value.copy(
            favChecked = if (folderId in checked) checked - folderId else checked + folderId,
        )
    }

    fun confirmFavoriteSelection() {
        val current = _state.value
        if (current.favBusy) return
        val added = current.favChecked - current.favOriginal
        val removed = current.favOriginal - current.favChecked
        _state.value = current.copy(favBusy = true)
        viewModelScope.launch {
            var error: String? = null
            added.forEach { folderId ->
                runCatchingCancellable {
                    AppContainer.repository.setFavorite(seasonId, folderId, true, type = 24)
                }.onFailure {
                    error = com.openbili.pad.data.network.Errors.friendly(it, "收藏失败")
                }
            }
            removed.forEach { folderId ->
                runCatchingCancellable {
                    AppContainer.repository.setFavorite(seasonId, folderId, false, type = 24)
                }.onFailure {
                    error = com.openbili.pad.data.network.Errors.friendly(it, "取消收藏失败")
                }
            }
            val nowFavorited = _state.value.favChecked.isNotEmpty()
            com.openbili.pad.data.local.BangumiFavStore.set(seasonId, nowFavorited)
            _state.value = _state.value.copy(
                favBusy = false,
                favorited = nowFavorited,
                showFavDialog = error != null,
                favMessage = error ?: "已更新收藏",
            )
        }
    }

    fun createFavFolder(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatchingCancellable { AppContainer.repository.createFavFolder(title) }
                .onSuccess { refreshFavFolders("收藏夹「${title.trim()}」已创建") }
                .onFailure {
                    _state.value = _state.value.copy(
                        favMessage = com.openbili.pad.data.network.Errors.friendly(it, "新建收藏夹失败"),
                    )
                }
        }
    }

    fun renameFavFolder(folderId: Long, title: String) {
        if (folderId <= 0 || title.isBlank()) return
        viewModelScope.launch {
            runCatchingCancellable { AppContainer.repository.renameFavFolder(folderId, title) }
                .onSuccess { refreshFavFolders("已重命名为「${title.trim()}」") }
                .onFailure {
                    _state.value = _state.value.copy(
                        favMessage = com.openbili.pad.data.network.Errors.friendly(it, "重命名失败"),
                    )
                }
        }
    }

    fun deleteFavFolder(folderId: Long) {
        if (folderId <= 0) return
        viewModelScope.launch {
            runCatchingCancellable { AppContainer.repository.deleteFavFolder(folderId) }
                .onSuccess {
                    refreshFavFolders("收藏夹已删除")
                    val checked = _state.value.favChecked - folderId
                    _state.value = _state.value.copy(favChecked = checked, favorited = checked.isNotEmpty())
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        favMessage = com.openbili.pad.data.network.Errors.friendly(it, "删除失败"),
                    )
                }
        }
    }

    private suspend fun refreshFavFolders(message: String) {
        val uid = AppContainer.client.uid()
        val folders = runCatchingCancellable { AppContainer.repository.favFolders(uid) }
            .getOrDefault(emptyList())
        _state.value = _state.value.copy(favFolders = folders, favMessage = message)
    }

    fun play(episode: BangumiEpisode, qn: Int = 0) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                currentEpisode = episode,
                playing = true,
                play = null,
                danmaku = emptyList(),
            )
            val play = runCatchingCancellable {
                AppContainer.repository.bangumiPlayInfo(episode.epId, episode.cid, qn)
            }
            val danmaku = runCatchingCancellable { AppContainer.repository.danmaku(episode.cid) }
                .getOrDefault(emptyList())
            val resumeMs = runCatchingCancellable {
                AppContainer.repository.playbackProgress(episode.aid, episode.cid)
            }.getOrDefault(0L)

            _state.value = _state.value.copy(
                playing = false,
                play = play.getOrNull(),
                danmaku = danmaku,
                resumeMs = resumeMs,
                error = com.openbili.pad.data.network.Errors.friendly(play.exceptionOrNull()),
                comments = emptyList(),
                commentPage = 0,
                commentsEnd = false,
                likedComments = emptySet(),
            )
            loadComments(reset = true)
        }
    }

    /** 加载当前剧集评论（评论接口 type=1 需要视频 aid，不是 ep_id） */
    fun loadComments(reset: Boolean = false) {
        val current = _state.value
        val episode = current.currentEpisode ?: return
        if (current.commentsLoading) return
        if (!reset && current.commentsEnd) return
        val nextPage = if (reset) 1 else current.commentPage + 1
        viewModelScope.launch {
            _state.value = current.copy(commentsLoading = true)
            runCatchingCancellable { AppContainer.repository.comments(episode.aid, nextPage) }
                .onSuccess { (list, hasMore) ->
                    _state.value = _state.value.copy(
                        commentsLoading = false,
                        comments = if (reset) list else _state.value.comments + list,
                        commentsEnd = !hasMore,
                        commentPage = nextPage,
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(commentsLoading = false)
                }
        }
    }

    /** 评论点赞（先乐观更新，失败回滚） */
    fun toggleCommentLike(comment: com.openbili.pad.data.model.Comment) {
        val episode = _state.value.currentEpisode ?: return
        val liked = comment.id in _state.value.likedComments
        val next = !liked
        _state.value = _state.value.copy(
            likedComments = if (next) {
                _state.value.likedComments + comment.id
            } else {
                _state.value.likedComments - comment.id
            },
        )
        viewModelScope.launch {
            val ok = runCatchingCancellable {
                AppContainer.repository.likeComment(
                    episode.aid,
                    comment.id,
                    next,
                    AppContainer.client.csrf(),
                )
            }.getOrDefault(false)
            if (!ok) {
                _state.value = _state.value.copy(
                    likedComments = if (liked) {
                        _state.value.likedComments + comment.id
                    } else {
                        _state.value.likedComments - comment.id
                    },
                )
            }
        }
    }

    /** 上报播放进度（秒），让其他客户端也能续播 */
    fun reportProgress(positionMs: Long) {
        val current = _state.value
        val episode = current.currentEpisode ?: return
        if (episode.aid <= 0 || episode.cid <= 0 || positionMs <= 0) return
        if (positionMs - lastReportedMs < 10_000) return
        lastReportedMs = positionMs
        viewModelScope.launch {
            runCatchingCancellable {
                AppContainer.repository.reportProgress(
                    episode.aid,
                    episode.cid,
                    positionMs / 1000,
                )
            }
        }
    }

    companion object {
        fun factory(seasonId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { BangumiDetailViewModel(seasonId) }
        }
    }
}
