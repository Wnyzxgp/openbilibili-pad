package com.openbili.pad.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * 把 [text] 里出现的 [keyword] 标成 [color]（搜索结果标题高亮用）。
 *
 * 关键词为空时直接返回原文（避免每次拼 span）。
 */
fun highlightKeyword(
    text: String,
    keyword: String,
    color: Color,
): AnnotatedString {
    val needle = keyword.trim()
    if (needle.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var start = 0
        while (true) {
            val index = text.indexOf(needle, start, ignoreCase = true)
            if (index < 0) {
                append(text.substring(start))
                break
            }
            append(text.substring(start, index))
            pushStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold))
            append(text.substring(index, index + needle.length))
            pop()
            start = index + needle.length
        }
    }
}
