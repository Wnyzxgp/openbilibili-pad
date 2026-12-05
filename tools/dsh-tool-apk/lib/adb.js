/**
 * Minimal adb client for pulling an installed APK.
 * @module @local/dsh-tool-apk/adb
 */

import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { oneLine } from "./format.js";

const execFileAsync = promisify(execFile);
const MAX_BUFFER = 8 * 1024 * 1024;

/**
 * Run one adb command, returning its exit status instead of throwing on a
 * non-zero exit (adb reports "package not found" on stderr with a non-zero
 * code, which is a normal lookup outcome).
 * @param {object} config - resolved plugin config.
 * @param {string[]} args - adb arguments.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<{stdout: string, stderr: string, code: number}>} captured result.
 */
export async function runAdbResult(config, args, options = {}) {
  try {
    const result = await execFileAsync(config.adbPath, args, {
      encoding: "utf8",
      maxBuffer: MAX_BUFFER,
      timeout: options.timeoutMs ?? 60_000,
      windowsHide: true,
      signal: options.signal,
    });
    return { stdout: result.stdout, stderr: result.stderr, code: 0 };
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") throw new Error(`adb not found at "${config.adbPath}" (set adbPath in the plugin config)`);
    return {
      stdout: typeof error?.stdout === "string" ? error.stdout : "",
      stderr: typeof error?.stderr === "string" ? error.stderr : oneLine(error?.message ?? ""),
      code: typeof error?.code === "number" ? error.code : 1,
    };
  }
}

/**
 * Run one adb command and require success.
 * @param {object} config - resolved plugin config.
 * @param {string[]} args - adb arguments.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<string>} stdout.
 */
export async function runAdb(config, args, options = {}) {
  const result = await runAdbResult(config, args, options);
  if (result.code === 0) return result.stdout;
  const detail = oneLine(result.stderr || result.stdout).split(/\r?\n/).slice(-1)[0].slice(0, 240);
  throw new Error(`adb ${args.slice(0, 2).join(" ")} failed: ${detail || "unknown error"}`);
}

/**
 * Require exactly one connected device, with a readable failure otherwise.
 * @param {object} config - resolved plugin config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<void>} completion.
 */
export async function ensureDevice(config, options = {}) {
  const output = await runAdb(config, ["devices"], { signal: options.signal, timeoutMs: 15_000 });
  const devices = output
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line !== "" && !line.startsWith("List of devices") && /\sdevice$/.test(line));
  if (devices.length === 0) {
    throw new Error("no Android device connected (adb devices reported none; check USB debugging)");
  }
  if (devices.length > 1) {
    throw new Error(`multiple Android devices connected (${devices.length}); disconnect all but one`);
  }
}

/**
 * Resolve the installed base APK path of a package.
 * @param {object} config - resolved plugin config.
 * @param {string} packageName - Android package.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<string>} remote APK path.
 */
export async function packageRemotePath(config, packageName, options = {}) {
  const result = await runAdbResult(config, ["shell", "pm", "path", packageName], {
    signal: options.signal,
    timeoutMs: 20_000,
  });
  const paths = result.stdout
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.startsWith("package:"))
    .map((line) => line.slice("package:".length).trim())
    .filter(Boolean);
  if (paths.length === 0) throw new Error(`package ${packageName} is not installed on the device`);
  return paths.find((candidate) => candidate.endsWith("/base.apk")) ?? paths[0];
}

/**
 * Read the remote file size, or null when the device shell cannot report it.
 * @param {object} config - resolved plugin config.
 * @param {string} remotePath - device path.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<number | null>} size in bytes.
 */
export async function remoteSize(config, remotePath, options = {}) {
  try {
    const output = await runAdb(config, ["shell", "stat", "-c", "%s", remotePath], {
      signal: options.signal,
      timeoutMs: 20_000,
    });
    const value = output.trim().split(/\r?\n/).pop() ?? "";
    if (!/^\d+$/.test(value)) return null;
    const size = Number(value);
    return Number.isSafeInteger(size) && size > 0 ? size : null;
  } catch {
    return null;
  }
}

/**
 * Pull one device file to a local path.
 * @param {object} config - resolved plugin config.
 * @param {string} remotePath - device path.
 * @param {string} destination - local path.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<void>} completion.
 */
export async function pull(config, remotePath, destination, options = {}) {
  try {
    await execFileAsync(config.adbPath, ["pull", remotePath, destination], {
      encoding: "utf8",
      maxBuffer: MAX_BUFFER,
      timeout: 300_000,
      windowsHide: true,
      signal: options.signal,
    });
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    const detail = oneLine(error?.stderr ?? error?.message ?? String(error)).slice(0, 240);
    throw new Error(`adb pull failed: ${detail || "unknown error"}`);
  }
}
