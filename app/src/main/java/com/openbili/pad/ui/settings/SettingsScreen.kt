@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad.ui.settings

import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.runtime.mutableFloatStateOf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openbili.pad.data.local.DanmakuPrefsStore
import com.openbili.pad.data.local.PlayerPrefsStore
import com.openbili.pad.data.network.AppAuthScope
import com.openbili.pad.ui.components.BackArrow
import com.openbili.pad.ui.components.ConfirmDialog
import com.openbili.pad.ui.player.DanmakuSettings
import com.openbili.pad.ui.theme.LocalBiliPalette

private data class SettingSection(val key: String, val title: String, val subtitle: String)

private val sections = listOf(
    SettingSection("appearance", "外观", "浅色 / 深色 / 跟随系统"),
    SettingSection("account", "账号", "登录与授权"),
    SettingSection("playback", "播放", "连播与倍速"),
    SettingSection("danmaku", "弹幕", "显示与样式"),
    SettingSection("storage", "存储", "缓存与清理"),
    SettingSection("about", "关于", "版本信息"),
)

/**
 * 设置页：左侧为分组名称，右侧显示对应设置项（主从布局）。
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    account: com.openbili.pad.data.model.Account? = null,
    onLogin: () -> Unit = {},
    onLogout: () -> Unit = {},
) {
    val palette = LocalBiliPalette.current
    var selected by remember { mutableStateOf(sections.first().key) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackArrow(onClick = onBack, tint = palette.textPrimary)
            Spacer(Modifier.width(12.dp))
            Text(
                text = "设置",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }

        Row(modifier = Modifier.fillMaxSize()) {
            // 左侧导航
            Column(
                modifier = Modifier
                    .width(260.dp)
                    .fillMaxHeight()
                    .padding(start = 16.dp, end = 8.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceAlt)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                sections.forEach { section ->
                    val active = section.key == selected
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.pink.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { selected = section.key }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = section.title,
                            fontSize = 14.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) palette.pink else palette.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = section.subtitle,
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            // 右侧内容
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 8.dp, end = 24.dp, bottom = 16.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (selected) {
                    "appearance" -> AppearanceSection()
                    "account" -> AccountSection(
                        account = account,
                        onLogin = onLogin,
                        onLogout = onLogout,
                    )

                    "playback" -> PlaybackSection()
                    "danmaku" -> DanmakuSection()
                    "storage" -> StorageSection()
                    else -> AboutSection()
                }
            }
        }
    }
}

@Composable
private fun AccountSection(
    account: com.openbili.pad.data.model.Account?,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    var showTvLogin by remember { mutableStateOf(false) }
    var showCancelAuth by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var hasAccessKey by remember { mutableStateOf(false) }
    var authRefresh by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(account, authRefresh) {
        hasAccessKey = runCatching {
            com.openbili.pad.AppContainer.client.accessKey().isNotBlank()
        }.getOrDefault(false)
    }

    Column {
        SectionTitle("账号")
        if (account == null) {
            Text("还没有登录", fontSize = 14.sp, color = palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "去登录",
                fontSize = 13.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.pink.copy(alpha = 0.12f))
                    .clickable { onLogin() }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )
            return@Column
        }

        Text(account.name, fontSize = 15.sp, color = palette.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "UID ${account.mid}",
            fontSize = 12.sp,
            color = palette.textSecondary,
        )

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("App 授权", fontSize = 13.5.sp, color = palette.textPrimary)
            Spacer(Modifier.width(10.dp))
            // 状态只用「绿 / 灰」圆点，不再用蓝色（U14 约定）
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (hasAccessKey) palette.success else palette.textSecondary),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (hasAccessKey) "已开启" else "未开启",
                fontSize = 12.5.sp,
                color = palette.textSecondary,
            )
            Spacer(Modifier.weight(1f))
            if (hasAccessKey) {
                ActionChip("重新授权") { showTvLogin = true }
                Spacer(Modifier.width(8.dp))
                ActionChip("取消授权", danger = true) { showCancelAuth = true }
            } else {
                ActionChip("扫码授权") { showTvLogin = true }
            }
        }
        Spacer(Modifier.height(10.dp))
        // 使用范围只维护一份：AppAuthScope（设置页与 TvLoginDialog 共用）
        AuthScopeLine("用于", AppAuthScope.USES)
        AuthScopeLine("不授权", AppAuthScope.WITHOUT)
        AuthScopeLine("授权方式", "用 B 站 App 扫码，相当于在本设备新增一次「电视端」登录")
        AuthScopeLine("保存位置", AppAuthScope.STORAGE)

        Spacer(Modifier.height(22.dp))
        Text(
            text = "退出登录",
            fontSize = 13.sp,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(palette.danger.copy(alpha = 0.10f))
                .clickable { showLogoutConfirm = true }
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )

        if (showTvLogin) {
            com.openbili.pad.ui.login.TvLoginDialog(
                onDismiss = {
                    showTvLogin = false
                    // 扫码成功后 access_key 已落盘，关闭弹窗时刷新一次状态
                    authRefresh++
                },
            )
        }
        if (showCancelAuth) {
            ConfirmDialog(
                title = "取消授权",
                message = "取消后将删除本机保存的 App 授权，直播弹幕改用网页通道。" +
                    "如需同时让该授权在服务端失效，请到 B 站 App 的「登录设备管理」中移除对应设备" +
                    "（我的 → 设置 → 安全隐私 → 登录设备管理）。",
                confirmText = "取消授权",
                onConfirm = {
                    com.openbili.pad.AppContainer.authRepository.cancelAppAuth()
                    authRefresh++
                },
                onDismiss = { showCancelAuth = false },
            )
        }
        if (showLogoutConfirm) {
            ConfirmDialog(
                title = "退出登录",
                message = "退出后需要重新扫码登录，确定退出吗？",
                confirmText = "退出",
                onConfirm = {
                    com.openbili.pad.AppContainer.authRepository.logout()
                    onLogout()
                },
                onDismiss = { showLogoutConfirm = false },
            )
        }
    }
}

@Composable
private fun ActionChip(
    text: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = LocalBiliPalette.current
    val color = if (danger) palette.danger else palette.pink
    Text(
        text = text,
        fontSize = 12.5.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun AuthScopeLine(label: String, value: String) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
    ) {
        Text(
            text = "$label：",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
        Text(
            text = value,
            fontSize = 11.5.sp,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AppearanceSection() {
    val palette = LocalBiliPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val current by com.openbili.pad.ui.theme.AppearancePrefs.mode.collectAsStateWithLifecycle()
    Column {
        SectionTitle("外观")
        ItemTitle("主题模式")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("跟随系统", current == com.openbili.pad.ui.theme.AppearanceMode.SYSTEM) {
                com.openbili.pad.ui.theme.AppearancePrefs.setMode(
                    context,
                    com.openbili.pad.ui.theme.AppearanceMode.SYSTEM,
                )
            }
            Chip("浅色", current == com.openbili.pad.ui.theme.AppearanceMode.LIGHT) {
                com.openbili.pad.ui.theme.AppearancePrefs.setMode(
                    context,
                    com.openbili.pad.ui.theme.AppearanceMode.LIGHT,
                )
            }
            Chip("深色", current == com.openbili.pad.ui.theme.AppearanceMode.DARK) {
                com.openbili.pad.ui.theme.AppearancePrefs.setMode(
                    context,
                    com.openbili.pad.ui.theme.AppearanceMode.DARK,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "选择「跟随系统」时随系统深浅色切换；浅色/深色只影响 App 内界面。",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun PlaybackSection() {
    val palette = LocalBiliPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var canDrawOverlay by remember {
        mutableStateOf(com.openbili.pad.playback.ListenWindowService.canDraw(context))
    }
    var listenEnabled by remember { mutableStateOf(com.openbili.pad.playback.ListenWindowPrefs.isEnabled()) }
    var aiSubtitleOn by remember { mutableStateOf(PlayerPrefsStore.aiSubtitle()) }
    var autoNext by remember { mutableStateOf(PlayerPrefsStore.autoNext()) }
    var defaultSpeed by remember { mutableFloatStateOf(PlayerPrefsStore.speed()) }
    var longPressSpeed by remember { mutableFloatStateOf(PlayerPrefsStore.longPressSpeed()) }
    var defaultQn by remember { mutableIntStateOf(PlayerPrefsStore.defaultQn()) }
    val resizeMode by com.openbili.pad.data.local.PlayerViewPrefs.resizeMode
        .collectAsStateWithLifecycle()

    Column {
        SectionTitle("播放")
        ToggleRow(
            title = "自动连播",
            subtitle = "播完自动跳到下一个推荐视频",
            checked = autoNext,
            onChange = {
                autoNext = it
                PlayerPrefsStore.setAutoNext(it)
            },
        )
        Spacer(Modifier.height(18.dp))
        ItemTitle("默认倍速")
        Spacer(Modifier.height(8.dp))
        Chips(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f), defaultSpeed) {
            defaultSpeed = it
            PlayerPrefsStore.setSpeed(it)
        }
        Spacer(Modifier.height(18.dp))
        ItemTitle("长按临时倍速")
        Text(
            text = "长按画面时使用的倍速，松手恢复",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        Chips(listOf(1.5f, 2f, 3f), longPressSpeed) {
            longPressSpeed = it
            PlayerPrefsStore.setLongPressSpeed(it)
        }

        Spacer(Modifier.height(18.dp))
        ItemTitle("默认清晰度")
        Text(
            text = "自动 = 沿用上次观看时选择的清晰度",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                0 to "自动",
                80 to "1080P",
                64 to "720P",
                32 to "480P",
                16 to "360P",
            ).forEach { (qn, label) ->
                Chip(label, defaultQn == qn) {
                    defaultQn = qn
                    PlayerPrefsStore.setDefaultQn(qn)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        ItemTitle("画面比例")
        Text(
            text = "拉伸/裁切会让画面变形或裁掉边缘，默认「适应」",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                com.openbili.pad.data.local.PlayerViewPrefs.FIT to "适应",
                com.openbili.pad.data.local.PlayerViewPrefs.FILL to "拉伸",
                com.openbili.pad.data.local.PlayerViewPrefs.ZOOM to "裁切",
            ).forEach { (mode, label) ->
                Chip(label, resizeMode == mode) {
                    com.openbili.pad.data.local.PlayerViewPrefs.setResizeMode(mode)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        ToggleRow(
            title = "AI 字幕（实验性）",
            subtitle = "默认关闭。B站 AI 字幕接口可能返回其他视频的字幕（串台），开启后自行判断内容",
            checked = aiSubtitleOn,
            onChange = { want ->
                PlayerPrefsStore.setAiSubtitle(want)
                aiSubtitleOn = want
            },
        )

        Spacer(Modifier.height(18.dp))
        ToggleRow(
            title = "悬浮窗",
            subtitle = if (canDrawOverlay) {
                "离开 App 且正在播放时自动弹出悬浮小窗；回来后自动收起"
            } else {
                "未授权悬浮窗权限，点右侧开关会先引导授权"
            },
            checked = listenEnabled,
            onChange = { want ->
                if (want && !com.openbili.pad.playback.ListenWindowService.canDraw(context)) {
                    com.openbili.pad.playback.launchListenWindow(context)
                } else {
                    com.openbili.pad.playback.ListenWindowPrefs.setEnabled(context, want)
                    listenEnabled = want
                    if (!want) com.openbili.pad.playback.ListenWindowService.stop(context)
                }
            },
        )
        if (!canDrawOverlay) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("去授权悬浮窗", active = true) {
                    com.openbili.pad.playback.launchListenWindow(context)
                    canDrawOverlay = com.openbili.pad.playback.ListenWindowService.canDraw(context)
                }
            }
        }
    }
}

@Composable
private fun StorageSection() {
    val palette = LocalBiliPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var cacheText by remember {
        mutableStateOf(com.openbili.pad.ui.player.PlayerCache.sizeText(context))
    }
    Column {
        SectionTitle("存储")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("视频缓存", fontSize = 14.sp, color = palette.textPrimary)
                Text(
                    text = cacheText,
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                )
            }
            Text(
                text = "清理",
                fontSize = 13.sp,
                color = palette.pink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.pink.copy(alpha = 0.12f))
                    .clickable {
                        com.openbili.pad.ui.player.PlayerCache.clear(context)
                        cacheText = com.openbili.pad.ui.player.PlayerCache.sizeText(context)
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "缓存只包含播放器分段文件，清理后不影响观看记录与收藏。",
            fontSize = 11.5.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun DanmakuSection() {
    val palette = LocalBiliPalette.current
    var settings by remember { mutableStateOf(DanmakuPrefsStore.load()) }
    fun update(next: DanmakuSettings) {
        settings = next
        DanmakuPrefsStore.save(next)
    }

    Column {
        SectionTitle("弹幕")
        ToggleRow(
            title = "显示弹幕",
            subtitle = "关闭后画面与控制条都不再显示弹幕",
            checked = settings.enabled,
            onChange = { update(settings.copy(enabled = it)) },
        )

        Spacer(Modifier.height(16.dp))
        ItemTitle("不透明度 ${(settings.opacity * 100).toInt()}%")
        Slider(
            value = settings.opacity,
            onValueChange = { update(settings.copy(opacity = it)) },
            valueRange = 0.1f..1f,
            colors = SliderDefaults.colors(
                thumbColor = palette.pink,
                activeTrackColor = palette.pink,
            ),
        )

        Spacer(Modifier.height(6.dp))
        ItemTitle("字号")
        Spacer(Modifier.height(8.dp))
        val sizes = listOf("特小" to 12f, "小" to 15f, "中" to 18f, "大" to 21f, "特大" to 24f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sizes.forEach { (label, value) ->
                Chip(label, kotlin.math.abs(settings.textSizeSp - value) < 0.01f) {
                    update(settings.copy(textSizeSp = value))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        ItemTitle("显示区域")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.25f to "1/4", 0.5f to "1/2", 0.75f to "3/4", 1f to "满屏").forEach { (value, label) ->
                Chip(label, kotlin.math.abs(settings.areaFraction - value) < 0.01f) {
                    update(settings.copy(areaFraction = value))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        ItemTitle("弹幕速度")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.7f to "慢", 1f to "中", 1.4f to "快").forEach { (value, label) ->
                Chip(label, kotlin.math.abs(settings.speedFactor - value) < 0.01f) {
                    update(settings.copy(speedFactor = value))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        ItemTitle("弹幕类型")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("滚动", settings.showScroll) { update(settings.copy(showScroll = !settings.showScroll)) }
            Chip("顶部", settings.showTop) { update(settings.copy(showTop = !settings.showTop)) }
            Chip("底部", settings.showBottom) { update(settings.copy(showBottom = !settings.showBottom)) }
        }
    }
}

@Composable
private fun AboutSection() {
    val palette = LocalBiliPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val version = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName.orEmpty()
        }.getOrDefault("")
    }
    Column {
        SectionTitle("关于")
        ItemTitle("BiliPad Tablet")
        Text(
            text = "版本 $version",
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "第三方 B 站平板客户端，仅用于个人学习与测试。",
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    val palette = LocalBiliPalette.current
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textSecondary,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
private fun ItemTitle(text: String) {
    val palette = LocalBiliPalette.current
    Text(text = text, fontSize = 13.5.sp, color = palette.textPrimary)
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val palette = LocalBiliPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = palette.textPrimary)
            Text(subtitle, fontSize = 11.5.sp, color = palette.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = palette.pink),
        )
    }
}

@Composable
private fun Chips(options: List<Float>, selected: Float, onSelect: (Float) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { value ->
            Chip(formatSpeed(value), kotlin.math.abs(value - selected) < 0.01f) { onSelect(value) }
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalBiliPalette.current
    Text(
        text = label,
        fontSize = 12.5.sp,
        color = if (active) Color.White else palette.textPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) palette.pink else palette.surfaceAlt)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

private fun formatSpeed(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}.0x" else "${value}x"
