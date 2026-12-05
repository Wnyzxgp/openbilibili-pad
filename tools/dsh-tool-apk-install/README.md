# dsh-tool-apk-install — 稳定的 APK 安装工具

给 DSH 增加 3 个工具，专治 vivo 安装器「不弹窗 / 点了没装上 / 不知道装没装上」：

| 工具 | 作用 |
|---|---|
| `apk_install` | 安装 APK；三级策略链 + 自动唤醒 + 安装器 UI 辅助 + `lastUpdateTime`/versionCode 双重校验 |
| `apk_diagnose` | 一次输出 adb、屏幕、锁屏、焦点窗口、安装器窗口、包状态、存储、上一次安装原始输出 |
| `apk_clean` | 清理设备 `/data/local/tmp` 下本插件产生的 APK 和本地尝试/锁文件 |

全程**不联网**，不保存任何密码，不修改设备设置（只做唤醒/滑动解锁/点击安装器自身按钮）。

## 策略链（按顺序，成功即停）

### 1. `pm-install`（默认首选）

```text
adb push <apk> /data/local/tmp/openbili-<pkg>-<pid>-<ts>.apk
adb shell pm install -r -d <remote>
```

`pm install` 正常时直接返回 `Success`。**实测这台 vivo 上 shell `pm install` 仍可能拉起
`PackageInstaller`（尤其是同版本/首次安装）**，所以这条策略会自动识别并处理三种界面：

- `已安装相同版本` → 点「重新安装」
- `风险检测` / `外部来源应用` → 勾选「已了解应用的风险检测结果」→ 点「继续安装」
- 只剩 `继续安装` → 直接点

同时监控 `dumpsys package`：一旦 `lastUpdateTime` 变化就 kill 掉可能卡住的 adb 进程。

**适用**：日常首选；`push` 41MB 约 0.5s，整个过程通常 10–13s。

### 2. `adb-install`

```text
adb install -r -d -t <apk>
```

带上超时与完整 stdout/stderr，仍然带 UI 辅助。适用于 `pm install` 被 shell 会话状态
影响、或 APK 的 `-t`（test-only）标记导致前一步失败的情况。

### 3. `installer-ui`（最后手段）

调用现有 `tools/install-apk.ps1`（保留不动），它用固定坐标处理 vivo 安装器。
插件只在策略 1/2 都失败后使用它；它自己的输出 `RESULT=SUCCESS/FAILED` 会被解析。

**适用**：前两条策略都报 `INSTALL_FAILED_ABORTED`、或安装器页面异常时。

## 成功判定（不信任退出码）

安装前、每个策略前都读：

```text
dumpsys package com.openbili.pad
  versionCode=...
  lastUpdateTime=...
```

安装后轮询到满足：

- 包记录存在，且 `versionCode` 等于 `aapt2 dump badging` 从 APK 解析出的 `versionCode`
- `lastUpdateTime` 相对安装前发生变化（首次安装则要求从“不存在”变为存在）

只有两条都满足才输出 `RESULT=SUCCESS`。`adb install` 卡住但包已更新、或命令报
`Failure` 但包实际已更新，都以包记录为准。

## 参数与跳过规则

`apk_install`：

| 参数 | 默认 | 说明 |
|---|---|---|
| `apk` | `app/build/outputs/apk/debug/app-debug.apk` | 绝对路径，或相对仓库根目录 |
| `package` | `com.openbili.pad` | 必须与 APK 的 package 一致 |
| `downgrade` | `false` | 允许安装更低 versionCode；否则预检直接失败并提示 |
| `force` | `false` | 同版本也重装；否则同版本直接 `RESULT=SKIPPED reason=same-version` |

安装前会：

1. `adb get-state` 确认在线
2. 唤醒屏幕（`KEYCODE_WAKEUP`，必要时滑动/关闭通知栏；安全 PIN 锁屏无法绕过，会快速失败并提示）
3. 同包串行锁（进程内队列 + `tools/_tmp/apk-install/locks/<pkg>.lock` 文件锁）
4. 同版本检查（不 force 直接跳过，避免无谓安装）

每步默认超时 120s（`stepTimeoutMs`），校验轮询 30s（`verifyTimeoutMs`），全部可配置。

## 输出样例

### 成功

```text
RESULT=SUCCESS strategy=pm-install
PACKAGE=com.openbili.pad VERSION_CODE=660446 VERSION_NAME=0.2.0
APK=E:\AndroidApps\OpenBilibili\app\build\outputs\apk\debug\app-debug.apk SIZE=39.3 MB
UPDATED_BEFORE=2026-11-14 20:44:14
UPDATED_AFTER=2026-11-14 20:47:46
ELAPSED=12.8s
TAPS=2
```

### 同版本跳过

```text
RESULT=SKIPPED reason=same-version
PACKAGE=com.openbili.pad VERSION_CODE=660446 VERSION_NAME=0.2.0
UPDATED=2026-11-14 20:47:46
HINT=set force=true to reinstall this exact version
```

### 失败（损坏 APK）

```text
RESULT=FAILED strategy=preflight reason=apk-read-failed
PACKAGE=com.openbili.pad
ERROR=cannot read APK metadata: ...\broken.apk: error: failed opening zip: Invalid file.
DIAGNOSE:
RESULT=DIAGNOSE
...
```

失败时总会附带 `apk_diagnose` 的关键片段（adb / 屏幕 / 焦点 / 包状态 / 存储 / 上次输出），
不需要再连续试探。

### 诊断

`apk_diagnose` 输出示例见下（完整约 1KB）：

```text
RESULT=DIAGNOSE
PACKAGE=com.openbili.pad
ADB=device
ADB_DEVICES=List of devices attached 400E2R00SN00000 device
WAKE=mWakefulness=Awake mWakefulnessChanging=false
KEYGUARD=... mDreamingLockscreen=false ...
FOCUS=mCurrentFocus=Window{... com.bbk.launcher2/...Launcher}
INSTALLER_WINDOW=no
PACKAGE_INSTALLED=yes
PACKAGE_VERSION_CODE=660446
PACKAGE_LAST_UPDATE=2026-11-14 20:47:46
STORAGE=... /data/user/0
APK=...
APK_PACKAGE=com.openbili.pad APK_VERSION_CODE=660446 APK_VERSION_NAME=0.2.0 APK_BYTES=41255715
LAST_STRATEGY=pm-install LAST_RESULT=SUCCESS ...
```

### 清理

```text
RESULT=CLEANED
SCOPE=plugin
REMOTE_REMOVED=1 (openbili.apk)
LOCAL_REMOVED=0 (0 bytes)
TOTAL_REMOVED=1
```

`scope=plugin`（默认）只删 `openbili-*` / `dsh-*` / `apk-install-*` 的 APK；
`scope=all` 会删 `/data/local/tmp` 下**所有** `.apk`（包括无关文件，慎用）。

## 与现有脚本的关系

- `tools/install-apk.ps1` **保留**，插件策略 3 直接调用它，不重写它的 UI 逻辑。
- `tools/build-install.ps1` **保留**，构建 + 调用 `install-apk.ps1` 的流程不变。
- 插件的结果行以 `RESULT=SUCCESS|FAILED|SKIPPED` 开头，兼容 AI 侧只认
  `RESULT=SUCCESS/FAILED` 的解析；`build-install.ps1` 的 `RESULT=OK` 不变。
- 日常迭代推荐：构建仍用 `build-install.ps1`（或 `gradle assembleDebug`），
  安装失败/想单独重装时用 `apk_install`。

## 安装（profile 级）

推荐：

```text
plugin_manager action=install_bundle target=link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-apk-install
```

手工方式：在 `%USERPROFILE%\.dsh\profiles\desktop\package.json` 添加：

```json
"@local/dsh-tool-apk-install": "link:E:/AndroidApps/OpenBilibili/tools/dsh-tool-apk-install"
```

并加入 `dsh.profile.bundles`，然后 `pnpm install` + 重启 DSH。安装前备份
`package.json` / `cordis.patch.yml`。

## 配置（bundle patch 的 config）

```yaml
- id: tool-apk-install
  name: '@local/dsh-tool-apk-install'
  config:
    adbPath: 'D:\ADB\platform-tools\adb.exe'
    aapt2Path: 'C:\Users\111\AppData\Local\Android\Sdk\build-tools\36.0.0\aapt2.exe'
    package: 'com.openbili.pad'
    stepTimeoutMs: 120000
    verifyTimeoutMs: 30000
```

其余可选项：`repoRoot`、`tempDir`、`powershellPath`、`installerScript`、`defaultApk`。

## 排查顺序

1. `RESULT=FAILED ... reason=screen-locked`：平板安全锁屏，先手动解锁一次再调用；
   adb 无法在不保存 PIN 的前提下绕过安全锁。
2. `reason=INSTALL_FAILED_ABORTED`：安装器权限被拒；看 `apk_diagnose` 的
   `INSTALLER_WINDOW`/`FOCUS`，重试一次 `apk_install`（UI 辅助会自动点掉弹窗）。
3. `reason=verify-failed`：命令说成功但 `lastUpdateTime` 没变；看 `LAST_OUTPUT`，
   通常是安装器还在等确认，或 APK 与已安装签名冲突。
4. `reason=version-downgrade`：加 `downgrade=true`，或构建更高 versionCode。
5. `reason=install-locked`：另一个进程正在装同一包；等它结束或删除
   `tools/_tmp/apk-install/locks/<pkg>.lock`（确认没有安装进程后）。
6. 设备离线：先 `adb devices`，确认 USB 调试授权。

## 验收实测（2026-11-14）

- 10 次连续 `apk_install force=true`：**10/10 SUCCESS**，0 失败，每次 8–10s
- 2 个并发 `apk_install`：进程内队列串行，两条都 SUCCESS，总耗时 16.3s
- 5 轮 `build-install.ps1 -SkipInstall` + `apk_install` 交替：**10 次调用 0 失败**
  （构建 4s、安装 11–13s）
- **旧的完整 `build-install.ps1` 仍可能失败**：实测一次风险页 `taps=0` 干等 181s，
  最后 `INSTALL_FAILED`；同一个页面 `apk_install` 自动勾选 + 继续安装成功。
  因此日常建议改成：`build-install.ps1 -SkipInstall` 构建 + `apk_install` 安装。
- 安全 PIN 锁屏下无法自动解锁：会快速返回 `reason=screen-locked`，不会浪费 120s；
  解锁后重试即可。插件不保存、不接收 PIN。

## 文件

```text
tools/dsh-tool-apk-install/
├── package.json
├── cordis.patch.yml
├── icon.svg
├── locale/{en,zh}.json
├── README.md
└── lib/
    ├── index.js      # 3 个 ToolDefinition + 编排
    ├── install.js    # 策略、进程监控、UI 辅助、尝试记录
    ├── apk.js        # aapt2、dumpsys 解析、校验、唤醒
    ├── adb.js        # 容错 adb（非零退出也返回 stdout）
    ├── ui.js         # 安装器弹窗识别与点击
    ├── diagnose.js   # 结构化诊断
    ├── clean.js      # 远端/本地清理
    ├── lock.js       # 进程内队列 + 锁文件
    ├── config.js
    ├── args.js
    ├── format.js
    └── paths.js
```
