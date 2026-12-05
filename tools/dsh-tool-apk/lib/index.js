/**
 * Static APK analysis tools for a connected Android device.
 *
 * Registers six tools on the harness registry:
 *   apk_pull, dex_find, dex_classes, dex_dump, dex_smali, apk_cache
 *
 * The definitions are plain ToolDefinition objects: a linked workspace bundle
 * cannot resolve the harness-only @deepseek-ai/dsh-tools package, so argument
 * validation lives in ./args.js and all state is kept on disk.
 * @module @local/dsh-tool-apk
 */

import { existsSync } from "node:fs";
import { rename, rm, stat } from "node:fs/promises";
import path from "node:path";
import {
  apkKey,
  cacheStats,
  clearCache,
  ensureCacheDirs,
  enforceCacheLimit,
  readJson,
  readText,
  safeSegment,
  touch,
  writeJson,
  writeText,
} from "./cache.js";
import { ensureDevice, packageRemotePath, pull, remoteSize } from "./adb.js";
import {
  apkInfo,
  dumpCachePath,
  dumpClass,
  extractDex,
  findCachedApk,
  listClasses,
  normalizeDexName,
  scanApk,
  scanCachePath,
} from "./dex.js";
import { resolveConfig } from "./config.js";
import { disassembleDex, readSmaliClass, resolveBaksmali } from "./smali.js";
import { clampText, formatBytes, oneLine } from "./format.js";
import {
  argumentRecord,
  optionalBoolean,
  optionalEnum,
  optionalInteger,
  optionalString,
  requiredString,
} from "./args.js";

/** Cordis plugin name used by loader diagnostics. */
const name = "tool-apk";

/** Services used by these tools. */
const inject = ["tools"];

const KINDS = ["class", "string", "both"];
const CACHE_ACTIONS = ["info", "clean"];
const CACHE_SCOPES = ["all", "apk", "dex", "dump", "scan", "smali"];

/**
 * Normalize a class argument to a `L...;` descriptor.
 * @param {string} value - descriptor or dotted class name.
 * @returns {string} descriptor.
 */
function normalizeDescriptor(value) {
  let descriptor = value.trim();
  if (descriptor.startsWith("L") && descriptor.endsWith(";")) return descriptor;
  descriptor = descriptor.replaceAll(".", "/");
  if (!descriptor.startsWith("L")) descriptor = `L${descriptor}`;
  if (!descriptor.endsWith(";")) descriptor = `${descriptor};`;
  return descriptor;
}

/**
 * Keep one model-facing value on one bounded line.
 * @param {unknown} value - raw string.
 * @returns {string} sanitized text.
 */
function field(value) {
  return oneLine(value).slice(0, 300);
}

/**
 * Build a bounded tool response value.
 * @param {string} text - response body.
 * @param {object} extra - additional value fields.
 * @returns {object} tool value.
 */
function result(text, extra = {}) {
  return { text: clampText(text), ...extra };
}

/**
 * Register the APK analysis tools for this composition.
 * @param {object} ctx - Cordis context providing the tool registry.
 * @param {object | undefined} rawConfig - optional entry config.
 */
function apply(ctx, rawConfig) {
  const config = resolveConfig(rawConfig);

  /**
   * Describe an APK path and its dex count.
   * @param {string} apkPath - cached APK.
   * @param {string} packageName - Android package.
   * @param {string | undefined} remotePath - device path.
   * @param {boolean} cached - cache hit flag.
   * @returns {Promise<object>} tool value.
   */
  async function describeApk(apkPath, packageName, remotePath, cached) {
    const info = await apkInfo(config, apkPath);
    const infoStat = await stat(apkPath);
    const lines = [
      `APK ${packageName} · ${cached ? "cache hit" : "pulled"} · ${formatBytes(infoStat.size)} · ${info.dexCount} dex`,
      apkPath,
    ];
    if (remotePath !== undefined) lines.push(`device: ${remotePath}`);
    return result(lines.join("\n"), {
      package: packageName,
      path: apkPath,
      bytes: infoStat.size,
      dexCount: info.dexCount,
      cached,
      ...remotePath === undefined ? {} : { remotePath },
    });
  }

  ctx.tools.register({
    name: "apk_pull",
    description: "Pull the installed base APK of an Android package to the local cache with adb, or reuse it when a matching cached copy exists. Returns the cached path, size, and dex count. Run this before dex_find/dex_classes/dex_dump. Defaults to package tv.danmaku.bili.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        package: { type: "string", description: "Android package name (default: tv.danmaku.bili)." },
        force: { type: "boolean", description: "Pull again even when a cached APK for the same size exists." },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          package: { type: "string" },
          path: { type: "string" },
          bytes: { type: "integer" },
          dexCount: { type: "integer" },
          cached: { type: "boolean" },
          remotePath: { type: "string" },
        },
        required: ["text", "package", "path", "bytes", "dexCount", "cached"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const packageName = optionalString(args, "package") || config.defaultPackage;
      const force = optionalBoolean(args, "force", false);

      await ensureDevice(config, { signal: exec.signal });
      const remotePath = await packageRemotePath(config, packageName, { signal: exec.signal });
      const remoteBytes = await remoteSize(config, remotePath, { signal: exec.signal });
      const apkDir = path.join(config.cacheRoot, "apk");
      await ensureCacheDirs(config.cacheRoot);

      if (!force && remoteBytes !== null) {
        const cachedPath = path.join(apkDir, `${safeSegment(packageName)}-${remoteBytes}.apk`);
        try {
          const cachedStat = await stat(cachedPath);
          if (cachedStat.size === remoteBytes) {
            await touch(cachedPath);
            return await describeApk(cachedPath, packageName, remotePath, true);
          }
        } catch {
          // Pull below.
        }
      }
      if (!force && remoteBytes === null) {
        try {
          const existing = await findCachedApk(config, packageName);
          return await describeApk(existing, packageName, remotePath, true);
        } catch {
          // Pull below.
        }
      }

      const destination = remoteBytes !== null
        ? path.join(apkDir, `${safeSegment(packageName)}-${remoteBytes}.apk`)
        : path.join(apkDir, `${safeSegment(packageName)}-pulling-${process.pid}.apk`);
      try {
        await pull(config, remotePath, destination, { signal: exec.signal });
      } catch (error) {
        await rm(destination, { force: true }).catch(() => {});
        throw error;
      }

      let finalPath = destination;
      const local = await stat(destination);
      if (remoteBytes !== null && local.size !== remoteBytes) {
        await rm(destination, { force: true }).catch(() => {});
        throw new Error(`adb pull size mismatch: expected ${remoteBytes} bytes, got ${local.size}`);
      }
      if (remoteBytes === null) {
        finalPath = path.join(apkDir, `${safeSegment(packageName)}-${local.size}.apk`);
        if (existsSync(finalPath)) await rm(finalPath, { force: true });
        await rename(destination, finalPath);
      }
      const value = await describeApk(finalPath, packageName, remotePath, false);
      await enforceCacheLimit(config.cacheRoot, config.maxCacheBytes, finalPath);
      return value;
    },
  });

  ctx.tools.register({
    name: "dex_find",
    description: "Search class descriptors and/or strings across every dex in the cached APK. Output is one line per hit: `C: <descriptor> [classesN.dex]` for classes and `S: <string> [classesN.dex]` for strings. Exact class-name matches are ranked first. Results are cached; no network. Default limit 30 lines.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        query: { type: "string", description: "Case-insensitive text to search for (class name, package fragment, or string literal)." },
        limit: { type: "integer", description: "Maximum output lines, 1-200 (default 30)." },
        kinds: {
          type: "string",
          enum: KINDS,
          description: "Search channel: class, string, or both (default both).",
        },
      },
      required: ["query"],
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          dexCount: { type: "integer" },
          classTotal: { type: "integer" },
          stringTotal: { type: "integer" },
          shown: { type: "integer" },
          omitted: { type: "integer" },
        },
        required: ["text", "dexCount", "classTotal", "stringTotal", "shown", "omitted"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const query = requiredString(args, "query");
      const kinds = optionalEnum(args, "kinds", KINDS, "both");
      const limit = optionalInteger(args, "limit", { fallback: 30, min: 1, max: 200 });
      const apkPath = await findCachedApk(config, config.defaultPackage);
      const cacheFile = scanCachePath(config, apkPath, query, kinds, limit);

      let scan = await readJson(cacheFile);
      let cached = scan !== null;
      if (scan === null) {
        scan = await scanApk(config, apkPath, query, kinds, limit, { signal: exec.signal });
        await writeJson(cacheFile, scan);
        await enforceCacheLimit(config.cacheRoot, config.maxCacheBytes, cacheFile);
      } else {
        await touch(cacheFile);
      }

      const classes = Array.isArray(scan.classes) ? scan.classes : [];
      const strings = Array.isArray(scan.strings) ? scan.strings : [];
      const classTotal = Number(scan.classTotal ?? classes.length);
      const stringTotal = Number(scan.stringTotal ?? strings.length);
      const lines = [];
      let shown = 0;
      for (const item of classes) {
        if (shown >= limit) break;
        lines.push(`C: ${field(item.name)} [${field(item.dex)}]`);
        shown += 1;
      }
      for (const item of strings) {
        if (shown >= limit) break;
        lines.push(`S: ${field(item.value)} [${field(item.dex)}]`);
        shown += 1;
      }
      const omitted = Math.max(0, classTotal + stringTotal - shown);
      const header = `DEX scan · query="${query}" · kinds=${kinds} · ${Number(scan.dexCount ?? 0)} dex · classes=${classTotal} strings=${stringTotal}${cached ? " · cached" : ""}`;
      const footer = omitted > 0 ? `... 还有 ${omitted} 条未显示；用更精确的 query 或减小 limit` : "";
      const body = lines.length > 0 ? lines.join("\n") : "(no matches; try a shorter query or kinds=both)";
      const text = [header, body, footer].filter(Boolean).join("\n");
      return result(text, {
        dexCount: Number(scan.dexCount ?? 0),
        classTotal,
        stringTotal,
        shown,
        omitted,
      });
    },
  });

  ctx.tools.register({
    name: "dex_classes",
    description: "List classes defined in one dex of the cached APK, optionally filtered by a package prefix. Use this after dex_find to enumerate a package or verify class names. Default limit 50 lines.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        dex: { type: "string", description: "Dex entry such as classes17.dex." },
        prefix: { type: "string", description: "Package prefix, e.g. com/bilibili/ship/theseus2 (dots also accepted)." },
        limit: { type: "integer", description: "Maximum classes, 1-200 (default 50)." },
      },
      required: ["dex"],
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          dex: { type: "string" },
          total: { type: "integer" },
          shown: { type: "integer" },
        },
        required: ["text", "dex", "total", "shown"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const dex = normalizeDexName(requiredString(args, "dex"));
      const prefix = optionalString(args, "prefix") ?? "";
      const limit = optionalInteger(args, "limit", { fallback: 50, min: 1, max: 200 });
      const apkPath = await findCachedApk(config, config.defaultPackage);
      const listing = await listClasses(config, apkPath, dex, prefix, limit, { signal: exec.signal });
      const classes = Array.isArray(listing.classes) ? listing.classes : [];
      const total = Number(listing.total ?? classes.length);
      const shown = classes.length;
      const header = `DEX classes · ${dex} · prefix=${prefix || "(none)"} · total=${total}`;
      const body = shown > 0
        ? classes.map((descriptor) => `C: ${field(descriptor)}`).join("\n")
        : "(no classes matched; try a shorter prefix or check the dex name with dex_find)";
      const footer = total > shown ? `... 还有 ${total - shown} 条未显示；用更精确的 prefix 或减小 limit` : "";
      return result([header, body, footer].filter(Boolean).join("\n"), { dex, total, shown });
    },
  });

  ctx.tools.register({
    name: "dex_dump",
    description: "Disassemble one class from one dex with dexdump.exe and return only that class block. methodsOnly=true (default) returns method signatures only; methodsOnly=false returns raw dexdump lines. Streaming stops at the next class, so a multi-million-line dump is never loaded. Results are cached. Default maxLines 200.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        dex: { type: "string", description: "Dex entry such as classes17.dex." },
        class: { type: "string", description: "Class descriptor L...; or dotted name, e.g. com.bilibili.ship...TheseusPlayerGestureService." },
        methodsOnly: { type: "boolean", description: "Only emit method name/type pairs (default true)." },
        maxLines: { type: "integer", description: "Maximum output lines, 1-1000 (default 200)." },
      },
      required: ["dex", "class"],
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          dex: { type: "string" },
          class: { type: "string" },
          methodsOnly: { type: "boolean" },
          cached: { type: "boolean" },
          lineCount: { type: "integer" },
        },
        required: ["text", "dex", "class", "methodsOnly", "cached", "lineCount"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const dex = normalizeDexName(requiredString(args, "dex"));
      const descriptor = normalizeDescriptor(requiredString(args, "class"));
      const methodsOnly = optionalBoolean(args, "methodsOnly", true);
      const maxLines = optionalInteger(args, "maxLines", { fallback: 200, min: 1, max: 1000 });
      const apkPath = await findCachedApk(config, config.defaultPackage);
      const cacheFile = dumpCachePath(config, apkPath, dex, descriptor, methodsOnly, maxLines);

      let text = await readText(cacheFile);
      let cached = text !== null;
      let lineCount = 0;
      if (text === null) {
        const extracted = await extractDex(config, apkPath, dex, { signal: exec.signal });
        const dump = await dumpClass(config, extracted.path, descriptor, methodsOnly, maxLines, {
          signal: exec.signal,
          timeoutMs: 180_000,
        });
        lineCount = dump.lines.length;
        const header = `Class: ${descriptor}\nDEX: ${dex} · mode=${methodsOnly ? "methods" : "raw"} · lines=${lineCount}${dump.truncated ? " (truncated)" : ""}`;
        const body = methodsOnly
          ? (dump.lines.length > 0 ? dump.lines.map((line) => `  ${line}`).join("\n") : "  (no method signatures; try methodsOnly=false)")
          : dump.lines.join("\n");
        text = clampText([header, body].filter(Boolean).join("\n"));
        await writeText(cacheFile, text);
        await enforceCacheLimit(config.cacheRoot, config.maxCacheBytes, cacheFile);
      } else {
        await touch(cacheFile);
        lineCount = Number((text.match(/\n/g) ?? []).length);
      }
      const output = cached ? `${text}\n(cached)` : text;
      return result(output, { dex, class: descriptor, methodsOnly, cached, lineCount });
    },
  });

  ctx.tools.register({
    name: "dex_smali",
    description: "Disassemble one class to smali with baksmali when a baksmali jar is available (config baksmaliJar/baksmaliPath, DSH_BAKSMALI_JAR, or a baksmali*.jar in tools/_tmp). baksmali is not shipped and cannot be downloaded on this network; without it this tool returns one configuration error line while dex_dump remains available. The disassembled dex is cached under smali/ and only the requested class text is returned.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        dex: { type: "string", description: "Dex entry such as classes17.dex." },
        class: { type: "string", description: "Class descriptor L...; or dotted class name." },
        maxLines: { type: "integer", description: "Maximum smali lines, 1-1000 (default 200)." },
      },
      required: ["dex", "class"],
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          dex: { type: "string" },
          class: { type: "string" },
          cached: { type: "boolean" },
          lineCount: { type: "integer" },
        },
        required: ["text", "dex", "class", "cached", "lineCount"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const dex = normalizeDexName(requiredString(args, "dex"));
      const descriptor = normalizeDescriptor(requiredString(args, "class"));
      const maxLines = optionalInteger(args, "maxLines", { fallback: 200, min: 1, max: 1000 });

      await resolveBaksmali(config);
      const apkPath = await findCachedApk(config, config.defaultPackage);
      const extracted = await extractDex(config, apkPath, dex, { signal: exec.signal });
      const outDir = path.join(config.cacheRoot, "smali", apkKey(apkPath), dex);
      const run = await disassembleDex(config, extracted.path, outDir, {
        signal: exec.signal,
        timeoutMs: 600_000,
      });
      const smali = await readSmaliClass(outDir, descriptor);
      const allLines = smali.split(/\r?\n/);
      const shownLines = allLines.slice(0, maxLines);
      const truncated = allLines.length > shownLines.length;
      const header = [
        `Smali: ${descriptor}`,
        `DEX: ${dex} · lines=${shownLines.length}/${allLines.length}${truncated ? " (truncated)" : ""}${run.cached ? " · cached" : ""}`,
      ].join("\n");
      const text = clampText([header, shownLines.join("\n")].filter(Boolean).join("\n"));
      await enforceCacheLimit(config.cacheRoot, config.maxCacheBytes);
      return result(text, { dex, class: descriptor, cached: run.cached, lineCount: shownLines.length });
    },
  });

  ctx.tools.register({
    name: "apk_cache",
    description: "Show or clean the APK analysis cache (pulled APKs, extracted dex files, dexdump snippets, dex_find results, baksmali output) with a default 1.5 GB LRU cap. action=info reports usage by scope; action=clean removes one scope or everything.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        action: { type: "string", enum: CACHE_ACTIONS, description: "info (default) or clean." },
        scope: { type: "string", enum: CACHE_SCOPES, description: "Clean scope (default all); ignored by info." },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          action: { type: "string" },
          scope: { type: "string" },
          totalBytes: { type: "integer" },
          fileCount: { type: "integer" },
          limitBytes: { type: "integer" },
          freedBytes: { type: "integer" },
        },
        required: ["text", "action", "scope", "totalBytes", "fileCount", "limitBytes"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs) {
      const args = argumentRecord(rawArgs);
      const action = optionalEnum(args, "action", CACHE_ACTIONS, "info");
      const scope = optionalEnum(args, "scope", CACHE_SCOPES, "all");
      let freedBytes = 0;
      if (action === "clean") {
        const cleared = await clearCache(config.cacheRoot, scope);
        freedBytes = cleared.freedBytes;
      }
      const stats = await cacheStats(config.cacheRoot);
      const lines = [`APK cache · ${config.cacheRoot}`, `total ${formatBytes(stats.totalBytes)} / limit ${formatBytes(config.maxCacheBytes)} · files ${stats.fileCount}`];
      for (const name of ["apk", "dex", "dump", "scan", "smali"]) {
        const bucket = stats.breakdown[name] ?? { bytes: 0, files: 0 };
        lines.push(`  ${name.padEnd(5)} ${formatBytes(bucket.bytes)} (${bucket.files})`);
      }
      if (action === "clean") lines.push(`cleaned ${scope} · freed ${formatBytes(freedBytes)}`);
      return result(lines.join("\n"), {
        action,
        scope,
        totalBytes: stats.totalBytes,
        fileCount: stats.fileCount,
        limitBytes: config.maxCacheBytes,
        ...action === "clean" ? { freedBytes } : {},
      });
    },
  });
}

export { apply, inject, name };
