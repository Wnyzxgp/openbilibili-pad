package com.openbili.pad.ui.dynamics

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.DynamicItem
import com.openbili.pad.data.repo.BiliRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DynamicDetailState(
    val loading: Boolean = true,
    val error: String? = null,
    val item: DynamicItem? = null,
    val comments: List<com.openbili.pad.data.model.Comment> = emptyList(),
    val commentsLoading: Boolean = false,
    val posting: Boolean = false,
    val postError: String? = null,
    val myMid: Long = 0,
    val busyCommentId: Long = 0,
    /** 已点赞的评论/回复 id：跨收起、展开与列表回收保留状态 */
    val likedIds: Set<Long> = emptySet(),
    val hasMoreComments: Boolean = false,
    val page: Int = 1,
    /** 正在回复的评论（null 表示发顶层评论） */
    val replyTarget: com.openbili.pad.data.model.Comment? = null,
    /** 回复楼中楼时对应的主评论 id（root）；顶层/回复主评论为 0 */
    val replyRootId: Long = 0L,
    /** 已展开的楼中楼：评论 id -> 回复列表 */
    val threads: Map<Long, List<com.openbili.pad.data.model.Comment>> = emptyMap(),
    val threadBusyId: Long = 0,
    val expandedIds: Set<Long> = emptySet(),
)

class DynamicDetailViewModel(
    private val id: String,
    private val repository: BiliRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DynamicDetailState())
    val state: StateFlow<DynamicDetailState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val result = runCatchingCancellable { repository.dynamicDetail(id) }
            val item = result.getOrNull()
            _state.value = _state.value.copy(
                loading = false,
                // 重试失败时不清掉已经显示的内容
                item = item ?: _state.value.item,
                error = result.exceptionOrNull()?.let {
                    com.openbili.pad.data.network.Errors.friendly(it, "动态加载失败")
                },
                myMid = runCatchingCancellable { repository.myMid() }.getOrDefault(0L),
            )
            if (item != null) loadComments()
        }
    }

    fun loadComments(page: Int = 1) {
        val item = _state.value.item ?: return
        if (item.commentType <= 0 || item.commentId.isBlank()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(commentsLoading = true)
            val list = runCatchingCancellable {
                repository.dynamicComments(item.commentType, item.commentId, page)
            }.getOrDefault(emptyList())
            val merged = if (page <= 1) list else _state.value.comments + list
            _state.value = _state.value.copy(
                comments = merged,
                commentsLoading = false,
                page = page,
                hasMoreComments = list.size >= 20,
            )
        }
    }

    /** 删除自己的评论 */
    fun deleteComment(rpid: Long) {
        val item = _state.value.item ?: return
        if (_state.value.busyCommentId != 0L) return
        viewModelScope.launch {
            _state.value = _state.value.copy(busyCommentId = rpid)
            runCatchingCancellable { repository.deleteDynamicComment(item.commentType, item.commentId, rpid) }
                .onSuccess {
                    val current = _state.value
                    _state.value = current.copy(
                        busyCommentId = 0L,
                        comments = current.comments.filterNot { it.id == rpid },
                        threads = current.threads.mapValues { (_, list) ->
                            list.filterNot { it.id == rpid }
                        },
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        busyCommentId = 0L,
                        postError = com.openbili.pad.data.network.Errors.friendly(error, "删除失败"),
                    )
                }
        }
    }

    /** 评论点赞 / 取消；UI 先乐观点亮红心，失败时通过 onResult 回滚 */
    fun likeComment(rpid: Long, like: Boolean, onResult: (Boolean) -> Unit = {}) {
        val item = _state.value.item ?: run {
            onResult(false)
            return
        }
        if (_state.value.busyCommentId == rpid) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(busyCommentId = rpid)
            runCatchingCancellable { repository.likeDynamicComment(item.commentType, item.commentId, rpid, like) }
                .onSuccess { ok ->
                    if (!ok) {
                        // 未登录 / 接口拒绝：不要本地改计数
                        _state.value = _state.value.copy(busyCommentId = 0L)
                        onResult(false)
                        return@onSuccess
                    }
                    val updated = applyCommentLike(_state.value.comments, rpid, like)
                    // 楼中楼回复也要同步点赞数
                    val updatedThreads = _state.value.threads.mapValues { (_, list) ->
                        applyCommentLike(list, rpid, like)
                    }
                    _state.value = _state.value.copy(
                        busyCommentId = 0L,
                        comments = updated,
                        threads = updatedThreads,
                        likedIds = applyLikedId(_state.value.likedIds, rpid, like),
                    )
                    onResult(true)
                }
                .onFailure {
                    _state.value = _state.value.copy(busyCommentId = 0L)
                    onResult(false)
                }
        }
    }

    /** 发表成功后一次性刷新评论列表 + 目标楼，避免多次 copy 相互覆盖 */
    private suspend fun refreshAfterPost(
        target: com.openbili.pad.data.model.Comment?,
        rootId: Long,
    ) {
        val item = _state.value.item ?: return
        val list = runCatchingCancellable {
            repository.dynamicComments(item.commentType, item.commentId, 1)
        }.getOrDefault(_state.value.comments)
        // 回复楼中楼时必须刷新 root 的楼，而不是被回复的那条子回复
        val threadRoot = when {
            target == null -> 0L
            rootId > 0 -> rootId
            else -> target.id
        }
        val thread = if (threadRoot > 0) {
            runCatchingCancellable {
                repository.dynamicReplies(item.commentType, item.commentId, threadRoot)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val current = _state.value
        _state.value = current.copy(
            comments = list,
            page = 1,
            hasMoreComments = list.size >= 20,
            expandedIds = if (threadRoot > 0) current.expandedIds + threadRoot else current.expandedIds,
            threads = if (threadRoot > 0) current.threads + (threadRoot to thread) else current.threads,
        )
    }

    fun setReplyTarget(comment: com.openbili.pad.data.model.Comment?, rootId: Long = 0L) {
        _state.value = _state.value.copy(
            replyTarget = comment,
            replyRootId = if (comment == null) 0L else rootId,
            postError = null,
        )
    }

    /** 展开某条评论下的回复 */
    fun toggleThread(comment: com.openbili.pad.data.model.Comment) {
        val item = _state.value.item ?: return
        val opened = comment.id in _state.value.expandedIds
        if (opened) {
            _state.value = _state.value.copy(
                expandedIds = _state.value.expandedIds - comment.id,
            )
            return
        }
        _state.value = _state.value.copy(
            expandedIds = _state.value.expandedIds + comment.id,
            threadBusyId = comment.id,
        )
        viewModelScope.launch {
            val list = runCatchingCancellable {
                repository.dynamicReplies(item.commentType, item.commentId, comment.id)
            }.getOrDefault(emptyList())
            _state.value = _state.value.copy(
                threads = _state.value.threads + (comment.id to list),
                threadBusyId = 0L,
            )
        }
    }

    fun postComment(text: String) {
        val item = _state.value.item ?: return
        if (_state.value.posting) return
        val target = _state.value.replyTarget
        val explicitRoot = _state.value.replyRootId
        // 回复子回复时 root 必须是主评论 id；只有回复主评论才回退到 target.id
        val root = dynamicReplyRoot(target?.id, explicitRoot)
        viewModelScope.launch {
            _state.value = _state.value.copy(posting = true, postError = null)
            runCatchingCancellable {
                repository.postDynamicComment(
                    type = item.commentType,
                    oid = item.commentId,
                    message = text,
                    root = root,
                    parent = target?.id ?: 0L,
                )
            }
                .onSuccess {
                    _state.value = _state.value.copy(
                        posting = false,
                        replyTarget = null,
                        replyRootId = 0L,
                    )
                    refreshAfterPost(target, root)
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        posting = false,
                        postError = com.openbili.pad.data.network.Errors.friendly(error, "发送失败"),
                    )
                }
        }
    }

    companion object {
        fun factory(id: String): ViewModelProvider.Factory = viewModelFactory {
            initializer { DynamicDetailViewModel(id, AppContainer.repository) }
        }
    }
}

/** 点赞/取消后的本地计数（不会低于 0），供主评论与楼中楼共用。 */
internal fun applyCommentLike(    comments: List<com.openbili.pad.data.model.Comment>,
    rpid: Long,
    like: Boolean,
): List<com.openbili.pad.data.model.Comment> = comments.map { c ->
    if (c.id == rpid) {
        c.copy(like = (c.like + if (like) 1 else -1).coerceAtLeast(0))
    } else {
        c
    }
}

/**
 * 点赞成功后把 id 写入共享集合（取消则移除）。
 * 该集合放在 ViewModel 而非 Composable 的 remember 中，收起/展开楼中楼或列表回收后仍能恢复红心。
 */
internal fun applyLikedId(ids: Set<Long>, rpid: Long, like: Boolean): Set<Long> =
    if (like) ids + rpid else ids - rpid

/**
 * 动态评论回复的 root：回复主评论时 root=主评论；回复楼中楼子回复时必须带上主评论 id，
 * 否则 root 会指向子回复，服务端会把新发言挂到错误的位置（或直接拒绝）。
 */
internal fun dynamicReplyRoot(targetId: Long?, explicitRoot: Long): Long = when {
    targetId == null -> 0L
    explicitRoot > 0 -> explicitRoot
    else -> targetId
}
