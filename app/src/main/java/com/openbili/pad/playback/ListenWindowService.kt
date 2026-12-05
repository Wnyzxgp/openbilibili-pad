package com.openbili.pad.playback

import com.openbili.pad.R

import android.annotation.SuppressLint

import java.util.Locale

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/**
 * 视频小窗：直接复用播放器 UI（media3 [PlayerView]，与页内播放器同款），
 * 而不是自绘几个按钮的「假播放器」。
 *
 * 窗口参数对齐原生 `MiniPlayerFloatViewManager.g()`：
 * - type = 2038（TYPE_APPLICATION_OVERLAY），flags = 16777768，format = RGBA_8888
 * - gravity = TOP|START(8388659)
 * - 宽度 = 档位倍率 × ((屏宽 - dp(96)) / 4)，四档 1.0 / 1.3 / 1.62 / 1.92
 * - 坐标/尺寸持久化（对应原生 sp_mini_player_v2_coordinate / float_window_size）
 */
@UnstableApi
class ListenWindowService : Service() {

    private var windowManager: WindowManager? = null
    private var root: View? = null
    private var playerView: PlayerView? = null
    private var titleView: TextView? = null
    private var playView: TextView? = null
    private var playButton: TextView? = null
    private var timeText: TextView? = null
    private var seekBar: android.widget.SeekBar? = null
    private var danmakuLayer: FloatDanmakuLayer? = null
    private var fullscreen = false
    private var edgeHidden = false
    private var edgeLeft = true
    private var edgeAnimator: android.animation.ValueAnimator? = null
    private var danmakuTicker: Runnable? = null
    private var controlBar: View? = null
    private var hideBarRunnable: Runnable? = null
    private var showBarRunner: (() -> Unit)? = null
    private var draggingSeek = false
    private var scheduleHide: () -> Unit = {}
    private var hideBar: Runnable = Runnable { }
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            refreshUi()
            handler.postDelayed(this, 700L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        showWindow()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        danmakuTicker?.let { handler.removeCallbacks(it) }
        danmakuTicker = null
        // 先解绑浮窗的 PlayerView，再把画面还给 Activity，回 App 无黑屏
        runCatching { playerView?.player = null }
        playerView = null
        val p = PlaybackController.current()
        runCatching { p?.clearVideoSurface() }
        PlaybackController.activitySurface?.let { surface ->
            runCatching { p?.setVideoSurfaceView(surface) }
        }
        runCatching { root?.let { windowManager?.removeView(it) } }
        root = null
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility", "DiscouragedApi", "InternalInsetResource")
private fun showWindow() {
        val wm = windowManager ?: return
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val index = ListenWindowPrefs.sizeIndex(this).coerceIn(0, SIZE_MAGNIFICATIONS.lastIndex)
        val base = ((screenWidth - dp(96)) / 4).coerceAtLeast(dp(160))
        val screenHeight = resources.displayMetrics.heightPixels
        val statusBar = resources.getIdentifier("status_bar_height", "dimen", "android")
            .let { id -> if (id > 0) resources.getDimensionPixelSize(id) else dp(24) }
        val headerH = dp(30)
        val barH = dp(64)
        val width: Int
        val videoHeight: Int
        val totalHeight: Int
        // 全屏时把导航栏也算进去：否则窗口底部会压到导航条下面，控制条被裁掉
        val navBar = resources.getIdentifier("navigation_bar_height", "dimen", "android")
            .let { id -> if (id > 0) resources.getDimensionPixelSize(id) else dp(24) }
        if (fullscreen) {
            width = screenWidth
            totalHeight = (screenHeight - statusBar - navBar).coerceAtLeast(dp(320))
            videoHeight = (totalHeight - headerH).coerceAtLeast(dp(120))
        } else {
            width = (SIZE_MAGNIFICATIONS[index] * base).toInt()
            videoHeight = (width / 16f * 9f).toInt()
            totalHeight = headerH + videoHeight
        }

        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(245, 16, 16, 20))
                setStroke(dp(1), Color.argb(50, 255, 255, 255))
            }
            clipToOutline = true
        }

        val pv = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
        }
        playerView = pv
        card.addView(pv, FrameLayout.LayoutParams(width, videoHeight, Gravity.TOP).apply { topMargin = headerH })
        PlaybackController.current()?.let {
            pv.player = it
            // 悬浮窗自动播放
            it.play()
        }
        val layer = FloatDanmakuLayer(this)
        danmakuLayer = layer
        layer.updateSettings()
        layer.reset(PlaybackController.current()?.currentPosition ?: 0L)
        card.addView(layer, FrameLayout.LayoutParams(width, videoHeight, Gravity.TOP).apply { topMargin = headerH })
        // 弹幕层跟随播放位置（100ms 一次）
        val danmakuTick = object : Runnable {
            override fun run() {
                val p = PlaybackController.current()
                // 暂停时不再推进弹幕：否则暂停后弹幕还会继续走
                if (p != null && p.isPlaying) {
                    layer.updateSettings()
                    layer.tick(p.currentPosition)
                }
                // 弹幕帧率跟视频一致（约 60fps），原来是 100ms
                handler.postDelayed(this, 16L)
            }
        }
        handler.post(danmakuTick)
        danmakuTicker = danmakuTick
        // 贴边收起时，点画面把窗口拉回来
        val pvGesture = android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    // 双击播放器中间：和双击标题栏一样换下一档尺寸（不再直接全屏）
                    cycleSize()
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (edgeHidden) {
                        restoreFromEdge()
                        return true
                    }
                    val b = controlBar ?: return true
                    if (b.visibility == View.VISIBLE) {
                        b.visibility = View.GONE
                        hideBarRunnable?.let { handler.removeCallbacks(it) }
                    } else {
                        showBarRunner?.invoke()
                    }
                    return true
                }
            },
        )
        pv.isClickable = true
        pv.setOnTouchListener { _, e ->
            pvGesture.onTouchEvent(e)
            true
        }

        // 顶部标题栏：标题（拖动/双击换尺寸）+ 右上角 ×
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(2), 0)
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                Color.argb(190, 0, 0, 0),
                Color.argb(120, 0, 0, 0),
            ))
        }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = PlaybackController.title
        }
        val close = actionText("×") { }.apply {
            textSize = 18f
            setOnClickListener {
                android.util.Log.i("ListenWindow", "close clicked")
                stopSelf()
            }
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, dp(30), 1f))
        header.addView(close, LinearLayout.LayoutParams(dp(34), dp(30)))
        card.addView(header, FrameLayout.LayoutParams(width, headerH, Gravity.TOP))

        // 底部：进度条在上，下面一行 《 ▶ 》 + 展开图标
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(2), dp(8), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(
                Color.argb(200, 0, 0, 0),
                Color.argb(140, 0, 0, 0),
            ))
        }
        val seek = android.widget.SeekBar(this).apply {
            max = 1000
            progress = 0
        }
        seekBar = seek
        seek.progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FB7299"))
        seek.thumbTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FB7299"))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val rewind = SeekIconView(this, clockwise = false).apply {
            setOnClickListener {
                val p = PlaybackController.current() ?: return@setOnClickListener
                p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
            }
        }
        val play = actionText(com.openbili.pad.ui.icons.BiliIcons.Play) {
            PlaybackController.togglePlayPause()
        }.apply {
            textSize = 17f
            setTextColor(Color.WHITE)
            typeface = androidx.core.content.res.ResourcesCompat.getFont(
                this@ListenWindowService,
                com.openbili.pad.R.font.bili_iconfont,
            )
        }
        playButton = play
        val forward = SeekIconView(this, clockwise = true).apply {
            setOnClickListener {
                val p = PlaybackController.current() ?: return@setOnClickListener
                p.seekTo(p.currentPosition + 10_000L)
            }
        }
        val time = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 10f
            setPadding(dp(8), 0, 0, 0)
        }
        timeText = time
        val expandIcon = ExpandIconView(this).apply {
            // 展开按钮 = 回到 App（不再放大成全屏）
            expanded = false
            setOnClickListener { expandToApp() }
        }
        row.addView(rewind, LinearLayout.LayoutParams(dp(17), dp(17)))
        row.addView(play, LinearLayout.LayoutParams(dp(44), dp(30)).apply { marginStart = dp(10) })
        row.addView(forward, LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginStart = dp(10) })
        row.addView(time, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginStart = dp(12) })
        row.addView(expandIcon, LinearLayout.LayoutParams(dp(26), dp(26)))
        bar.addView(seek, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20)))
        bar.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)))
        card.addView(
            bar,
            FrameLayout.LayoutParams(width, barH, Gravity.BOTTOM),
        )
        controlBar = bar
        val autoHide = object : Runnable {
            override fun run() {
                // 淡出 120ms 后再 GONE；只改透明度，不收放尺寸
                bar.animate().cancel()
                bar.animate()
                    .alpha(0f)
                    .setDuration(120L)
                    .withEndAction {
                        if (bar.alpha == 0f) bar.visibility = View.GONE
                    }
                    .start()
            }
        }
        hideBarRunnable = autoHide
        fun showBar() {
            bar.animate().cancel()
            if (bar.visibility != View.VISIBLE) bar.alpha = 0f
            bar.visibility = View.VISIBLE
            bar.animate().alpha(1f).setDuration(120L).start()
            refreshUi()
            handler.removeCallbacks(autoHide)
            handler.postDelayed(autoHide, 4000L)
        }
        showBarRunner = { showBar() }
        showBar()
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val p = PlaybackController.current() ?: return
                val duration = p.duration
                if (duration > 0) p.seekTo(duration * progress / 1000L)
            }

            override fun onStartTrackingTouch(sb: android.widget.SeekBar) { draggingSeek = true }
            override fun onStopTrackingTouch(sb: android.widget.SeekBar) { draggingSeek = false }
        })


        val params = WindowManager.LayoutParams(
            width,
            totalHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            NATIVE_FLAGS,
            PixelFormat.RGBA_8888,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val saved = ListenWindowPrefs.position(this@ListenWindowService)
            val maxX = (screenWidth - width).coerceAtLeast(0)
            val maxY = (resources.displayMetrics.heightPixels - totalHeight).coerceAtLeast(0)
            x = if (fullscreen) 0 else saved.first.coerceIn(0, maxX)
            y = if (fullscreen) statusBar else saved.second.coerceIn(0, maxY)
        }

        // 标题栏拖动窗口；双击标题切换尺寸
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var lastTapAt = 0L
        titleView?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    // 用户重新拖动时立即取消贴边动画，但保留当前中间位置，避免闪回旧位置
                    edgeAnimator?.cancel()
                    edgeAnimator = null
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    runCatching { wm.updateViewLayout(card, params) }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.abs(event.rawX - downX) > dp(8) ||
                        kotlin.math.abs(event.rawY - downY) > dp(8)
                    if (moved) {
                        maybeEdgeHide(wm, card, params, width, screenWidth)
                        ListenWindowPrefs.savePosition(this@ListenWindowService, params.x, params.y)
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastTapAt < 320L) {
                            lastTapAt = 0L
                            cycleSize()
                        } else {
                            lastTapAt = now
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }

        root = card
        val added = runCatching { wm.addView(card, params) }
        card.post {
            val loc = IntArray(2)
            if (bar.visibility == View.VISIBLE) bar.getLocationOnScreen(loc)
            android.util.Log.i(
                "ListenWindow",
                "card=${card.width}x${card.height} pv=${pv.width}x${pv.height} " +
                    "bar=${bar.width}x${bar.height} barAt=${loc[0]},${loc[1]} barVis=${bar.visibility}",
            )
        }
        android.util.Log.i(
            "ListenWindow",
            "addView ok=${added.isSuccess} size=$index width=$width height=$videoHeight",
        )
    }
    /**
     * 贴边收起：松手时窗口靠近左/右边缘就把一半滑出屏幕，
     * 300ms + DecelerateInterpolator（对齐原生 animateEdgeHide）。
     */
    private fun maybeEdgeHide(
        wm: WindowManager,
        card: View,
        params: WindowManager.LayoutParams,
        width: Int,
        screenWidth: Int,
    ) {
        val threshold = (width * 0.12f).toInt()
        val maxX = (screenWidth - width).coerceAtLeast(0)
        val nearLeft = params.x <= threshold
        val nearRight = params.x >= maxX - threshold
        if (!nearLeft && !nearRight) return
        edgeHidden = true
        edgeLeft = nearLeft
        val target = if (nearLeft) -(width * 0.62f).toInt() else (screenWidth - width * 0.38f).toInt()
        animateX(wm, card, params, target)
    }

    private fun restoreFromEdge() {
        val wm = windowManager ?: return
        val card = root ?: return
        edgeHidden = false
        val params = card.layoutParams as? WindowManager.LayoutParams ?: return
        val width = params.width
        val target = if (edgeLeft) 0 else {
            (resources.displayMetrics.widthPixels - width).coerceAtLeast(0)
        }
        animateX(wm, card, params, target)
        ListenWindowPrefs.savePosition(this, target, params.y)
    }

    private fun animateX(
        wm: WindowManager,
        card: View,
        params: WindowManager.LayoutParams,
        targetX: Int,
    ) {
        edgeAnimator?.cancel()
        val animator = android.animation.ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 300L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { wm.updateViewLayout(card, params) }
            }
        }
        edgeAnimator = animator
        animator.start()
    }

    /** 双击画面：窗口 ⇄ 全屏 */
    private fun toggleFullscreen() {
        fullscreen = !fullscreen
        edgeHidden = false
        runCatching { playerView?.player = null }
        playerView = null
        runCatching { root?.let { windowManager?.removeView(it) } }
        root = null
        showWindow()
    }

    /** 双击标题：循环四档尺寸（原生 MiniPlayerSize） */
    private fun cycleSize() {
        val next = (ListenWindowPrefs.sizeIndex(this) + 1).mod(SIZE_MAGNIFICATIONS.size)
        ListenWindowPrefs.setSizeIndex(this, next)
        runCatching { playerView?.player = null }
        playerView = null
        runCatching { root?.let { windowManager?.removeView(it) } }
        root = null
        showWindow()
    }
    /**
     * 回到「原来那个页面」，而不是重新起一个首页：
     * 用 ActivityManager 把本 App 的 task 整体提前（等价于点通知/最近任务），
     * 这样 Nav 栈与播放页状态都保留。
     */
    private fun expandToApp() {
        // 显式拉起本 App 的 MainActivity：任务栈已存在时系统会把原任务带到前台，
        // 播放页与导航栈都保留（不要用 launcher intent，容易被当成新启动清栈）。
        var ok = false
        try {
            val intent = Intent(this, com.openbili.pad.MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            ok = true
        } catch (e: Exception) {
            android.util.Log.w("ListenWindow", "startActivity failed: ${e.message}")
        }
        if (!ok) {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val taskId = am?.appTasks?.firstOrNull()?.taskInfo?.id
            if (am != null && taskId != null) {
                runCatching { am.moveTaskToFront(taskId, 0) }
            }
        }
        android.util.Log.i("ListenWindow", "expand ok=$ok")
        stopSelf()
    }

    private fun actionText(text: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            setText(text)
            setTextColor(Color.parseColor("#FB7299"))
            textSize = 12f
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }

    private fun refreshUi() {
        titleView?.text = PlaybackController.title
        val p = PlaybackController.current()
        playButton?.text = if (p?.isPlaying == true) {
            com.openbili.pad.ui.icons.BiliIcons.Pause
        } else {
            com.openbili.pad.ui.icons.BiliIcons.Play
        }
        timeText?.let { tv ->
            val pos = p?.currentPosition ?: 0L
            val dur = p?.duration ?: 0L
            tv.text = getString(R.string.listen_progress, fmt(pos), if (dur > 0) fmt(dur) else "--:--")
            if (dur > 0 && !draggingSeek) {
                seekBar?.progress = (pos * 1000 / dur).toInt().coerceIn(0, 1000)
            }
        }
    }

    private fun fmt(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
    }

    companion object {
        const val ACTION_CLOSE = "com.openbili.pad.listen.CLOSE"

        private val SIZE_MAGNIFICATIONS = floatArrayOf(1.0f, 1.3f, 1.62f, 1.92f)

        /** 原生 `MiniPlayerFloatViewManager.g()`：有悬浮窗权限时 flags = 16777768 */
        private val NATIVE_FLAGS: Int =
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            runCatching {
                context.startService(Intent(context, ListenWindowService::class.java))
            }
            return true
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ListenWindowService::class.java)) }
        }

        fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)
    }
}
