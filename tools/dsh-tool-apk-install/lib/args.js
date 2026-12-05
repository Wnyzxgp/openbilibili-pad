/**
 * Argument validation for plain ToolDefinition objects.
 * @module @local/dsh-tool-apk-install/args
 */

/**
 * Require an object argument record.
 * @param {unknown} args - model arguments.
 * @returns {Record<string, unknown>} record.
 */
export function argumentRecord(args) {
  if (typeof args !== "object" || args === null || Array.isArray(args)) {
    throw new Error("tool arguments must be an object");
  }
  return args;
}

/**
 * Read an optional string.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property.
 * @returns {string | undefined} trimmed value.
 */
export function optionalString(args, key) {
  const value = args[key];
  if (value === undefined || value === null) return undefined;
  if (typeof value !== "string") throw new Error(`"${key}" must be a string`);
  return value.trim();
}

/**
 * Read an optional boolean.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property.
 * @param {boolean} fallback - default.
 * @returns {boolean} value.
 */
export function optionalBoolean(args, key, fallback) {
  const value = args[key];
  if (value === undefined || value === null) return fallback;
  if (typeof value !== "boolean") throw new Error(`"${key}" must be a boolean`);
  return value;
}

/**
 * Read an enum-like optional string.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property.
 * @param {readonly string[]} allowed - accepted values.
 * @param {string} fallback - default.
 * @returns {string} value.
 */
export function optionalEnum(args, key, allowed, fallback) {
  const value = optionalString(args, key);
  if (value === undefined || value === "") return fallback;
  if (!allowed.includes(value)) throw new Error(`"${key}" must be one of ${allowed.join(", ")}`);
  return value;
}
