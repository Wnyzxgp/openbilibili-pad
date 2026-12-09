package com.openbili.pad.ui.space

/**
 * 当前登录用户打开的空间是不是自己的。
 *
 * 未登录（[selfMid] 为 0）或 [mid] 非法时一律按「他人空间」处理，
 * 这样按钮逻辑与请求行为都保持原样，不会意外隐藏。
 */
internal fun isSelfSpace(mid: Long, selfMid: Long): Boolean =
    mid > 0L && selfMid > 0L && mid == selfMid
