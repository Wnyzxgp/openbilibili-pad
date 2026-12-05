# dsh-tool-apk — APK 静态分析插件

给 DSH 增加 6 个工具，用来静态分析设备上已安装的 Android APK（默认官方 B 站
`tv.danmaku.bili`）：拉取一次、缓存到本地，然后跨 dex 搜类名/字符串、列 dex 类、
用 `dexdump.exe` 只看目标类，不会把几百万行反汇编一次性读进内存；如果本机有
baksmali jar，还能直接看 smali。

全程**不联网**：Node 侧只用内置模块，dex 解析由纯标准库的 Python 助手完成；
不依赖 jadx / apktool / androguard，也不写构建步骤。

## 工具

| 工具 | 作用 |
|---|---|
| `apk_pull` | `pm path` → `adb pull`，按大小缓存到 `tools/_tmp/apk-cache/apk/<package>-<size>.apk`；命中缓存秒回 |
| `dex_find` | 跨 36 个 dex 搜类名/字符串，输出 `C:` / `S:` 行并标注所在 dex |
| `dex_classes` | 列出某个 dex 里定义的类，可按包前缀过滤 |
| `dex_dump` | 流式运行 `dexdump -d`，只采集目标类的片段；`methodsOnly` 默认只给方法签名 |
| `dex_smali` | 有 baksmali jar 时反汇编成 smali（可选；没装时返回一行配置提示，`dex_dump` 仍可用） |
| `apk_cache` | `action=info` 看缓存占用；`action=clean` 按 scope 清理（默认 1.5 GB LRU） |

所有工具的输出都受 4 KB 硬上限保护，超出时追加
`... 输出已截断（原始 N 字节 > 4096）；请用更精确的过滤或减小 limit`。

## 安装（profile 级）

推荐用 Creator 模式的 `plugin_manager`：

```text
plugin_manager action=install_bundle target=link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-apk
```

手工方式（等价）：在 `%USERPROFILE%\.dsh\profiles\desktop\package.json` 中：

```json
{
  "dependencies": {
    "@local/dsh-tool-apk": "link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-apk"
  },
  "dsh": {
    "profile": {
      "bundles": [
        "... 现有 bundle ...",
        "@local/dsh-tool-apk"
      ]
    }
  }
}
```

然后在 profile 目录执行 `pnpm install` 并重启 DSH。安装前备份 `package.json`
和 `cordis.patch.yml`；插件是 profile 级的，装上后所有会话都能看到。

`package.json` 里已经声明了 `dsh.bundle.patch`，patch 内容：

```yaml
- insert:
    - id: tool-apk
      name: '@local/dsh-tool-apk'
```

## 配置（bundle patch 的 config）

不传就用默认值：

```yaml
- id: tool-apk
  name: '@local/dsh-tool-apk'
  config:
    adbPath: 'D:\ADB\platform-tools\adb.exe'
    dexdumpPath: 'C:\Users\111\AppData\Local\Android\Sdk\build-tools\36.0.0\dexdump.exe'
    pythonPath: 'python'
    javaPath: 'java'
    baksmaliJar: ''            # 可选；也可写 baksmaliPath
    baksmaliPath: ''
    package: 'tv.danmaku.bili'
    cacheRoot: 'E:\AndroidApps\OpenBilibili\tools\_tmp\apk-cache'
    maxCacheBytes: 1610612736   # 1.5 GB
```

`dex_smali` 的 baksmali 查找顺序：配置 `baksmaliPath` → 配置 `baksmaliJar` →
环境变量 `DSH_BAKSMALI_JAR` → `tools/_tmp/baksmali*.jar` → 插件目录
`baksmali*.jar`。因此哪天能下载到 jar，直接放进 `tools/_tmp/baksmali.jar`
即可，无需改配置；如果 jar 需要 Java 11+，把 `javaPath` 指向
`D:\Android Studio\jbr\bin\java.exe`。

`repoRoot` 默认从插件真实路径推导（`tools/dsh-tool-apk` 的上两级），也可用
`repoRoot` 覆盖；缓存默认在该仓库的 `tools/_tmp/apk-cache`（`tools/_tmp/` 已 gitignore）。

## 示例输出

### apk_pull

```text
APK tv.danmaku.bili · cache hit · 230 MB · 36 dex
E:\AndroidApps\OpenBilibili\tools\_tmp\apk-cache\apk\tv.danmaku.bili-241376892.apk
device: /data/app/~~KLZFrnr-360wtxFQ91ptkA==/tv.danmaku.bili-z68iCblDIfZNnJBHMWTTzQ==/base.apk
```

首次拉取约 7.5 s（USB），第二次命中缓存约 0.9 s。

### dex_find

```text
DEX scan · query="TheseusPlayerGestureService" · kinds=both · 36 dex · classes=82 strings=9
C: Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerGestureService; [classes17.dex]
C: Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerGestureService$1; [classes17.dex]
...
S: com.bilibili.ship.theseus2.united.player.gesture.BrightnessVolumeLayerContent (TheseusPlayerGestureService.kt:3634) [classes17.dex]
... 还有 61 条未显示；用更精确的 query 或减小 limit
```

类名精确匹配排在最前面；纯类描述符（`L...;`）只走 `C:` 通道，避免在 `S:` 里重复。

### dex_classes

```text
DEX classes · classes17.dex · prefix=com/bilibili/ship/theseus2/united/player/gesture · total=122
C: Lcom/bilibili/ship/theseus2/united/player/gesture/AndroidTheseusPlatformBrightnessController$currentBrightness$2;
C: Lcom/bilibili/ship/theseus2/united/player/gesture/LevelGestureTracker$Direction;
...
... 还有 117 条未显示；用更精确的 prefix 或减小 limit
```

### dex_dump

```text
Class: Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerGestureService;
DEX: classes17.dex · mode=methods · lines=35
  <init> (Lkntr/common/trio/vertex/VertexContext;...)V
  A ()V
  B (JJZZ)V
  ...
  z (Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerTouchAction;JJIJ)Z
```

`methodsOnly=false` 时返回原始 dexdump 片段（受 `maxLines` 限制），例如：

```text
Class: Lcom/.../TheseusPlayerGestureService;
DEX: classes17.dex · mode=raw · lines=25 (truncated)
Class descriptor  : 'Lcom/.../TheseusPlayerGestureService;'
  Access flags      : 0x0011 (PUBLIC FINAL)
  Instance fields   -
    #0              : (in Lcom/.../TheseusPlayerGestureService;)
      name          : 'A'
      type          : 'Lkotlinx/coroutines/flow/StateFlow;'
...
```

### dex_smali

需要本机有 baksmali jar（默认没有）：

```text
Smali: Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerGestureService;
DEX: classes17.dex · lines=200/1287 (truncated) · cached
.class public final Lcom/bilibili/ship/theseus2/united/player/gesture/TheseusPlayerGestureService;
.super Ljava/lang/Object;
.method public m0()V
    .registers 1
    return-void
.end method
...
```

没有 baksmali 时只返回一行（不加载插件失败）：

```text
Error: baksmali is not available: put baksmali.jar in tools/_tmp/ or set baksmaliJar/baksmaliPath in the plugin config (dex_dump still works)
```

自己验证时可以用任意 jar 放 `tools/_tmp/baksmali.jar`；工具会缓存整个 dex 的
smali 输出到 `smali/`，只读回目标类文件。

### apk_cache

```text
APK cache · E:\AndroidApps\OpenBilibili\tools\_tmp\apk-cache
total 242 MB / limit 1.5 GB · files 6
  apk   230 MB (1)
  dex   11.5 MB (1)
  dump  2.4 KB (2)
  scan  3.2 KB (2)
  smali 0 B (0)
```

`apk_cache action=clean scope=scan` 只清搜素结果缓存；`scope=all` 清空全部（下次
`dex_find`/`dex_dump` 会自动重建，但 `apk_pull` 需要重新拉 230 MB）。

## 实现结构

```text
tools/dsh-tool-apk/
├── package.json          # dsh.bundle.patch + locale/icon 导出
├── cordis.patch.yml      # insert tool-apk
├── icon.svg
├── locale/{en,zh}.json
├── README.md
├── lib/
│   ├── index.js          # 6 个 ToolDefinition + 编排
│   ├── args.js           # 手写参数校验（link 包不能用 defineTool）
│   ├── adb.js            # pm path / stat / pull，错误单行化
│   ├── cache.js          # 目录布局、统计、LRU 清理
│   ├── config.js         # 默认路径与配置解析
│   ├── dex.js            # 缓存查找、提取 dex、dexdump 流式采集
│   ├── format.js         # 4 KB clamp / 字节格式化
│   ├── python.js         # 调用 Python 助手并解析 JSON
│   └── smali.js          # 可选 baksmali 发现、调用、smali 读取
└── py/
    └── apkdex.py         # 纯标准库：dex header / class_defs / string_ids / zip
```

## 已知限制与取舍

- **dexdump 不存在时降级**：`dex_dump` 会返回一行
  `dexdump.exe not found at "..."; set dexdumpPath or use dex_find/dex_classes`，
  其余 5 个工具照常可用。
- **baksmali 不存在时降级**：`dex_smali` 返回一行配置提示，
  `dex_smali` 不参与启动，其余 5 个工具照常可用；把 jar 放到 `tools/_tmp/`
  或配置 `baksmaliJar` 后无需重启即可用（工具每次调用重新发现）。
- **类搜索用 class_defs**（该 dex 内“定义”的类），不是 type_ids 的全部引用；
  这样结果更接近“类在哪个 dex”，也避免把方法签名里的类型当成类。
- **缓存路径**：规格草稿写的是 `tools/_tmp/apk/<package>-<size>.apk`；实际统一放在
  `tools/_tmp/apk-cache/apk/...`，和 dex/dump/scan 缓存同根，便于 LRU 按 1.5 GB 统一淘汰。
- 首次 `dex_find` 需要扫全部 36 个 dex（约 6 s），结果按 query+kinds+limit 缓存到
  `scan/`；重复查询毫秒级。`dex_dump` 首次约 5–17 s（取决于类在 dex 里的位置），结果缓存到 `dump/`。
- 只读静态分析，不修改 APK/设备；不复制原生代码或资源到本项目。

## 验收自测

已在 `tv.danmaku.bili`（36 dex、241,376,892 B）上跑通：

1. `apk_pull` 首次拉取成功，第二次 0.9 s 命中缓存
2. `dex_find query="TheseusPlayerGestureService"` 首条返回
   `C: Lcom/.../TheseusPlayerGestureService; [classes17.dex]`
3. `dex_dump dex="classes17.dex" class="com.bilibili.ship...TheseusPlayerGestureService"`
   返回 35 个方法签名（混淆单字母方法名）
4. 超 4 KB 输出被截断并带提示（`dex_classes limit=200` 实测 15,658 B → 4,096 B）
5. `dex_smali` 路径用自建 `FakeBaksmali` jar 验证：调用成功、smali 缓存命中、10 行截断；
   真实 baksmali 未安装（网络受限），未配置时返回预期的一行提示
6. 装进 profile 后工具列表可见（重启 DSH 后从启动即加载）
