package com.openbili.pad.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.openbili.pad.AppContainer
import com.openbili.pad.ui.components.BiliTopBar
import com.openbili.pad.ui.bangumi.BangumiDetailScreen
import com.openbili.pad.ui.bangumi.BangumiScreen
import com.openbili.pad.ui.common.ComingSoonScreen
import com.openbili.pad.ui.fav.FavScreen
import com.openbili.pad.ui.home.HomeScreen
import com.openbili.pad.ui.live.LiveListScreen
import com.openbili.pad.ui.live.LiveRoomScreen
import com.openbili.pad.ui.login.AccountDialog
import com.openbili.pad.ui.login.LoginDialog
import com.openbili.pad.ui.profile.ProfileScreen
import com.openbili.pad.ui.region.RegionScreen
import com.openbili.pad.ui.relation.RelationScreen
import com.openbili.pad.ui.search.SearchScreen
import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.ui.video.VideoScreen

/** 从任意层级打开 UP 主主页（避免逐层传参） */
val LocalOpenSpace = androidx.compose.runtime.staticCompositionLocalOf<(Long, String) -> Unit> {
    { _, _ -> }
}

object Routes {
    const val HOME = "home"
    const val VIDEO = "video/{bvid}?cid={cid}&start={start}&page={page}"
    const val SEARCH = "search"
    const val PROFILE = "profile"
    const val FAV = "fav/{mediaId}/{title}"
    const val REGION = "region/{rid}/{name}"
    const val SOON = "soon/{title}"
    const val LIVE = "live"
    const val LIVE_ROOM = "live/room/{roomId}/{title}"
    const val BANGUMI = "bangumi"
    const val BANGUMI_SEASON = "bangumi/season/{seasonId}/{title}"
    const val SPACE = "space/{mid}/{name}"
    const val RELATION = "relation/{mid}/{type}?isSelf={isSelf}&name={name}"
    const val DYNAMIC = "dynamic"
    const val DYNAMIC_DETAIL = "dynamic/{id}"
    const val MESSAGES = "messages"
    const val IM_CHAT = "im/{talkerId}/{name}"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"
    const val REGIONS = "regions"
    const val SPACE_SERIES = "space/series/{mid}/{seriesId}/{title}"
    const val SPACE_SEASON = "space/season/{mid}/{seasonId}/{title}"

    fun video(bvid: String, cid: Long = 0L, startMs: Long = 0L, page: Int = 0): String =
        "video/$bvid?cid=$cid&start=$startMs&page=$page"

    fun imChat(talkerId: Long, name: String): String =
        "im/$talkerId/${android.net.Uri.encode(name)}"

    fun fav(mediaId: Long, title: String): String =
        "fav/$mediaId/${android.net.Uri.encode(title)}"

    fun region(rid: Int, name: String): String =
        "region/$rid/${android.net.Uri.encode(name)}"

    fun soon(title: String): String = "soon/${android.net.Uri.encode(title)}"

    fun liveRoom(roomId: Long, title: String): String =
        "live/room/$roomId/${android.net.Uri.encode(title)}"

    fun bangumiSeason(seasonId: Long, title: String): String =
        "bangumi/season/$seasonId/${android.net.Uri.encode(title)}"

    fun space(mid: Long, name: String): String = "space/$mid/${android.net.Uri.encode(name)}"

    fun dynamic(id: String): String = "dynamic/${android.net.Uri.encode(id)}"

    fun relation(mid: Long, type: String, isSelf: Boolean, name: String): String =
        "relation/$mid/$type?isSelf=$isSelf&name=${android.net.Uri.encode(name)}"

    fun spaceSeason(mid: Long, seasonId: Long, title: String): String =
        "space/season/$mid/$seasonId/${android.net.Uri.encode(title)}"

    fun spaceSeries(mid: Long, seriesId: Long, title: String): String =
        "space/series/$mid/$seriesId/${android.net.Uri.encode(title)}"
}

@Composable
fun AppRoot(navController: NavHostController = rememberNavController()) {
    var selectedNav by rememberSaveable { mutableStateOf("首页") }
    var showLogin by rememberSaveable { mutableStateOf(false) }

    val palette = LocalBiliPalette.current
    val account by AppContainer.authRepository.account.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val fullScreenPage = currentRoute == Routes.VIDEO ||
        currentRoute == Routes.SEARCH ||
        currentRoute == Routes.FAV ||
        currentRoute == Routes.REGION ||
        currentRoute == Routes.SOON ||
        currentRoute == Routes.LIVE ||
        currentRoute == Routes.LIVE_ROOM ||
        currentRoute == Routes.BANGUMI ||
        currentRoute == Routes.BANGUMI_SEASON ||
        currentRoute == Routes.SPACE ||
        currentRoute == Routes.RELATION ||
        currentRoute == Routes.SPACE_SEASON ||
        currentRoute == Routes.SPACE_SERIES ||
        currentRoute == Routes.DYNAMIC ||
        currentRoute?.startsWith("dynamic/") == true ||
        currentRoute == Routes.MESSAGES ||
        currentRoute == Routes.REGIONS

    // 动态卡片里「视频 / UP 主页 / 番剧 / 直播间 / 动态详情」的原卡片统一从这里跳转
    val dynamicNav = androidx.compose.runtime.remember(navController) {
        com.openbili.pad.ui.dynamics.DynamicNav(
            openDynamic = { id -> navController.navigate(Routes.dynamic(id)) },
            openSpace = { mid, name -> navController.navigate(Routes.space(mid, name)) },
            openVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
            openBangumi = { seasonId, title -> navController.navigate(Routes.bangumiSeason(seasonId, title)) },
            openLiveRoom = { roomId, title -> navController.navigate(Routes.liveRoom(roomId, title)) },
        )
    }

    LaunchedEffect(Unit) {
        runCatching { AppContainer.client.ensureBuvid() }
        runCatching { AppContainer.authRepository.refreshAccount() }
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            if (!fullScreenPage) {
                BiliTopBar(
                    // 个人中心/设置/下载等子页面不属于任何顶部标签，全部用默认色
                    selected = if (currentRoute == Routes.HOME) selectedNav else "",
                    account = account,
                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                    // 只切顶部控制条下方的页面，不做路由跳转（不加载子页面）
                    onSelect = { item ->
                        // 个人中心/设置/下载等非首页页面上也显示顶部导航；
                        // 点顶部标签时先回到首页，再切到对应标签，否则会停在子页面。
                        if (currentRoute != Routes.HOME) {
                            navController.popBackStack(Routes.HOME, false)
                        }
                        selectedNav = item
                    },
                    onSearchClick = { navController.navigate(Routes.SEARCH) },
                    onAccountClick = {
                        if (account == null) showLogin = true
                        else navController.navigate(Routes.PROFILE)
                    },
                )
            }
        },
    ) { innerPadding ->
        androidx.compose.runtime.CompositionLocalProvider(
            LocalOpenSpace provides { mid, name ->
                navController.navigate(Routes.space(mid, name))
            },
        ) {
        val navShiftPx = with(androidx.compose.ui.platform.LocalDensity.current) {
            androidx.compose.ui.unit.Dp(12f).roundToPx()
        }
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding),
            enterTransition = {
                fadeIn(tween(200)) + slideInHorizontally(tween(200)) { navShiftPx }
            },
            exitTransition = { fadeOut(tween(150)) },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = {
                fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { navShiftPx }
            },
        ) {
            composable(Routes.HOME) {
                // 首页控制条下的内容按 tab 切换，控制条保持不动
                androidx.activity.compose.BackHandler(enabled = selectedNav != "首页") {
                    selectedNav = "首页"
                }
                val openVideo: (String) -> Unit = { bvid ->
                    navController.navigate(Routes.video(bvid))
                }
                AnimatedContent(
                    targetState = selectedNav,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(100))
                    },
                    label = "home-tabs",
                ) { tab ->
                when (tab) {
                    "番剧" -> com.openbili.pad.ui.bangumi.BangumiScreen(
                        onOpenSeason = { seasonId ->
                            navController.navigate(Routes.bangumiSeason(seasonId, ""))
                        },
                        onBack = { selectedNav = "首页" },
                        inline = true,
                    )

                    "影视" -> com.openbili.pad.ui.region.RegionScreen(
                        rid = 181,
                        title = "影视",
                        onBack = { selectedNav = "首页" },
                        onOpenVideo = openVideo,
                        inline = true,
                    )

                    "直播" -> com.openbili.pad.ui.live.LiveListScreen(
                        onBack = { selectedNav = "首页" },
                        onOpenRoom = { roomId, title ->
                            navController.navigate(Routes.liveRoom(roomId, title))
                        },
                        inline = true,
                    )

                    "动态" -> com.openbili.pad.ui.dynamics.DynamicScreen(
                        onBack = { selectedNav = "首页" },
                        nav = dynamicNav,
                        inline = true,
                    )

                    "游戏中心" -> com.openbili.pad.ui.region.RegionScreen(
                        rid = 4,
                        title = "游戏",
                        onBack = { selectedNav = "首页" },
                        onOpenVideo = openVideo,
                        inline = true,
                    )

                    else -> HomeScreen(
                        onVideoClick = openVideo,
                        onOpenRegion = { rid, name ->
                            navController.navigate(Routes.region(rid, name))
                        },
                        onOpenRegions = { navController.navigate(Routes.REGIONS) },
                    )
                }
                }
            }
            composable(
                route = Routes.SPACE_SERIES,
                arguments = listOf(
                    navArgument("mid") { type = NavType.LongType },
                    navArgument("seriesId") { type = NavType.LongType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                val mid = entry.arguments?.getLong("mid") ?: 0L
                val seriesId = entry.arguments?.getLong("seriesId") ?: 0L
                val title = entry.arguments?.getString("title").orEmpty()
                com.openbili.pad.ui.space.SpaceSeriesScreen(
                    mid = mid,
                    seriesId = seriesId,
                    title = title,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { next -> navController.navigate(Routes.video(next)) },
                )
            }
            composable(
                route = Routes.SPACE_SEASON,
                arguments = listOf(
                    navArgument("mid") { type = NavType.LongType },
                    navArgument("seasonId") { type = NavType.LongType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                val mid = entry.arguments?.getLong("mid") ?: 0L
                val seasonId = entry.arguments?.getLong("seasonId") ?: 0L
                val title = entry.arguments?.getString("title").orEmpty()
                com.openbili.pad.ui.space.SpaceSeasonScreen(
                    mid = mid,
                    seasonId = seasonId,
                    title = title,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { next -> navController.navigate(Routes.video(next)) },
                )
            }
            composable(Routes.MESSAGES) {
                com.openbili.pad.ui.messages.MessageScreen(
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { next -> navController.navigate(Routes.video(next)) },
                    onOpenDanmaku = { next, startMs, page ->
                        navController.navigate(Routes.video(next, startMs = startMs, page = page))
                    },
                    onOpenChat = { talkerId, name, _ ->
                        navController.navigate(Routes.imChat(talkerId, name))
                    },
                )
            }
            composable(
                route = Routes.IM_CHAT,
                arguments = listOf(
                    navArgument("talkerId") { type = NavType.LongType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) { entry ->
                val talkerId = entry.arguments?.getLong("talkerId") ?: 0L
                val name = android.net.Uri.decode(
                    entry.arguments?.getString("name").orEmpty(),
                )
                com.openbili.pad.ui.messages.ImChatScreen(
                    talkerId = talkerId,
                    title = name,
                    face = "",
                    myUid = AppContainer.client.uid(),
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { bv -> navController.navigate(Routes.video(bv)) },
                )
            }
            composable(
                route = Routes.DYNAMIC_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                com.openbili.pad.ui.dynamics.DynamicDetailScreen(
                    id = entry.arguments?.getString("id").orEmpty(),
                    onBack = { navController.popBackStack() },
                    nav = dynamicNav,
                )
            }
            composable(Routes.DYNAMIC) {
                com.openbili.pad.ui.dynamics.DynamicScreen(
                    onBack = { navController.popBackStack() },
                    nav = dynamicNav,
                )
            }
            composable(Routes.REGIONS) {
                com.openbili.pad.ui.regions.RegionsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenRegion = { rid, name -> navController.navigate(Routes.region(rid, name)) },
                )
            }
            composable(Routes.SEARCH) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
                    onOpenSeason = { seasonId, name ->
                        navController.navigate(Routes.bangumiSeason(seasonId, name))
                    },
                    onOpenSpace = { mid, name -> navController.navigate(Routes.space(mid, name)) },
                )
            }
            composable(Routes.BANGUMI) {
                BangumiScreen(
                    onOpenSeason = { seasonId ->
                        navController.navigate(Routes.bangumiSeason(seasonId, "番剧"))
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.BANGUMI_SEASON,
                arguments = listOf(
                    navArgument("seasonId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                BangumiDetailScreen(
                    seasonId = entry.arguments?.getString("seasonId")?.toLongOrNull() ?: 0L,
                    title = entry.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenSeason = { id, name ->
                        navController.navigate(Routes.bangumiSeason(id, name))
                    },
                )
            }
            composable(Routes.LIVE) {
                LiveListScreen(
                    onBack = { navController.popBackStack() },
                    onOpenRoom = { id, title -> navController.navigate(Routes.liveRoom(id, title)) },
                )
            }
            composable(
                route = Routes.LIVE_ROOM,
                arguments = listOf(
                    navArgument("roomId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                LiveRoomScreen(
                    roomId = entry.arguments?.getString("roomId")?.toLongOrNull() ?: 0L,
                    title = entry.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
                )
            }
            composable(
                route = Routes.REGION,
                arguments = listOf(
                    navArgument("rid") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) { entry ->
                val rid = entry.arguments?.getString("rid")?.toIntOrNull() ?: 1
                val name = entry.arguments?.getString("name").orEmpty()
                RegionScreen(
                    rid = rid,
                    title = name,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
                )
            }
            composable(
                route = Routes.SOON,
                arguments = listOf(navArgument("title") { type = NavType.StringType }),
            ) { entry ->
                ComingSoonScreen(
                    title = entry.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS) {
                com.openbili.pad.ui.settings.SettingsScreen(
                    onBack = { navController.popBackStack() },
                    account = account,
                    onLogin = { showLogin = true },
                    onLogout = { navController.popBackStack() },
                )
            }
            composable(Routes.DOWNLOADS) {
                com.openbili.pad.ui.downloads.DownloadsScreen(
                    onBack = { navController.popBackStack() },
                    onPlay = { bvid, cid -> navController.navigate(Routes.video(bvid, cid)) },
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onOpenMessages = { navController.navigate(Routes.MESSAGES) },
                    onOpenDownloads = { navController.navigate(Routes.DOWNLOADS) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    account = account,
                    onOpenVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
                    onOpenFolder = { id, title -> navController.navigate(Routes.fav(id, title)) },
                    dynamicNav = dynamicNav,
                    onLogin = { showLogin = true },
                    onOpenRelation = { type ->
                        navController.navigate(
                            Routes.relation(
                                mid = account?.mid ?: 0L,
                                type = type,
                                isSelf = true,
                                name = account?.name.orEmpty(),
                            )
                        )
                    },
                )
            }
            composable(
                route = Routes.FAV,
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                val mediaId = entry.arguments?.getString("mediaId")?.toLongOrNull() ?: 0L
                val title = entry.arguments?.getString("title").orEmpty()
                FavScreen(
                    mediaId = mediaId,
                    title = title,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { bvid -> navController.navigate(Routes.video(bvid)) },
                )
            }
            composable(
                route = Routes.VIDEO,
                arguments = listOf(
                    navArgument("bvid") { type = NavType.StringType },
                    navArgument("cid") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("start") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("page") {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                ),
                // 视频页有 SurfaceView：不做转场动画，避免销毁/重建画面
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) { entry ->
                val bvid = entry.arguments?.getString("bvid").orEmpty()
                val initialCid = entry.arguments?.getLong("cid") ?: 0L
                val startMs = entry.arguments?.getLong("start") ?: 0L
                val page = entry.arguments?.getInt("page") ?: 0
                VideoScreen(
                    bvid = bvid,
                    initialCid = initialCid,
                    startMs = startMs,
                    initialPage = page,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { next -> navController.navigate(Routes.video(next)) },
                    onOpenSpace = { mid, name -> navController.navigate(Routes.space(mid, name)) },

                )
            }
            composable(
                route = Routes.SPACE,
                arguments = listOf(
                    navArgument("mid") { type = NavType.LongType },
                    navArgument("name") { type = NavType.StringType },
                ),
            ) { entry ->
                val mid = entry.arguments?.getLong("mid") ?: 0L
                val name = entry.arguments?.getString("name").orEmpty()
                com.openbili.pad.ui.space.SpaceScreen(
                    mid = mid,
                    name = name,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = { next -> navController.navigate(Routes.video(next)) },
                    onOpenSeason = { seasonId, seasonName ->
                        navController.navigate(Routes.spaceSeason(mid, seasonId, seasonName))
                    },
                    onOpenSeries = { seriesId, seriesName ->
                        navController.navigate(Routes.spaceSeries(mid, seriesId, seriesName))
                    },
                    dynamicNav = dynamicNav,
                    onOpenRelation = { type ->
                        navController.navigate(
                            Routes.relation(
                                mid = mid,
                                type = type,
                                isSelf = account?.mid == mid,
                                name = name,
                            )
                        )
                    },
                )
            }
            composable(
                route = Routes.RELATION,
                arguments = listOf(
                    navArgument("mid") { type = NavType.LongType },
                    navArgument("type") { type = NavType.StringType },
                    navArgument("isSelf") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("name") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val relationMid = entry.arguments?.getLong("mid") ?: 0L
                val relationType = entry.arguments?.getString("type").orEmpty()
                val relationIsSelf = entry.arguments?.getBoolean("isSelf") ?: false
                val relationName = entry.arguments?.getString("name").orEmpty()
                RelationScreen(
                    mid = relationMid,
                    type = relationType,
                    isSelf = relationIsSelf,
                    accountName = relationName,
                    onBack = { navController.popBackStack() },
                    onOpenSpace = { targetMid, targetName ->
                        navController.navigate(Routes.space(targetMid, targetName))
                    },
                )
            }
        }
        }
    }

    if (showLogin) {
        LoginDialog(
            onDismiss = { showLogin = false },
            onLoggedIn = { showLogin = false },
        )
    }
}
