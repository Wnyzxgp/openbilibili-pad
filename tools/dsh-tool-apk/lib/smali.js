/**
 * Optional baksmali integration. The jar is not shipped (the machine has no
 * network access), so the tool discovers a user-provided jar at runtime and
 * reports a one-line error when none is available.
 * @module @local/dsh-tool-apk/smali
 */

import { execFile } from "node:child_process";
import { existsSync } from "node:fs";
import { mkdir, readdir, readFile, writeFile } from "node:fs/promises";
import path from "node:path";
import { promisify } from "node:util";
import { oneLine } from "./format.js";

const execFileAsync = promisify(execFile);
const MAX_BUFFER = 8 * 1024 * 1024;
const OUTPUT_MARKER = ".completed";

/**
 * Find a usable baksmali: explicit jar/path config, DSH_BAKSMALI_JAR, or a
 * `baksmali*.jar` dropped into tools/_tmp or the plugin directory.
 * @param {object} config - resolved plugin config.
 * @returns {Promise<{kind: "jar", jar: string} | {kind: "exe", command: string}>} launcher.
 */
export async function resolveBaksmali(config) {
  if (config.baksmaliPath !== "") {
    if (!existsSync(config.baksmaliPath)) {
      throw new Error(`baksmali executable not found at "${config.baksmaliPath}" (fix baksmaliPath or remove it)`);
    }
    return { kind: "exe", command: config.baksmaliPath };
  }
  if (config.baksmaliJar !== "") {
    if (!existsSync(config.baksmaliJar)) {
      throw new Error(`baksmali jar not found at "${config.baksmaliJar}" (fix baksmaliJar or remove it)`);
    }
    return { kind: "jar", jar: config.baksmaliJar };
  }
  if (typeof process.env.DSH_BAKSMALI_JAR === "string" && process.env.DSH_BAKSMALI_JAR.trim() !== "") {
    const jar = process.env.DSH_BAKSMALI_JAR.trim();
    if (!existsSync(jar)) throw new Error(`DSH_BAKSMALI_JAR points to a missing file: "${jar}"`);
    return { kind: "jar", jar };
  }

  for (const directory of [path.join(config.repoRoot, "tools", "_tmp"), config.pluginDir]) {
    let entries = [];
    try {
      entries = await readdir(directory, { withFileTypes: true });
    } catch {
      continue;
    }
    const jars = entries
      .filter((entry) => entry.isFile() && /^baksmali.*\.jar$/i.test(entry.name))
      .map((entry) => path.join(directory, entry.name))
      .sort();
    if (jars.length > 0) return { kind: "jar", jar: jars[0] };
  }

  throw new Error("baksmali is not available: put baksmali.jar in tools/_tmp/ or set baksmaliJar/baksmaliPath in the plugin config (dex_dump still works)");
}

/**
 * Validate the configured java launcher when it is an explicit path.
 * @param {object} config - resolved plugin config.
 * @returns {string} java executable for spawn.
 */
function javaCommand(config) {
  const value = config.javaPath;
  if ((value.includes("/") || value.includes("\\")) && !existsSync(value)) {
    throw new Error(`java not found at "${value}" (set javaPath in the plugin config)`);
  }
  return value;
}

/**
 * Quote one argument for cmd.exe (only used for .cmd/.bat launchers).
 * @param {string} value - path or flag.
 * @returns {string} quoted argument.
 */
function cmdQuote(value) {
  return `"${value.replaceAll('"', '""')}"`;
}

/**
 * Run baksmali for one dex into a cache directory.
 * @param {object} config - resolved plugin config.
 * @param {string} dexPath - extracted dex file.
 * @param {string} outDir - output directory.
 * @param {{ signal?: AbortSignal, timeoutMs?: number }} options - execution options.
 * @returns {Promise<{cached: boolean}>} whether an existing complete output was reused.
 */
export async function disassembleDex(config, dexPath, outDir, options = {}) {
  const marker = path.join(outDir, OUTPUT_MARKER);
  if (existsSync(marker)) return { cached: true };

  const launcher = await resolveBaksmali(config);
  await mkdir(outDir, { recursive: true });
  const runOptions = {
    encoding: "utf8",
    maxBuffer: MAX_BUFFER,
    timeout: options.timeoutMs ?? 600_000,
    windowsHide: true,
    signal: options.signal,
  };

  try {
    if (launcher.kind === "jar") {
      await execFileAsync(javaCommand(config), ["-jar", launcher.jar, "d", dexPath, "-o", outDir, "-f"], runOptions);
    } else if (/\.(cmd|bat)$/i.test(launcher.command)) {
      const line = [cmdQuote(launcher.command), "d", cmdQuote(dexPath), "-o", cmdQuote(outDir), "-f"].join(" ");
      await execFileAsync(process.env.ComSpec ?? "cmd.exe", ["/d", "/s", "/c", line], runOptions);
    } else {
      await execFileAsync(launcher.command, ["d", dexPath, "-o", outDir, "-f"], runOptions);
    }
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") {
      throw new Error(`baksmali launcher not found: ${oneLine(error.message).slice(0, 200)}`);
    }
    if (error?.killed) throw new Error("baksmali timed out while disassembling the dex");
    const detail = oneLine(error?.stderr ?? error?.message ?? String(error)).slice(-300);
    throw new Error(`baksmali failed: ${detail || "unknown error"}`);
  }

  await writeFile(marker, new Date().toISOString(), "utf8");
  return { cached: false };
}

/**
 * Map a class descriptor to its smali file inside one baksmali output tree.
 * @param {string} outDir - baksmali output root.
 * @param {string} descriptor - `Lcom/foo/Bar;`.
 * @returns {string} absolute smali path.
 */
export function smaliClassPath(outDir, descriptor) {
  if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) {
    throw new Error(`invalid class descriptor "${descriptor}"`);
  }
  const relative = `${descriptor.slice(1, -1)}.smali`;
  if (relative.includes("..")) throw new Error(`invalid class descriptor "${descriptor}"`);
  return path.join(outDir, relative);
}

/**
 * Read one disassembled class file.
 * @param {string} outDir - baksmali output root.
 * @param {string} descriptor - class descriptor.
 * @returns {Promise<string>} smali text.
 */
export async function readSmaliClass(outDir, descriptor) {
  const file = smaliClassPath(outDir, descriptor);
  try {
    return await readFile(file, "utf8");
  } catch {
    throw new Error(`class ${descriptor} not found in baksmali output (check the dex name with dex_find)`);
  }
}

export { OUTPUT_MARKER };
