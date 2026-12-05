package com.openbili.pad.data.download

import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyedMutexTest {

    @Test
    fun `same key is serialized`() = runBlocking {
        val keyed = KeyedMutex()
        val order = Collections.synchronizedList(mutableListOf<String>())

        val first = launch(Dispatchers.Default) {
            keyed.mutexFor("task").withLock {
                order.add("1-start")
                delay(120)
                order.add("1-end")
            }
        }
        delay(20)
        val second = launch(Dispatchers.Default) {
            keyed.mutexFor("task").withLock {
                order.add("2-start")
            }
        }
        first.join()
        second.join()

        val end1 = order.indexOf("1-end")
        val start2 = order.indexOf("2-start")
        assertTrue("两个写入者都执行了", end1 >= 0 && start2 >= 0)
        assertTrue("第二个写入者必须等第一个释放：$order", start2 > end1)
    }

    @Test
    fun `different keys do not block each other`() = runBlocking {
        val keyed = KeyedMutex()
        val order = Collections.synchronizedList(mutableListOf<String>())

        val slow = launch(Dispatchers.Default) {
            keyed.mutexFor("a").withLock {
                order.add("a-start")
                delay(150)
                order.add("a-end")
            }
        }
        delay(20)
        val fast = launch(Dispatchers.Default) {
            keyed.mutexFor("b").withLock { order.add("b-done") }
        }
        fast.join()
        slow.join()
        assertTrue("不同 key 不应等待：$order", order.indexOf("b-done") < order.indexOf("a-end"))
        assertEquals(3, order.size)
    }
}
