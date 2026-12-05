/**
 * Argument validation helpers. Tools register plain ToolDefinition objects,
 * so the registry does not pre-validate model arguments for us.
 * @module @local/dsh-tool-apk/args
 */

/**
 * Require a plain argument object.
 * @param {unknown} args - model-supplied arguments.
 * @returns {Record<string, unknown>} arguments.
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
 * @returns {string | undefined} value.
 */
export function optionalString(args, key) {
  const value = args[key];
  if (value === undefined || value === null) return undefined;
  if (typeof value !== "string") throw new Error(`"${key}" must be a string`);
  return value.trim();
}

/**
 * Read a required non-empty string.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property.
 * @returns {string} value.
 */
export function requiredString(args, key) {
  const value = optionalString(args, key);
  if (value === undefined || value === "") throw new Error(`"${key}" is required`);
  return value;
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
 * Read an optional bounded integer.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property.
 * @param {{ fallback: number, min: number, max: number }} limits - bounds.
 * @returns {number} value.
 */
export function optionalInteger(args, key, limits) {
  const value = args[key];
  if (value === undefined || value === null) return limits.fallback;
  const number = Number(value);
  if (!Number.isInteger(number) || number < limits.min || number > limits.max) {
    throw new Error(`"${key}" must be an integer between ${limits.min} and ${limits.max}`);
  }
  return number;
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
  if (!allowed.includes(value)) {
    throw new Error(`"${key}" must be one of ${allowed.join(", ")}`);
  }
  return value;
}
