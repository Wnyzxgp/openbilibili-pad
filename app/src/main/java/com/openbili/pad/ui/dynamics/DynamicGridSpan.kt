package com.openbili.pad.ui.dynamics

import com.openbili.pad.data.model.DynamicItem

/**
 * 2 列网格里这条动态是否该铺满整行（`GridItemSpan(maxLineSpan)`）。
 *
 * 判定依据是「卡片里有没有占地方的视觉内容」：
 * - 自身有视频 / 图片 / 链接卡封面 → 半格就够，保持双列；
 * - 转发动态再看原卡片：原卡片有视频、图片或封面 → 保持双列；
 * - 都没有（纯文字、纯文字 + 纯文字原动态、原动态已删除的占位）→ 半格只会留白，铺满整行。
 */
internal fun DynamicItem.fillsGridRow(): Boolean {
    if (videoBvid.isNotBlank() || imageCover.isNotBlank() || imageUrls.isNotEmpty() ||
        link.cover.isNotBlank()
    ) {
        return false
    }
    val o = orig ?: return true
    return o.videoBvid.isBlank() && o.imageUrls.isEmpty() && o.cover.isBlank()
}
