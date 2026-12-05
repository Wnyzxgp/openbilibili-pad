package com.openbili.pad.ui.downloads

import java.util.Locale

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.openbili.pad.data.download.DownloadManager
import com.openbili.pad.data.download.DownloadStore
import com.openbili.pad.data.download.DownloadTask
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.theme.LocalBiliPalette

/** 我的下载：进度 / 暂停 / 继续 / 删除 / 离线播放 */
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlay: (bvid: String, cid: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBiliPalette.current
    val tasks by DownloadStore.tasks.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<com.openbili.pad.data.download.DownloadTask?>(null) }

    Column(modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text("我的下载", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Spacer(Modifier.weight(1f))
            Text(
                text = "${tasks.count { it.done }} 个已完成",
                fontSize = 11.dp.value.sp,
                color = palette.textSecondary,
            )
        }

        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有下载，去视频页点「下载」", fontSize = 13.sp, color = palette.textSecondary)
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(tasks, key = { it.id }) { task ->
                DownloadRow(
                    task = task,
                    onPlay = { onPlay(task.bvid, task.cid) },
                    onPause = { DownloadManager.pause(task.id) },
                    onResume = { DownloadManager.resume(task.id) },
                    onDelete = { pendingDelete = task },
                )
            }
        }

        pendingDelete?.let { task ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除下载", color = palette.textPrimary) },
                text = {
                    Text(
                        "将删除「${task.title}」的本地文件与记录，确定吗？",
                        color = palette.textSecondary,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        DownloadManager.remove(task.id)
                        pendingDelete = null
                    }) { Text("删除", color = palette.danger) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text("取消", color = palette.textSecondary)
                    }
                },
                containerColor = palette.surface,
            )
        }
    }
}

@Composable
private fun DownloadRow(
    task: DownloadTask,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt.copy(alpha = 0.5f))
            .clickable(enabled = task.done) { onPlay() }
            .padding(12.dp),
    ) {
        com.openbili.pad.ui.components.BiliAsyncImage(
            model = task.cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(72.dp, 46.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = task.title,
                    fontSize = 13.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = qnLabel(task.qn),
                    fontSize = 10.sp,
                    color = palette.blue,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.surface)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (task.pageTitle.isNotBlank()) {
                Text(
                    text = task.pageTitle,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            when (task.status) {
                DownloadTask.STATUS_DONE -> Text(
                    text = "已完成 · ${formatSize(task.totalBytes)}",
                    fontSize = 11.sp,
                    color = palette.pink,
                )

                DownloadTask.STATUS_FAILED -> Text(
                    text = "失败：${task.error ?: "未知错误"}",
                    fontSize = 11.sp,
                    color = palette.danger,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                DownloadTask.STATUS_PAUSED -> Text(
                    text = "已暂停 · ${(task.progress * 100).toInt()}% · " +
                        "${formatSize(task.downloadedBytes)} / ${formatSize(task.totalBytes)}",
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                )

                DownloadTask.STATUS_QUEUED -> Text(
                    text = "排队中 · 等待前面的任务完成",
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                )

                else -> Column {
                    LinearProgressIndicator(
                        progress = { task.progress },
                        color = palette.pink,
                        trackColor = palette.surface,
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${(task.progress * 100).toInt()}% · " +
                            "${formatSize(task.downloadedBytes)} / ${formatSize(task.totalBytes)}",
                        fontSize = 10.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(
                text = when (task.status) {
                    DownloadTask.STATUS_DOWNLOADING -> "暂停"
                    DownloadTask.STATUS_DONE -> "播放"
                    DownloadTask.STATUS_QUEUED -> "排队"
                    DownloadTask.STATUS_PAUSED -> "继续"
                    else -> "继续"
                },
                enabled = task.status != DownloadTask.STATUS_QUEUED,
                onClick = {
                    when (task.status) {
                        DownloadTask.STATUS_DOWNLOADING -> onPause()
                        DownloadTask.STATUS_DONE -> onPlay()
                        DownloadTask.STATUS_PAUSED, DownloadTask.STATUS_FAILED -> onResume()
                        else -> onResume()
                    }
                },
            )
            ActionButton(text = "删除", danger = true, onClick = onDelete)
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    Text(
        text = text,
        fontSize = 11.sp,
        color = when {
            !enabled -> palette.textSecondary
            danger -> palette.danger
            else -> palette.pink
        },
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.surface)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

/** 清晰度代码 → 用户可读标签。 */
private fun qnLabel(qn: Int): String = when (qn) {
    127 -> "8K"
    126 -> "杜比视界"
    125 -> "HDR"
    120 -> "4K"
    116 -> "1080P60"
    112 -> "1080P+"
    80 -> "1080P"
    74 -> "720P60"
    64 -> "720P"
    32 -> "480P"
    16 -> "360P"
    else -> "原画"
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "-"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1024) String.format(Locale.US, "%.2f GB", mb / 1024) else String.format(Locale.US, "%.1f MB", mb)
}
