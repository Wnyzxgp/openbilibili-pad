/**
 * Small formatting helpers shared by the APK tools.
 * @module @local/dsh-tool-apk/format
 */

/** Hard cap for any single tool response, in UTF-8 bytes. */
export const MAX_OUTPUT_BYTES = 4096;

/**
 * Render a byte count as a compact human-readable value.
 * @param {number} bytes - byte count.
 * @returns {string} e.g. `230.2 MB`.
 */
export function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return "0 B";
  if (bytes < 1024) return `${bytes} B`;
  const units = ["KB", "MB", "GB", "TB"];
  let value = bytes / 1024;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${value >= 100 ? value.toFixed(0) : value.toFixed(1)} ${units[unit]}`;
}

/**
 * Collapse a value to one line so an error stays a single readable line.
 * @param {unknown} value - error or text.
 * @returns {string} one-line text.
 */
export function oneLine(value) {
  return String(value ?? "").replace(/\s+/g, " ").trim();
}

/**
 * Enforce the 4 KB response contract without splitting a UTF-8 code point.
 * @param {string} text - candidate response.
 * @param {string} hint - what the caller should try instead.
 * @returns {string} bounded response.
 */
export function clampText(text, hint = "请用更精确的过滤或减小 limit") {
  const value = String(text ?? "");
  const bytes = Buffer.from(value, "utf8");
  if (bytes.length <= MAX_OUTPUT_BYTES) return value;
  const suffix = `\n... 输出已截断（原始 ${bytes.length} 字节 > ${MAX_OUTPUT_BYTES}）；${hint}`;
  const suffixBytes = Buffer.byteLength(suffix, "utf8");
  let cut = Math.max(0, MAX_OUTPUT_BYTES - suffixBytes);
  while (cut > 0 && (bytes[cut] & 0xc0) === 0x80) cut -= 1;
  return bytes.subarray(0, cut).toString("utf8") + suffix;
}
