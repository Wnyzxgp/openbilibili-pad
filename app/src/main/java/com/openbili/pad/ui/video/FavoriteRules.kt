package com.openbili.pad.ui.video

import com.openbili.pad.data.model.FavFolder

/**
 * 收藏状态判定：只要视频在任意一个收藏夹里，就是「已收藏」。
 *
 * 之前的实现只看第一个收藏夹，导致「收藏到其他文件夹」后按钮仍显示未收藏，
 * 再点一次反而把默认夹里的副本取消。
 */
internal fun isFavorited(folderIds: Collection<Long>): Boolean = folderIds.any { it > 0 }

/** 默认收藏夹：优先标题含「默认」，否则取列表第一个 */
internal fun defaultFavFolder(folders: List<FavFolder>): FavFolder? =
    folders.firstOrNull { it.title.contains("默认") } ?: folders.firstOrNull()

/** 勾选集合非空即视为已收藏（用于收藏弹窗「确定」后的状态） */
internal fun favoritedAfterSelection(checked: Set<Long>): Boolean = checked.isNotEmpty()
