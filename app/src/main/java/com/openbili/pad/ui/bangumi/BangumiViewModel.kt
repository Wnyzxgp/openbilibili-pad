package com.openbili.pad.ui.bangumi

import com.openbili.pad.util.runCatchingCancellable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.openbili.pad.AppContainer
import com.openbili.pad.data.model.BangumiCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class BangumiState(
    val loading: Boolean = true,
    val error: String? = null,
    val items: List<BangumiCard> = emptyList(),
    val page: Int = 1,
    val loadingMore: Boolean = false,
    val end: Boolean = false,
    /** 随机排序模式（同系列番剧聚在一起） */
    val randomOrder: Boolean = true,
    /** 可用筛选项（类型/年份/风格/季度…） */
    val filters: List<com.openbili.pad.data.model.BangumiFilterGroup> = emptyList(),
    /** 当前选中：field -> keyword */
    val selected: Map<String, String> = emptyMap(),
)

class BangumiViewModel : ViewModel() {

    private val _state = MutableStateFlow(BangumiState())
    val state: StateFlow<BangumiState> = _state.asStateFlow()

    init {
        // 恢复上次的筛选条件
        val saved = runCatchingCancellable { com.openbili.pad.data.local.BangumiFilterStore.load() }
            .getOrDefault(emptyMap())
        if (saved.isNotEmpty()) {
            _state.value = _state.value.copy(selected = saved)
        }
        viewModelScope.launch {
            val filters = runCatchingCancellable { AppContainer.repository.bangumiFilters() }
                .getOrDefault(emptyList())
            _state.value = _state.value.copy(filters = filters)
        }
        if (_state.value.randomOrder) loadRandom() else load(1)
    }

    /** 下拉刷新：随机模式重新抽样洗牌；热门模式按 1..3 页换一批 */
    private var batchPage = 1

    fun refresh() {
        if (_state.value.randomOrder) {
            loadRandom()
            return
        }
        batchPage = if (batchPage >= 3) 1 else batchPage + 1
        load(batchPage, replace = true)
    }

    /** 排序模式：随机（默认）/ 热门（服务端热度排序，分页换一批） */
    fun setRandomOrder(random: Boolean) {
        if (_state.value.randomOrder == random) return
        _state.value = _state.value.copy(randomOrder = random, items = emptyList(), end = false)
        batchPage = 1
        if (random) loadRandom() else load(1, replace = true)
    }

    /**
     * 随机排序：先拿到总数，再**从全部页里随机抽 8 页**组成池子
     * （抽样范围随服务端 total 自动变化，新增番剧不用改代码），
     * 然后按系列分组、整组洗牌，保证同系列排在一起。
     */
    private suspend fun fetchRandomPool(): List<BangumiCard> = coroutineScope {
        val pageSize = 20
        val first = runCatchingCancellable {
            AppContainer.repository.bangumiIndexPage(1, pageSize, _state.value.selected)
        }.getOrNull()
        val total = first?.second ?: 0
        val pool = first?.first.orEmpty().toMutableList()
        val totalPages = ((total + pageSize - 1) / pageSize).coerceAtLeast(1)
        if (totalPages > 2) {
            // 除第 1 页外随机再抽 7 页（同一页不重复）
            val pages = (2..totalPages).shuffled(java.util.Random()).take(7)
            val more = pages.map { page ->
                async {
                    runCatchingCancellable {
                        AppContainer.repository.bangumiIndexPage(
                            page,
                            pageSize,
                            _state.value.selected,
                        ).first
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
            more.forEach { pool += it }
        }
        pool.distinctBy { it.seasonId }
    }

    private fun loadRandom() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val pool = fetchRandomPool()
            if (pool.isEmpty()) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = "没有可排序的番剧",
                )
                return@launch
            }
            val groups = pool.groupBy { seriesKey(it.title) }
            val ordered = groups.keys.shuffled(java.util.Random())
                .flatMap { key -> groups.getValue(key).sortedBy { it.seasonId } }
            _state.value = _state.value.copy(
                loading = false,
                items = ordered,
                page = 1,
                end = true,
                error = null,
            )
        }
    }

    /** 同系列标题归一：取空格前的部分，去掉括号补充信息 */
    private fun seriesKey(title: String): String {
        val cut = title.replace(Regex("[（(\\[【].*?[）)\\]】]"), "")
            .substringBefore(' ')
            .substringBefore('　')
            .trim()
            .trimEnd('：', ':', '-', '·')
        return if (cut.length >= 2) cut else title.trim()
    }

    /** 选中某个筛选值（同组再次点「全部」即清空该组） */
    fun selectFilter(field: String, keyword: String) {
        val current = _state.value.selected
        val next = if (keyword == "-1" || keyword.isBlank()) {
            current - field
        } else {
            current + (field to keyword)
        }
        batchPage = 1
        runCatchingCancellable { com.openbili.pad.data.local.BangumiFilterStore.save(next) }
        _state.value = _state.value.copy(selected = next, items = emptyList(), end = false)
        if (_state.value.randomOrder) loadRandom() else load(1)
    }

    fun loadMore() {
        val current = _state.value
        if (current.loadingMore || current.end || current.loading) return
        load(current.page + 1)
    }

    private fun load(page: Int, replace: Boolean = false) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                loading = page == 1,
                loadingMore = page > 1,
                error = null,
            )
            runCatchingCancellable { AppContainer.repository.bangumiIndex(page, filters = _state.value.selected) }
                .onSuccess { list ->
                    val merged = if (page == 1 || replace) list else _state.value.items + list
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        items = merged,
                        page = batchPage,
                        end = list.isEmpty(),
                    )
                }
                .onFailure {
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        error = com.openbili.pad.data.network.Errors.friendly(it, "番剧加载失败"),
                    )
                }
        }
    }

    companion object {
        val Factory = viewModelFactory { initializer { BangumiViewModel() } }
    }
}
