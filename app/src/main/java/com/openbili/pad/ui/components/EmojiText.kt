package com.openbili.pad.ui.components

import com.openbili.pad.util.runCatchingCancellable
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.util.LruCache
import android.view.View
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.openbili.pad.ui.theme.LocalBiliPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 评论表情：把 `[表情名]` 渲染成 B 站表情图。
 *
 * 表情表来自 `x/emote/user/panel?business=reply`（与原生同款接口），
 * 未收录/加载失败的 token 保持原文显示。
 */
object EmojiStore {

    private val cache = object : LruCache<String, Bitmap>(96) {}

    /** token@尺寸 -> 缩放后的位图（避免每帧 createScaledBitmap） */
    private val scaled = ConcurrentHashMap<String, Bitmap>()

    @Volatile
    private var urls: Map<String, String> = emptyMap()

    @Volatile
    private var loading: Boolean = false

    /** 基础表情包是否已尝试加载（与直播表情注册分开，避免互相覆盖） */
    @Volatile
    private var baseLoaded: Boolean = false

    @Volatile
    var ready: Boolean = false
        private set

    /** 表情表变化（初始加载/搜索命中）时 +1，供 Compose 侧刷新 */
    var version by mutableIntStateOf(0)
        private set

    fun urlFor(token: String): String? = urls[token]

    /** 直播弹幕自带的表情（info[0].extra.emots）：注册后 EmojiText 可复用同一套渲染 */
    fun register(extra: Map<String, String>) {
        if (extra.isEmpty()) return
        synchronized(this) {
            val merged = urls + extra
            if (merged.size == urls.size) return
            urls = merged
            version++
        }
    }

    suspend fun ensureLoaded() {
        if (baseLoaded || loading) return
        loading = true
        val map = runCatchingCancellable {
            com.openbili.pad.AppContainer.repository.emojiPanel()
                .flatMap { it.emotes }
                .associate { it.text to it.url }
        }.getOrDefault(emptyMap())
        // 与期间注册的直播表情合并，而不是整体覆盖
        synchronized(this) {
            urls = urls + map
        }
        baseLoaded = true
        ready = true
        loading = false
        version++
        android.util.Log.i("EmojiProbe", "loaded ${map.size}")
    }

    private val negative = ConcurrentHashMap.newKeySet<String>()
    private val resolving = ConcurrentHashMap.newKeySet<String>()

    /**
     * 评论里出现但不在面板包里的表情（装扮/活动等）：按关键词走 `x/emote/panel/search` 现查。
     * 命中的 token 会补进 urls；未命中的做负缓存，避免反复请求。
     */
    suspend fun resolve(token: String): String? {
        urlFor(token)?.let { return it }
        if (token in negative) return null
        if (!resolving.add(token)) return null
        return try {
            val inner = token.removePrefix("[").removeSuffix("]")
            // 额外表情包的名字形如「甜蜜时光表情包_震惊」，搜索接口只按表情名匹配，所以用下划线后的部分查
            val keywords = buildList {
                if (inner.contains('_')) add(inner.substringAfterLast('_'))
                add(inner)
            }.distinct()
            var hit: com.openbili.pad.data.model.EmojiItem? = null
            for (keyword in keywords) {
                hit = runCatchingCancellable { com.openbili.pad.AppContainer.repository.emojiSearch(keyword) }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.text == token }
                if (hit != null) break
            }
            if (hit == null) {
                negative.add(token)
                android.util.Log.i("EmojiProbe", "miss $token")
                null
            } else {
                synchronized(this) {
                    urls = urls + (token to hit.url)
                    version++
                }
                android.util.Log.i("EmojiProbe", "hit $token")
                hit.url
            }
        } finally {
            resolving.remove(token)
        }
    }

    suspend fun bitmap(token: String): Bitmap? {
        val url = urlFor(token) ?: return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatchingCancellable {
                java.net.URL(url).openStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.also { cache.put(url, it) }
        }
    }

    fun scaled(token: String, bitmap: Bitmap, sizePx: Int): Bitmap {
        return scaled.getOrPut("$token@$sizePx") {
            Bitmap.createScaledBitmap(bitmap, sizePx, sizePx, true)
        }
    }
}

private val EMOJI_TOKEN = Regex("\\[[^\\[\\]\\n]{1,24}\\]")

/**
 * 支持表情图的文本：`[doge]` 这类 token 会尝试加载图片内联显示。
 * 用 TextView + ImageSpan 实现（与原生一致，换行/截断行为稳定）。
 */
@Composable
fun EmojiText(
    text: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 13.5f,
    lineHeightSp: Float = 18f,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    /** 与正文同一 TextView 的前缀（如「用户名：」），保证与正文基线对齐 */
    prefix: String = "",
    prefixColor: Color = Color.Unspecified,
    prefixFontSizeSp: Float = fontSizeSp,
) {
    val palette = LocalBiliPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val storeVersion = EmojiStore.version
    var bitmaps by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }

    LaunchedEffect(Unit) {
        EmojiStore.ensureLoaded()
    }
    // 只依赖文本与表情表版本；加载结果写入 bitmaps 状态，不再通过自增键重启自身
    LaunchedEffect(prefix, text, storeVersion) {
        val full = prefix + text
        val tokens = EMOJI_TOKEN.findAll(full).map { it.value }.distinct().toList()
        if (tokens.isEmpty()) {
            bitmaps = emptyMap()
            return@LaunchedEffect
        }
        val got = mutableMapOf<String, Bitmap>()
        var wildcards = 0
        tokens.forEach { token ->
            if (EmojiStore.urlFor(token) == null && wildcards < 12) {
                wildcards++
                EmojiStore.resolve(token)
            }
            EmojiStore.bitmap(token)?.let { got[token] = it }
        }
        bitmaps = got
    }

    val textColor = if (color == Color.Unspecified) palette.textPrimary else color
    val labelColor = if (prefixColor == Color.Unspecified) palette.blue else prefixColor
    val prefixSizePx = with(density) { prefixFontSizeSp.sp.toPx() }.toInt().coerceAtLeast(1)
    // 表情图略小于行高，避免 ImageSpan 撑破行盒导致下一行被裁切
    val emojiSizePx = with(density) {
        (minOf(fontSizeSp * 1.35f, lineHeightSp * 0.92f) * this.density * this.fontScale)
            .toInt()
            .coerceAtLeast(8)
    }
    val lineHeightPx = with(density) { lineHeightSp.sp.toPx() }
    // Compose 对 AndroidView 的高度测量偶尔滞后（表情加载/换行后仍是旧行数），
    // 这里以 TextView 实际 layout 高度兜底设置最小高度，避免最后一行被裁掉半行。
    var measuredHeightPx by remember(prefix, text, lineHeightSp) { mutableIntStateOf(0) }
    val syncHeight: (TextView) -> Unit = { v ->
        val layoutHeight = (v.layout?.height ?: 0) + v.compoundPaddingTop + v.compoundPaddingBottom
        // measuredHeight 可能因 measure() 被跳过而滞后；layout.height 是本段文本的真实排版高度
        val height = maxOf(v.measuredHeight, layoutHeight)
        if (height > 0 && height != measuredHeightPx) measuredHeightPx = height
    }
    // factory 里的布局监听只创建一次，必须用最新 lambda，否则换文本后写不回新状态
    val latestSync = androidx.compose.runtime.rememberUpdatedState(syncHeight)

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = with(density) { measuredHeightPx.toDp() }),
        factory = { ctx ->
            TextView(ctx).apply {
                setTextIsSelectable(false)
                includeFontPadding = true
                setPadding(0, 0, 0, 0)
                // 每次重新排版后同步高度，覆盖表情加载后行高变化
                addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                    latestSync.value(v as TextView)
                }
            }
        },
        update = { view ->
            view.textSize = fontSizeSp
            view.setTextColor(textColor.toArgb())
            view.maxLines = maxLines
            view.ellipsize = if (maxLines == Int.MAX_VALUE) null else TextUtils.TruncateAt.END
            // 按调用方给的行高设置行距，而不是清空 TextView 的行距
            val fm = view.paint.fontMetricsInt
            val fontHeight = (fm.descent - fm.ascent).toFloat()
            view.setLineSpacing((lineHeightPx - fontHeight).coerceAtLeast(0f), 1f)

            val full = prefix + text
            val spanText = SpannableString(full)
            if (prefix.isNotEmpty()) {
                // 用户名与正文放在同一段文本里，保证首行基线一致（Row 中两段文本无法稳定对齐）
                spanText.setSpan(
                    ForegroundColorSpan(labelColor.toArgb()),
                    0,
                    prefix.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                if (prefixFontSizeSp != fontSizeSp) {
                    spanText.setSpan(
                        // 用 px 值，dip=true 会把 32px 再当 32dp 放大一倍
                        AbsoluteSizeSpan(prefixSizePx, false),
                        0,
                        prefix.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
            EMOJI_TOKEN.findAll(full).forEach { match ->
                val bitmap = bitmaps[match.value] ?: return@forEach
                val scaled = EmojiStore.scaled(match.value, bitmap, emojiSizePx)
                spanText.setSpan(
                    ImageSpan(view.context, scaled, ImageSpan.ALIGN_BOTTOM),
                    match.range.first,
                    match.range.last + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            view.text = spanText
            // 文本/表情变化后强制 TextView 重新排版并按实际内容测量高度，
            // 不能读 view.layout：复用的 TextView 这时可能还停留在上一段文本的行数。
            view.post {
                val width = view.width
                if (width <= 0) return@post
                view.forceLayout()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                syncHeight(view)
            }
        },
    )
}
