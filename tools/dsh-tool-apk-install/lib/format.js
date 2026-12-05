/**
 * Bounded text and timing helpers shared by the install tools.
 * @module @local/dsh-tool-apk-install/format
 */

export const MAX_OUTPUT_BYTES = 4096;

/**
 * Render a byte count compactly.
 * @param {number} bytes - byte count.
 * @returns {string} human-readable size.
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
 * Collapse text to one line.
 * @param {unknown} value - text or error.
 * @returns {string} one-line text.
 */
export function oneLine(value) {
  return String(value ?? "").replace(/\s+/g, " ").trim();
}

/**
 * Clamp a tool response to 4 KB without splitting UTF-8.
 * @param {string} text - candidate response.
 * @param {string} hint - what to try instead.
 * @returns {string} bounded response.
 */
export function clampText(text, hint = "输出已截断；用 apk_diagnose 查看细节") {
  const value = String(text ?? "");
  const bytes = Buffer.from(value, "utf8");
  if (bytes.length <= MAX_OUTPUT_BYTES) return value;
  const suffix = `\n... 输出已截断（原始 ${bytes.length} 字节 > ${MAX_OUTPUT_BYTES}）；${hint}`;
  let cut = Math.max(0, MAX_OUTPUT_BYTES - Buffer.byteLength(suffix, "utf8"));
  while (cut > 0 && (bytes[cut] & 0xc0) === 0x80) cut -= 1;
  return bytes.subarray(0, cut).toString("utf8") + suffix;
}

/**
 * Sleep without leaking an abort listener.
 * @param {number} ms - delay.
 * @param {AbortSignal | undefined} signal - cancellation.
 * @returns {Promise<void>} completion.
 */
export function sleep(ms, signal) {
  if (ms <= 0) return Promise.resolve();
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(signal.reason ?? new Error("aborted"));
      return;
    }
    const timer = setTimeout(() => {
      signal?.removeEventListener("abort", onAbort);
      resolve();
    }, ms);
    function onAbort() {
      clearTimeout(timer);
      reject(signal?.reason ?? new Error("aborted"));
    }
    signal?.addEventListener("abort", onAbort, { once: true });
  });
}
