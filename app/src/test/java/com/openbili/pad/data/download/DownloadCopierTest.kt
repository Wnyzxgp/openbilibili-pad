package com.openbili.pad.data.download

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCopierTest {

    /** 慢速流：每块 10ms，统计 read 次数；maxReads 用完后返回 EOF */
    private class SlowStream(
        private val chunk: Int = 1024,
        private val delayMs: Long = 10,
        private val maxReads: Int = Int.MAX_VALUE,
    ) : InputStream() {
        val reads = AtomicInteger()

        override fun read(): Int = 1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (reads.get() >= maxReads) return -1
            Thread.sleep(delayMs)
            reads.incrementAndGet()
            val n = minOf(len, chunk)
            for (i in 0 until n) b[off + i] = 1
            return n
        }
    }

    @Test
    fun `cancel stops reading and writing`() = runBlocking {
        val input = SlowStream()
        val output = ByteArrayOutputStream()
        val job = launch(Dispatchers.Default) {
            DownloadCopier.copy(input, output)
        }
        delay(120)
        job.cancel()
        job.join()

        val readsAfterCancel = input.reads.get()
        val sizeAfterCancel = output.size()
        assertTrue("取消前应至少读到一块", readsAfterCancel > 0)
        assertTrue("取消前应至少写入一块", sizeAfterCancel > 0)

        delay(150)
        assertEquals("取消后不应继续读取", readsAfterCancel, input.reads.get())
        assertEquals("取消后不应继续写入", sizeAfterCancel, output.size())
    }

    @Test
    fun `copy completes and reports monotonic progress`() = runBlocking {
        val input = SlowStream(chunk = 512, delayMs = 1, maxReads = 5)
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        val total = DownloadCopier.copy(input, output) { progress.add(it) }

        assertEquals(5L * 512L, total)
        assertEquals(total, output.size().toLong())
        assertTrue("进度次数应等于读取块数", progress.size == 5)
        assertEquals("进度应单调递增", progress.sorted(), progress)
        assertEquals("最后进度等于总字节", total, progress.last())
    }
}
