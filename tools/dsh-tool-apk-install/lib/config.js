/**
 * Configuration defaults for the APK install tools.
 * A linked workspace bundle cannot import harness-private packages, so the
 * entry config is the only configuration source.
 * @module @local/dsh-tool-apk-install/config
 */

import { existsSync, realpathSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const DEFAULT_ADB_PATH = "D:\\ADB\\platform-tools\\adb.exe";
const DEFAULT_AAPT2_PATH = "C:\\Users\\111\\AppData\\Local\\Android\\Sdk\\build-tools\\36.0.0\\aapt2.exe";
const DEFAULT_PACKAGE = "com.openbili.pad";

function pluginDirectory() {
  try {
    return path.dirname(path.dirname(realpathSync(fileURLToPath(import.meta.url))));
  } catch {
    return path.dirname(path.dirname(fileURLToPath(import.meta.url)));
  }
}

const PLUGIN_DIR = pluginDirectory();

function repositoryRoot(input) {
  const candidates = [
    typeof input.repoRoot === "string" ? input.repoRoot : "",
    process.env.DSH_INSTALL_REPO_ROOT ?? "",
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
    tempDir: typeof input.tempDir === "string" && input.tempDir.trim() !== ""
      ? path.resolve(input.tempDir)
      : path.join(repoRoot, "tools", "_tmp", "apk-install"),
    adbPath: typeof input.adbPath === "string" && input.adbPath.trim() !== "" ? input.adbPath : DEFAULT_ADB_PATH,
    aapt2Path: typeof input.aapt2Path === "string" && input.aapt2Path.trim() !== "" ? input.aapt2Path : DEFAULT_AAPT2_PATH,
    powershellPath: typeof input.powershellPath === "string" && input.powershellPath.trim() !== ""
      ? input.powershellPath
      : "powershell.exe",
    installerScript: typeof input.installerScript === "string" && input.installerScript.trim() !== ""
      ? path.resolve(input.installerScript)
      : path.join(repoRoot, "tools", "install-apk.ps1"),
    defaultApk: typeof input.defaultApk === "string" && input.defaultApk.trim() !== ""
      ? path.resolve(input.defaultApk)
      : path.join(repoRoot, "app", "build", "outputs", "apk", "debug", "app-debug.apk"),
    packageName: typeof input.package === "string" && input.package.trim() !== "" ? input.package.trim() : DEFAULT_PACKAGE,
    stepTimeoutMs: Number.isFinite(input.stepTimeoutMs) && input.stepTimeoutMs > 0 ? Math.round(input.stepTimeoutMs) : 120_000,
    verifyTimeoutMs: Number.isFinite(input.verifyTimeoutMs) && input.verifyTimeoutMs > 0 ? Math.round(input.verifyTimeoutMs) : 30_000,
    lockStaleMs: Number.isFinite(input.lockStaleMs) && input.lockStaleMs > 0 ? Math.round(input.lockStaleMs) : 600_000,
  };
}

export { DEFAULT_ADB_PATH, DEFAULT_AAPT2_PATH, DEFAULT_PACKAGE };
