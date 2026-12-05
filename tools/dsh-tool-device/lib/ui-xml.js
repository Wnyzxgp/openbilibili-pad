/**
 * Parse and format `uiautomator dump` output for the device_ui tool.
 *
 * Kept dependency-free so it can be exercised outside the harness.
 * @module @local/dsh-tool-device/ui-xml
 */

const NAMED_ENTITIES = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
};

/**
 * Decode the XML entities `uiautomator` emits in attribute values.
 * @param {string} value - raw attribute text.
 * @returns {string} decoded text.
 */
export function decodeXmlEntities(value) {
  return value.replace(/&(#x?[0-9a-fA-F]+|[a-zA-Z]+);/g, (match, entity) => {
    if (entity[0] === "#") {
      const codePoint = entity[1] === "x" || entity[1] === "X"
        ? Number.parseInt(entity.slice(2), 16)
        : Number.parseInt(entity.slice(1), 10);
      if (Number.isFinite(codePoint) && codePoint >= 0 && codePoint <= 0x10ffff) {
        try {
          return String.fromCodePoint(codePoint);
        } catch {
          return match;
        }
      }
      return match;
    }
    return Object.hasOwn(NAMED_ENTITIES, entity) ? NAMED_ENTITIES[entity] : match;
  });
}

/**
 * Parse attribute pairs from one `<node ...>` tag body.
 * @param {string} body - text after `node` up to the closing `>`.
 * @returns {Record<string, string>} decoded attribute values.
 */
function parseAttributes(body) {
  const attributes = {};
  const pattern = /([A-Za-z0-9_:-]+)="([^"]*)"/g;
  for (let match = pattern.exec(body); match !== null; match = pattern.exec(body)) {
    attributes[match[1]] = decodeXmlEntities(match[2]);
  }
  return attributes;
}

/**
 * Normalize a uiautomator text field: empty and literal "null" mean absent.
 * @param {string | undefined} value - raw field.
 * @returns {string} trimmed value, or "".
 */
function text(value) {
  if (value === undefined) return "";
  const trimmed = value.trim();
  return trimmed === "null" ? "" : trimmed;
}

/**
 * Clamp a display string and keep it on one line.
 * @param {string} value - source text.
 * @param {number} max - maximum characters.
 * @returns {string} display text.
 */
function clip(value, max) {
  const oneLine = value.replace(/\r?\n/g, "\\n");
  return oneLine.length > max ? `${oneLine.slice(0, max)}…` : oneLine;
}

/**
 * Parse bounds such as `[0,0][2800,1840]`.
 * @param {string | undefined} value - raw bounds.
 * @returns {[number, number, number, number] | undefined} x1,y1,x2,y2.
 */
function parseBounds(value) {
  if (value === undefined) return undefined;
  const match = /^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$/.exec(value.trim());
  if (match === null) return undefined;
  const bounds = match.slice(1).map(Number);
  return [bounds[0], bounds[1], bounds[2], bounds[3]];
}

/**
 * Shorten a fully qualified Android class name.
 * @param {string} className - e.g. `android.widget.Button`.
 * @returns {string} e.g. `Button`.
 */
function shortClass(className) {
  if (className === "") return "?";
  const last = className.slice(className.lastIndexOf(".") + 1);
  return last === "" ? className : last;
}

/**
 * Parse one `uiautomator dump` document into flat, document-ordered nodes.
 * @param {string} xml - UTF-8 XML text.
 * @returns {{ packageName: string, rotation: number | undefined, nodes: Array<object> }}
 */
export function parseUiXml(xml) {
  const nodes = [];
  let packageName = "";
  const tagPattern = /<node\b([^>]*)>/g;
  for (let tag = tagPattern.exec(xml); tag !== null; tag = tagPattern.exec(xml)) {
    const attributes = parseAttributes(tag[1]);
    if (packageName === "" && typeof attributes.package === "string") packageName = attributes.package;
    const bounds = parseBounds(attributes.bounds);
    if (bounds === undefined) continue;
    nodes.push({
      text: text(attributes.text),
      desc: text(attributes["content-desc"]),
      cls: attributes.class ?? "",
      clickable: attributes.clickable === "true",
      bounds,
    });
  }
  const rotationMatch = /<hierarchy\b[^>]*\brotation="(-?\d+)"/.exec(xml);
  return {
    packageName,
    rotation: rotationMatch === null ? undefined : Number(rotationMatch[1]),
    nodes,
  };
}

/**
 * Apply the model-facing filter.
 * @param {Array<object>} nodes - parsed nodes.
 * @param {"clickable" | "text" | "all"} filter - selection mode.
 * @returns {Array<object>} matching nodes in document order.
 */
export function filterUiNodes(nodes, filter) {
  switch (filter) {
    case "clickable":
      return nodes.filter((node) => node.clickable);
    case "all":
      return nodes;
    case "text":
    default:
      return nodes.filter((node) => node.text !== "" || node.desc !== "");
  }
}

/**
 * Render selected nodes as model-facing text, one tappable line per node.
 * @param {Array<object>} nodes - filtered nodes.
 * @param {{ packageName?: string, rotation?: number, limit?: number }} options - render options.
 * @returns {{ text: string, matched: number, shown: number }}
 */
export function formatUiNodes(nodes, options = {}) {
  const limit = options.limit ?? 500;
  const shown = nodes.slice(0, limit);
  const lines = shown.map((node, index) => {
    const label = node.text !== "" ? `"${clip(node.text, 120)}"` : "(no text)";
    const parts = [`${index + 1}. ${label}`];
    if (node.desc !== "") parts.push(`desc="${clip(node.desc, 80)}"`);
    parts.push(shortClass(node.cls));
    if (node.clickable) parts.push("clickable");
    const [x1, y1, x2, y2] = node.bounds;
    const centerX = Math.round((x1 + x2) / 2);
    const centerY = Math.round((y1 + y2) / 2);
    parts.push(`[${x1},${y1}][${x2},${y2}]`);
    parts.push(`tap ${centerX} ${centerY}`);
    return parts.join(" · ");
  });
  const header = [
    "UI hierarchy",
    options.packageName ? `package=${options.packageName}` : undefined,
    options.rotation === undefined ? undefined : `rotation=${options.rotation}`,
    `matched=${nodes.length}`,
    `shown=${shown.length}`,
  ].filter(Boolean).join(" · ");
  const footer = nodes.length > shown.length
    ? `\n(${nodes.length - shown.length} more nodes omitted; narrow with filter=clickable or filter=text)`
    : "";
  return {
    text: `${header}\n${lines.join("\n")}${footer}`,
    matched: nodes.length,
    shown: shown.length,
  };
}
