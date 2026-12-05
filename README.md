# OpenBilibili · 平板仿网页版 B 站客户端

给 **vivo iPA2451 平板（Android 14 / 2800×1840 横屏）** 做的定制客户端，界面按 `www.bilibili.com` 桌面网页版排布：顶部导航条 + 大 Banner + 视频卡片流，点进去是「左播放器 + 右侧相关推荐」的详情页。

| 首页 | 播放页 · 三连 | 深色设置 |
| --- | --- | --- |
| ![首页](docs/preview/m322-home-topbar-highlight.jpg) | ![三连](docs/preview/m331-triple-success.jpg) | ![深色设置](docs/preview/m334-dark-appearance.jpg) |
| 评论区 · 楼中楼 | 下载中心 | 直播全屏 |
| ![评论](docs/preview/m313-collapsed-preview-after.jpg) | ![下载](docs/preview/m335-downloads-labels-dark.jpg) | ![直播](docs/preview/m119-live-fullscreen.jpg) |

## 已实现（M0–M9）

| 里程碑 | 内容 | 状态 |
|---|---|---|
| M0 | Compose 工程基线、B 站配色、顶栏、卡片流骨架 | ✅ |
| M1 | 扫码登录（ZXing 本地生成二维码）、Cookie 持久化、头像/昵称/等级 | ✅ |
| M2 | 首页推荐流（`wbi/index/top/feed/rcmd`，WBI 签名）、排行榜 Banner、无限滚动、换一换 | ✅ |
| M3 | 视频详情、DASH 音视频分离播放（Media3）、清晰度切换、全屏、分P、相关推荐 | ✅ |
| M4 | 关键词搜索（`wbi/search/type`）、结果网格、分页加载 | ✅ |
| M5 | 弹幕（XML 接口 + 自研 Canvas 渲染，滚动/顶部/底部、开关） | ✅ |
| M6 | 评论区（分页、楼中楼展开、点赞、Lv 牌、相对时间）；单栏 = 正文 + 右侧常驻推荐栏，滚动时视频缩为**可拖动悬浮小窗**（点窗口暂停/继续，点「回到播放器」才返回） | ✅ |
| M7 | 个人中心：头像/等级/关注粉丝、历史记录、收藏夹列表 + **收藏夹内容页**、追番网格；登录失效自动提示重新登录 | ✅ |
| 弹幕设置 | 点播 + 直播共用一套设置：开关、不透明度、字号五档、显示区域 1/4–满屏、速度慢中快、滚动/顶部/底部类型过滤 | ✅ |
| 播放器控制条 | 自绘（播放/暂停、时间、进度条、全屏图标在进度条右侧），点画面显隐、3.5 秒自动隐藏，不再依赖 PlayerView 自带控制器 | ✅ |
| M8 | 分区排行榜（影视/游戏）、**直播列表 + 直播间**（HLS 播放、主播信息、全屏、滚动条）、**番剧 PGC**（索引 + 详情 + 选集 + PGC 取流 + 弹幕）；会员购仍为占位页 | 🚧 |

## 技术栈

- Kotlin 2.2.10 + Jetpack Compose（Material 3，compose-bom 2025.10.01）
- AGP 9.5.2 / Gradle 9.6.0 / JDK 25（Android Studio 自带 JBR 即可）
- Media3 1.9.0（ExoPlayer + DASH 音视频合并播放）
- OkHttp 5.5.1 + Gson 2.15.0、Coil 3.4.0、ZXing 3.5.3
- 手写依赖容器 `AppContainer`，不引入 Hilt
- minSdk 26 / targetSdk 36 / compileSdk 37

## 目录

```
app/src/main/java/com/openbili/pad
├── data
│   ├── network   BiliClient / TokenBucket / CookieStore / WbiSigner / BiliHostPolicy
│   ├── model     Feed / Video / Comment / Im / Live / Bangumi…
│   ├── repo      BiliRepository / AuthRepository / MsgLikeParser
│   ├── download  DownloadManager / DownloadStore / DownloadService / Copier
│   └── live      LiveDanmakuClient / LiveMedalParser
├── ui
│   ├── home/video/player   首页、播放器、评论与弹幕
│   ├── messages            私信与消息中心
│   ├── bangumi/live/dynamics/search/profile/downloads/settings
│   └── components/theme    通用组件与配色
├── playback      悬浮小窗 ListenWindowService / PlaybackService
└── util          RequestGate / KeyedMutex / 格式化 / 二维码
```

## 构建

```powershell
# Windows
.\gradlew.bat :app:assembleDebug
# macOS / Linux
./gradlew :app:assembleDebug
```

> 需要 JDK 25（Android Studio 自带 JBR 也可）；若 wrapper 下载超时，可用本机已安装的 Gradle 9.6。
> 不要打开 `org.gradle.configuration-cache`，它会把 `versionCode` 的自动计算缓存住。

## 安装

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

登录使用 B 站 TV 端扫码授权，Cookie 只保存在本机 `SharedPreferences`，不会上传到任何服务器。

## 已知限制

- 网页接口属逆向，频繁请求可能触发风控（`-352`/`-412`），代码内有令牌桶与 30 秒冷却
- 1080P 需登录账号，大会员内容受账号权限限制
- 部分接口（分区动态、相关搜索、系统通知）已下线或不可用
- 弹幕智能防挡未实现；直播礼物只做展示，不提供赠送/支付

## 接口说明

全部走 `api.bilibili.com` 网页端接口（非官方）：

| 用途 | 接口 |
|---|---|
| 二维码 | `passport.bilibili.com/x/passport-login/web/qrcode/{generate,poll}` |
| 账号态 | `x/web-interface/nav` |
| 推荐流 | `x/web-interface/wbi/index/top/feed/rcmd`（WBI） |
| 排行榜 | `x/web-interface/ranking/v2` |
| 视频详情 | `x/web-interface/view` |
| 取流 | `x/player/wbi/playurl`（`fnval=4048` DASH） |
| 相关推荐 | `x/web-interface/archive/related` |
| 搜索 | `x/web-interface/wbi/search/type`（WBI） |
| 弹幕 | `x/v1/dm/list.so`（XML，可能 deflate 压缩） |
| 评论 | `x/v2/reply`（经典分页 + 排序）、`x/v2/reply/reply`（楼中楼）、`x/v2/reply/action`（点赞，POST + csrf） |
| 个人中心 | `x/relation/stat`、`x/v2/history`、`x/v3/fav/folder/created/list-all`、`x/v3/fav/resource/list`、`x/space/bangumi/follow/list` |
| 分区 | `x/web-interface/ranking/v2?rid=`（分区动态接口已下线） |
| 直播 | `xlive/web-interface/v1/webMain/getMoreRecList`、`xlive/web-room/v2/index/getRoomPlayInfo`（取 HLS） |

WBI 签名在 `WbiSigner`：取 `nav` 里的 `wbi_img` 拼 mixinKey（缓存 6 小时），参数排序 + md5 得 `w_rid`。

## 风控防护

网页接口有频率限制，代码里做了三层保护（`BiliClient` + `TokenBucket`）：

1. **读请求令牌桶**：B 站 API 域名共享容量 4、每秒补充 6 个令牌；写请求（投币/收藏/评论等）再串行间隔 150ms；
2. **冷却期**：接口返回 `-352`/`-412` 时自动冷却 30 秒，期间所有请求排队等待，并把「请求过于频繁」提示到界面；
3. **统一错误出口**：风控码只会抛 `RiskControlException`，不会被当成普通网络错误反复重试。

## 免责声明

- 本项目是**非官方**第三方客户端，与哔哩哔哩（bilibili）官方无任何关联，未获得官方授权或背书。
- 项目中的接口调用、页面布局仅用于个人学习与技术研究；请勿用于商业用途，请勿高频爬取或批量抓取数据。
- 「哔哩哔哩」「bilibili」名称、Logo、等级图标、iconfont 等素材版权归上海幻电信息科技有限公司所有，本项目仅作学习展示，不主张任何权利。
- 使用本项目产生的账号风险、数据风险由使用者自行承担；建议使用小号测试，并在试用后清除本地 Cookie。

## License

代码以 [MIT](LICENSE) 协议开源；第三方素材与接口数据的权利归属见 [NOTICE.md](NOTICE.md)。
