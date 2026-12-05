package com.openbili.pad.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeUiState(
    val banners: List<VideoCard> = emptyList(),
    val items: List<VideoCard> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    /** 是否因为没网而失败（界面显示「没有网络」而不是技术错误） */
    val offline: Boolean = false,
    val page: Int = 0,
    val endReached: Boolean = false,
    /** 云端观看历史，用于首页「继续观看」 */
    val history: List<com.openbili.pad.data.model.HistoryEntry> = emptyList(),
    /** 每次刷新历史 +1：界面据此把「继续观看」滚回最前 */
    val historyVersion: Int = 0,
)

/** 长按推荐卡片弹出的菜单状态 */
data class FeedMenuState(
    val card: VideoCard? = null,
    val tagName: String? = null,
    val tagId: Long = 0,
    val tagLoading: Boolean = false,
    val busy: Boolean = false,
    /** 本次菜单会话标识；请求完成时只回写自己发起的那一次菜单 */
    val session: Int = 0,
    /** 正在提交的操作，用于菜单内显示「处理中」 */
    val pendingAction: FeedMenuAction? = null,
)

class HomeViewModel internal constructor(
    private val source: HomeFeedSource,
    private val scope: CoroutineScope? = null,
) : ViewModel() {

    private val workScope: CoroutineScope
        get() = scope ?: viewModelScope

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _menu = MutableStateFlow(FeedMenuState())
    val menu: StateFlow<FeedMenuState> = _menu.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast = _toast.asSharedFlow()

    /** 当前推荐流刷新轮次；分页/刷新晚到时不回写旧状态 */
    private var feedSession = 0

    /** 本次推荐会话内已经成功负反馈的卡片，分页再次返回时继续过滤 */
    private val hiddenBvids = mutableSetOf<String>()

    /** 菜单会话计数：关闭或重开都会作废旧请求的 UI 回写 */
    private var menuSession = 0

    init {
        refresh()
    }

    /** 重新拉第一屏：排行榜 banner + 推荐流首页 + 继续观看 */
    fun refresh() {
        val session = ++feedSession
        hiddenBvids.clear()
        workScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, offline = false)
            // 三路首屏数据互不依赖：并行拉取，避免排行榜/历史拖慢推荐流
            val bannersDeferred = async {
                runCatchingCancellable { source.ranking(3) }.getOrDefault(emptyList())
            }
            val historyDeferred = async {
                runCatchingCancellable { source.history(pageSize = 10) }
                    .getOrDefault(emptyList())
                    .filter { it.bvid.isNotBlank() }
            }
            val feedDeferred = async {
                runCatchingCancellable { source.rcmdFeed(freshIdx = 1) }
            }
            val banners = bannersDeferred.await()
            val history = historyDeferred.await()
            feedDeferred.await()
                .onSuccess { items ->
                    if (session != feedSession) return@onSuccess
                    _state.value = HomeUiState(
                        banners = banners,
                        items = items.filterNot { it.bvid in hiddenBvids },
                        loading = false,
                        page = 1,
                        endReached = items.isEmpty(),
                        history = history,
                        historyVersion = _state.value.historyVersion + 1,
                    )
                }
                .onFailure { error ->
                    if (session != feedSession) return@onFailure
                    _state.value = _state.value.copy(
                        loading = false,
                        error = com.openbili.pad.data.network.Errors.friendly(error),
                        offline = com.openbili.pad.data.network.Errors.isOffline(error),
                        banners = banners,
                        history = history,
                    )
                }
        }
    }

    /** 只刷新「继续观看」（从视频页返回、或下拉刷新后），不触发整页 loading */
    fun refreshHistory() {
        workScope.launch {
            val history = runCatchingCancellable { source.history(pageSize = 10) }
                .getOrNull() ?: return@launch
            val filtered = history.filter { it.bvid.isNotBlank() }
            if (filtered != _state.value.history) {
                _state.value = _state.value.copy(
                    history = filtered,
                    historyVersion = _state.value.historyVersion + 1,
                )
            }
        }
    }

    /** 滚到底部时加载下一屏 */
    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.endReached || current.error != null) return

        val session = feedSession
        val page = current.page
        workScope.launch {
            _state.value = _state.value.copy(loadingMore = true)
            runCatchingCancellable { source.rcmdFeed(freshIdx = page + 1) }
                .onSuccess { more ->
                    if (session != feedSession) return@onSuccess
                    val live = _state.value
                    if (live.page != page) return@onSuccess
                    // 以「当前有效列表」合并；负反馈期间已移除的卡片不会再被旧快照带回
                    val merged = mergeFeedPage(live.items, hiddenBvids, more)
                    _state.value = live.copy(
                        items = merged.items,
                        loadingMore = false,
                        page = page + 1,
                        endReached = merged.endReached,
                    )
                }
                .onFailure {
                    if (session == feedSession && _state.value.page == page) {
                        _state.value = _state.value.copy(loadingMore = false, endReached = true)
                    }
                }
        }
    }

    /** 长按推荐卡片：打开菜单并异步取视频 tag（类型名） */
    fun openFeedMenu(card: VideoCard) {
        if (card.goto != "av" || card.aid <= 0) return
        val session = ++menuSession
        _menu.value = FeedMenuState(card = card, tagLoading = true, session = session)
        workScope.launch {
            val tags = runCatchingCancellable { source.videoTags(card.bvid) }.getOrDefault(emptyList())
            val latest = _menu.value
            if (!menuSessionMatches(latest, session)) return@launch
            val tag = tags.firstOrNull()
            _menu.value = latest.copy(
                tagName = tag?.name,
                tagId = tag?.id ?: 0,
                tagLoading = false,
            )
        }
    }

    fun dismissFeedMenu() {
        // 作废当前菜单会话：在途请求仍会更新数据，但不再关闭/改写新菜单
        menuSession++
        _menu.value = FeedMenuState()
    }

    /** 添加至稍后再看：成功后保留卡片 */
    fun addToWatchLater() {
        val menu = _menu.value
        val card = menu.card ?: return
        if (menu.busy) return
        val session = menu.session
        _menu.value = menu.copy(busy = true, pendingAction = FeedMenuAction.ADD_LATER)
        workScope.launch {
            runCatchingCancellable { source.addToWatchLater(card.aid) }
                .onSuccess {
                    _toast.tryEmit("已添加至稍后再看")
                    if (menuSessionMatches(_menu.value, session)) {
                        _menu.value = FeedMenuState()
                    }
                }
                .onFailure {
                    val latest = _menu.value
                    if (menuSessionMatches(latest, session)) {
                        _menu.value = latest.copy(busy = false, pendingAction = null)
                    }
                    _toast.tryEmit(it.message ?: "添加失败")
                }
        }
    }

    /** 不感兴趣：当前视频 / UP / 类型；成功后把卡片从推荐流移除 */
    fun feedDislike(action: FeedMenuAction) {
        val menu = _menu.value
        val card = menu.card ?: return
        if (menu.busy) return
        val session = menu.session
        val tagName = menu.tagName
        val tagId = menu.tagId
        _menu.value = menu.copy(busy = true, pendingAction = action)
        workScope.launch {
            val result = runCatchingCancellable {
                when (action) {
                    FeedMenuAction.DISLIKE_VIDEO -> source.feedDislike(card.goto, card.aid)
                    FeedMenuAction.DISLIKE_UP -> source.feedDislike(card.goto, card.aid, mid = card.upMid)
                    FeedMenuAction.DISLIKE_TAG -> {
                        if (tagId <= 0) throw IllegalStateException("没有可用类型")
                        source.feedDislike(card.goto, card.aid, tagId = tagId)
                    }
                    FeedMenuAction.ADD_LATER -> Result.success(true)
                }
            }
            result.onSuccess {
                // 先更新数据：即使菜单已被关闭/重开，目标卡片也不应回来
                hiddenBvids += card.bvid
                _state.value = _state.value.copy(
                    items = _state.value.items.filterNot { it.bvid == card.bvid },
                )
                _toast.tryEmit(
                    when (action) {
                        FeedMenuAction.DISLIKE_UP -> "已减少此类 UP 主推荐"
                        FeedMenuAction.DISLIKE_TAG -> "已减少「${tagName ?: "该类型"}」推荐"
                        else -> "已减少此类内容推荐"
                    },
                )
                if (menuSessionMatches(_menu.value, session)) {
                    _menu.value = FeedMenuState()
                }
            }.onFailure {
                val latest = _menu.value
                if (menuSessionMatches(latest, session)) {
                    _menu.value = latest.copy(busy = false, pendingAction = null)
                }
                _toast.tryEmit(it.message ?: "操作失败")
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(RepositoryHomeFeedSource(AppContainer.repository)) }
        }
    }
}
