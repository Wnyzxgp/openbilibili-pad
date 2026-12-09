# 项目约定（给 AI 协作者）

**开工前先读上下文（强制）**：

1. `docs/开发日志.md` —— **先读最上面 3~5 条**（最近做了什么、结论、下一步、敏感文件位置）
2. `docs/开发目标.md` —— 里程碑完成度 + 踩坑清单（编号条目，遇到异常先对照）
3. 改某个模块前，先搜日志里同模块的历史条目与验收截图，**不要重复已经被否定的方案**
   （例：控制栏先做过「浮在画面上」被否 → 改成画面下方 → 又被要求改回「可隐藏的浮层」）
4. 用户报 bug 时，先回看最近几次改动和截图，确认是哪一版引入的，再动手

## 项目概况

- 安卓平板 B 站客户端，Kotlin + Jetpack Compose（Material3），单 `:app` 模块
- 手写依赖容器 `AppContainer`（不用 Hilt）
- 设备：vivo `iPA2451`，Android 14 / SDK 34，2800×1840 @400dpi
- 目标 UI 参照桌面版 `www.bilibili.com`

## 最高优先级（违反即返工，任何情况下不得绕过）

- **安装 APK 只允许两种方式**：
  1. DSH 插件 `apk_install`（首选，默认包 `com.openbili.pad`）
  2. `powershell -File tools\build-install.ps1`（构建 + 安装一体）
- **禁止**：`adb push` + `adb shell pm install` / `adb install` / 手动点安装器 / 自己拼安装命令。
  上面那套兜底写在这里仅作**插件整体不可用**时的最后手段，且必须在开发日志里写明
  「插件失败原因 + 时间」，否则视为违规。
- 判断安装是否成功只用插件返回的 `UPDATED_AFTER` / 脚本 `RESULT=SUCCESS`；不要凭"命令没报错"就说装好了。
## 硬性约定

- **本项目不做任何支付/购买/充值系统**（用户明确要求，2026-11-16）：不接入支付 SDK，
  不做会员购 / 充电 / 购买礼物 / 下单等任何付费流程，也不保留会引导付费的入口；
  直播礼物与醒目留言只做**展示**，不提供赠送操作。
- **不要用 shell 命令改含中文的源码**（PowerShell `Set-Content` 会破坏编码）；用编辑工具改
- PowerShell 5.1 主机；脚本要么纯 ASCII，要么用编辑工具写入
- `org.gradle.configuration-cache=false`（否则 `versionCode` 被缓存冻结）
- Gradle wrapper 下载会超时，直接用缓存的分发包（命令见 `docs/开发日志.md`）
- 敏感信息（Cookie、access_key、安装 PIN）不得写进仓库；`tools/.secrets/` 已存放本地 Cookie
- **日常改动的标准流程：`tools/build-install.ps1` 一条命令（构建 + 安装）**：
  1. 后台启动：`powershell -NoProfile -ExecutionPolicy Bypass -File tools\build-install.ps1`
  2. **只读一次** `job_output`（`wait: true`），成功输出三行：
     `BUILD=OK GRADLE_SEC=<n>` / `INSTALL=SUCCESS taps=<n> INSTALL_SEC=<n> UPDATED_AFTER=...` / `RESULT=OK`
  3. 失败会输出 `BUILD=FAILED` + `ERRORS=<前几条 e: ...>`（编译错）或 `INSTALL=FAILED` + `DETAIL=...`
  4. 需要单独构建时加 `-SkipInstall`；只装不建时用 `tools/install-apk.ps1`
- **安装 APK 只能走脚本，禁止手动点安装器**（脚本已内置安装器 UI 识别）；
  **安装器拒绝时的兜底**：`adb push <apk> /data/local/tmp/x.apk` + `adb shell pm install -r -d /data/local/tmp/x.apk`，
  实测可绕过 vivo 安装器（shell 有 INSTALL_PACKAGES 权限）：
  1. 后台启动：`powershell -NoProfile -ExecutionPolicy Bypass -File tools\install-apk.ps1`
  2. **只读一次** `job_output`（可 `wait: true`），结果形如
     `RESULT=SUCCESS CODE=0 taps=1 ELAPSED=9s` + `UPDATED_BEFORE/AFTER`
  3. 需要复核时拍一张图，**不要再 `device_ui` 轮询安装器**
  4. 脚本会自己处理 vivo 安装器的三种界面：`已安装相同版本`（点重新安装）、
     风险勾选框、`继续安装`；它用 `lastUpdateTime` 判定成功，不依赖 adb 进程退出
  - 脚本必须保存为 **UTF-8 with BOM**（Windows PowerShell 5.1 读无 BOM 文件会按 ANSI 处理，中文标记会乱码）
  - 安装器页面本身不稳定、`uiautomator` 盲点坐标会误触「取消」，所以不要退回手工点按
- **先查官方公开接口，再考虑自造**：做任何功能前，先看 B 站开放平台（openhome）文档和现有
  web/app 端公开接口能不能直接用或小幅改造；只有在官方确实没有（如直播弹幕的传输限制）时，
  才自己做中间件/逆向。不要重复造轮子。
- **可以解包原生 App 参考实现**：设备上装有官方 `tv.danmaku.bili`，做交互/播放器等
  「体验类」功能时可 `adb pull` 其 `base.apk` 到 `tools/_tmp/`（**不提交**，已 gitignore），
  再用：
  - `python tools/dex_strings.py <apk> -k 关键词` 扫类名/字符串（纯标准库，无需反编译工具）
  - 本机 Android SDK 的 `build-tools/36.0.0/dexdump.exe` 反汇编指定类（`-d`）
  - 目的：**了解原生行为、参数、交互约定**；**打包资源（图标/字体/webp 等）允许拷进本项目**
    （2026-11-19 用户明确解除「不复制资源」限制；代码仍以参考为主，不整段照搬）
- **开发任何模块前，先查原生 App 是否已有该功能（强制顺序）**：
  1. 先看设备上的官方 `tv.danmaku.bili` 有没有这个功能；**有就先研究能否直接复用**
     （接口/参数/交互逻辑/常量都算，参考 `tools/_tmp` 反编译产物与 `dex_find`/`jadx`）
  2. 原生没有、或无法复用时，再查 openhome 开发者文档（<https://openhome.bilibili.com/doc>）
     看能否用官方开放接口实现
  3. 两者都不行，才自行设计实现（并在日志里写明"原生没有/不可用"的原因）
  > 这条优先级高于下面所有实现类约定；目的是避免重复造轮子、避免与原生行为不一致。
- **开发任何新功能/插件前，先读开发者文档**：打开 <https://openhome.bilibili.com/doc>，
  确认官方是否有对应的开放接口、申请方式与调用限制；有就优先按官方文档接入（含 AppKey、
  access_key 等正规授权流程），并在日志里记录对应的文档条目。

## 提交前禁止项（强制，2026-12-09 起）

提交（`git add` / `git commit` / 发布 Release）之前逐项确认，以下内容**绝不入库**：

| 禁止提交 | 原因 |
|---|---|
| `docs/B站AI字幕*`（`.md` / `.docx` / `-邮件.txt`） | 含真实手机号、姓名、UID，只留在本地 |
| `tools/.secrets/*`（`cookies.txt`、`release.jks`、`release.properties`） | 登录 Cookie、签名密钥与密码 |
| `tmp/`、`dist/`、`docs/shots/`、`tools/_tmp/` | 临时产物、安装包、验收截图、反编译产物 |
| 任何含 `SESSDATA` / `bili_jct` / `access_key` / `ghp_` / `github_pat_` 值的文件 | 登录态与凭据 |
| 本机路径（`H:\Github recovery codes\...` 等）写进源码或文档 | 泄露本机目录结构 |

自检：

1. `python tmp/scan_privacy.py` —— 扫全部 tracked 文件（含 docx/xlsx 解压内容）里的手机号与 UID，**必须 0 命中**（脚本用 `git ls-files -z` 读中文路径，`git ls-files` 默认会转义）。
2. `git status --porcelain` 确认没有意外文件。
3. 新增文件先看 `.gitignore` 是否已覆盖；被忽略的文件用 `git add -f` 前必须想清楚。

> 血的教训：2026-12-09 发现 `docs/B站AI字幕串台反馈.md/.docx` 含手机号并已随 v0.2.0 发布，最终只能 `git filter-branch` 重写全部历史 + `push --force` + 重打 4 个 tag。

## 设备交互与工具

**优先用下面的脚本**（输出只有几行，不用整棵 UI 树）：

| 场景 | 命令 |
|---|---|
| 构建 + 安装 | `powershell -File tools\build-install.ps1`（后台任务，读一次 job_output） |
| 只安装 | `powershell -File tools\install-apk.ps1` |
| 启动 App 并等待可交互 | `python tools\launch.py` → `READY pkg=... in 1.6s` |
| 查控件坐标 | `python tools\ui.py find "收藏"` → `tap=1268,1337` |
| 等某个文案出现/消失 | `python tools\ui.py wait "已关注" --timeout 20` / `wait-gone` |
| 直接点文案 | `python tools\ui.py tap "继续安装"` |
| 看当前前台 | `python tools\ui.py current` |
| 接口探测 | `from bili import get, post, csrf`（`tools/bili.py`，无副作用） |

**只在需要"看"的时候**才用插件：

| 场景 | 工具 |
|---|---|
| 视觉验收（布局/图标/文字截断） | `device_screen`（可 `saveTo` 存文档截图） |
| 复杂手势（滑动/返回/键盘） | `device_swipe` / `device_key` / `device_tap` |
| 需要完整语义树时 | `device_ui`（慎用，输出很大） |

## 省 token 的协作约定（不降低验收质量）

目标：省的是**返工**，不是**验收**。以下 6 条必须遵守：

1. **大文件只用「唯一锚点替换」**，改完立刻 `Select-String` 确认命中数；
   **禁止**用 `RemoveRange`/`InsertRange` 按行号批量删插（曾把 `VideoScreen.kt` 改坏）
2. **定位控件用 `device_ui(filter=clickable)`**；
   但**验收那一刻必须再看一次 `filter=text` 或拍一张图**，不能凭"点下去了"就宣布成功
3. **同一功能内的多处改动合并成一次 build/install**；
   **每个功能装完仍要完整走一遍验收**（操作 + 结果确认），出错能立刻归因到该功能
4. **每个用户可见的 UI 改动至少留 1 张验收截图**（布局重叠、图标错位、文字截断只有图能看出来）
5. **读文件用「抓行号 + 读窗口」**，窗口至少覆盖被改函数的上下文；
   不要整文件读 1500+ 行的大文件，也不要在同一段反复读
6. **探针脚本不 import 有打印副作用的模块**（如 `probe_progress.py`），
   把 HTTP helper 抽到无副作用的模块里再复用

## 悬浮小窗（ListenWindow）规范

改 `playback/ListenWindowService` 前先看 `docs/开发日志.md` 里 2026-11-16 22:xx 的几条，别再走回头路。

**布局**

- 窗口 = `标题栏(30dp)` + `画面(16:9)`；控制条是**浮层**，压在画面底部（可以压住画面，这是用户明确要求）
- 控制条默认显示，点画面切换显隐，显示后 4 秒自动隐藏
- 控制条一行：`⟲  ▶/❚❚  ⟳   当前 / 总时长   [展开图标]`，进度条在它上面

**交互**

- 双击画面 = 小窗 ⇄ 全屏；双击标题栏 = 四档尺寸（原生 `MiniPlayerSize` 1.0/1.3/1.62/1.92）
- 标题栏拖动移动窗口；拖到左右边缘 12% 内松手 → 300ms 贴边收起，点画面恢复
- 展开图标 = 回到 App 原页面（显式 `MainActivity` + `NEW_TASK`，不要用 launcher intent）

**坐标（血泪）**

- 悬浮窗 `LayoutParams.y` **不含状态栏**（本机约 85px）：点击坐标 = 视觉 y + statusBarHeight
- 全屏时 `y = statusBarHeight`、`height = screenHeight - statusBarHeight`
- 控制条高度必须 ≥ 进度条 20dp + 按钮行 30dp + padding，否则按钮行被裁到窗口外、点击无反应

**图标**

- 优先用原生图标字体 `res/font/bili_iconfont.ttf`（`BiliIcons`）：
  播放 `Play` / 暂停 `Pause` / 展开 `Fullscreen` / 退出全屏 `ExitFullscreen`
- iconfont 没有的才自绘：⟲/⟳ 用 `SeekIconView`（圆弧 + 箭头），尺寸 17dp，与其它图标协调

**弹幕层**

- 数据来自 `FloatDanmakuStore`（`PlayerStage` 发布），服务每 100ms 用 `player.currentPosition` 驱动 `FloatDanmakuLayer`
- 接口返回的弹幕表**不保证按时间排序**，`FloatDanmakuStore.set` 里必须先 `sortedBy { timeMs }`，否则永远取不到弹幕

**验收**

- 每次改完留截图：`docs/shots/m16x-float-*.png`（小窗、全屏、贴边、控制条显隐各一张）
## 已否决 / 不需要的功能（别再提议）

- **弹幕智能防挡**（2026-11-17 用户明确「不需要」）：曾实现过本地人脸检测 + 轨道避让，
  因动画脸识别不到、收益有限，已整体回退，不要再做
- **会员购 / 任何支付**：产品红线，永久不做
- **附言转发**：风控 token 拿不到，接口层做不了
- **相关搜索 / 系统通知**：接口不可用

## 已知问题

- 直播弹幕：**已解决**。认证包必须带登录 uid（从 Cookie 的 `DedeUserID` 读），
  `uid=0` + Cookie 会被服务端直接断开；`tools/danmaku_relay.py` 仅作可选兜底
- 番剧 PGC：已完成（索引 / 详情 / 选集 / 播放）
