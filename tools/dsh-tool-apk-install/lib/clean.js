/**
 * Cleanup of remote install temp files and local attempt/lock files.
 * @module @local/dsh-tool-apk-install/clean
 */

import { mkdir, readdir, rm, stat } from "node:fs/promises";
import path from "node:path";
import { shell } from "./adb.js";
import { oneLine } from "./format.js";

const PLUGIN_PATTERNS = [/^openbili.*\.apk$/i, /^dsh-.*\.apk$/i, /^apk-install-.*\.apk$/i];

/**
 * List regular files below a directory.
 * @param {string} root - directory.
 * @returns {Promise<Array<{path: string, size: number}>>} files.
 */
async function listFiles(root) {
  const files = [];
  async function visit(directory) {
    let entries = [];
    try {
      entries = await readdir(directory, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      const full = path.join(directory, entry.name);
      if (entry.isDirectory()) {
        await visit(full);
        continue;
      }
      if (!entry.isFile()) continue;
      try {
        const info = await stat(full);
        files.push({ path: full, size: info.size });
      } catch {
        // Removed while walking.
      }
    }
  }
  await visit(root);
  return files;
}

/**
 * Clean device temp APKs and local attempt files.
 * @param {object} config - resolved config.
 * @param {{ scope: "plugin" | "all", signal?: AbortSignal }} options - cleanup scope.
 * @returns {Promise<{text: string, remoteRemoved: number, localRemoved: number, localBytes: number}>} result.
 */
export async function cleanup(config, options) {
  const lines = [`RESULT=CLEANED`, `SCOPE=${options.scope}`];
  let remoteRemoved = 0;

  try {
    const listing = await shell(config, "ls -1 /data/local/tmp", { signal: options.signal, timeoutMs: 15_000 });
    const names = listing.stdout
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((name) => /\.apk$/i.test(name))
      .filter((name) => name !== "" && !name.includes('"') && !name.includes("'") && !name.includes(".."))
      .filter((name) => options.scope === "all" || PLUGIN_PATTERNS.some((pattern) => pattern.test(name)));
    const removed = [];
    for (const name of names) {
      const result = await shell(config, `rm -f "/data/local/tmp/${name}"`, {
        signal: options.signal,
        timeoutMs: 15_000,
      });
      if (result.code === 0) {
        removed.push(name);
        remoteRemoved += 1;
      }
    }
    lines.push(`REMOTE_REMOVED=${remoteRemoved}${removed.length > 0 ? ` (${removed.slice(0, 8).join(", ")}${removed.length > 8 ? ", ..." : ""})` : ""}`);
  } catch (error) {
    lines.push(`REMOTE_REMOVED=0 (device unavailable: ${oneLine(error.message).slice(0, 120)})`);
  }

  const localFiles = await listFiles(config.tempDir);
  const localBytes = localFiles.reduce((sum, file) => sum + file.size, 0);
  try {
    await rm(config.tempDir, { recursive: true, force: true });
    await mkdir(config.tempDir, { recursive: true });
    lines.push(`LOCAL_REMOVED=${localFiles.length} (${localBytes} bytes)`);
  } catch (error) {
    lines.push(`LOCAL_REMOVED=0 (${oneLine(error.message).slice(0, 120)})`);
  }

  lines.push(`TOTAL_REMOVED=${remoteRemoved + localFiles.length}`);
  return { text: lines.join("\n"), remoteRemoved, localRemoved: localFiles.length, localBytes };
}

export { PLUGIN_PATTERNS };
