package com.openbili.pad.ui.home

import com.openbili.pad.data.model.HistoryEntry
import com.openbili.pad.data.model.VideoCard
import com.openbili.pad.data.model.VideoTag
import com.openbili.pad.data.repo.BiliRepository

/**
 * 首页动作依赖的接口，便于在 JVM 单测里注入受控的慢请求/失败源。
 */
internal interface HomeFeedSource {
    suspend fun ranking(limit: Int = 3): List<VideoCard>

    suspend fun history(pageSize: Int = 10): List<HistoryEntry>

    suspend fun rcmdFeed(freshIdx: Int, pageSize: Int = 12): List<VideoCard>

    suspend fun videoTags(bvid: String): List<VideoTag>

    suspend fun addToWatchLater(aid: Long): Boolean

    suspend fun feedDislike(goto: String, aid: Long, mid: Long = 0, tagId: Long = 0): Boolean
}

internal class RepositoryHomeFeedSource(private val repository: BiliRepository) : HomeFeedSource {
    override suspend fun ranking(limit: Int): List<VideoCard> = repository.ranking(limit)

    override suspend fun history(pageSize: Int): List<HistoryEntry> = repository.history(pageSize = pageSize)

    override suspend fun rcmdFeed(freshIdx: Int, pageSize: Int): List<VideoCard> =
        repository.rcmdFeed(freshIdx, pageSize)

    override suspend fun videoTags(bvid: String): List<VideoTag> = repository.videoTags(bvid)

    override suspend fun addToWatchLater(aid: Long): Boolean = repository.addToWatchLater(aid)

    override suspend fun feedDislike(goto: String, aid: Long, mid: Long, tagId: Long): Boolean =
        repository.feedDislike(goto, aid, mid = mid, tagId = tagId)
}
