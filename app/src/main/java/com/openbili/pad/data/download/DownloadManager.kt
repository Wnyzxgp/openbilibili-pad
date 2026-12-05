package com.openbili.pad.data.download

import com.openbili.pad.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 离线下载：DASH 音视频分离 → 下两个文件到 `filesDir/downloads/<bvid>_<cid>_<qn>/`。
 *
 * MVP：单集、用当前清晰度；暂停=取消任务（重下从头开始），删除会清掉文件。
 */
object DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val keyedMutex = KeyedMutex()

    fun enqueue(task: DownloadTask) {
        val dir = DownloadStore.dirFor(task).apply { mkdirs() }
        DownloadStore.upsert(
            task.copy(status = DownloadTask.STATUS_QUEUED, progress = 0f).apply {
                dirPath = dir.absolutePath
            },
        )
        com.openbili.pad.data.download.DownloadService.start(AppContainer.appContext)
        start(task.id)
    }

    fun pause(id: String) {
        jobs.remove(id)?.cancel()
        DownloadStore.update(id) { it.copy(status = DownloadTask.STATUS_PAUSED) }
        DownloadStore.flush()
    }

    fun resume(id: String) {
        DownloadStore.update(id) { it.copy(status = DownloadTask.STATUS_QUEUED, error = null) }
        // 进程重启/服务已停止时恢复任务，也要重新拉起前台服务
        com.openbili.pad.data.download.DownloadService.start(AppContainer.appContext)
        start(id)
    }

    fun remove(id: String) {
        jobs.remove(id)?.cancel()
        DownloadStore.remove(id)
    }

    private fun start(id: String) {
        if (jobs[id]?.isActive == true) return
        val mutex = keyedMutex.mutexFor(id)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            // 同一个任务串行：暂停后立刻恢复时，等旧写入者退出再开始
            mutex.withLock { runCatching { download(id) } }
        }
        // 只清自己的登记：旧协程的 finally 不得把「暂停后立刻恢复」的新协程删掉
        job.invokeOnCompletion { jobs.remove(id, job) }
        jobs[id] = job
        job.start()
    }

    private suspend fun download(id: String) {
        val task = DownloadStore.all().firstOrNull { it.id == id } ?: return
        DownloadStore.update(id) { it.copy(status = DownloadTask.STATUS_DOWNLOADING, error = null) }
        try {
            val play = AppContainer.repository.playInfo(task.bvid, task.cid, task.qn)
            val dir = if (task.dirPath.isNotBlank()) File(task.dirPath) else DownloadStore.dirFor(task)
            dir.mkdirs()
            val video = File(dir, "video.m4s")
            val audio = File(dir, "audio.m4s")

            var videoTotal = 0L
            var audioTotal = 0L
            fetchToFile(play.videoUrl, video) { done, total ->
                videoTotal = total
                val audioDone = if (audio.exists()) audio.length() else 0L
                val totalAll = (videoTotal + if (audio.exists()) audioTotal else 0L).coerceAtLeast(1)
                report(id, done + audioDone, totalAll)
            }
            if (play.audioUrl.isNotBlank()) {
                fetchToFile(play.audioUrl, audio) { done, total ->
                    audioTotal = total
                    val totalAll = (videoTotal + audioTotal).coerceAtLeast(1)
                    report(id, (if (video.exists()) video.length() else 0L) + done, totalAll)
                }
            }
            // 顺带存一份弹幕，离线播放时用（失败不影响下载结果）
            runCatching {
                val list = AppContainer.repository.danmaku(task.cid)
                if (list.isNotEmpty()) {
                    DownloadStore.saveLocalDanmaku(task, AppContainer.client.gson.toJson(list))
                }
            }
            // 下载过程中任务可能已经被用户删除：把刚落盘的文件一起清掉，避免留孤儿文件
            if (DownloadStore.all().none { it.id == id }) {
                runCatching { dir.deleteRecursively() }
                return
            }
            DownloadStore.update(id) {
                it.copy(
                    status = DownloadTask.STATUS_DONE,
                    progress = 1f,
                    downloadedBytes = video.length() + audio.length(),
                    totalBytes = video.length() + audio.length(),
                )
            }
            DownloadStore.flush()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            DownloadStore.update(id) {
                it.copy(status = DownloadTask.STATUS_FAILED, error = com.openbili.pad.data.network.Errors.friendly(e, "下载失败"))
            }
            DownloadStore.flush()
        } finally {
            // 登记清理交给 start() 里的 invokeOnCompletion（按 Job 身份移除）
            DownloadStore.flush()
            maybeStopService()
        }
    }

    /** 没有进行中的任务就停掉前台服务 */
    private fun maybeStopService() {
        val active = DownloadStore.all().any {
            it.status == DownloadTask.STATUS_QUEUED || it.status == DownloadTask.STATUS_DOWNLOADING
        }
        if (!active) {
            runCatching { DownloadService.stop(AppContainer.appContext) }
        }
    }

    private fun report(id: String, done: Long, total: Long) {
        DownloadStore.updateProgress(id, done, total)
    }

    // onCancelling=true 属于 coroutines 内部 API：这是「暂停即断开 socket」唯一可靠钩子，
    // 内部实现多年稳定；升级 coroutines 时需回归下载暂停（.part 字节不再增长）。
    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    private suspend fun fetchToFile(
        url: String,
        dest: File,
        onProgress: (done: Long, total: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val tmp = File(dest.absolutePath + ".part")
        var start = if (tmp.exists()) tmp.length() else 0L
        val builder = Request.Builder()
            .url(url)
            .header("Referer", "https://www.bilibili.com/")
            .header("User-Agent", com.openbili.pad.data.network.BiliClient.UA)
        if (start > 0) builder.header("Range", "bytes=$start-")
        val call = AppContainer.client.okHttp.newCall(builder.build())
        // 协程取消（暂停/删除）时同步取消网络请求，避免旧循环继续写文件
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true) {
            call.cancel()
        }
        try {
        call.execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            val body = response.body ?: throw java.io.IOException("空响应体")
            val resumed = response.code == 206 && start > 0
            if (!resumed) {
                // 服务端不支持 Range（200）：从头下
                start = 0L
                if (tmp.exists()) tmp.delete()
            }
            val total = if (body.contentLength() > 0) start + body.contentLength() else 0L
            var done = start
            body.byteStream().use { input ->
                java.io.FileOutputStream(tmp, resumed).use { output ->
                    DownloadCopier.copy(input, output) { copied ->
                        done = start + copied
                        onProgress(done, total)
                    }
                }
            }
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)
        }
        } finally {
            handle?.dispose()
        }
    }
}
