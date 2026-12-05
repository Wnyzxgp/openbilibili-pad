# DSH 插件规格：dsh-tool-device（Android 设备控制工具）

> 给 Creator 模式的交接文档。本文件记录了当前 harness 的插件 API 事实（已从 `app.asar` 反查源码验证），
> 照着做即可，不需要重新调研。

## 1. 目标

给 agent 增加 5 个工具，让模型能直接操作平板：

| 工具 | 作用 | 返回 |
|---|---|---|
| `device_ui` | dump 当前界面控件树 | **文本**：控件文字/描述/bounds/中心点 |
| `device_screen` | 截图 | **图片**（attachment）+ 文件路径 + 分辨率 |
| `device_tap` | 点击坐标 | 文本 |
| `device_swipe` | 滑动 | 文本 |
| `device_key` | 按键（back/home/enter…） | 文本 |

**不要做视频流工具**：模型只能读单帧图片，动画/视频只会被拍平成第一帧（实测 GIF 只拿到 FRAME 1）。

## 2. 已确认的 API 事实

### 2.1 工具定义（来自 `@deepseek-ai/dsh-tool-working-directory/lib/index.js`）

> **重要修正（2026-11-13 实测）**：`link:` 安装的工作区插件**不能** `import` 任何
> `@deepseek-ai/*` 包（harness 的包在 asar 里，Node 从工作区真实路径解析不到，
> 报 `ERR_MODULE_NOT_FOUND`）。实际实现改用 `ctx.tools.register({...})` 直接注册
> `ToolDefinition`：`parameters` 和 `output.schema` 用**标准 JSON Schema**
> （`required: ["x"]` 数组、`additionalProperties: false`），并自己校验参数。
> 下面的 `defineTool` 模板只适用于 harness 安装目录内的包。

```js
import { defineTool } from "@deepseek-ai/dsh-tools";

export const name = "tool-device";
export const inject = ["tools"];          // 需要哪些 ctx 服务
export function apply(ctx) {
  ctx.tools.register(defineTool({
    name: "device_tap",
    description: "...",
    parameters: { x: { type: "number", description: "..." }, y: { type: "number" } },
    output: {
      schema: { type: "object", additionalProperties: false, properties: { ok: { type: "boolean", required: true } } },
      render: (_args, value) => [{ type: "text", text: value.ok ? "ok" : "failed" }],
    },
    async execute(args, exec) { /* ... */ },
  }));
}
```

### 2.2 返回图片（来自 `@deepseek-ai/dsh-tool-fs/lib/index.js` 的 read_image 实现）

```js
// 1) 存图：ctx.attachments 是 attachment 服务，需要 inject 里声明 "attachments"
const ref = await attachments.saveImage({
  data,                       // Buffer
  mediaType: "image/png",
  name: "screen.png",
});

// 2) render 里返回两个块：先文本，再图片
render: (_args, value) => [
  { type: "text", text: `screenshot ${value.width}x${value.height} -> ${value.path}` },
  { type: "image", attachment: value.image },   // value.image 即 saveImage 的返回值
]
```

参考实现里 `imageRefFromValue` 的字段：`attachmentId / mediaType / bytes / width / height / name?`。
即 **saveImage 的返回值可以直接当 `attachment` 用**。

### 2.3 插件包结构（bundle）

```
dsh-tool-device/
├── package.json          # type: module, main: lib/index.js, exports 含 ./cordis.patch.yml
├── cordis.patch.yml      # - insert: [{ id: tool-device, name: '@local/dsh-tool-device' }]
└── lib/index.js          # 导出 name / inject / apply
```

`package.json` 参考：

```json
{
  "name": "@local/dsh-tool-device",
  "version": "0.1.0",
  "private": true,
  "type": "module",
  "main": "lib/index.js",
  "exports": {
    ".": "./lib/index.js",
    "./cordis.patch.yml": "./cordis.patch.yml",
    "./package.json": "./package.json"
  },
  "files": ["lib/index.js", "cordis.patch.yml"]
}
```

### 2.4 安装方式

- **推荐**：Creator 模式下用 `plugin_manager` 工具（该工具仅在 Creator 预设启用），
  spec 用 `link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-device`。
- 手工方式：在 `%USERPROFILE%\.dsh\profiles\desktop\package.json` 的 `dependencies` 加
  `"@local/dsh-tool-device": "link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-device"`，
  并把包名追加到 `dsh.profile.bundles`，然后在 profile 目录执行 pnpm install。
- **本 profile 没有启用 HMR**，安装后需要重启 DSH 桌面端才生效。
- 安装前务必备份 `package.json` 和 `cordis.patch.yml`。

## 3. adb 细节（本机实测）

| 项 | 值 |
|---|---|
| adb 路径 | `D:\ADB\platform-tools\adb.exe` |
| 设备 | vivo iPA2451，Android 14，单设备连接（无需 `-s`） |
| 分辨率 | 物理 1840×2800（横屏截图 2800×1840），density 400 |
| 截图耗时 | `adb exec-out screencap -p` ≈ **876 ms** |

命令：

```bash
# 截图（二进制，注意用 exec-out 而不是 shell，避免换行破坏 PNG）
adb exec-out screencap -p

# 控件树
adb shell uiautomator dump /sdcard/window_dump.xml
adb exec-out cat /sdcard/window_dump.xml

# 操作
adb shell input tap <x> <y>
adb shell input swipe <x1> <y1> <x2> <y2> <durationMs>
adb shell input keyevent <CODE>     # BACK=4 HOME=3 ENTER=66
```

Node 里用 `execFile` + `encoding: "buffer"` 拿二进制（`execFile` 的 `maxBuffer` 要放大到 64MB）。

## 4. 工具规格

### device_ui
- 无参数（可选 `filter`: `"clickable" | "text" | "all"`，默认 `text`）
- 解析 `uiautomator` XML，输出精简后的节点列表：
  `{ text, desc, cls, clickable, bounds: [x1,y1,x2,y2], center: [x,y] }`
- 文本渲染成每行一条，方便模型直接算点击坐标
- **这是令牌最省的定位方式**，应优先于截图使用

### device_screen
- 参数：`saveTo`（可选，默认 `%TEMP%\dsh-device\screen-<ts>.png`）
- 返回：`{ path, width, height, bytes, image }`
- 从 PNG IHDR 读宽高：Buffer 偏移 16..23 是大端 uint32

### device_tap / device_swipe / device_key
- 参数直接映射 adb 参数
- 可选 `settleMs`（默认 300）：执行后等待，便于随后截图

## 5. 验收标准

1. `device_ui` 能列出当前 App 的控件与 bounds
2. `device_screen` 返回的图片能被模型直接看到（不是只给路径）
3. `device_tap 535 146` 能真实点到平板上对应位置
4. 三步组合可用：`device_ui` 找按钮 → `device_tap` 点 → `device_screen` 确认

## 6. 注意事项

- 工具在宿主进程内执行，不受工作区沙箱限制；当前会话是 `danger-full-access`，其他模式可能需要审批
- 不要把 adb 路径写死成唯一值：配置从 `apply(ctx, config)` 的第二个参数读取（entry
  config 的 `adbPath`）。**不要读 `ctx.config`**：Cordis 会报
  `cannot get property "config" without inject`。
- 截图文件建议落到 `tools/.secrets/` 之外（该目录已 gitignore），可用 `%TEMP%`
- 插件是 **profile 级**的，装上后所有 session 都能看到，包括当前这个会话（重启后）

## 7. 回滚

```powershell
# 恢复 profile
Copy-Item "$env:USERPROFILE\.dsh\profiles\desktop\package.json.bak" "$env:USERPROFILE\.dsh\profiles\desktop\package.json" -Force
Copy-Item "$env:USERPROFILE\.dsh\profiles\desktop\cordis.patch.yml.bak" "$env:USERPROFILE\.dsh\profiles\desktop\cordis.patch.yml" -Force
# 然后重启 DSH 桌面端
```

## 8. 实现与实测记录（2026-11-13）

### 实际安装

- 包名：`@local/dsh-tool-device`
- 安装：`plugin_manager` → `install_bundle`，target
  `link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-device`
- 状态：`application: applied`，5 个工具已在本会话生效
- 安装前备份：`%USERPROFILE%\.dsh\profiles\desktop\package.json.bak`、
  `cordis.patch.yml.bak`

### 文件

```
tools/dsh-tool-device/
├── package.json          # 含 dsh.bundle.patch、locale/icon 导出
├── cordis.patch.yml
├── icon.svg
├── locale/{en,zh}.json   # Plugin Manager 显示名/描述
└── lib/
    ├── index.js          # 5 个 ToolDefinition + adb 执行
    └── ui-xml.js         # uiautomator XML 解析/格式化（无依赖，可单测）
```

### 与规格的差异（都是实测必需的）

1. **不用 `defineTool`**：`link:` 包无法 import `@deepseek-ai/dsh-tools` /
   `@deepseek-ai/schemastery`。改为直接 `ctx.tools.register({...})`，参数用标准
   JSON Schema（`required: [...]` 数组），并在 `execute` 里自行校验。
2. **不导出 `Config`**：同上（`schemastery` 不可用），默认值写在
   `resolveConfig()` 里；覆盖仍可通过 bundle patch 的 `config.adbPath` 等字段。
3. **package.json 建议声明** `"dsh": { "bundle": { "patch": "./cordis.patch.yml" } }`。
   首次安装时没写这个字段也能被安装器识别并激活（按导出的 patch），但补上更符合
   bundle 约定，便于 Plugin Manager / Loader 判断。
4. `ctx.config` 不可读（Cordis `cannot get property "config" without inject`），
   config 只从 `apply(ctx, config)` 第二参数取。

### 验证结果

- `device_ui`：返回 64 个文本节点（含 bounds 和 `tap X Y` 中心点）
- `device_screen`：返回 2800×1840 PNG，图片可直接查看（约 6.3 MB，normalized 到 webp）
- `device_tap 535 146`：返回 `tap 535 146 · waited 300 ms`
- `device_swipe` / `device_key home`：均返回成功；三条输入工具都会按 `settleMs` 等待
- 截图默认目录：`%TEMP%\dsh-device\`

### 使用示例

```text
device_ui filter="text"                 # 先拿控件与坐标
device_tap x=535 y=146                  # 点 device_ui 输出的 tap 坐标
device_screen                           # 截图确认
device_key key="back"                   # 返回；也支持数字 keycode
device_swipe x1=1400 y1=1500 x2=1400 y2=400 durationMs=500
```

