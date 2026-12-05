/**
 * Reliable APK installation tools for the vivo tablet.
 *
 * Registers apk_install, apk_diagnose, apk_clean as plain ToolDefinition
 * objects (linked workspace bundles cannot import harness-private packages).
 * @module @local/dsh-tool-apk-install
 */

import { existsSync } from "node:fs";
import path from "node:path";
import { resolveConfig } from "./config.js";
import { requireDevice } from "./adb.js";
import {
  readApkInfo,
  readPackageState,
  resolveApk,
  waitForUpdate,
  wakeDevice,
} from "./apk.js";
import {
  parseInstallOutput,
  recordAttempt,
  strategyAdbInstall,
  strategyPmInstall,
  strategyPs1Install,
  summarizeStrategy,
} from "./install.js";
import { withPackageLock } from "./lock.js";
import { collectDiagnosis } from "./diagnose.js";
import { cleanup } from "./clean.js";
import { dismissInstaller } from "./ui.js";
import { clampText, formatBytes, oneLine, sleep } from "./format.js";
import { argumentRecord, optionalBoolean, optionalEnum, optionalString } from "./args.js";

const name = "tool-apk-install";
const inject = ["tools"];
const CLEAN_SCOPES = ["plugin", "all"];

/**
 * Build a bounded tool value.
 * @param {string} text - body.
 * @param {object} extra - extra fields.
 * @returns {object} tool value.
 */
function result(text, extra = {}) {
  return { text: clampText(text), ...extra };
}

/**
 * Show a state timestamp, replacing the absent state.
 * @param {{lastUpdateTime: string, installed: boolean}} state - package state.
 * @returns {string} display timestamp.
 */
function timestamp(state) {
  return state.installed ? state.lastUpdateTime || "(unknown)" : "(not-installed)";
}

/**
 * Tail a string for diagnostics.
 * @param {string} value - source.
 * @param {number} max - maximum characters.
 * @returns {string} tail.
 */
function tail(value, max = 2000) {
  const text = String(value ?? "");
  return text.length > max ? text.slice(-max) : text;
}

/**
 * Register the install tools.
 * @param {object} ctx - Cordis context.
 * @param {object | undefined} rawConfig - entry config.
 */
function apply(ctx, rawConfig) {
  const config = resolveConfig(rawConfig);

  /**
   * Run one strategy and verify its result.
   * @param {object} strategyResult - raw strategy result.
   * @param {object} before - state before this strategy.
   * @param {{packageName: string, versionCode: number, signal: AbortSignal}} options - context.
   * @returns {Promise<{ok: boolean, state: object}>} verification.
   */
  async function verify(strategyResult, before, options) {
    return waitForUpdate(config, options.packageName, before, options.versionCode, {
      signal: options.signal,
      timeoutMs: strategyResult.updated ? 5000 : config.verifyTimeoutMs,
    });
  }

  /**
   * Record one strategy attempt.
   * @param {object} strategyResult - result.
   * @param {object} before - state before strategy.
   * @param {object} after - state after verification.
   * @param {string} outcome - SUCCESS/FAILED.
   * @param {string | undefined} reason - failure reason.
   * @returns {Promise<void>} completion.
   */
  async function saveAttempt(packageName, strategyResult, before, after, outcome, reason) {
    await recordAttempt(config, {
      packageName,
      strategy: strategyResult.strategy,
      result: outcome,
      code: strategyResult.code,
      timedOut: strategyResult.timedOut === true,
      updated: strategyResult.updated === true,
      taps: strategyResult.taps ?? 0,
      before: timestamp(before),
      after: timestamp(after),
      stdout: tail(strategyResult.stdout),
      stderr: tail(strategyResult.stderr),
      ...reason === undefined ? {} : { reason },
      at: new Date().toISOString(),
    });
  }

  ctx.tools.register({
    name: "apk_install",
    description: "Install an Android APK on the connected device with a verified result. Strategy chain: (1) adb push + `pm install -r -d` (vivo may still show its installer, so this path drives the known dialogs), (2) `adb install -r -d -t`, (3) tools/install-apk.ps1 as the last resort. Wakes the screen first, refuses concurrent installs of the same package, skips an already-installed identical version unless force=true, and verifies `lastUpdateTime` + versionCode instead of trusting exit codes. Use this for every debug-APK install.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        apk: { type: "string", description: "APK path (absolute, or relative to the repository root; default app/build/outputs/apk/debug/app-debug.apk)." },
        package: { type: "string", description: "Expected Android package (default com.openbili.pad)." },
        downgrade: { type: "boolean", description: "Allow installing an APK with a lower versionCode (default false)." },
        force: { type: "boolean", description: "Reinstall even when the installed versionCode equals the APK's (default false)." },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          package: { type: "string" },
          strategy: { type: "string" },
          versionCode: { type: "integer" },
          updatedBefore: { type: "string" },
          updatedAfter: { type: "string" },
          elapsedMs: { type: "integer" },
        },
        required: ["text"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const requestedApk = optionalString(args, "apk");
      const packageName = optionalString(args, "package") || config.packageName;
      const downgrade = optionalBoolean(args, "downgrade", false);
      const force = optionalBoolean(args, "force", false);
      const started = Date.now();

      let apkPath;
      let apkInfo;
      try {
        apkPath = await resolveApk(config, requestedApk);
        apkInfo = await readApkInfo(config, apkPath, { signal: exec.signal });
        if (apkInfo.packageName !== packageName) {
          throw new Error(`APK package is ${apkInfo.packageName}, expected ${packageName}`);
        }
      } catch (error) {
        const diagnosis = await collectDiagnosis(config, {
          packageName,
          apkPath: requestedApk !== undefined ? path.resolve(config.repoRoot, requestedApk) : existsSync(config.defaultApk) ? config.defaultApk : undefined,
          signal: exec.signal,
        }).catch(() => null);
        const text = [
          `RESULT=FAILED strategy=preflight reason=apk-read-failed`,
          `PACKAGE=${packageName}`,
          `ERROR=${oneLine(error.message).slice(0, 300)}`,
          ...diagnosis === null ? [] : ["DIAGNOSE:", diagnosis.text],
        ].join("\n");
        return result(text, { package: packageName, strategy: "preflight" });
      }

      try {
        await requireDevice(config, { signal: exec.signal });
        const before = await readPackageState(config, packageName, { signal: exec.signal });

        if (!force && before.installed && before.versionCode === apkInfo.versionCode) {
          const text = [
            `RESULT=SKIPPED reason=same-version`,
            `PACKAGE=${packageName} VERSION_CODE=${apkInfo.versionCode} VERSION_NAME=${apkInfo.versionName}`,
            `UPDATED=${timestamp(before)}`,
            `HINT=set force=true to reinstall this exact version`,
          ].join("\n");
          return result(text, {
            package: packageName,
            strategy: "skip",
            versionCode: apkInfo.versionCode,
            updatedBefore: timestamp(before),
            updatedAfter: timestamp(before),
          });
        }
        if (before.installed && before.versionCode !== null && before.versionCode > apkInfo.versionCode && !downgrade) {
          const text = [
            `RESULT=FAILED strategy=preflight reason=version-downgrade`,
            `PACKAGE=${packageName} INSTALLED_VERSION=${before.versionCode} APK_VERSION=${apkInfo.versionCode}`,
            `HINT=set downgrade=true to allow a lower versionCode`,
            `UPDATED=${timestamp(before)}`,
          ].join("\n");
          return result(text, {
            package: packageName,
            strategy: "preflight",
            versionCode: apkInfo.versionCode,
            updatedBefore: timestamp(before),
          });
        }
        await wakeDevice(config, { signal: exec.signal });
      } catch (error) {
        const reason = error?.code === "SCREEN_LOCKED" ? "screen-locked" : "device-unavailable";
        return result([
          `RESULT=FAILED strategy=preflight reason=${reason}`,
          `PACKAGE=${packageName}`,
          `ERROR=${oneLine(error.message).slice(0, 300)}`,
          ...reason === "screen-locked" ? ["HINT=unlock the tablet with the normal swipe once, then retry"] : [],
        ].join("\n"), { package: packageName, strategy: "preflight" });
      }

      try {
        return await withPackageLock(config, packageName, async () => {
          const before = await readPackageState(config, packageName, { signal: exec.signal });
          if (!force && before.installed && before.versionCode === apkInfo.versionCode) {
            return result([
              `RESULT=SKIPPED reason=same-version`,
              `PACKAGE=${packageName} VERSION_CODE=${apkInfo.versionCode}`,
              `UPDATED=${timestamp(before)}`,
            ].join("\n"), { package: packageName, strategy: "skip", versionCode: apkInfo.versionCode });
          }
          if (force && before.installed && before.versionCode === apkInfo.versionCode) {
            // Make the lastUpdateTime comparison unambiguous on one-second clocks.
            await sleep(1100, exec.signal);
          }

          const strategies = [
            (opts) => strategyPmInstall(config, apkPath, opts),
            (opts) => strategyAdbInstall(config, apkPath, opts),
            (opts) => strategyPs1Install(config, apkPath, opts),
          ];
          let last = null;
          let lastState = before;
          for (const strategy of strategies) {
            const currentBefore = await readPackageState(config, packageName, { signal: exec.signal });
            lastState = currentBefore;
            const strategyResult = await strategy({
              packageName,
              before: currentBefore,
              versionCode: apkInfo.versionCode,
              timeoutMs: config.stepTimeoutMs,
              signal: exec.signal,
            });
            last = strategyResult;
            const verified = strategyResult.pushFailed === true
              ? { ok: false, state: currentBefore }
              : await verify(strategyResult, currentBefore, {
                packageName,
                versionCode: apkInfo.versionCode,
                signal: exec.signal,
              });
            await saveAttempt(packageName, strategyResult, currentBefore, verified.state, verified.ok ? "SUCCESS" : "FAILED", verified.ok ? undefined : "verify-failed");
            if (verified.ok) {
              const elapsed = Date.now() - started;
              const text = [
                `RESULT=SUCCESS strategy=${strategyResult.strategy}`,
                `PACKAGE=${packageName} VERSION_CODE=${apkInfo.versionCode} VERSION_NAME=${apkInfo.versionName}`,
                `APK=${apkPath} SIZE=${formatBytes(apkInfo.size)}`,
                `UPDATED_BEFORE=${timestamp(currentBefore)}`,
                `UPDATED_AFTER=${timestamp(verified.state)}`,
                `ELAPSED=${(elapsed / 1000).toFixed(1)}s`,
                ...strategyResult.taps > 0 ? [`TAPS=${strategyResult.taps}`] : [],
              ].join("\n");
              return result(text, {
                package: packageName,
                strategy: strategyResult.strategy,
                versionCode: apkInfo.versionCode,
                updatedBefore: timestamp(currentBefore),
                updatedAfter: timestamp(verified.state),
                elapsedMs: elapsed,
              });
            }
            lastState = verified.state;
            if (exec.signal.aborted) break;
            await dismissInstaller(config, { signal: exec.signal });
          }

          const parsed = parseInstallOutput(`${last?.stdout ?? ""}\n${last?.stderr ?? ""}`);
          const reason = last?.timedOut === true
            ? "timeout"
            : parsed.failure !== ""
              ? parsed.failure
              : last?.updated === true
                ? "verify-failed"
                : "install-failed";
          const diagnosis = await collectDiagnosis(config, { packageName, apkPath, signal: exec.signal }).catch(() => null);
          const text = [
            `RESULT=FAILED strategy=${last?.strategy ?? "none"} reason=${reason}`,
            `PACKAGE=${packageName} APK_VERSION=${apkInfo.versionCode}`,
            `UPDATED_BEFORE=${timestamp(before)}`,
            `UPDATED_AFTER=${timestamp(lastState)}`,
            `DETAIL=${summarizeStrategy(last ?? {})}`,
            ...diagnosis === null ? [] : ["DIAGNOSE:", diagnosis.text],
          ].join("\n");
          return result(text, {
            package: packageName,
            strategy: last?.strategy ?? "none",
            versionCode: apkInfo.versionCode,
            updatedBefore: timestamp(before),
            updatedAfter: timestamp(lastState),
            elapsedMs: Date.now() - started,
          });
        });
      } catch (error) {
        return result([
          `RESULT=FAILED strategy=lock reason=install-locked`,
          `PACKAGE=${packageName}`,
          `ERROR=${oneLine(error.message).slice(0, 300)}`,
        ].join("\n"), { package: packageName, strategy: "lock" });
      }
    },
  });

  ctx.tools.register({
    name: "apk_diagnose",
    description: "Collect a compact installation diagnosis in one call: adb state, screen/keyguard, current focus, installer window, package version + lastUpdateTime, /data free space, APK version, and the last install attempt's raw output. Use after a failed/stuck install instead of ad-hoc probes.",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        package: { type: "string", description: "Android package (default com.openbili.pad)." },
        apk: { type: "string", description: "Optional APK path to include its versionCode." },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: { text: { type: "string" } },
        required: ["text"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const packageName = optionalString(args, "package") || config.packageName;
      const requestedApk = optionalString(args, "apk");
      const apkPath = requestedApk !== undefined
        ? path.isAbsolute(requestedApk) ? requestedApk : path.resolve(config.repoRoot, requestedApk)
        : existsSync(config.defaultApk) ? config.defaultApk : undefined;
      const diagnosis = await collectDiagnosis(config, { packageName, apkPath, signal: exec.signal });
      return result(diagnosis.text);
    },
  });

  ctx.tools.register({
    name: "apk_clean",
    description: "Clean install temp files: device /data/local/tmp APKs created by this plugin and local attempt/lock logs. scope=plugin (default) removes only openbili-*/dsh-*/apk-install-* APKs; scope=all removes every /data/local/tmp/*.apk (explicit, also deletes unrelated APKs).",
    parameters: {
      type: "object",
      additionalProperties: false,
      properties: {
        scope: { type: "string", enum: CLEAN_SCOPES, description: "plugin (default) or all." },
      },
    },
    output: {
      schema: {
        type: "object",
        additionalProperties: false,
        properties: {
          text: { type: "string" },
          remoteRemoved: { type: "integer" },
          localRemoved: { type: "integer" },
        },
        required: ["text", "remoteRemoved", "localRemoved"],
      },
      render: (_args, value) => [{ type: "text", text: value.text }],
    },
    async execute(rawArgs, exec) {
      const args = argumentRecord(rawArgs);
      const scope = optionalEnum(args, "scope", CLEAN_SCOPES, "plugin");
      const cleaned = await cleanup(config, { scope, signal: exec.signal });
      return { text: clampText(cleaned.text), remoteRemoved: cleaned.remoteRemoved, localRemoved: cleaned.localRemoved };
    },
  });
}

export { apply, inject, name };
