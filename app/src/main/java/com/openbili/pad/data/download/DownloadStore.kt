package com.openbili.pad.data.download

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import androidx.core.util.AtomicFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

/**
 * 离线下载记录（JSON 落盘，项目暂未引入 Room）。
 *
 * 一集 = 目录 `downloads/<bvid>_<cid>_<qn>/`，里面 `video.m4s` / `audio.m4s`，
 * 另存一份 `meta.json`，索引损坏时据此重建。
 */
data class DownloadTask(
    val id: String,
    val bvid: String,
    val cid: Long,
    val qn: Int,
    val title: String,
    val pageTitle: String,
    val cover: String,
    /** 0 排队 / 1 下载中 / 2 暂停 / 3 完成 / 4 失败 */
    val status: Int = STATUS_QUEUED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
    /** 本地目录绝对路径（放进构造函数，copy() 才不会丢） */
    var dirPath: String = "",
) {
    val videoFile: File get() = File(dirPath, "video.m4s")
    val audioFile: File get() = File(dirPath, "audio.m4s")

    val done: Boolean get() = status == STATUS_DONE

    companion object {
        const val STATUS_QUEUED = 0
        const val STATUS_DOWNLOADING = 1
        const val STATUS_PAUSED = 2
        const val STATUS_DONE = 3
        const val STATUS_FAILED = 4
    }
}

// 全局单例：只持有 applicationContext / 全局播放器与视图引用，随进程存活，属有意为之
@SuppressLint("StaticFieldLeak")
object DownloadStore {

    private const val FILE_NAME = "downloads.json"
    private const val META_NAME = "meta.json"
    private const val CORRUPT_PREFIX = "downloads.json.corrupt-"

    private val gson = Gson()
    private val lock = Any()
    private var context: Context? = null
    private val progressThrottles = mutableMapOf<String, DownloadProgressThrottle>()

    private fun throttleFor(id: String): DownloadProgressThrottle =
        progressThrottles.getOrPut(id) { DownloadProgressThrottle() }

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (this.context != null) return
            this.context = context.applicationContext
            // 进程被杀后，原本「下载中」的任务其实已经停了 → 统一改成暂停，等用户点继续
            val loaded = read().map { task ->
                val fixed = if (task.status == DownloadTask.STATUS_DOWNLOADING) {
                    task.copy(status = DownloadTask.STATUS_PAUSED)
                } else {
                    task
                }
                fixed.apply { dirPath = dirOf(context, fixed) }
            }
            _tasks.value = loaded
            write(loaded)
        }
    }

    fun find(bvid: String, cid: Long): DownloadTask? =
        _tasks.value.firstOrNull { it.bvid == bvid && it.cid == cid && it.done }

    /** 离线进入时只知道 bvid，取第一个已完成的下载 */
    fun findByBvid(bvid: String): DownloadTask? =
        _tasks.value.firstOrNull { it.bvid == bvid && it.done }

    fun upsert(task: DownloadTask) {
        synchronized(lock) {
            val ctx = context ?: return
            val current = _tasks.value.toMutableList()
            val index = current.indexOfFirst { it.id == task.id }
            val withDir = task.apply { dirPath = dirOf(ctx, task) }
            if (index >= 0) current[index] = withDir else current.add(0, withDir)
            _tasks.value = current
            write(current)
            writeMeta(withDir)
        }
    }

    fun update(id: String, block: (DownloadTask) -> DownloadTask) {
        synchronized(lock) {
            val current = _tasks.value.toMutableList()
            val index = current.indexOfFirst { it.id == id }
            if (index < 0) return
            val updated = block(current[index])
            current[index] = updated
            _tasks.value = current
            write(current)
            writeMeta(updated)
        }
    }

    /**
     * 高频进度：只改内存 + 按节流规则落盘，避免每 64KB 就重写一次全量 JSON。
     * 调用方负责在暂停/失败/完成时 [flush]。
     */
    fun updateProgress(id: String, done: Long, total: Long) {
        synchronized(lock) {
            val throttle = throttleFor(id)
            if (!throttle.onProgress(done, total)) return
            val current = _tasks.value.toMutableList()
            val index = current.indexOfFirst { it.id == id }
            if (index < 0) return
            current[index] = current[index].copy(
                downloadedBytes = done,
                totalBytes = total,
                progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f,
            )
            _tasks.value = current
            val now = SystemClock.elapsedRealtime()
            if (throttle.shouldFlush(now)) {
                write(current)
                throttle.markFlushed(now)
            }
        }
    }

    /** 强制落盘（暂停/失败/完成、Service.onDestroy） */
    fun flush() {
        synchronized(lock) {
            if (context == null) return
            write(_tasks.value)
            val now = SystemClock.elapsedRealtime()
            progressThrottles.values.forEach { it.reset(now) }
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val task = _tasks.value.firstOrNull { it.id == id } ?: return
            runCatching { File(task.dirPath).deleteRecursively() }
            _tasks.value = _tasks.value.filterNot { it.id == id }
            progressThrottles.remove(id)
            write(_tasks.value)
        }
    }

    fun all(): List<DownloadTask> = _tasks.value

    /** 读取下载时一并保存的弹幕（没有就返回空） */
    fun localDanmaku(task: DownloadTask): List<com.openbili.pad.data.model.DanmakuItem> {
        val file = File(task.dirPath, "danmaku.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val type = object : TypeToken<List<com.openbili.pad.data.model.DanmakuItem>>() {}.type
            gson.fromJson<List<com.openbili.pad.data.model.DanmakuItem>>(file.readText(), type)
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    /** 下载完成后把弹幕表落盘，离线播放时用 */
    fun saveLocalDanmaku(task: DownloadTask, json: String) {
        runCatching { File(task.dirPath, "danmaku.json").writeText(json) }
    }

    fun dirFor(task: DownloadTask): File {
        val ctx = context ?: return File("/")
        return File(ctx.filesDir, "downloads/${task.bvid}_${task.cid}_${task.qn}")
    }

    private fun dirOf(context: Context, task: DownloadTask): String =
        File(context.filesDir, "downloads/${task.bvid}_${task.cid}_${task.qn}").absolutePath

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    // ---- 原子读写 + 损坏重建 ----

    private fun read(): List<DownloadTask> {
        val ctx = context ?: return emptyList()
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val bytes = AtomicFile(f).openRead().use { it.readBytes() }
            gson.fromJson<List<DownloadTask>>(
                bytes.decodeToString(),
                object : TypeToken<List<DownloadTask>>() {}.type,
            ).orEmpty()
        } catch (e: Exception) {
            // 索引损坏：改名留证，再从各任务目录的 meta.json / 文件名重建
            runCatching { f.renameTo(File(ctx.filesDir, "$CORRUPT_PREFIX${System.currentTimeMillis()}")) }
            rebuildFromDisk(ctx)
        }
    }

    private fun write(list: List<DownloadTask>) {
        val ctx = context ?: return
        val f = file(ctx)
        val atomic = AtomicFile(f)
        var out: FileOutputStream? = null
        try {
            out = atomic.startWrite()
            out.write(gson.toJson(list.map { it.copy() }).toByteArray())
            atomic.finishWrite(out)
        } catch (e: Exception) {
            if (out != null) atomic.failWrite(out)
        }
    }

    private fun writeMeta(task: DownloadTask) {
        if (task.dirPath.isBlank()) return
        val dir = File(task.dirPath)
        if (!dir.isDirectory) return
        runCatching {
            File(dir, META_NAME).writeText(gson.toJson(task.copy()))
        }
    }

    /** 索引丢失时扫描 downloads/ 目录重建；优先 meta.json，缺失则从目录名推断 */
    private fun rebuildFromDisk(ctx: Context): List<DownloadTask> {
        val root = File(ctx.filesDir, "downloads")
        val dirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
        return dirs.mapNotNull { dir ->
            val meta = File(dir, META_NAME).takeIf { it.isFile }?.let {
                runCatching {
                    gson.fromJson(it.readText(), DownloadTask::class.java)
                }.getOrNull()
            }
            val base = meta ?: parseDirName(dir.name) ?: return@mapNotNull null
            val video = File(dir, "video.m4s")
            val audio = File(dir, "audio.m4s")
            val videoPart = File(dir, "video.m4s.part")
            val audioPart = File(dir, "audio.m4s.part")
            val bytes = listOf(video, audio, videoPart, audioPart).sumOf { if (it.exists()) it.length() else 0L }
            // 有 meta 时以元数据状态为准；仅从目录名恢复时，video.m4s 落盘即视为完成
            val complete = if (meta != null) {
                meta.status == DownloadTask.STATUS_DONE
            } else {
                video.exists()
            }
            base.copy(
                status = if (complete) DownloadTask.STATUS_DONE else DownloadTask.STATUS_PAUSED,
                progress = if (complete) 1f else 0f,
                downloadedBytes = bytes,
                totalBytes = if (complete) bytes else 0L,
            ).apply { dirPath = dir.absolutePath }
        }.sortedByDescending { it.status == DownloadTask.STATUS_DONE }
    }

    private fun parseDirName(name: String): DownloadTask? {
        // <bvid>_<cid>_<qn>；bvid 本身不含下划线
        val parts = name.split("_")
        if (parts.size != 3) return null
        val bvid = parts[0]
        val cid = parts[1].toLongOrNull() ?: return null
        val qn = parts[2].toIntOrNull() ?: return null
        return DownloadTask(
            id = "${bvid}_${cid}_$qn",
            bvid = bvid,
            cid = cid,
            qn = qn,
            title = bvid,
            pageTitle = "",
            cover = "",
        )
    }
}
