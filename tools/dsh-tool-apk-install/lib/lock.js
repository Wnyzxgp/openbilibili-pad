/**
 * Per-package serialization plus a cross-process lock file.
 * @module @local/dsh-tool-apk-install/lock
 */

import { mkdir, readFile, stat, unlink, writeFile } from "node:fs/promises";
import path from "node:path";
import { safeName } from "./paths.js";

const queues = new Map();

/**
 * Absolute lock path for one package.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @returns {string} lock file path.
 */
function lockPath(config, packageName) {
  return path.join(config.tempDir, "locks", `${safeName(packageName)}.lock`);
}

/**
 * Acquire the cross-process lock, clearing a stale marker if necessary.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @returns {Promise<() => Promise<void>>} release function.
 */
async function acquireFileLock(config, packageName) {
  const file = lockPath(config, packageName);
  await mkdir(path.dirname(file), { recursive: true });
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      await writeFile(file, JSON.stringify({ pid: process.pid, at: new Date().toISOString() }), { flag: "wx" });
      return async () => {
        await unlink(file).catch(() => {});
      };
    } catch (error) {
      if (error?.code !== "EEXIST") throw error;
      let age = 0;
      try {
        age = Date.now() - (await stat(file)).mtimeMs;
      } catch {
        continue;
      }
      if (age > config.lockStaleMs) {
        await unlink(file).catch(() => {});
        continue;
      }
      const holder = await readFile(file, "utf8").catch(() => "");
      throw new Error(`another install is already running for ${packageName} (lock: ${file}${holder ? `; ${holder.slice(0, 120)}` : ""})`);
    }
  }
  throw new Error(`cannot acquire install lock for ${packageName}: ${file}`);
}

/**
 * Serialize installs for one package in-process and guard them with a lock
 * file for other harness processes.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @param {() => Promise<unknown>} operation - critical section.
 * @returns {Promise<unknown>} operation result.
 */
export async function withPackageLock(config, packageName, operation) {
  const previous = queues.get(packageName) ?? Promise.resolve();
  let releaseQueue;
  const gate = new Promise((resolve) => {
    releaseQueue = resolve;
  });
  const stored = previous.catch(() => {}).then(() => gate);
  queues.set(packageName, stored);

  await previous.catch(() => {});
  let releaseFile;
  try {
    releaseFile = await acquireFileLock(config, packageName);
    return await operation();
  } finally {
    if (releaseFile !== undefined) await releaseFile();
    releaseQueue();
    if (queues.get(packageName) === stored) queues.delete(packageName);
  }
}
