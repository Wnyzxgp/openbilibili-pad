/**
 * Agent tools for driving a physical Android device through adb.
 *
 * Registers `device_ui`, `device_screen`, `device_tap`, `device_swipe`, and
 * `device_key` on the harness tool registry. Coordinates are physical display
 * pixels, matching the bounds reported by `device_ui`.
 *
 * The definitions are plain `ToolDefinition` objects rather than
 * `defineTool(...)` results: a linked workspace bundle cannot resolve the
 * harness-only `@deepseek-ai/dsh-tools` package at import time, so argument
 * validation is done here against the same public schemas.
 * @module @local/dsh-tool-device
 */

import { execFile } from "node:child_process";
import { mkdir, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import path from "node:path";
import { promisify } from "node:util";
import { filterUiNodes, formatUiNodes, parseUiXml } from "./ui-xml.js";

const execFileAsync = promisify(execFile);

/** Cordis plugin name used by loader diagnostics. */
const name = "tool-device";

/** Services used by these tools. */
const inject = ["tools", "attachments", "workingDirectory"];

/** Managed adb location on this machine; override with the entry config `adbPath`. */
const DEFAULT_ADB_PATH = "D:\\ADB\\platform-tools\\adb.exe";

/** Screenshots are a few MB; the default execFile cap is far too small. */
const MAX_BUFFER = 64 * 1024 * 1024;

/** Named Android keycodes accepted by `device_key`. */
const KEY_CODES = Object.freeze({
  back: 4,
  home: 3,
  enter: 66,
  menu: 82,
  app_switch: 187,
  recents: 187,
  power: 26,
  wakeup: 224,
  sleep: 223,
  volume_up: 24,
  volume_down: 25,
  mute: 164,
  camera: 27,
  search: 84,
  play_pause: 85,
  stop: 86,
  next: 87,
  previous: 88,
  tab: 61,
  escape: 111,
  delete: 67,
  forward_delete: 112,
  space: 62,
  up: 19,
  down: 20,
  left: 21,
  right: 22,
  page_up: 92,
  page_down: 93,
  move_home: 122,
  move_end: 123,
});

/** Plugin configuration defaults; overrides come from the Cordis entry config. */
const DEFAULT_CONFIG = Object.freeze({
  adbPath: DEFAULT_ADB_PATH,
  screenshotDir: "",
  settleMs: 300,
  timeoutMs: 60_000,
});

/**
 * Merge the entry config with defaults.
 * @param {object | undefined} raw - config argument supplied by the loader.
 * @returns {{ adbPath: string, screenshotDir: string, settleMs: number, timeoutMs: number }} resolved config.
 */
function resolveConfig(raw) {
  const input = raw ?? {};
  return {
    adbPath: typeof input.adbPath === "string" && input.adbPath.trim() !== ""
      ? input.adbPath
      : DEFAULT_CONFIG.adbPath,
    screenshotDir: typeof input.screenshotDir === "string" ? input.screenshotDir : DEFAULT_CONFIG.screenshotDir,
    settleMs: Number.isFinite(input.settleMs) ? input.settleMs : DEFAULT_CONFIG.settleMs,
    timeoutMs: Number.isFinite(input.timeoutMs) ? input.timeoutMs : DEFAULT_CONFIG.timeoutMs,
  };
}

/**
 * Reject non-object arguments.
 * @param {unknown} args - model-supplied arguments.
 * @returns {Record<string, unknown>} argument record.
 */
function argumentRecord(args) {
  if (typeof args !== "object" || args === null || Array.isArray(args)) {
    throw new Error("tool arguments must be an object");
  }
  return args;
}

/**
 * Read a required finite number, accepting a numeric string for convenience.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property name.
 * @returns {number} finite number.
 */
function requiredNumber(args, key) {
  const value = args[key];
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim() !== "" && Number.isFinite(Number(value))) return Number(value);
  throw new Error(`"${key}" must be a number`);
}

/**
 * Read an optional finite number.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property name.
 * @returns {number | undefined} finite number, or undefined when absent.
 */
function optionalNumber(args, key) {
  const value = args[key];
  if (value === undefined || value === null) return undefined;
  return requiredNumber(args, key);
}

/**
 * Read a required non-empty string.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property name.
 * @returns {string} trimmed value.
 */
function requiredString(args, key) {
  const value = args[key];
  if (typeof value !== "string" || value.trim() === "") throw new Error(`"${key}" must be a non-empty string`);
  return value.trim();
}

/**
 * Read an optional string.
 * @param {Record<string, unknown>} args - arguments.
 * @param {string} key - property name.
 * @returns {string | undefined} string, or undefined when absent.
 */
function optionalString(args, key) {
  const value = args[key];
  if (value === undefined || value === null) return undefined;
  if (typeof value !== "string") throw new Error(`"${key}" must be a string`);
  return value;
}

/**
 * Run one adb command and return its stdout.
 * @param {string} adbPath - adb executable.
 * @param {string[]} args - arguments after the executable.
 * @param {{ signal?: AbortSignal, encoding?: "utf8" | "buffer", timeoutMs?: number }} options - execution options.
 * @returns {Promise<string | Buffer>} decoded stdout or raw bytes.
 */
async function runAdb(adbPath, args, options = {}) {
  try {
    const { stdout } = await execFileAsync(adbPath, args, {
      encoding: options.encoding ?? "utf8",
      maxBuffer: MAX_BUFFER,
      timeout: options.timeoutMs,
      windowsHide: true,
      signal: options.signal,
    });
    return stdout;
  } catch (error) {
    if (error?.name === "AbortError") throw error;
    if (error?.code === "ENOENT") {
      throw new Error(`adb not found at "${adbPath}" (set the entry config adbPath)`);
    }
    const raw = error?.stderr ?? error?.message ?? String(error);
    const message = Buffer.isBuffer(raw) ? raw.toString("utf8") : String(raw);
    const detail = message.trim().split(/\r?\n/).filter(Boolean).slice(-4).join(" | ");
    throw new Error(`adb ${args.join(" ")} failed: ${detail || "unknown error"}`);
  }
}

/**
 * Wait without leaving an abort listener behind.
 * @param {number} ms - delay in milliseconds.
 * @param {AbortSignal | undefined} signal - cancellation.
 * @returns {Promise<void>} resolves after the delay.
 */
function delay(ms, signal) {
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

/**
 * Resolve the post-action settle delay.
 * @param {number | undefined} requested - per-call value.
 * @param {number} fallback - configured default.
 * @returns {number} rounded milliseconds.
 */
function settleDelay(requested, fallback) {
  const value = requested ?? fallback;
  if (!Number.isFinite(value) || value < 0 || value > 30_000) {
    throw new Error("settleMs must be a number between 0 and 30000");
  }
  return Math.round(value);
}

/**
 * Read PNG dimensions from the IHDR chunk.
 * @param {Buffer} data - PNG bytes.
 * @returns {{ width: number, height: number }} dimensions.
 */
function readPngSize(data) {
  if (data.length < 24 || data[0] !== 0x89 || data[1] !== 0x50 || data[2] !== 0x4e || data[3] !== 0x47) {
    throw new Error("screencap did not return a PNG image");
  }
  return { width: data.readUInt32BE(16), height: data.readUInt32BE(20) };
}

/** Local timestamp suitable for a file name. */
function timestamp() {
  const now = new Date();
  const pad = (value) => String(value).padStart(2, "0");
  return `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}`
    + `-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
    + `-${String(now.getMilliseconds()).padStart(3, "0")}`;
}

/**
 * Model-facing one-line summary of a tap/swipe/key result.
 * @param {string} action - action label.
 * @param {number} waitedMs - settle delay.
 * @returns {string} summary text.
 */
function actionMessage(action, waitedMs) {
  return waitedMs > 0 ? `${action} · waited ${waitedMs} ms` : action;
}

/** Parameters shared by the three input tools. */
const INPUT_ARGS_PROPERTIES = {
  settleMs: {
    type: "number",
    description: "Wait after the action before returning (default: plugin settleMs, 300).",
  },
};

/** Output schema shared by the three input tools. */
const INPUT_RESULT_SCHEMA = {
  type: "object",
  additionalProperties: false,
  properties: {
    ok: { type: "boolean" },
    message: { type: "string" },
  },
  required: ["ok", "message"],
};

/** Image attachment reference schema; extra fields such as originalDimensions are tolerated. */
const IMAGE_REF_SCHEMA = {
  type: "object",
  additionalProperties: true,
  description: "Durable image attachment reference that the render step turns into an image block.",
};

/**
 * Register the device tools for this composition.
 * @param {object} ctx - Cordis context providing the tool registry and attachments.
 * @param {object | undefined} rawConfig - optional entry config overriding adbPath/screenshotDir/settleMs/timeoutMs.
 */
function apply(ctx, rawConfig) {
  const config = resolveConfig(rawConfig);
  const adbPath = config.adbPath;
  const adb = (args, exec, options = {}) => runAdb(adbPath, args, {
    ...options,
    timeoutMs: options.timeoutMs ?? config.timeoutMs,
    signal: exec?.signal,
  });

  /**
   * Resolve a screenshot target: absolute paths win; relative paths use the
   * Session working directory; no path means a timestamped temp file.
   * @param {object} exec - tool execution context.
   * @param {string | undefined} saveTo - requested path.
   * @returns {Promise<string>} absolute target path.
   */
  async function screenshotTarget(exec, saveTo) {
    if (typeof saveTo === "string" && saveTo.trim() !== "") {
      if (path.isAbsolute(saveTo)) return saveTo;
      let cwd = process.cwd();
      if (exec.agent !== undefined) {
        try {
          cwd = await ctx.workingDirectory.ensure(exec.agent, exec.signal);
        } catch {
          // Fall back to the host process directory when no Session directory exists.
        }
      }
      return path.resolve(cwd, saveTo);
    }
    const baseDir = config.screenshotDir.trim() === ""
      ? path.join(tmpdir(), "dsh-device")
      : config.screenshotDir;
    return path.join(baseDir, `screen-${timestamp()}.png`);
  }

  ctx.tools.register({
    name: "device_ui",
    description: "Dump the current Android UI hierarchy as compact text. Each line shows a node's text, content description, widget class, clickable flag, pixel bounds, and the center tap coordinates. Prefer this over device_screen when you need to locate or tap a control: it is far cheaper in tokens and gives exact coordinates. filter=text (default) returns nodes with text or content description; filter=clickable returns tappable nodes; filter=all returns every node (capped at 500 lines).",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        filter: {
          type: "string",
          enum: ["text", "clickable", "all"],
          default: "text",
          description: "Node selection: text (nodes with text or description), clickable, or all.",
        },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string", description: "Formatted node list with bounds and tap centers." },
          matched: { type: "integer", description: "Nodes matching the filter." },
          shown: { type: "integer", description: "Nodes rendered after the 500-line cap." },
        },
        required: ["text", "matched", "shown"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const filter = optionalString(args, "filter") ?? "text";
      if (filter !== "text" && filter !== "clickable" && filter !== "all") {
        throw new Error('filter must be "text", "clickable", or "all"');
      }
      const dump = await adb(
        ["shell", "uiautomator", "dump", "/sdcard/window_dump.xml"],
        exec,
        { timeoutMs: 30_000 },
      );
      if (!String(dump).includes("dumped")) {
        throw new Error(`uiautomator dump failed: ${String(dump).trim() || "no output"}`);
      }
      const xml = await adb(["exec-out", "cat", "/sdcard/window_dump.xml"], exec);
      const parsed = parseUiXml(String(xml));
      if (parsed.nodes.length === 0) {
        throw new Error("uiautomator dump returned no nodes (is the screen on and unlocked?)");
      }
      const rendered = formatUiNodes(filterUiNodes(parsed.nodes, filter), {
        packageName: parsed.packageName,
        rotation: parsed.rotation,
        limit: 500,
      });
      return {
        text: rendered.text,
        matched: rendered.matched,
        shown: rendered.shown,
      };
    },
  });

  ctx.tools.register({
    name: "device_screen",
    description: "Take a PNG screenshot of the Android device and return it as a viewable image plus its resolution and file path. Use this to visually confirm a state or after device_tap/device_key. Screenshots are single frames: animations and video appear as the frame captured at call time.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        saveTo: {
          type: "string",
          description: "Optional output path. Absolute paths are used as-is; relative paths resolve against the Session working directory; omit for %TEMP%\\dsh-device\\screen-<timestamp>.png.",
        },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          path: { type: "string", description: "Path of the written PNG." },
          width: { type: "integer" },
          height: { type: "integer" },
          bytes: { type: "integer" },
          image: IMAGE_REF_SCHEMA,
        },
        required: ["path", "width", "height", "bytes", "image"],
      },
      render: (_args, value) => [
        {
          type: "text",
          text: `screenshot ${value.width}x${value.height} · ${value.bytes} bytes · ${value.path}`,
        },
        { type: "image", attachment: value.image },
      ],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const saveTo = optionalString(args, "saveTo");
      const data = await adb(["exec-out", "screencap", "-p"], exec, {
        encoding: "buffer",
        timeoutMs: 60_000,
      });
      const png = Buffer.isBuffer(data) ? data : Buffer.from(data);
      const { width, height } = readPngSize(png);
      const target = await screenshotTarget(exec, saveTo);
      await mkdir(path.dirname(target), { recursive: true });
      await writeFile(target, png);
      const image = await ctx.attachments.saveImage({
        data: new Uint8Array(png),
        mediaType: "image/png",
        name: path.basename(target),
      });
      return {
        path: target,
        width,
        height,
        bytes: png.length,
        image,
      };
    },
  });

  ctx.tools.register({
    name: "device_tap",
    description: "Tap one absolute pixel coordinate on the Android device. Take the coordinates from device_ui's `tap X Y` column rather than estimating from a screenshot.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        x: { type: "number", description: "Horizontal pixel coordinate." },
        y: { type: "number", description: "Vertical pixel coordinate." },
        ...INPUT_ARGS_PROPERTIES,
      },
      required: ["x", "y"],
    },
    output: {
      schema: INPUT_RESULT_SCHEMA,
      render: (_args, value) => [{ type: "text", text: value.message }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const x = Math.round(requiredNumber(args, "x"));
      const y = Math.round(requiredNumber(args, "y"));
      await adb(["shell", "input", "tap", String(x), String(y)], exec);
      const waitedMs = settleDelay(optionalNumber(args, "settleMs"), config.settleMs);
      await delay(waitedMs, exec.signal);
      return { ok: true, message: actionMessage(`tap ${x} ${y}`, waitedMs) };
    },
  });

  ctx.tools.register({
    name: "device_swipe",
    description: "Swipe or fling on the Android device from one pixel coordinate to another. Use a long duration (500-1000 ms) for a controlled drag and a short duration (100-200 ms) for a fling.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        x1: { type: "number", description: "Start horizontal pixel coordinate." },
        y1: { type: "number", description: "Start vertical pixel coordinate." },
        x2: { type: "number", description: "End horizontal pixel coordinate." },
        y2: { type: "number", description: "End vertical pixel coordinate." },
        durationMs: { type: "number", description: "Gesture duration in milliseconds (default 300)." },
        ...INPUT_ARGS_PROPERTIES,
      },
      required: ["x1", "y1", "x2", "y2"],
    },
    output: {
      schema: INPUT_RESULT_SCHEMA,
      render: (_args, value) => [{ type: "text", text: value.message }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const x1 = Math.round(requiredNumber(args, "x1"));
      const y1 = Math.round(requiredNumber(args, "y1"));
      const x2 = Math.round(requiredNumber(args, "x2"));
      const y2 = Math.round(requiredNumber(args, "y2"));
      const durationMs = Math.round(optionalNumber(args, "durationMs") ?? 300);
      if (!Number.isFinite(durationMs) || durationMs < 0 || durationMs > 10_000) {
        throw new Error("durationMs must be a number between 0 and 10000");
      }
      await adb(
        ["shell", "input", "swipe", String(x1), String(y1), String(x2), String(y2), String(durationMs)],
        exec,
      );
      const waitedMs = settleDelay(optionalNumber(args, "settleMs"), config.settleMs);
      await delay(waitedMs, exec.signal);
      return {
        ok: true,
        message: actionMessage(`swipe ${x1} ${y1} -> ${x2} ${y2} (${durationMs} ms)`, waitedMs),
      };
    },
  });

  ctx.tools.register({
    name: "device_key",
    description: "Send one Android key event. Accepts a name (back, home, enter, menu, app_switch, volume_up, volume_down, power, wakeup, up, down, left, right, ...) or a numeric Android keycode. BACK=4, HOME=3, ENTER=66.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        key: {
          type: "string",
          description: "Key name such as back/home/enter, or a numeric keycode such as 4.",
        },
        ...INPUT_ARGS_PROPERTIES,
      },
      required: ["key"],
    },
    output: {
      schema: INPUT_RESULT_SCHEMA,
      render: (_args, value) => [{ type: "text", text: value.message }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const requested = requiredString(args, "key").toLowerCase();
      let code;
      if (/^\d+$/.test(requested)) {
        code = Number(requested);
      } else if (Object.hasOwn(KEY_CODES, requested)) {
        code = KEY_CODES[requested];
      } else {
        throw new Error(
          `unknown key "${requested}"; use a name (${Object.keys(KEY_CODES).join(", ")}) or a numeric keycode`,
        );
      }
      if (!Number.isInteger(code) || code < 0) throw new Error(`invalid keycode ${code}`);
      await adb(["shell", "input", "keyevent", String(code)], exec);
      const waitedMs = settleDelay(optionalNumber(args, "settleMs"), config.settleMs);
      await delay(waitedMs, exec.signal);
      return { ok: true, message: actionMessage(`key ${requested} (${code})`, waitedMs) };
    },
  });
}

export { apply, inject, name };
