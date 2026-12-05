package com.openbili.pad.data.download

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadTaskCopyTest {

    private fun task(cid: Long = 100L, dir: String = "/data/user/0/pkg/files/downloads/BV1_100_80") = DownloadTask(
        id = "BV1_${cid}_80",
        bvid = "BV1",
        cid = cid,
        qn = 80,
        title = "t",
        pageTitle = "P1",
        cover = "",
        dirPath = dir,
    )

    @Test
    fun `copy keeps dirPath so progress updates do not lose files`() {
        val original = task()
        val updated = original.copy(status = DownloadTask.STATUS_DONE, progress = 1f)
        assertEquals(original.dirPath, updated.dirPath)
        assertEquals(
            File(original.dirPath, "video.m4s").absolutePath,
            updated.videoFile.absolutePath,
        )
    }

    @Test
    fun `distinct cid keeps distinct dirs`() {
        val a = task(cid = 1L, dir = "/d/BV1_1_80")
        val b = task(cid = 2L, dir = "/d/BV1_2_80")
        assertTrue(a.dirPath != b.dirPath)
        assertTrue(a.videoFile.absolutePath != b.videoFile.absolutePath)
    }
}
