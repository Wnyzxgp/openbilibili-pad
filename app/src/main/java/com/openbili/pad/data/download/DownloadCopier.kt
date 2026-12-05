package com.openbili.pad.data.download

import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * 下载流复制：每读一块前检查协程是否已取消。
 *
 * 抽成纯函数是为了能在 JVM 单测里用「慢速 InputStream」验证：
 * 暂停/取消后不再继续读取和写入。
 */
object DownloadCopier {

    suspend fun copy(
        input: InputStream,
        output: OutputStream,
        bufferSize: Int = 64 * 1024,
        onProgress: (done: Long) -> Unit = {},
    ): Long {
        val buffer = ByteArray(bufferSize.coerceAtLeast(1))
        var done = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            // read 可能长时间阻塞：返回后再次确认取消，避免取消瞬间多写一块
            currentCoroutineContext().ensureActive()
            output.write(buffer, 0, read)
            done += read
            onProgress(done)
        }
        return done
    }
}
