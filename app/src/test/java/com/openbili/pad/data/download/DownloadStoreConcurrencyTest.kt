package com.openbili.pad.data.download

import android.content.Context
import android.content.ContextWrapper
import java.io.File
import java.util.concurrent.CyclicBarrier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

/**
 * DownloadStore 并发更新回归测试。
 *
 * 用真实 DownloadStore + 临时目录的假 Context（只覆盖 filesDir / applicationContext），
 * 两个线程同时更新不同任务，验证不会因为「读-改-写」快照竞态丢掉另一个任务的更新。
 */
class DownloadStoreConcurrencyTest {

    private class FakeContext(private val filesDir: File) : ContextWrapper(null) {
        override fun getFilesDir(): File = filesDir
        override fun getApplicationContext(): Context = this
    }

    private val root: File = File.createTempFile("download-store", "").let { file ->
        file.delete()
        file.mkdirs()
        file
    }

    @Before
    fun setUp() {
        DownloadStore.init(FakeContext(root))
    }

    private fun task(id: String) = DownloadTask(
        id = id,
        bvid = id,
        cid = 1L,
        qn = 80,
        title = "title-$id",
        pageTitle = "P1",
        cover = "",
    )

    @Test
    fun `concurrent updates on different tasks keep both updates`() {
        val rounds = 40
        repeat(rounds) { round ->
            val a = task("a$round")
            val b = task("b$round")
            DownloadStore.upsert(a)
            DownloadStore.upsert(b)

            val barrier = CyclicBarrier(2)
            val first = Thread {
                barrier.await()
                DownloadStore.update(a.id) { it.copy(progress = 1f) }
            }
            val second = Thread {
                barrier.await()
                DownloadStore.update(b.id) { it.copy(status = DownloadTask.STATUS_PAUSED) }
            }
            first.start()
            second.start()
            first.join()
            second.join()

            val savedA = DownloadStore.all().firstOrNull { it.id == a.id }
            val savedB = DownloadStore.all().firstOrNull { it.id == b.id }
            assertNotNull("round $round: task a missing", savedA)
            assertNotNull("round $round: task b missing", savedB)
            assertEquals("round $round: a.progress update was lost", 1f, savedA!!.progress, 0f)
            assertEquals(
                "round $round: b.status update was lost",
                DownloadTask.STATUS_PAUSED,
                savedB!!.status,
            )
        }
    }
}
