/**
 * APK metadata (aapt2), installed package state (dumpsys), and post-install
 * verification. Success never relies on an exit code alone.
 * @module @local/dsh-tool-apk-install/apk
 */

import { execFile } from "node:child_process";
import { stat } from "node:fs/promises";
import path from "node:path";
import { promisify } from "node:util";
import { runAdb, shell } from "./adb.js";
import { oneLine, sleep } from "./format.js";

const execFileAsync = promisify(execFile);

/**
 * Resolve the requested APK path (relative paths use the repository root).
 * @param {object} config - resolved config.
 * @param {string | undefined} value - model-supplied path.
 * @returns {Promise<string>} absolute path.
 */
export async function resolveApk(config, value) {
  const requested = typeof value === "string" && value.trim() !== "" ? value.trim() : config.defaultApk;
  const absolute = path.isAbsolute(requested) ? requested : path.resolve(config.repoRoot, requested);
  let info;
  try {
    info = await stat(absolute);
  } catch {
    throw new Error(`APK not found: ${absolute}`);
  }
  if (!info.isFile()) throw new Error(`APK path is not a regular file: ${absolute}`);
  if (info.size <= 0) throw new Error(`APK is empty: ${absolute}`);
  return absolute;
}

/**
 * Read package name/versionCode/versionName from an APK with aapt2.
 * @param {object} config - resolved config.
 * @param {string} apkPath - absolute APK path.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{packageName: string, versionCode: number, versionName: string, size: number}>} APK info.
 */
export async function readApkInfo(config, apkPath, options = {}) {
  let stdout;
  try {
    const result = await execFileAsync(config.aapt2Path, ["dump", "badging", apkPath], {
      encoding: "utf8",
      maxBuffer: 64 * 1024 * 1024,
      timeout: 30_000,
      windowsHide: true,
      signal: options.signal,
    });
    stdout = result.stdout;
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") {
      throw new Error(`aapt2 not found at "${config.aapt2Path}" (set aapt2Path in the plugin config)`);
    }
    const detail = oneLine(error?.stderr ?? error?.message ?? String(error)).slice(0, 200);
    throw new Error(`cannot read APK metadata: ${detail || "aapt2 failed"}`);
  }
  const match = /package: name='([^']*)' versionCode='([^']*)'(?: versionName='([^']*)')?/.exec(stdout);
  if (match === null) throw new Error("cannot read APK metadata: aapt2 found no package line");
  const versionCode = Number(match[2]);
  if (!Number.isSafeInteger(versionCode) || versionCode < 0) {
    throw new Error(`APK has an invalid versionCode "${match[2]}"`);
  }
  const fileStat = await stat(apkPath);
  return {
    packageName: match[1],
    versionCode,
    versionName: match[3] ?? "",
    size: fileStat.size,
  };
}

/**
 * Parse `dumpsys package <pkg>` output.
 * @param {string} output - dumpsys text.
 * @param {string} packageName - expected package.
 * @returns {{installed: boolean, versionCode: number | null, lastUpdateTime: string}} package state.
 */
export function parsePackageState(output, packageName) {
  const text = String(output ?? "");
  if (text.includes(`Unable to find package`) || (!text.includes(`Package [${packageName}]`) && !/versionCode=\d+/.test(text))) {
    return { installed: false, versionCode: null, lastUpdateTime: "" };
  }
  const version = /versionCode=(\d+)/.exec(text);
  const updated = /lastUpdateTime=([^\r\n]+)/.exec(text);
  return {
    installed: true,
    versionCode: version === null ? null : Number(version[1]),
    lastUpdateTime: updated === null ? "" : updated[1].trim(),
  };
}

/**
 * Read the installed package record.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - cancellation.
 * @returns {Promise<{installed: boolean, versionCode: number | null, lastUpdateTime: string, error?: string}>} state.
 */
export async function readPackageState(config, packageName, options = {}) {
  const result = await runAdb(config, ["shell", `dumpsys package ${packageName}`], {
    signal: options.signal,
    timeoutMs: options.timeoutMs ?? 20_000,
  });
  const state = parsePackageState(result.stdout, packageName);
  if (result.code !== 0 && !state.installed) {
    return { ...state, error: oneLine(result.stderr).slice(0, 160) };
  }
  return state;
}

/**
 * Whether an install attempt produced the expected package state.
 * @param {object} before - pre-install state.
 * @param {object} after - post-install state.
 * @param {number} versionCode - expected versionCode.
 * @returns {boolean} whether the installed record changed to the expected build.
 */
export function installedAsExpected(before, after, versionCode) {
  if (!after.installed || after.versionCode !== versionCode) return false;
  if (!before.installed) return true;
  return after.lastUpdateTime !== "" && after.lastUpdateTime !== before.lastUpdateTime;
}

/**
 * Poll until the package record shows the expected version and a changed
 * update timestamp.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @param {object} before - pre-install state.
 * @param {number} versionCode - expected versionCode.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - cancellation.
 * @returns {Promise<{ok: boolean, state: object}>} verification result.
 */
export async function waitForUpdate(config, packageName, before, versionCode, options = {}) {
  const deadline = Date.now() + (options.timeoutMs ?? config.verifyTimeoutMs);
  let state = before;
  while (Date.now() < deadline) {
    state = await readPackageState(config, packageName, { signal: options.signal });
    if (installedAsExpected(before, state, versionCode)) return { ok: true, state };
    try {
      await sleep(500, options.signal);
    } catch {
      break;
    }
  }
  return { ok: false, state };
}

/**
 * Read wakefulness, keyguard state and focus in one probe.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{wakefulness: string, locked: boolean, shade: boolean, focus: string}>} screen state.
 */
export async function screenStatus(config, options = {}) {
  const [power, window] = await Promise.all([
    shell(config, "dumpsys power | grep mWakefulness", { signal: options.signal, timeoutMs: 10_000 }),
    shell(config, "dumpsys window | grep -E 'mCurrentFocus|mDreamingLockscreen'", { signal: options.signal, timeoutMs: 10_000 }),
  ]);
  const wakefulness = /mWakefulness=([A-Za-z]+)/.exec(power.stdout)?.[1] ?? "unknown";
  const locked = /mDreamingLockscreen=true/.test(window.stdout);
  const shade = /NotificationShade/.test(window.stdout);
  const focus = window.stdout
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.includes("mCurrentFocus=") && !line.endsWith("mCurrentFocus=null"))
    .at(-1) ?? "";
  return { wakefulness, locked, shade, focus };
}

/**
 * Wake and unlock the screen enough for the installer UI to be reachable.
 * The vivo lockscreen is a swipe-up screen (no PIN on this device); the
 * notification shade opened by KEYCODE_MENU is closed again.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{wakefulness: string, locked: boolean, focus: string}>} post-wake state.
 */
export async function wakeDevice(config, options = {}) {
  const key = (name) => shell(config, `input keyevent ${name}`, { signal: options.signal, timeoutMs: 15_000 });
  const swipeUnlock = () => shell(config, "input swipe 1400 1750 1400 250 500", { signal: options.signal, timeoutMs: 15_000 });

  await key(224);
  await sleep(600, options.signal);
  let state = await screenStatus(config, options);

  for (let attempt = 0; attempt < 4; attempt += 1) {
    if (attempt >= 2) {
      // Last-resort screen reset: power cycle, then wake and swipe again.
      await key(26);
      await sleep(700, options.signal);
      await key(224);
      await sleep(700, options.signal);
    }
    if (state.wakefulness !== "Awake") {
      await key(224);
      await sleep(500, options.signal);
    }
    if (state.shade) {
      await key(4);
      await sleep(500, options.signal);
    }
    if (!state.locked) {
      state = await screenStatus(config, options);
      if (state.wakefulness === "Awake" && !state.locked) return state;
    }
    await shell(config, "wm dismiss-keyguard", { signal: options.signal, timeoutMs: 15_000 }).catch(() => {});
    await sleep(300, options.signal);
    await swipeUnlock();
    await sleep(1000, options.signal);
    state = await screenStatus(config, options);
    if (state.wakefulness === "Awake" && !state.locked) return state;
  }

  const error = new Error(`screen is locked (wakefulness=${state.wakefulness}, keyguard=${state.locked}); unlock the tablet once and retry`);
  error.code = "SCREEN_LOCKED";
  throw error;
}
