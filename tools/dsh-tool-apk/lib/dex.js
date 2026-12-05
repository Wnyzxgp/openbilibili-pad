/**
 * Dex-level operations: cached APK lookup, Python helper calls, extraction,
 * and streaming `dexdump` class slices.
 * @module @local/dsh-tool-apk/dex
 */

import { spawn } from "node:child_process";
import { createHash } from "node:crypto";
import { existsSync } from "node:fs";
import { readdir, stat } from "node:fs/promises";
import path from "node:path";
import readline from "node:readline";
import { apkKey, ensureCacheDirs, safeSegment, touch } from "./cache.js";
import { runPython } from "./python.js";
import { oneLine } from "./format.js";

const DEX_NAME_RE = /^classes\d*\.dex$/;

/**
 * Validate a dex entry name supplied by the model.
 * @param {string} value - raw argument.
 * @returns {string} normalized dex file name.
 */
export function normalizeDexName(value) {
  const name = String(value).trim();
  if (!DEX_NAME_RE.test(name)) throw new Error(`dex must look like classes17.dex (got "${name}")`);
  return name;
}

/**
 * Find the newest cached APK for a package.
 * @param {object} config - resolved plugin config.
 * @param {string} packageName - Android package.
 * @returns {Promise<string>} cached APK path.
 */
export async function findCachedApk(config, packageName) {
  const directory = path.join(config.cacheRoot, "apk");
  let entries = [];
  try {
    entries = await readdir(directory, { withFileTypes: true });
  } catch {
    entries = [];
  }
  const candidates = [];
  for (const entry of entries) {
    if (!entry.isFile() || !entry.name.endsWith(".apk")) continue;
    if (!entry.name.startsWith(`${packageName}-`)) continue;
    const full = path.join(directory, entry.name);
    try {
      const info = await stat(full);
      if (info.size > 0) candidates.push({ path: full, mtimeMs: info.mtimeMs });
    } catch {
      // Skip files removed while listing.
    }
  }
  if (candidates.length === 0) {
    throw new Error(`APK for ${packageName} is not cached; run apk_pull first`);
  }
  candidates.sort((left, right) => right.mtimeMs - left.mtimeMs);
  return candidates[0].path;
}

/**
 * Ask the helper for dex entries in the APK.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{dexCount: number, dexes: Array<{name: string, size: number}>}>} dex metadata.
 */
export async function apkInfo(config, apkPath, options = {}) {
  const result = await runPython(config, ["info", apkPath], options);
  return {
    dexCount: Number(result.dexCount ?? 0),
    dexes: Array.isArray(result.dexes) ? result.dexes : [],
  };
}

/**
 * Search class descriptors and strings across every dex.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {string} query - search text.
 * @param {"class" | "string" | "both"} kinds - channels to search.
 * @param {number} limit - returned samples per channel.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<object>} helper result.
 */
export async function scanApk(config, apkPath, query, kinds, limit, options = {}) {
  return runPython(config, ["scan", apkPath, "--query", query, "--kinds", kinds, "--limit", String(limit)], options);
}

/**
 * List classes defined in one dex.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {string} dexName - dex entry.
 * @param {string} prefix - dotted or slash package prefix.
 * @param {number} limit - returned classes.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<object>} helper result.
 */
export async function listClasses(config, apkPath, dexName, prefix, limit, options = {}) {
  const args = ["classes", apkPath, "--dex", dexName, "--limit", String(limit)];
  if (prefix !== undefined && prefix !== "") args.push("--prefix", prefix);
  return runPython(config, args, options);
}

/**
 * Ensure one dex entry is extracted below the cache and return its path.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {string} dexName - dex entry.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{path: string, cached: boolean}>} extracted dex path.
 */
export async function extractDex(config, apkPath, dexName, options = {}) {
  await ensureCacheDirs(config.cacheRoot);
  const target = path.join(config.cacheRoot, "dex", apkKey(apkPath), dexName);
  try {
    const info = await stat(target);
    if (info.size > 0) {
      await touch(target);
      return { path: target, cached: true };
    }
  } catch {
    // Extract below.
  }
  await runPython(config, ["extract", apkPath, "--dex", dexName, "--out", target], options);
  return { path: target, cached: false };
}

/**
 * Build a stable cache path for one dex_find result.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {string} query - search text.
 * @param {string} kinds - search channel.
 * @param {number} limit - requested sample limit.
 * @returns {string} JSON cache path.
 */
export function scanCachePath(config, apkPath, query, kinds, limit) {
  const digest = createHash("sha1")
    .update(`${query}\u0000${kinds}\u0000${limit}`)
    .digest("hex")
    .slice(0, 20);
  return path.join(config.cacheRoot, "scan", apkKey(apkPath), `${digest}.json`);
}

/**
 * Build a stable cache path for one dexdump class slice.
 * @param {object} config - resolved plugin config.
 * @param {string} apkPath - cached APK.
 * @param {string} dexName - dex entry.
 * @param {string} descriptor - class descriptor.
 * @param {boolean} methodsOnly - output mode.
 * @param {number} maxLines - line cap.
 * @returns {string} text cache path.
 */
export function dumpCachePath(config, apkPath, dexName, descriptor, methodsOnly, maxLines) {
  return path.join(
    config.cacheRoot,
    "dump",
    apkKey(apkPath),
    safeSegment(dexName),
    `${safeSegment(descriptor)}-${methodsOnly ? "m" : "f"}-${maxLines}-v3.txt`,
  );
}

/**
 * Stream `dexdump -d`, collecting only the requested class block.
 * @param {object} config - resolved plugin config.
 * @param {string} dexPath - extracted dex file.
 * @param {string} descriptor - target `L...;` descriptor.
 * @param {boolean} methodsOnly - emit method signatures instead of raw lines.
 * @param {number} maxLines - output line cap.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - cancellation and timeout.
 * @returns {Promise<{lines: string[], truncated: boolean}>} collected block.
 */
export async function dumpClass(config, dexPath, descriptor, methodsOnly, maxLines, options = {}) {
  if (!existsSync(config.dexdumpPath)) {
    throw new Error(`dexdump.exe not found at "${config.dexdumpPath}"; set dexdumpPath or use dex_find/dex_classes`);
  }

  return new Promise((resolve, reject) => {
    let settled = false;
    let collecting = false;
    let section = "";
    let pendingName = "";
    let stderr = "";
    const rawLines = [];
    const signatures = [];

    const child = spawn(config.dexdumpPath, ["-d", dexPath], {
      windowsHide: true,
      stdio: ["ignore", "pipe", "pipe"],
    });
    const lines = readline.createInterface({ input: child.stdout, crlfDelay: Infinity });
    let timer;

    const cleanup = () => {
      clearTimeout(timer);
      options.signal?.removeEventListener("abort", onAbort);
      lines.close();
      if (child.exitCode === null && child.signalCode === null) child.kill();
    };
    const finish = (error, value) => {
      if (settled) return;
      settled = true;
      cleanup();
      if (error) reject(error);
      else resolve(value);
    };
    const onAbort = () => finish(options.signal?.reason ?? new Error("aborted"));
    if (options.signal?.aborted) {
      finish(options.signal.reason ?? new Error("aborted"));
      return;
    }
    options.signal?.addEventListener("abort", onAbort, { once: true });
    timer = setTimeout(
      () => finish(new Error(`dexdump timed out after ${Math.round((options.timeoutMs ?? 180_000) / 1000)}s`)),
      options.timeoutMs ?? 180_000,
    );

    child.on("error", (error) => {
      finish(new Error(`dexdump failed to start: ${oneLine(error.message)}`));
    });
    child.stderr.setEncoding("utf8");
    child.stderr.on("data", (chunk) => {
      if (stderr.length < 8192) stderr += chunk;
    });

    lines.on("line", (line) => {
      if (settled) return;
      const descriptorMatch = /^\s*Class descriptor\s*:\s*'(.+)'\s*$/.exec(line);
      if (descriptorMatch !== null) {
        if (collecting) {
          finish(undefined, { lines: methodsOnly ? signatures.slice() : rawLines.slice(), truncated: false });
          return;
        }
        if (descriptorMatch[1] === descriptor) {
          collecting = true;
          rawLines.push(line.trim());
        }
        return;
      }
      if (!collecting) return;
      if (/^Class #\d+\s+-/.test(line)) {
        finish(undefined, { lines: methodsOnly ? signatures.slice() : rawLines.slice(), truncated: false });
        return;
      }

      rawLines.push(line);
      if (methodsOnly) {
        const sectionMatch = /^\s*(Virtual methods|Direct methods|Static fields|Instance fields|Annotations)\s*-/.exec(line);
        if (sectionMatch !== null) {
          section = sectionMatch[1];
          pendingName = "";
          return;
        }
        if (!section.endsWith("methods")) return;
        const nameMatch = /^\s*name\s*:\s*'(.*)'\s*$/.exec(line);
        if (nameMatch !== null) {
          pendingName = nameMatch[1];
          return;
        }
        const typeMatch = /^\s*type\s*:\s*'(.*)'\s*$/.exec(line);
        if (typeMatch !== null && pendingName !== "") {
          signatures.push(`${pendingName} ${typeMatch[1]}`);
          pendingName = "";
          if (signatures.length >= maxLines) finish(undefined, { lines: signatures.slice(), truncated: true });
        }
        return;
      }
      if (rawLines.length >= maxLines) finish(undefined, { lines: rawLines.slice(), truncated: true });
    });

    lines.on("close", () => {
      if (settled) return;
      if (!collecting) {
        const detail = oneLine(stderr).slice(0, 240);
        finish(new Error(`class ${descriptor} not found in ${path.basename(dexPath)}${detail ? `: ${detail}` : " (check the dex name with dex_find)"}`));
        return;
      }
      finish(undefined, { lines: methodsOnly ? signatures.slice() : rawLines.slice(), truncated: false });
    });
  });
}
