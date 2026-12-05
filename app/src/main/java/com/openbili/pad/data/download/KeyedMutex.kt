package com.openbili.pad.data.download

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex

/**
 * 按 key 分配 Mutex：同一个下载任务串行执行，不同任务互不阻塞。
 *
 * 暂停后立刻恢复时，新协程会等旧写入者释放锁再开始，保证同一时刻只有一个写入者。
 */
class KeyedMutex {

    private val locks = ConcurrentHashMap<String, Mutex>()

    fun mutexFor(key: String): Mutex = locks.getOrPut(key) { Mutex() }
}
