/**
 * Cache layout and LRU maintenance for APK artifacts.
 *
 * Layout under `cacheRoot`:
 *   apk/    pulled base.apk files (`<package>-<size>.apk`)
 *   dex/    extracted dex files, one directory per APK key
 *   dump/   cached dexdump class snippets
 *   scan/   cached dex_find JSON results
 *   smali/  cached baksmali output directories
 * @module @local/dsh-tool-apk/cache
 */

import { mkdir, readFile, readdir, rename, rm, stat, unlink, utimes, writeFile } from "node:fs/promises";
import path from "node:path";

const CACHE_SCOPES = ["apk", "dex", "dump", "scan", "smali"];

/**
 * Create the cache skeleton.
 * @param {string} root - cache root.
 * @returns {Promise<void>} completion.
 */
export async function ensureCacheDirs(root) {
  for (const scope of CACHE_SCOPES) {
    await mkdir(path.join(root, scope), { recursive: true });
  }
}

/**
 * Replace characters that are awkward in file names.
 * @param {string} value - raw segment.
 * @returns {string} safe segment.
 */
export function safeSegment(value) {
  const safe = String(value).replace(/[^A-Za-z0-9._$-]/g, "_");
  return safe.length > 100 ? safe.slice(0, 100) : safe || "item";
}

/**
 * Derive the stable cache key of a pulled APK.
 * @param {string} apkPath - cached APK path.
 * @returns {string} file name without the `.apk` suffix.
 */
export function apkKey(apkPath) {
  return path.basename(apkPath, path.extname(apkPath));
}

/**
 * Recursively list regular files below a directory.
 * @param {string} root - directory.
 * @returns {Promise<Array<{path: string, size: number, mtimeMs: number, scope: string}>>} files.
 */
export async function walkFiles(root) {
  const files = [];
  async function visit(directory, scope) {
    let entries;
    try {
      entries = await readdir(directory, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      const full = path.join(directory, entry.name);
      if (entry.isDirectory()) {
        await visit(full, scope === "" ? entry.name : scope);
        continue;
      }
      if (!entry.isFile()) continue;
      try {
        const info = await stat(full);
        files.push({ path: full, size: info.size, mtimeMs: info.mtimeMs, scope: scope || "other" });
      } catch {
        // A file removed during the walk is simply skipped.
      }
    }
  }
  await visit(root, "");
  return files;
}

/**
 * Summarize cache usage by top-level scope.
 * @param {string} root - cache root.
 * @returns {Promise<{totalBytes: number, fileCount: number, breakdown: Record<string, {bytes: number, files: number}>}>} usage.
 */
export async function cacheStats(root) {
  const files = await walkFiles(root);
  const breakdown = {};
  let totalBytes = 0;
  for (const file of files) {
    totalBytes += file.size;
    const bucket = breakdown[file.scope] ?? { bytes: 0, files: 0 };
    bucket.bytes += file.size;
    bucket.files += 1;
    breakdown[file.scope] = bucket;
  }
  return { totalBytes, fileCount: files.length, breakdown };
}

/**
 * Delete the least recently used files until the cache fits its limit.
 * @param {string} root - cache root.
 * @param {number} maxBytes - allowed total size.
 * @param {string | undefined} protect - a file that must not be evicted (the just-written artifact).
 * @returns {Promise<{evictedBytes: number, evictedFiles: number}>} eviction result.
 */
export async function enforceCacheLimit(root, maxBytes, protect) {
  const files = await walkFiles(root);
  let total = files.reduce((sum, file) => sum + file.size, 0);
  if (total <= maxBytes) return { evictedBytes: 0, evictedFiles: 0 };
  files.sort((left, right) => left.mtimeMs - right.mtimeMs);
  let evictedBytes = 0;
  let evictedFiles = 0;
  for (const file of files) {
    if (total <= maxBytes) break;
    if (protect !== undefined && path.resolve(file.path) === path.resolve(protect)) continue;
    try {
      await unlink(file.path);
      total -= file.size;
      evictedBytes += file.size;
      evictedFiles += 1;
    } catch {
      // Locked files stay; the next write retries eviction.
    }
  }
  return { evictedBytes, evictedFiles };
}

/**
 * Mark a cache file as recently used.
 * @param {string} file - cached path.
 * @returns {Promise<void>} completion.
 */
export async function touch(file) {
  const now = new Date();
  try {
    await utimes(file, now, now);
  } catch {
    // Timestamp maintenance is best effort.
  }
}

/**
 * Read a UTF-8 text file, returning null when absent.
 * @param {string} file - path.
 * @returns {Promise<string | null>} text or null.
 */
export async function readText(file) {
  try {
    return await readFile(file, "utf8");
  } catch {
    return null;
  }
}

/**
 * Write text atomically (same-directory temporary file + rename).
 * @param {string} file - destination.
 * @param {string} text - contents.
 * @returns {Promise<void>} completion.
 */
export async function writeText(file, text) {
  await mkdir(path.dirname(file), { recursive: true });
  const temporary = `${file}.${process.pid}.tmp`;
  await writeFile(temporary, text, "utf8");
  await rename(temporary, file);
}

/**
 * Read and parse a JSON cache file, returning null when absent or corrupt.
 * @param {string} file - path.
 * @returns {Promise<unknown | null>} parsed value or null.
 */
export async function readJson(file) {
  const text = await readText(file);
  if (text === null) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

/**
 * Serialize a JSON cache file atomically.
 * @param {string} file - destination.
 * @param {unknown} value - JSON value.
 * @returns {Promise<void>} completion.
 */
export async function writeJson(file, value) {
  await writeText(file, JSON.stringify(value));
}

/**
 * Remove one cache scope, or all of them.
 * @param {string} root - cache root.
 * @param {"apk" | "dex" | "dump" | "scan" | "all"} scope - directory to remove.
 * @returns {Promise<{freedBytes: number, removed: string[]}>} removed scopes and freed bytes.
 */
export async function clearCache(root, scope) {
  const scopes = scope === "all" ? CACHE_SCOPES : [scope];
  const stats = await cacheStats(root);
  let freedBytes = 0;
  const removed = [];
  for (const name of scopes) {
    if (!CACHE_SCOPES.includes(name)) continue;
    const bucket = stats.breakdown[name];
    const directory = path.join(root, name);
    try {
      await rm(directory, { recursive: true, force: true });
      await mkdir(directory, { recursive: true });
      freedBytes += bucket?.bytes ?? 0;
      removed.push(name);
    } catch {
      // Report only scopes that were actually removed.
    }
  }
  return { freedBytes, removed };
}

export { CACHE_SCOPES };
