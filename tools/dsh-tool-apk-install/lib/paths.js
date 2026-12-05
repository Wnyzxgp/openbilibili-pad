/**
 * File-name and attempt-log paths.
 * @module @local/dsh-tool-apk-install/paths
 */

import path from "node:path";

/**
 * Make a value safe for a Windows file name.
 * @param {string} value - package or strategy.
 * @returns {string} safe segment.
 */
export function safeName(value) {
  const safe = String(value).replace(/[^A-Za-z0-9._-]/g, "_");
  return safe.length > 100 ? safe.slice(0, 100) : safe || "item";
}

/**
 * Path of the last install attempt log for a package.
 * @param {object} config - resolved config.
 * @param {string} packageName - Android package.
 * @returns {string} JSON path.
 */
export function attemptPath(config, packageName) {
  return path.join(config.tempDir, `last-${safeName(packageName)}.json`);
}

/**
 * Remote push path for one attempt.
 * @param {string} packageName - Android package.
 * @returns {string} `/data/local/tmp/...` path.
 */
export function remoteApkPath(packageName) {
  return `/data/local/tmp/openbili-${safeName(packageName)}-${process.pid}-${Date.now()}.apk`;
}
