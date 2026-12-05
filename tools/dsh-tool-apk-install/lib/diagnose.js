/**
 * Structured installation diagnosis: one call should answer "why did the
 * install fail" without a chain of ad-hoc probes.
 * @module @local/dsh-tool-apk-install/diagnose
 */

import { existsSync } from "node:fs";
import { deviceList, requireDevice, runAdb, shell } from "./adb.js";
import { readApkInfo, readPackageState } from "./apk.js";
import { readAttempt } from "./install.js";
import { oneLine } from "./format.js";

/**
 * Run one diagnostic command and return a bounded single-line result.
 * @param {() => Promise<{stdout?: string, stderr?: string, code?: number}>} operation - probe.
 * @returns {Promise<string>} output, or an `ERROR:` line.
 */
async function probe(operation) {
  try {
    const result = await operation();
    return oneLine(result.stdout || result.stderr || "").slice(0, 500);
  } catch (error) {
    return `ERROR: ${oneLine(error.message).slice(0, 240)}`;
  }
}

/**
 * Collect a compact installation diagnosis.
 * @param {object} config - resolved config.
 * @param {{ packageName: string, apkPath?: string, signal?: AbortSignal }} options - context.
 * @returns {Promise<{text: string, fields: object}>} diagnosis.
 */
export async function collectDiagnosis(config, options) {
  const packageName = options.packageName;
  const signal = options.signal;
  const lines = [`RESULT=DIAGNOSE`, `PACKAGE=${packageName}`];

  let adbOk = false;
  try {
    await requireDevice(config, { signal });
    adbOk = true;
    lines.push("ADB=device");
  } catch (error) {
    lines.push(`ADB=unavailable (${oneLine(error.message).slice(0, 160)})`);
  }
  lines.push(`ADB_DEVICES=${await probe(() => runAdb(config, ["devices"], { signal, timeoutMs: 10_000 }))}`);

  if (adbOk) {
    lines.push(`WAKE=${await probe(() => shell(config, "dumpsys power | grep mWakefulness", { signal, timeoutMs: 10_000 }))}`);
    lines.push(`KEYGUARD=${await probe(() => shell(config, "dumpsys window | grep -E 'mDreamingLockscreen|mShowingLockscreen'", { signal, timeoutMs: 10_000 }))}`);
    const focus = await probe(() => shell(config, "dumpsys window | grep mCurrentFocus", { signal, timeoutMs: 10_000 }));
    lines.push(`FOCUS=${focus}`);
    lines.push(`INSTALLER_WINDOW=${/packageinstaller|installer/i.test(focus) ? "yes" : "no"}`);
    lines.push(`TOP_ACTIVITY=${await probe(() => shell(config, "dumpsys activity activities | grep topResumedActivity", { signal, timeoutMs: 10_000 }))}`);
    lines.push(`PACKAGE_LIST=${await probe(() => shell(config, `pm list packages ${packageName}`, { signal, timeoutMs: 10_000 }))}`);
  }

  const state = await readPackageState(config, packageName, { signal }).catch((error) => ({
    installed: false,
    versionCode: null,
    lastUpdateTime: "",
    error: oneLine(error.message),
  }));
  lines.push(
    `PACKAGE_INSTALLED=${state.installed ? "yes" : "no"}`,
    `PACKAGE_VERSION_CODE=${state.versionCode ?? "unknown"}`,
    `PACKAGE_LAST_UPDATE=${state.lastUpdateTime || "unknown"}`,
  );
  if (state.error !== undefined) lines.push(`PACKAGE_ERROR=${state.error}`);

  if (adbOk) {
    const df = await probe(() => shell(config, "df /data", { signal, timeoutMs: 10_000 }));
    lines.push(`STORAGE=${df}`);
  }

  if (options.apkPath !== undefined && existsSync(options.apkPath)) {
    try {
      const info = await readApkInfo(config, options.apkPath, { signal });
      lines.push(`APK=${options.apkPath}`);
      lines.push(`APK_PACKAGE=${info.packageName} APK_VERSION_CODE=${info.versionCode} APK_VERSION_NAME=${info.versionName} APK_BYTES=${info.size}`);
    } catch (error) {
      lines.push(`APK=${options.apkPath}`);
      lines.push(`APK_ERROR=${oneLine(error.message).slice(0, 240)}`);
    }
  }

  const attempt = await readAttempt(config, packageName);
  if (attempt !== null) {
    lines.push(`LAST_STRATEGY=${attempt.strategy ?? "?"} LAST_RESULT=${attempt.result ?? "?"} LAST_AT=${attempt.at ?? "?"}`);
    if (attempt.code !== undefined) lines.push(`LAST_CODE=${attempt.code} LAST_TIMED_OUT=${attempt.timedOut === true ? "yes" : "no"}`);
    const output = oneLine(`${attempt.stdout ?? ""} ${attempt.stderr ?? ""}`).slice(0, 500);
    if (output !== "") lines.push(`LAST_OUTPUT=${output}`);
    if (attempt.reason !== undefined) lines.push(`LAST_REASON=${oneLine(attempt.reason).slice(0, 240)}`);
  } else {
    lines.push("LAST_ATTEMPT=none");
  }

  return {
    text: lines.join("\n"),
    fields: {
      adb: adbOk ? "device" : "unavailable",
      installed: state.installed,
      versionCode: state.versionCode,
      lastUpdateTime: state.lastUpdateTime,
    },
  };
}
