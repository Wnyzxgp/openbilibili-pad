/**
 * Configuration and path defaults for the APK analysis tools.
 * A linked workspace bundle cannot import the harness' private packages, so
 * configuration is resolved from the entry config object alone.
 * @module @local/dsh-tool-apk/config
 */

import { existsSync, realpathSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const DEFAULT_ADB_PATH = "D:\\ADB\\platform-tools\\adb.exe";
const DEFAULT_DEXDUMP_PATH = "C:\\Users\\111\\AppData\\Local\\Android\\Sdk\\build-tools\\36.0.0\\dexdump.exe";
const DEFAULT_PYTHON_PATH = process.platform === "win32" ? "python" : "python3";
const DEFAULT_JAVA_PATH = "java";
const DEFAULT_MAX_CACHE_BYTES = 1.5 * 1024 * 1024 * 1024;
const DEFAULT_PACKAGE = "tv.danmaku.bili";

/** Resolve the plugin directory from this file, following a link install. */
function pluginDirectory() {
  try {
    return path.dirname(path.dirname(realpathSync(fileURLToPath(import.meta.url))));
  } catch {
    return path.dirname(path.dirname(fileURLToPath(import.meta.url)));
  }
}

const PLUGIN_DIR = pluginDirectory();

/** Fall back to the process directory when the derived root has no tools/ tree. */
function repositoryRoot(input) {
  const candidates = [
    typeof input.repoRoot === "string" ? input.repoRoot : "",
    process.env.DSH_APK_REPO_ROOT ?? "",
    path.resolve(PLUGIN_DIR, "../.."),
    process.cwd(),
  ];
  for (const candidate of candidates) {
    if (candidate !== "" && existsSync(path.join(candidate, "tools"))) return path.resolve(candidate);
  }
  return process.cwd();
}

/**
 * Build the effective configuration.
 * @param {object | undefined} raw - entry config from the bundle patch.
 * @returns {object} resolved configuration.
 */
export function resolveConfig(raw = {}) {
  const input = raw ?? {};
  const repoRoot = repositoryRoot(input);
  return {
    repoRoot,
    pluginDir: PLUGIN_DIR,
    helperPath: path.join(PLUGIN_DIR, "py", "apkdex.py"),
    cacheRoot: typeof input.cacheRoot === "string" && input.cacheRoot.trim() !== ""
      ? path.resolve(input.cacheRoot)
      : path.join(repoRoot, "tools", "_tmp", "apk-cache"),
    adbPath: typeof input.adbPath === "string" && input.adbPath.trim() !== ""
      ? input.adbPath
      : DEFAULT_ADB_PATH,
    dexdumpPath: typeof input.dexdumpPath === "string" && input.dexdumpPath.trim() !== ""
      ? input.dexdumpPath
      : DEFAULT_DEXDUMP_PATH,
    pythonPath: typeof input.pythonPath === "string" && input.pythonPath.trim() !== ""
      ? input.pythonPath
      : DEFAULT_PYTHON_PATH,
    javaPath: typeof input.javaPath === "string" && input.javaPath.trim() !== ""
      ? input.javaPath
      : DEFAULT_JAVA_PATH,
    baksmaliJar: typeof input.baksmaliJar === "string" ? input.baksmaliJar.trim() : "",
    baksmaliPath: typeof input.baksmaliPath === "string" ? input.baksmaliPath.trim() : "",
    defaultPackage: typeof input.package === "string" && input.package.trim() !== ""
      ? input.package.trim()
      : DEFAULT_PACKAGE,
    maxCacheBytes: Number.isFinite(input.maxCacheBytes) && input.maxCacheBytes > 0
      ? Math.round(input.maxCacheBytes)
      : DEFAULT_MAX_CACHE_BYTES,
  };
}

export {
  DEFAULT_ADB_PATH,
  DEFAULT_DEXDUMP_PATH,
  DEFAULT_JAVA_PATH,
  DEFAULT_MAX_CACHE_BYTES,
  DEFAULT_PACKAGE,
  DEFAULT_PYTHON_PATH,
};
