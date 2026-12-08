package com.openbili.pad

import android.app.Application
import android.content.Context
import com.openbili.pad.data.network.BiliClient
import com.openbili.pad.data.network.CookieStore
import com.openbili.pad.data.network.WbiSigner
import com.openbili.pad.data.repo.AuthRepository
import com.openbili.pad.data.repo.BiliRepository

/** 手写依赖容器，避免引入 Hilt/KSP 带来的构建复杂度 */
object AppContainer {

    lateinit var appContext: Context
        private set

    lateinit var cookieStore: CookieStore
        private set

    lateinit var client: BiliClient
        private set

    lateinit var repository: BiliRepository
        private set

    lateinit var authRepository: AuthRepository
        private set

    lateinit var signer: WbiSigner
        private set

    lateinit var grpc: com.openbili.pad.data.network.BiliGrpc
        private set

    lateinit var liveDanmakuClient: com.openbili.pad.data.live.LiveDanmakuClient
        private set

    lateinit var liveDanmakuTcp: com.openbili.pad.data.live.LiveDanmakuTcpClient
        private set

    lateinit var liveDanmakuRelay: com.openbili.pad.data.live.LiveDanmakuRelay
        private set

    fun init(context: Context) {
        if (::repository.isInitialized) return
        appContext = context.applicationContext
        cookieStore = CookieStore(appContext)
        client = BiliClient(cookieStore)
        signer = WbiSigner(client)
        grpc = com.openbili.pad.data.network.BiliGrpc(client.okHttp) { client.accessKey() }
        repository = BiliRepository(client, signer, grpc)
        authRepository = AuthRepository(client, cookieStore)
        liveDanmakuClient = com.openbili.pad.data.live.LiveDanmakuClient(client)
        liveDanmakuTcp = com.openbili.pad.data.live.LiveDanmakuTcpClient()
        liveDanmakuRelay = com.openbili.pad.data.live.LiveDanmakuRelay()
        com.openbili.pad.data.local.PlaybackProgressStore.init(appContext)
        com.openbili.pad.data.local.BangumiFilterStore.init(appContext)
        com.openbili.pad.data.local.PlayerPrefsStore.init(appContext)
        com.openbili.pad.data.local.DanmakuPrefsStore.init(appContext)
        com.openbili.pad.data.local.PlayerViewPrefs.init(appContext)
        com.openbili.pad.playback.ListenWindowPrefs.init(appContext)
        com.openbili.pad.data.download.DownloadStore.init(appContext)
        com.openbili.pad.data.local.BangumiFavStore.init(appContext)
        com.openbili.pad.data.local.SearchHistoryStore.init(appContext)
        com.openbili.pad.data.prefs.AuthPrefs.init(appContext)
    }
}

class BiliApp : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}
