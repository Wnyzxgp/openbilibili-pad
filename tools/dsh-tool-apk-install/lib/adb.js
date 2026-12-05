/**
 * adb wrapper with tolerant exit-code handling and hard timeouts.
 * @module @local/dsh-tool-apk-install/adb
 */

import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { oneLine } from "./format.js";

const execFileAsync = promisify(execFile);
const MAX_BUFFER = 16 * 1024 * 1024;

/**
 * Run one adb command.
 * @param {object} config - resolved config.
 * @param {string[]} args - adb arguments.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<{stdout: string, stderr: string, code: number}>} result.
 */
export async function runAdb(config, args, options = {}) {
  try {
    const result = await execFileAsync(config.adbPath, args, {
      encoding: "utf8",
      maxBuffer: MAX_BUFFER,
      timeout: options.timeoutMs ?? config.stepTimeoutMs,
      windowsHide: true,
      signal: options.signal,
    });
    return { stdout: result.stdout, stderr: result.stderr, code: 0 };
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") throw new Error(`adb not found at "${config.adbPath}" (set adbPath in the plugin config)`);
    if (error?.killed && error?.signal === "SIGTERM") {
      return { stdout: String(error.stdout ?? ""), stderr: `timed out after ${options.timeoutMs ?? config.stepTimeoutMs} ms`, code: 124 };
    }
    return {
      stdout: typeof error?.stdout === "string" ? error.stdout : "",
      stderr: typeof error?.stderr === "string" ? error.stderr : oneLine(error?.message ?? ""),
      code: typeof error?.code === "number" ? error.code : 1,
    };
  }
}

/**
 * Run a device shell command string (pipes are evaluated on the device).
 * @param {object} config - resolved config.
 * @param {string} command - device shell command.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<{stdout: string, stderr: string, code: number}>} result.
 */
export function shell(config, command, options = {}) {
  return runAdb(config, ["shell", command], options);
}

/**
 * Require one online device.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<string>} adb state (`device`).
 */
export async function requireDevice(config, options = {}) {
  const result = await runAdb(config, ["get-state"], { signal: options.signal, timeoutMs: 15_000 });
  const state = result.stdout.trim();
  if (result.code !== 0 || state !== "device") {
    const detail = oneLine(result.stderr || result.stdout).slice(0, 160);
    throw new Error(`adb device not ready (get-state=${state || "unknown"}${detail ? `; ${detail}` : ""})`);
  }
  return state;
}

/**
 * Read `adb devices` for diagnostics.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<string>} compact device list.
 */
export async function deviceList(config, options = {}) {
  const result = await runAdb(config, ["devices"], { signal: options.signal, timeoutMs: 15_000 });
  return result.stdout
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line !== "" && !line.startsWith("List of devices"))
    .join(" | ");
}
