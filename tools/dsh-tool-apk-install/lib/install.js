/**
 * Install strategies and the post-install verification record.
 * @module @local/dsh-tool-apk-install/install
 */

import { spawn } from "node:child_process";
import { mkdir, readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import { readPackageState, installedAsExpected, screenStatus } from "./apk.js";
import { assistInstallerOnce, currentFocus, isInstallerFocus } from "./ui.js";
import { oneLine, sleep } from "./format.js";
import { remoteApkPath } from "./paths.js";
import { shell } from "./adb.js";

const MAX_CAPTURE = 64 * 1024;

/**
 * Extract a stable one-line failure code from install output.
 * @param {string} text - combined stdout/stderr.
 * @returns {string} failure code or "" when no Failure marker exists.
 */
function failureCode(text) {
  const match = /Failure\s*\[([^\]]+)\]/.exec(text);
  return match === null ? "" : match[1].trim();
}

/**
 * Parse install output into a coarse outcome.
 * @param {string} text - combined output.
 * @returns {{outcome: "success" | "failure" | "unknown", failure: string}} parsed outcome.
 */
export function parseInstallOutput(text) {
  const failure = failureCode(text);
  if (failure !== "") return { outcome: "failure", failure };
  if (/\bSuccess\b/.test(text)) return { outcome: "success", failure: "" };
  return { outcome: "unknown", failure: "" };
}

/**
 * Capture one child process with a hard timeout.
 * @param {string} command - executable.
 * @param {string[]} args - arguments.
 * @param {{ timeoutMs: number, signal?: AbortSignal }} options - limits.
 * @returns {Promise<{code: number | null, signal: string | null, timedOut: boolean, stdout: string, stderr: string, elapsedMs: number}>} result.
 */
function captureProcess(command, args, options) {
  return new Promise((resolve) => {
    const started = Date.now();
    let stdout = "";
    let stderr = "";
    let timedOut = false;
    let settled = false;
    const child = spawn(command, args, { windowsHide: true, stdio: ["ignore", "pipe", "pipe"] });
    const finish = (code, signal) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      options.signal?.removeEventListener("abort", onAbort);
      resolve({ code, signal, timedOut, stdout, stderr, elapsedMs: Date.now() - started });
    };
    const onAbort = () => {
      child.kill();
      finish(null, "ABORTED");
    };
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill();
      finish(null, "TIMEOUT");
    }, options.timeoutMs);
    child.stdout.setEncoding("utf8");
    child.stderr.setEncoding("utf8");
    child.stdout.on("data", (chunk) => {
      if (stdout.length < MAX_CAPTURE) stdout += chunk;
    });
    child.stderr.on("data", (chunk) => {
      if (stderr.length < MAX_CAPTURE) stderr += chunk;
    });
    child.on("error", (error) => {
      stderr += oneLine(error.message);
      finish(null, "ERROR");
    });
    child.on("close", (code, signal) => finish(code, signal));
    if (options.signal?.aborted) onAbort();
    else options.signal?.addEventListener("abort", onAbort, { once: true });
  });
}

/**
 * Run a command while watching the package record and driving the installer UI.
 * The command is killed as soon as the package record shows the new version,
 * because `adb install`/`pm install` can stay blocked after a successful install.
 * @param {object} config - resolved config.
 * @param {string} command - executable.
 * @param {string[]} args - arguments.
 * @param {{ packageName: string, before: object, versionCode: number, timeoutMs: number, signal?: AbortSignal, assist: boolean }} options - install context.
 * @returns {Promise<{code: number | null, timedOut: boolean, updated: boolean, stdout: string, stderr: string, elapsedMs: number, taps: number}>} result.
 */
export async function runWatchedInstall(config, command, args, options) {
  const started = Date.now();
  let updated = false;
  let closed = false;
  let taps = 0;
  let timedOut = false;
  let stdout = "";
  let stderr = "";
  let lastAction = "";
  let lastActionAt = 0;
  let raceTimer;

  const child = spawn(command, args, { windowsHide: true, stdio: ["ignore", "pipe", "pipe"] });
  let closeInfo = { code: null, signal: null };
  const closePromise = new Promise((resolve) => {
    child.on("close", (code, signal) => {
      closed = true;
      closeInfo = { code, signal };
      resolve();
    });
    child.on("error", (error) => {
      stderr += oneLine(error.message);
      closed = true;
      resolve();
    });
  });
  child.stdout.setEncoding("utf8");
  child.stderr.setEncoding("utf8");
  child.stdout.on("data", (chunk) => {
    if (stdout.length < MAX_CAPTURE) stdout += chunk;
  });
  child.stderr.on("data", (chunk) => {
    if (stderr.length < MAX_CAPTURE) stderr += chunk;
  });

  const monitor = (async () => {
    let tick = 0;
    while (!closed) {
      try {
        await sleep(800, options.signal);
      } catch {
        child.kill();
        return;
      }
      if (closed) return;
      tick += 1;
      if (Date.now() - started > options.timeoutMs) {
        timedOut = true;
        child.kill();
        return;
      }
      if (Date.now() - started < 1500) continue;

      if (tick % 10 === 0) {
        try {
          const screen = await screenStatus(config, { signal: options.signal });
          if (screen.wakefulness !== "Awake") {
            await shell(config, "input keyevent 224", { signal: options.signal, timeoutMs: 10_000 });
          }
          if (screen.locked) {
            await shell(config, "wm dismiss-keyguard", { signal: options.signal, timeoutMs: 10_000 });
            await shell(config, "input swipe 1400 1700 1400 300 400", { signal: options.signal, timeoutMs: 10_000 });
          }
        } catch {
          // Screen maintenance is best effort.
        }
      }

      try {
        const state = await readPackageState(config, options.packageName, { signal: options.signal });
        if (installedAsExpected(options.before, state, options.versionCode)) {
          updated = true;
          child.kill();
          return;
        }
      } catch {
        // A transient dumpsys failure should not abort the install.
      }

      if (!options.assist) continue;
      try {
        const focus = await currentFocus(config, { signal: options.signal });
        if (!isInstallerFocus(focus)) continue;
        const action = await assistInstallerOnce(config, { signal: options.signal });
        if (action !== null && (action !== lastAction || Date.now() - lastActionAt > 2500)) {
          taps += 1;
          lastAction = action;
          lastActionAt = Date.now();
        }
      } catch {
        // UI automation is best effort; the command timeout still applies.
      }
    }
  })();

  await Promise.race([
    closePromise,
    new Promise((resolve) => {
      raceTimer = setTimeout(() => {
        timedOut = true;
        child.kill();
        resolve();
      }, options.timeoutMs + 5000);
    }),
  ]);
  clearTimeout(raceTimer);
  closed = true;
  child.kill();
  await monitor.catch(() => {});
  await sleep(200, options.signal).catch(() => {});

  return {
    code: closeInfo.code,
    timedOut,
    updated,
    stdout,
    stderr,
    elapsedMs: Date.now() - started,
    taps,
  };
}

/**
 * Strategy A: push to /data/local/tmp and run `pm install -r -d`, with UI assist.
 * @param {object} config - resolved config.
 * @param {string} apkPath - local APK.
 * @param {{ packageName: string, before: object, versionCode: number, timeoutMs: number, signal?: AbortSignal }} options - context.
 * @returns {Promise<object>} strategy result.
 */
export async function strategyPmInstall(config, apkPath, options) {
  const remote = remoteApkPath(options.packageName);
  try {
    const push = await captureProcess(config.adbPath, ["push", apkPath, remote], {
      timeoutMs: Math.min(options.timeoutMs, 120_000),
      signal: options.signal,
    });
    if (push.code !== 0 || push.timedOut) {
      return {
        strategy: "pm-install",
        pushFailed: true,
        code: push.code,
        timedOut: push.timedOut,
        stdout: push.stdout,
        stderr: push.stderr || "adb push failed",
        elapsedMs: push.elapsedMs,
        updated: false,
        taps: 0,
      };
    }
    const run = await runWatchedInstall(config, config.adbPath, ["shell", `pm install -r -d ${remote}`], {
      ...options,
      assist: true,
    });
    return { strategy: "pm-install", ...run };
  } finally {
    await captureProcess(config.adbPath, ["shell", `rm -f ${remote}`], { timeoutMs: 15_000, signal: options.signal });
  }
}

/**
 * Strategy B: direct `adb install -r -d -t`, with UI assist.
 * @param {object} config - resolved config.
 * @param {string} apkPath - local APK.
 * @param {{ packageName: string, before: object, versionCode: number, timeoutMs: number, signal?: AbortSignal }} options - context.
 * @returns {Promise<object>} strategy result.
 */
export async function strategyAdbInstall(config, apkPath, options) {
  const run = await runWatchedInstall(config, config.adbPath, ["install", "-r", "-d", "-t", apkPath], {
    ...options,
    assist: true,
  });
  return { strategy: "adb-install", ...run };
}

/**
 * Strategy C: the existing install-apk.ps1 UI automation as the last resort.
 * @param {object} config - resolved config.
 * @param {string} apkPath - local APK.
 * @param {{ timeoutMs: number, signal?: AbortSignal }} options - context.
 * @returns {Promise<object>} strategy result.
 */
export async function strategyPs1Install(config, apkPath, options) {
  const timeoutMs = Math.max(options.timeoutMs, 240_000);
  const result = await captureProcess(
    config.powershellPath,
    ["-NoProfile", "-ExecutionPolicy", "Bypass", "-File", config.installerScript, "-Apk", apkPath, "-TimeoutSec", String(Math.floor(timeoutMs / 1000) - 30)],
    { timeoutMs, signal: options.signal },
  );
  const text = `${result.stdout}\n${result.stderr}`;
  return {
    strategy: "installer-ui",
    code: result.code,
    timedOut: result.timedOut,
    updated: /RESULT=SUCCESS/.test(text),
    stdout: result.stdout,
    stderr: result.stderr,
    elapsedMs: result.elapsedMs,
    taps: Number(/taps=(\d+)/.exec(text)?.[1] ?? 0),
  };
}

/**
 * Persist one attempt for apk_diagnose.
 * @param {object} config - resolved config.
 * @param {object} record - attempt record.
 * @returns {Promise<void>} completion.
 */
export async function recordAttempt(config, record) {
  const file = path.join(config.tempDir, `last-${record.packageName.replace(/[^A-Za-z0-9._-]/g, "_")}.json`);
  try {
    await mkdir(config.tempDir, { recursive: true });
    await writeFile(file, JSON.stringify(record, null, 2), "utf8");
  } catch {
    // Diagnostics are best effort.
  }
}

/**
 * Read the last attempt record for a package.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @returns {Promise<object | null>} attempt record.
 */
export async function readAttempt(config, packageName) {
  const file = path.join(config.tempDir, `last-${packageName.replace(/[^A-Za-z0-9._-]/g, "_")}.json`);
  try {
    return JSON.parse(await readFile(file, "utf8"));
  } catch {
    return null;
  }
}

/**
 * Summarize a strategy result for the model-facing response.
 * @param {object} result - strategy result.
 * @returns {string} compact summary.
 */
export function summarizeStrategy(result) {
  const text = `${result.stdout ?? ""}\n${result.stderr ?? ""}`;
  const failure = failureCode(text);
  const output = oneLine(text).slice(0, 300);
  return [
    `code=${result.code ?? "null"}`,
    result.timedOut ? "timeout=1" : "",
    result.taps > 0 ? `taps=${result.taps}` : "",
    failure ? `failure=${failure}` : "",
    output ? `output="${output}"` : "",
  ].filter(Boolean).join(" ");
}
