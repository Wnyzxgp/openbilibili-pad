/**
 * Invoke the stdlib Python dex helper and parse its JSON contract.
 * @module @local/dsh-tool-apk/python
 */

import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { oneLine } from "./format.js";

const execFileAsync = promisify(execFile);
const MAX_BUFFER = 64 * 1024 * 1024;

/**
 * Run one apkdex.py command.
 * @param {object} config - resolved plugin config.
 * @param {string[]} args - command and arguments.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<Record<string, unknown>>} parsed helper result.
 */
export async function runPython(config, args, options = {}) {
  let stdout;
  let stderr = "";
  try {
    const result = await execFileAsync(config.pythonPath, [config.helperPath, ...args], {
      encoding: "utf8",
      maxBuffer: MAX_BUFFER,
      timeout: options.timeoutMs ?? 180_000,
      windowsHide: true,
      signal: options.signal,
    });
    stdout = result.stdout;
    stderr = result.stderr;
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") {
      throw new Error(`python not found at "${config.pythonPath}" (set pythonPath in the plugin config)`);
    }
    if (error?.killed || error?.signal === "SIGTERM") {
      throw new Error("Python dex helper timed out; try a narrower query or a smaller limit");
    }
    const output = oneLine(error?.stdout ?? "").slice(0, 400);
    const detail = oneLine(error?.stderr ?? error?.message ?? String(error)).slice(0, 400);
    throw new Error(`Python dex helper failed: ${detail || output || "unknown error"}`);
  }

  let parsed;
  try {
    parsed = JSON.parse(stdout.trim());
  } catch {
    throw new Error(`Python dex helper returned invalid JSON: ${oneLine(stderr || stdout).slice(0, 300)}`);
  }
  if (parsed === null || typeof parsed !== "object") {
    throw new Error("Python dex helper returned an unexpected value");
  }
  if (parsed.ok === false) {
    throw new Error(oneLine(parsed.error ?? "Python dex helper failed"));
  }
  return parsed;
}
