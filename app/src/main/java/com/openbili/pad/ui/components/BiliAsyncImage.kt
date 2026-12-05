package com.openbili.pad.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * 统一封面图组件：
 * - 请求级 `crossfade`（默认 120ms），翻页/换一换时不会「啪」地换图
 * - 可选的固定解码尺寸（`decodeWidth/decodeHeight`），避免大图按原始分辨率解码占内存
 * - 没指定时沿用 Coil 的「按布局约束解码」，本身就是固定尺寸
 *
 * 用法与 `AsyncImage` 一致，直接替换即可。
 */
@Composable
fun BiliAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    crossfadeMs: Int = 120,
    decodeWidth: Dp? = null,
    decodeHeight: Dp? = null,
    placeholder: Painter? = null,
    error: Painter? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val request = ImageRequest.Builder(context)
        .data(model)
        .crossfade(crossfadeMs)
        .apply {
            if (decodeWidth != null && decodeHeight != null) {
                size(
                    with(density) { decodeWidth.roundToPx() },
                    with(density) { decodeHeight.roundToPx() },
                )
            }
        }
        .build()
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = alignment,
        alpha = alpha,
        colorFilter = colorFilter,
        placeholder = placeholder,
        error = error,
    )
}
