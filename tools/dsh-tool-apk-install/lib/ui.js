/**
 * Minimal installer-UI automation. The vivo package installer still appears
 * for shell installs on this device, so the install strategies drive its known
 * dialogs instead of waiting until timeout.
 * @module @local/dsh-tool-apk-install/ui
 */

import { runAdb, shell } from "./adb.js";
import { oneLine, sleep } from "./format.js";

const DUMP_PATH = "/sdcard/_dsh_install_ui.xml";

/**
 * Parse uiautomator nodes that matter for the installer.
 * @param {string} xml - UI XML.
 * @returns {Array<{text: string, desc: string, cls: string, checked: boolean, bounds: [number, number, number, number]}>} nodes.
 */
export function parseUiNodes(xml) {
  const nodes = [];
  const tagPattern = /<node\b([^>]*)>/g;
  for (let tag = tagPattern.exec(xml); tag !== null; tag = tagPattern.exec(xml)) {
    const attrs = {};
    const attrPattern = /([A-Za-z0-9_:-]+)="([^"]*)"/g;
    for (let attr = attrPattern.exec(tag[1]); attr !== null; attr = attrPattern.exec(tag[1])) {
      attrs[attr[1]] = attr[2];
    }
    const bounds = /^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$/.exec(attrs.bounds ?? "");
    if (bounds === null) continue;
    nodes.push({
      text: (attrs.text ?? "").trim(),
      desc: (attrs["content-desc"] ?? "").trim(),
      cls: attrs.class ?? "",
      checked: attrs.checked === "true",
      bounds: [Number(bounds[1]), Number(bounds[2]), Number(bounds[3]), Number(bounds[4])],
    });
  }
  return nodes;
}

/**
 * Center of one node.
 * @param {{bounds: [number, number, number, number]}} node - UI node.
 * @returns {[number, number]} tap coordinates.
 */
function center(node) {
  const [x1, y1, x2, y2] = node.bounds;
  return [Math.round((x1 + x2) / 2), Math.round((y1 + y2) / 2)];
}

/**
 * Read the current focused window.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<string>} focus line.
 */
export async function currentFocus(config, options = {}) {
  const result = await shell(config, "dumpsys window | grep mCurrentFocus", {
    signal: options.signal,
    timeoutMs: 10_000,
  });
  const lines = result.stdout
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.includes("mCurrentFocus="));
  return lines.find((line) => !line.endsWith("mCurrentFocus=null")) ?? lines.at(-1) ?? "";
}

/**
 * Whether the focus belongs to an installer window.
 * @param {string} focus - focus line.
 * @returns {boolean} installer likely visible.
 */
export function isInstallerFocus(focus) {
  return /packageinstaller|installer|install/i.test(focus);
}

/**
 * Dump and parse the current UI.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<{nodes: Array<object>, xml: string}>} UI snapshot.
 */
export async function dumpUi(config, options = {}) {
  await shell(config, `uiautomator dump ${DUMP_PATH}`, { signal: options.signal, timeoutMs: 20_000 });
  const result = await runAdb(config, ["exec-out", "cat", DUMP_PATH], {
    signal: options.signal,
    timeoutMs: 20_000,
  });
  const xml = result.stdout;
  return { nodes: parseUiNodes(xml), xml };
}

/**
 * Find a button node by visible text or content description.
 * @param {Array<object>} nodes - parsed nodes.
 * @param {RegExp} pattern - label pattern.
 * @returns {object | undefined} matching node.
 */
function findLabel(nodes, pattern) {
  return nodes.find((node) => pattern.test(node.text) || pattern.test(node.desc));
}

/**
 * Tap one node.
 * @param {object} config - resolved config.
 * @param {object} node - UI node.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<void>} completion.
 */
async function tapNode(config, node, options = {}) {
  const [x, y] = center(node);
  await shell(config, `input tap ${x} ${y}`, { signal: options.signal, timeoutMs: 15_000 });
}

/**
 * Recognize one installer screen and perform at most one tap.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<string | null>} action label, or null when nothing matched.
 */
export async function assistInstallerOnce(config, options = {}) {
  let snapshot;
  try {
    snapshot = await dumpUi(config, options);
  } catch {
    return null;
  }
  const nodes = snapshot.nodes;
  const allText = nodes.map((node) => `${node.text} ${node.desc}`).join(" ");

  if (allText.includes("已安装相同版本")) {
    const button = findLabel(nodes, /^重新安装$/);
    if (button !== undefined) {
      await tapNode(config, button, options);
      return "reinstall";
    }
  }

  if (allText.includes("风险检测") || allText.includes("安全守护") || allText.includes("外部来源应用")) {
    const checkbox = nodes.find((node) => /CheckBox/.test(node.cls) && !node.checked);
    if (checkbox !== undefined) {
      await tapNode(config, checkbox, options);
      return "checkbox";
    }
  }

  const continueButton = findLabel(nodes, /^继续安装$/);
  if (continueButton !== undefined) {
    await tapNode(config, continueButton, options);
    return "continue";
  }

  const installButton = findLabel(nodes, /^安装$/);
  if (installButton !== undefined) {
    await tapNode(config, installButton, options);
    return "install";
  }

  return null;
}

/**
 * Close a stuck installer dialog so the next strategy starts clean.
 * @param {object} config - resolved config.
 * @param {{ signal?: AbortSignal }} options - cancellation.
 * @returns {Promise<void>} completion.
 */
export async function dismissInstaller(config, options = {}) {
  const focus = await currentFocus(config, options).catch(() => "");
  if (!isInstallerFocus(focus)) return;
  await shell(config, "input keyevent 4", { signal: options.signal, timeoutMs: 15_000 }).catch(() => {});
  await sleep(500, options.signal);
}
